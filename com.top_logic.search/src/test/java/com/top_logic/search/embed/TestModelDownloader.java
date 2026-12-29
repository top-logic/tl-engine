/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.embed;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import junit.framework.TestCase;

import com.sun.net.httpserver.HttpServer;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.search.embed.ModelDownloader.FileState;
import com.top_logic.search.embed.ModelFiles.ModelFile;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests {@link ModelDownloader} against a local HTTP server.
 */
public class TestModelDownloader extends TestCase {

	private static final byte[] CONTENT = "the weights of a model".getBytes(StandardCharsets.UTF_8);

	/** Larger than one block of the download, so that it can be cancelled in the middle. */
	private static final byte[] LARGE = new byte[1024 * 1024];

	static {
		Arrays.fill(LARGE, (byte) 'x');
	}

	private HttpServer _server;

	private final AtomicInteger _requests = new AtomicInteger();

	private HttpClientRegistry _clients;

	private Path _dir;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-model");
		_clients = HttpClientRegistry.weak();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/model.bin", exchange -> {
			_requests.incrementAndGet();
			exchange.sendResponseHeaders(200, CONTENT.length);
			exchange.getResponseBody().write(CONTENT);
			exchange.close();
		});
		_server.createContext("/large.bin", exchange -> {
			_requests.incrementAndGet();
			exchange.sendResponseHeaders(200, LARGE.length);
			try {
				exchange.getResponseBody().write(LARGE);
			} catch (IOException ex) {
				// The client stopped reading.
			}
			exchange.close();
		});
		_server.createContext("/redirect", exchange -> {
			_requests.incrementAndGet();
			exchange.getResponseHeaders().add("Location", url("/model.bin"));
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		_clients.close();
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** A missing file is downloaded, checked and installed. */
	public void testMissingFileIsDownloaded() throws Exception {
		ModelDownloader downloader = downloader(file("model.bin", "/model.bin", sha256(CONTENT)));
		assertEquals(Map.of("model.bin", FileState.MISSING), downloader.check());
		assertFalse(downloader.isInstalled());

		long[] last = { -1, -1 };
		assertTrue(downloader.download(new DownloadProgress() {
			@Override
			public void progress(String file, long done, long total) {
				assertEquals("model.bin", file);
				last[0] = done;
				last[1] = total;
			}
		}));

		assertTrue(Arrays.equals(CONTENT, Files.readAllBytes(_dir.resolve("model.bin"))));
		assertEquals(CONTENT.length, last[0]);
		assertEquals(CONTENT.length, last[1]);
		assertTrue(downloader.isInstalled());
		assertNoPartialFile();

		assertFalse("An installed file is not downloaded again.", downloader.download(DownloadProgress.NONE));
		assertEquals(1, _requests.get());
	}

	/**
	 * A download with another checksum fails naming file and checksums, leaves no file behind, and
	 * an installed file of the same name as it was.
	 */
	public void testWrongChecksum() throws Exception {
		String expected = sha256("other".getBytes(StandardCharsets.UTF_8));
		ModelDownloader downloader = downloader(file("model.bin", "/model.bin", expected));

		try {
			downloader.download(DownloadProgress.NONE);
			fail("The checksum does not match.");
		} catch (TopLogicException ex) {
			assertEquals(List.of("model.bin", expected, sha256(CONTENT)),
				Arrays.asList(ex.getErrorKey().arguments()));
		}
		assertFalse(Files.exists(_dir.resolve("model.bin")));
		assertNoPartialFile();

		byte[] older = "an older model".getBytes(StandardCharsets.UTF_8);
		Files.write(_dir.resolve("model.bin"), older);
		assertEquals(Map.of("model.bin", FileState.MISMATCH), downloader.check());
		try {
			downloader.download(DownloadProgress.NONE);
			fail("The checksum does not match.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertTrue("An installed file stays as it was.",
			Arrays.equals(older, Files.readAllBytes(_dir.resolve("model.bin"))));
		assertNoPartialFile();
	}

	/** A file the server does not have fails with its status. */
	public void testHttpError() throws Exception {
		ModelDownloader downloader = downloader(file("model.bin", "/nowhere", sha256(CONTENT)));
		try {
			downloader.download(DownloadProgress.NONE);
			fail("The server has no such file.");
		} catch (TopLogicException ex) {
			assertEquals(404, ex.getErrorKey().arguments()[2]);
		}
		assertFalse(Files.exists(_dir.resolve("model.bin")));
		assertNoPartialFile();
	}

	/** A redirect is followed. */
	public void testRedirectIsFollowed() throws Exception {
		ModelDownloader downloader = downloader(file("model.bin", "/redirect", sha256(CONTENT)));

		assertTrue(downloader.download(DownloadProgress.NONE));

		assertTrue(downloader.isInstalled());
		assertEquals("The redirect and the file.", 2, _requests.get());
	}

	/** A cancelled download stops and leaves no file behind. */
	public void testCancel() throws Exception {
		ModelDownloader downloader = downloader(file("large.bin", "/large.bin", sha256(LARGE)));
		long[] done = { 0 };
		try {
			downloader.download(new DownloadProgress() {
				@Override
				public void progress(String file, long bytes, long total) {
					done[0] = bytes;
				}

				@Override
				public boolean isCancelled() {
					return done[0] > 0;
				}
			});
			fail("The download was cancelled.");
		} catch (CancellationException ex) {
			// Expected.
		}
		assertTrue("Stopped in the middle: " + done[0], done[0] > 0 && done[0] < LARGE.length);
		assertFalse(Files.exists(_dir.resolve("large.bin")));
		assertNoPartialFile();
	}

	/**
	 * The checksum of an installed file is computed once for its size and modification time: a
	 * check reads only the attributes, also in another JVM, which the stored checksum next to the
	 * file serves. A file with a new modification time is checked anew.
	 */
	public void testInstalledCheckDoesNotHashAgain() throws Exception {
		ModelDownloader downloader = downloader(file("model.bin", "/model.bin", sha256(CONTENT)));
		downloader.download(DownloadProgress.NONE);
		Path file = _dir.resolve("model.bin");
		assertTrue(Files.exists(_dir.resolve(".model.bin.sha256")));

		// Other content of the same size and modification time is not noticed: no hash is computed.
		FileTime modified = Files.getLastModifiedTime(file);
		byte[] tampered = CONTENT.clone();
		tampered[0] ^= 1;
		Files.write(file, tampered);
		Files.setLastModifiedTime(file, modified);
		assertTrue(downloader.isInstalled());

		// After a restart, the checksum stored next to the file serves.
		ModelDownloader.forgetChecksums();
		assertTrue(downloader.isInstalled());

		// A changed modification time is.
		Files.setLastModifiedTime(file, FileTime.fromMillis(modified.toMillis() + 2000));
		assertEquals(Map.of("model.bin", FileState.MISMATCH), downloader.check());
	}

	/**
	 * A file put in place by hand is hashed at its first check, and its checksum is stored for later
	 * checks.
	 */
	public void testFileInstalledByHand() throws Exception {
		Path file = _dir.resolve("model.bin");
		Files.write(file, CONTENT);
		ModelDownloader downloader = downloader(file("model.bin", "/model.bin", sha256(CONTENT)));

		assertTrue(downloader.isInstalled());
		assertTrue(Files.exists(_dir.resolve(".model.bin.sha256")));
		assertFalse(downloader.download(DownloadProgress.NONE));
		assertEquals("Nothing was downloaded.", 0, _requests.get());
	}

	/** A file name with a directory is refused. */
	public void testNameWithDirectory() {
		try {
			downloader(file("../model.bin", "/model.bin", sha256(CONTENT)));
			fail("A model file lies in the model directory.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	private void assertNoPartialFile() throws IOException {
		try (Stream<Path> files = Files.list(_dir)) {
			List<Path> partial = files.filter(p -> p.getFileName().toString().endsWith(".part")).toList();
			assertEquals("No partial file is left.", List.of(), partial);
		}
	}

	private ModelDownloader downloader(ModelFile... files) {
		return new ModelDownloader(_dir, List.of(files), _clients);
	}

	private ModelFile file(String name, String path, String sha256) {
		return modelFile(name, url(path), sha256);
	}

	/**
	 * A {@link ModelFile} configuration.
	 */
	public static ModelFile modelFile(String name, String url, String sha256) {
		ModelFile file = TypedConfiguration.newConfigItem(ModelFile.class);
		file.update(file.descriptor().getProperty(ModelFile.NAME_ATTRIBUTE), name);
		file.update(file.descriptor().getProperty(ModelFile.URL), url);
		file.update(file.descriptor().getProperty(ModelFile.SHA256), sha256);
		return file;
	}

	private String url(String path) {
		return "http://127.0.0.1:" + _server.getAddress().getPort() + path;
	}

	/**
	 * The SHA-256 checksum of the given bytes in hexadecimal digits.
	 */
	public static String sha256(byte[] content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
