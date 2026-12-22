/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.embed;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.search.embed.ModelFiles.ModelFile;
import com.top_logic.util.error.TopLogicException;

/**
 * Tells whether the {@link ModelFiles files of a model} are installed in their directory, and
 * downloads the ones that are not.
 *
 * <h2>Download</h2>
 *
 * <p>
 * A file is streamed into a temporary file in the model directory while its SHA-256 checksum is
 * computed. Only a file with the {@link ModelFile#getSha256() configured checksum} is moved into
 * place, atomically where the file system can. A failed, cancelled or mismatching download deletes
 * its temporary file and leaves an installed file of the same name as it was. Redirects are
 * followed, and the proxy of the JVM ({@code https.proxyHost}) is used. Downloads into the same
 * directory run one after the other in this JVM.
 * </p>
 *
 * <h2>Installed check</h2>
 *
 * <p>
 * A model file has hundreds of megabytes; {@link #check()} is cheap enough for a page that shows it
 * each time. A file's checksum is computed once for its size and modification time: after a
 * download, or at the first check of a file that was put in place by hand. It is kept in memory for
 * this JVM and written next to the file as {@code .<name>.sha256} with that size and modification
 * time, so a restarted application does not compute it again. A check then reads the attributes of
 * the file and compares the stored checksum with the configured one. A file that is replaced gets a
 * new modification time, and its checksum is computed anew. A directory that cannot be written
 * keeps the checksum in memory only.
 * </p>
 */
public class ModelDownloader {

	/**
	 * Whether a model file is installed.
	 */
	public enum FileState {
		/** The file is there and has the configured checksum. */
		INSTALLED,

		/** There is no such file. */
		MISSING,

		/** The file is there, but has another checksum. */
		MISMATCH;
	}

	private static final String CHECKSUM_SUFFIX = ".sha256";

	private static final String TEMP_SUFFIX = ".part";

	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);

	/**
	 * The time until the server answers with the headers; the body may take longer.
	 */
	private static final Duration HEADER_TIMEOUT = Duration.ofSeconds(60);

	private static final int BLOCK_SIZE = 64 * 1024;

	/**
	 * The checksums computed in this JVM, by absolute file path.
	 */
	private static final Map<Path, Checksum> CHECKSUMS = new ConcurrentHashMap<>();

	/**
	 * One lock per model directory, so that two downloads do not write the same files.
	 */
	private static final Map<Path, Object> DIRECTORY_LOCKS = new ConcurrentHashMap<>();

	private final Path _dir;

	private final List<ModelFile> _files;

	private final HttpClientRegistry _owner;

	/**
	 * Creates a {@link ModelDownloader}.
	 *
	 * @param dir
	 *        The model directory.
	 * @param files
	 *        The files of the model in this directory.
	 * @param owner
	 *        The owner of the HTTP clients of downloads; closing it aborts a running download.
	 */
	public ModelDownloader(Path dir, Collection<? extends ModelFile> files, HttpClientRegistry owner) {
		_dir = dir.toAbsolutePath().normalize();
		_files = new ArrayList<>(files);
		_owner = owner;
		for (ModelFile file : _files) {
			Path path = _dir.resolve(file.getName()).normalize();
			if (!_dir.equals(path.getParent())) {
				throw new IllegalArgumentException(
					"A model file is named without a directory, not '" + file.getName() + "'.");
			}
		}
	}

	/**
	 * Creates a {@link ModelDownloader} for the given configuration, with the aliases of its
	 * {@link ModelFiles#getModelDir() directory} resolved.
	 *
	 * @see #ModelDownloader(Path, Collection, HttpClientRegistry)
	 */
	public static ModelDownloader of(ModelFiles config, HttpClientRegistry owner) {
		Path dir = Path.of(AliasManager.getInstance().replace(config.getModelDir()));
		return new ModelDownloader(dir, config.getFiles().values(), owner);
	}

	/**
	 * The model directory.
	 */
	public Path dir() {
		return _dir;
	}

	/**
	 * The state of each file, by name, in the order of the configuration.
	 *
	 * <p>
	 * Computes a checksum only for a file whose size or modification time is new, see the class
	 * comment.
	 * </p>
	 */
	public Map<String, FileState> check() {
		Map<String, FileState> result = new LinkedHashMap<>();
		for (ModelFile file : _files) {
			result.put(file.getName(), state(file));
		}
		return result;
	}

	/**
	 * Whether every file is {@link FileState#INSTALLED}.
	 *
	 * @see #check()
	 */
	public boolean isInstalled() {
		for (ModelFile file : _files) {
			if (state(file) != FileState.INSTALLED) {
				return false;
			}
		}
		return true;
	}

	private FileState state(ModelFile file) {
		Path path = path(file);
		BasicFileAttributes attributes;
		try {
			attributes = Files.readAttributes(path, BasicFileAttributes.class);
		} catch (NoSuchFileException ex) {
			return FileState.MISSING;
		} catch (IOException ex) {
			Logger.warn("Cannot read the attributes of the model file " + path + ".", ex, ModelDownloader.class);
			return FileState.MISSING;
		}
		if (!attributes.isRegularFile()) {
			return FileState.MISSING;
		}
		String actual;
		try {
			actual = checksum(path, attributes);
		} catch (IOException ex) {
			Logger.warn("Cannot compute the checksum of the model file " + path + ".", ex, ModelDownloader.class);
			return FileState.MISMATCH;
		}
		return actual.equals(expected(file)) ? FileState.INSTALLED : FileState.MISMATCH;
	}

	/**
	 * The checksum of the given file, computed only when neither memory nor the file next to it
	 * knows it for the file's size and modification time.
	 */
	private String checksum(Path path, BasicFileAttributes attributes) throws IOException {
		long size = attributes.size();
		long modified = attributes.lastModifiedTime().toMillis();

		Checksum known = CHECKSUMS.get(path);
		if (known != null && known.isFor(size, modified)) {
			return known.sha256();
		}
		Checksum stored = readChecksum(path);
		if (stored != null && stored.isFor(size, modified)) {
			CHECKSUMS.put(path, stored);
			return stored.sha256();
		}

		MessageDigest digest = sha256();
		try (InputStream in = new DigestInputStream(Files.newInputStream(path), digest)) {
			in.transferTo(OutputStream.nullOutputStream());
		}
		Checksum computed = new Checksum(hex(digest), size, modified);
		remember(path, computed);
		return computed.sha256();
	}

	private void remember(Path path, Checksum checksum) {
		CHECKSUMS.put(path, checksum);
		Path file = checksumFile(path);
		try {
			Files.writeString(file, checksum.format(), StandardCharsets.US_ASCII);
		} catch (IOException ex) {
			// A read-only model directory: the checksum is kept in memory.
			Logger.info("Cannot store the checksum of the model file " + path + " in " + file + ": " + ex.getMessage(),
				ModelDownloader.class);
		}
	}

	private static Checksum readChecksum(Path path) {
		Path file = checksumFile(path);
		try {
			return Checksum.parse(Files.readString(file, StandardCharsets.US_ASCII));
		} catch (NoSuchFileException ex) {
			return null;
		} catch (IOException | RuntimeException ex) {
			Logger.info("Ignoring the unreadable checksum file " + file + ": " + ex.getMessage(),
				ModelDownloader.class);
			return null;
		}
	}

	/**
	 * Forgets the checksums computed in this JVM, as a restart of the application does.
	 * Package-visible for testing.
	 */
	static void forgetChecksums() {
		CHECKSUMS.clear();
	}

	private static Path checksumFile(Path path) {
		return path.resolveSibling("." + path.getFileName() + CHECKSUM_SUFFIX);
	}

	/**
	 * Downloads every file that is not {@link FileState#INSTALLED}.
	 *
	 * <p>
	 * Waits for a download into the same directory that is already running in this JVM, and then
	 * downloads what it has left.
	 * </p>
	 *
	 * @param progress
	 *        Receives the progress and is asked whether to stop.
	 * @return Whether a file was installed.
	 * @throws TopLogicException
	 *         When a file cannot be downloaded or has another checksum; the files installed before
	 *         stay.
	 * @throws CancellationException
	 *         When the given progress cancelled the download.
	 * @throws InterruptedException
	 *         When the thread was interrupted while waiting for the server.
	 */
	public boolean download(DownloadProgress progress) throws InterruptedException {
		synchronized (DIRECTORY_LOCKS.computeIfAbsent(_dir, x -> new Object())) {
			boolean installed = false;
			HttpClient client = null;
			try {
				for (ModelFile file : _files) {
					checkCancelled(progress);
					if (state(file) == FileState.INSTALLED) {
						continue;
					}
					if (client == null) {
						client = _owner.register(HttpClients.newBuilder(null)
							.followRedirects(HttpClient.Redirect.NORMAL)
							.connectTimeout(CONNECT_TIMEOUT)
							.proxy(ProxySelector.getDefault())
							.build());
					}
					download(client, file, progress);
					installed = true;
				}
			} finally {
				if (client != null) {
					HttpClients.close(client);
				}
			}
			return installed;
		}
	}

	private void download(HttpClient client, ModelFile file, DownloadProgress progress) throws InterruptedException {
		String name = file.getName();
		String url = file.getUrl();
		Path target = path(file);
		Path temp = null;
		try {
			Files.createDirectories(_dir);
			temp = Files.createTempFile(_dir, "." + name + ".", TEMP_SUFFIX);

			HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().timeout(HEADER_TIMEOUT).build();
			HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
			MessageDigest digest = sha256();
			try (InputStream in = response.body()) {
				if (response.statusCode() != 200) {
					throw new TopLogicException(
						I18NConstants.ERROR_MODEL_FILE_HTTP_STATUS__FILE_URL_STATUS.fill(name, url, response.statusCode()));
				}
				long total = response.headers().firstValueAsLong("Content-Length").orElse(-1);
				try (OutputStream out = Files.newOutputStream(temp)) {
					byte[] buffer = new byte[BLOCK_SIZE];
					long done = 0;
					progress.progress(name, done, total);
					while (true) {
						checkCancelled(progress);
						int read = in.read(buffer);
						if (read < 0) {
							break;
						}
						digest.update(buffer, 0, read);
						out.write(buffer, 0, read);
						done += read;
						progress.progress(name, done, total);
					}
				}
			}

			String actual = hex(digest);
			String expected = expected(file);
			if (!actual.equals(expected)) {
				throw new TopLogicException(
					I18NConstants.ERROR_MODEL_FILE_CHECKSUM__FILE_EXPECTED_ACTUAL.fill(name, expected, actual));
			}

			move(temp, target);
			temp = null;
			BasicFileAttributes attributes = Files.readAttributes(target, BasicFileAttributes.class);
			remember(target, new Checksum(actual, attributes.size(), attributes.lastModifiedTime().toMillis()));
			Logger.info("Installed the model file " + target + " from " + url + ".", ModelDownloader.class);
		} catch (IOException | IllegalArgumentException ex) {
			throw new TopLogicException(I18NConstants.ERROR_MODEL_FILE_DOWNLOAD__FILE_URL_DIR.fill(name, url, _dir), ex);
		} finally {
			if (temp != null) {
				try {
					Files.deleteIfExists(temp);
				} catch (IOException ex) {
					Logger.warn("Cannot delete the partial download " + temp + ".", ex, ModelDownloader.class);
				}
			}
		}
	}

	private static void move(Path temp, Path target) throws IOException {
		try {
			Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} catch (AtomicMoveNotSupportedException ex) {
			Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static void checkCancelled(DownloadProgress progress) {
		if (progress.isCancelled()) {
			throw new CancellationException("The download of the model files was cancelled.");
		}
	}

	private Path path(ModelFile file) {
		return _dir.resolve(file.getName());
	}

	private static String expected(ModelFile file) {
		return file.getSha256().trim().toLowerCase(Locale.ROOT);
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("Every JVM supports SHA-256.", ex);
		}
	}

	private static String hex(MessageDigest digest) {
		return HexFormat.of().formatHex(digest.digest());
	}

	/**
	 * The SHA-256 checksum of a file of the given size and modification time.
	 */
	private record Checksum(String sha256, long size, long modified) {

		boolean isFor(long otherSize, long otherModified) {
			return size == otherSize && modified == otherModified;
		}

		String format() {
			return sha256 + " " + size + " " + modified + "\n";
		}

		static Checksum parse(String content) {
			String[] parts = content.trim().split(" ");
			if (parts.length != 3) {
				throw new IllegalArgumentException("Expected '<sha256> <size> <modified>', not '" + content.trim() + "'.");
			}
			return new Checksum(parts[0], Long.parseLong(parts[1]), Long.parseLong(parts[2]));
		}
	}

}
