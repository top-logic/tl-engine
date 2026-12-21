/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;

/**
 * {@link SecretStore} reading each secret from the file named like the secret in a directory,
 * e.g. the Kubernetes or Docker secrets mounted under <code>/run/secrets</code>.
 *
 * <pre>
 * &lt;store class="com.top_logic.basic.credential.DirectorySecretStore" directory="/run/secrets"/&gt;
 * </pre>
 *
 * <p>
 * The secret <code>db_password</code> is then read from the file
 * <code>/run/secrets/db_password</code>. The file is read like the file of a
 * {@link FileSecretSource}: as UTF-8 text without surrounding white space, cached and read again
 * when the file has been replaced. A missing file means that the store does not hold the secret.
 * </p>
 *
 * <p>
 * Secrets are written to the directory while the application may write it, e.g. the directory
 * <code>~/.top-logic/secrets</code> of a developer or a directory of the installation on a
 * server. A missing directory is created together with its missing parents when the first secret
 * is stored, accessible for the owner only; reading a secret never creates it. A written secret is stored in the file named like the secret. Nothing can be written to
 * a directory the application may not write, e.g. a secret volume mounted read-only into a
 * container. A written file is readable for the owner only, where the file system supports POSIX
 * permissions, and replaces the previous file atomically.
 * </p>
 *
 * @see #getWritableStore()
 */
@Label("Secret directory")
public class DirectorySecretStore extends AbstractSecretStore<DirectorySecretStore.Config> {

	/**
	 * Configuration options for {@link DirectorySecretStore}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends AbstractSecretStore.Config<DirectorySecretStore> {

		/**
		 * Tag name of this configuration in a list of {@link SecretStore}s.
		 */
		String TAG_NAME = "directory-store";

		/**
		 * @see #getDirectory()
		 */
		String DIRECTORY = "directory";

		/**
		 * Absolute path of the directory holding one file per secret.
		 *
		 * <p>
		 * A path starting with <code>~/</code> lies in the home directory of the user running the
		 * application, e.g. <code>~/.top-logic/secrets</code>. Like any configuration value, the
		 * path may contain aliases, e.g. <code>%SECRETS_DIR%</code>.
		 * </p>
		 */
		@Name(DIRECTORY)
		@Mandatory
		String getDirectory();

		/**
		 * @see #getDirectory()
		 */
		void setDirectory(String value);

	}

	/**
	 * Prefix of a {@link Config#getDirectory() directory} in the home directory of the user.
	 */
	private static final String HOME = "~";

	/**
	 * Name of the POSIX {@link java.nio.file.attribute.FileAttributeView}.
	 */
	private static final String POSIX_VIEW = "posix";

	/**
	 * Permissions of a written secret file: read and write for the owner only.
	 */
	private static final String OWNER_ONLY_FILE = "rw-------";

	/**
	 * Permissions of a created directory: full access for the owner only.
	 */
	private static final String OWNER_ONLY_DIRECTORY = "rwx------";

	/**
	 * Suffix of the temporary file a secret is written to before it replaces the secret file.
	 */
	private static final String TEMP_SUFFIX = ".tmp";

	private final Path _directory;

	private final ConcurrentMap<String, SecretFile> _files = new ConcurrentHashMap<>();

	private final WritableSecretStore _writable = new Writer();

	/**
	 * Creates a {@link DirectorySecretStore} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public DirectorySecretStore(InstantiationContext context, Config config) {
		super(context, config);
		_directory = resolve(config.getDirectory());
	}

	private static Path resolve(String directory) {
		if (directory.equals(HOME) || directory.startsWith(HOME + "/")) {
			return Paths.get(System.getProperty("user.home"), directory.substring(HOME.length()))
				.toAbsolutePath().normalize();
		}
		return Paths.get(directory).toAbsolutePath().normalize();
	}

	@Override
	protected String lookupKey(String key, SecretPhase phase) {
		return file(key).lookup();
	}

	@Override
	protected ResKey missing(String key) {
		return I18NConstants.ERROR_SECRET_FILE_UNREADABLE__PATH.fill(file(key).getPath().toString());
	}

	/**
	 * A view of this store writing the secret files, if the application may currently write the
	 * {@link Config#getDirectory() directory} or create it, if it is missing.
	 *
	 * <p>
	 * A missing directory is not created by this method, but by
	 * {@link WritableSecretStore#store(String, String) storing} a secret.
	 * </p>
	 *
	 * @return The writable view, <code>null</code> if the directory is not writable, or is missing
	 *         and cannot be created, because its nearest existing ancestor is no writable directory.
	 */
	@Override
	public WritableSecretStore getWritableStore() {
		return isDirectoryWritable() ? _writable : null;
	}

	/**
	 * Whether a file can be created in the directory, after creating the directory if it is missing.
	 */
	private boolean isDirectoryWritable() {
		Path existing = _directory;
		// A dangling symbolic link exists: no directory can be created in its place.
		while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
			existing = existing.getParent();
		}
		return existing != null && Files.isDirectory(existing) && Files.isWritable(existing);
	}

	private SecretFile file(String key) {
		return _files.computeIfAbsent(key, this::createFile);
	}

	private SecretFile createFile(String key) {
		Path path = path(key);
		if (path == null) {
			throw new I18NRuntimeException(I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill(key));
		}
		return new SecretFile(path);
	}

	/**
	 * The file holding the secret with the given key.
	 *
	 * @return The path of the file, <code>null</code> if the key is no valid file name in the
	 *         {@link Config#getDirectory() directory}.
	 */
	private Path path(String key) {
		if (key.isEmpty()) {
			return null;
		}
		Path path = _directory.resolve(key).normalize();
		if (!_directory.equals(path.getParent())) {
			return null;
		}
		return path;
	}

	private ResKey storeKeyProblem(String key) {
		Path path = path(key);
		if (path == null) {
			return I18NConstants.ERROR_SECRET_NAME_INVALID__NAME.fill(key);
		}
		boolean writable = Files.exists(path) ? Files.isWritable(path) : isDirectoryWritable();
		if (!writable) {
			return I18NConstants.ERROR_SECRET_FILE_NOT_WRITABLE__PATH.fill(path.toString());
		}
		return null;
	}

	private void storeKey(String key, String secret) {
		if (secret == null || secret.isBlank()) {
			throw new I18NRuntimeException(I18NConstants.ERROR_SECRET_EMPTY__NAME.fill(key));
		}
		ResKey problem = storeKeyProblem(key);
		if (problem != null) {
			throw new I18NRuntimeException(problem);
		}
		Path path = path(key);
		try {
			if (!Files.isDirectory(_directory)) {
				// Each missing directory is created with the permissions set. A directory created
				// concurrently is accepted.
				Files.createDirectories(_directory, permissions(OWNER_ONLY_DIRECTORY));
			}
			Path temp =
				Files.createTempFile(_directory, "." + key + ".", TEMP_SUFFIX, permissions(OWNER_ONLY_FILE));
			try {
				Files.write(temp, secret.getBytes(StandardCharsets.UTF_8));
				try {
					Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE);
				} catch (AtomicMoveNotSupportedException ex) {
					Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
				}
			} finally {
				Files.deleteIfExists(temp);
			}
		} catch (IOException ex) {
			throw new I18NRuntimeException(I18NConstants.ERROR_SECRET_FILE_NOT_WRITABLE__PATH.fill(path.toString()),
				ex);
		} finally {
			_files.remove(key);
		}
	}

	/**
	 * The given POSIX permissions as attributes for creating a file or directory, empty if the file
	 * system has no POSIX permissions.
	 */
	private FileAttribute<?>[] permissions(String permissions) {
		if (_directory.getFileSystem().supportedFileAttributeViews().contains(POSIX_VIEW)) {
			return new FileAttribute<?>[] {
				PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(permissions)) };
		}
		return new FileAttribute<?>[0];
	}

	private boolean removeKey(String key) {
		Path path = file(key).getPath();
		try {
			return Files.deleteIfExists(path);
		} catch (IOException ex) {
			throw new I18NRuntimeException(
				I18NConstants.ERROR_SECRET_FILE_NOT_REMOVABLE__PATH.fill(path.toString()), ex);
		} finally {
			_files.remove(key);
		}
	}

	/**
	 * {@link WritableSecretStore} view of the {@link DirectorySecretStore}, writing the file named
	 * like the secret (with the prefix of the store).
	 */
	private final class Writer implements WritableSecretStore {

		@Override
		public String lookup(String name, SecretPhase phase) {
			return DirectorySecretStore.this.lookup(name, phase);
		}

		@Override
		public String getSecret(String name, SecretPhase phase) {
			return DirectorySecretStore.this.getSecret(name, phase);
		}

		/**
		 * {@link I18NConstants#ERROR_SECRET_NAME_INVALID__NAME}, if the name is no valid file name
		 * in the directory, {@link I18NConstants#ERROR_SECRET_FILE_NOT_WRITABLE__PATH}, if the file
		 * holding the secret is not writable: an existing file must be writable itself, a missing
		 * file needs a directory that is writable or can be created.
		 */
		@Override
		public ResKey storeProblem(String name, SecretPhase phase) {
			return storeKeyProblem(key(name));
		}

		@Override
		public void store(String name, String secret) {
			storeKey(key(name), secret);
		}

		@Override
		public boolean remove(String name) {
			return removeKey(key(name));
		}

	}

}
