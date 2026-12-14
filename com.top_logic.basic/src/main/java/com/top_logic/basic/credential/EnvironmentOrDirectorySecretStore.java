/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;

/**
 * {@link SecretStore} reading a secret from the environment variable named like the secret and,
 * if there is none, from the file named like the secret in an optional directory.
 *
 * <p>
 * It is the store the engine configures for an installation. The variable
 * <code>tl_secrets_dir</code> names the directory:
 * </p>
 *
 * <pre>
 * &lt;store class="com.top_logic.basic.credential.EnvironmentOrDirectorySecretStore"
 *   directory="%SECRETS_DIR%"
 * /&gt;
 * </pre>
 *
 * <p>
 * Without a directory, the store behaves like an {@link EnvironmentSecretStore}. With a directory,
 * secrets are written to it while the application may write it, like to that of a
 * {@link DirectorySecretStore}. A name for which a variable is set cannot be written, because the
 * variable takes precedence.
 * </p>
 *
 * @implNote The store is a type of its own instead of a configured {@link ChainSecretStore}: the
 *           configuration of an installation replaces a store of another type, but adds the stores
 *           of its own {@link ChainSecretStore} to those of a configured one.
 */
@Label("Environment variables, then secret directory")
public class EnvironmentOrDirectorySecretStore
		extends AbstractConfiguredInstance<EnvironmentOrDirectorySecretStore.Config> implements SecretStore {

	/**
	 * Configuration options for {@link EnvironmentOrDirectorySecretStore}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends AbstractSecretStore.Config<EnvironmentOrDirectorySecretStore> {

		/**
		 * Tag name of this configuration in a list of {@link SecretStore}s.
		 */
		String TAG_NAME = "env-or-directory-store";

		/**
		 * @see #getDirectory()
		 */
		String DIRECTORY = "directory";

		/**
		 * Absolute path of the directory holding one file per secret.
		 *
		 * <p>
		 * If it is empty, only environment variables are read. A path starting with
		 * <code>~/</code> lies in the home directory of the user running the application.
		 * </p>
		 */
		@Name(DIRECTORY)
		@Nullable
		String getDirectory();

		/**
		 * @see #getDirectory()
		 */
		void setDirectory(String value);

	}

	private final SecretStore _store;

	/**
	 * Creates an {@link EnvironmentOrDirectorySecretStore} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public EnvironmentOrDirectorySecretStore(InstantiationContext context, Config config) {
		super(context, config);
		_store = createStore(context, config);
	}

	private static SecretStore createStore(InstantiationContext context, Config config) {
		EnvironmentSecretStore.Config environment =
			TypedConfiguration.newConfigItem(EnvironmentSecretStore.Config.class);
		if (StringServices.isEmpty(config.getDirectory())) {
			environment.setPrefix(config.getPrefix());
			return new EnvironmentSecretStore(context, environment);
		}

		DirectorySecretStore.Config directory = TypedConfiguration.newConfigItem(DirectorySecretStore.Config.class);
		directory.setDirectory(config.getDirectory());

		ChainSecretStore.Config chain = TypedConfiguration.newConfigItem(ChainSecretStore.Config.class);
		chain.setPrefix(config.getPrefix());
		chain.getStores().add(environment);
		chain.getStores().add(directory);
		return new ChainSecretStore(context, chain);
	}

	@Override
	public String lookup(String name) {
		return _store.lookup(name);
	}

	@Override
	public String getSecret(String name) {
		return _store.getSecret(name);
	}

	/**
	 * The writable view of the {@link Config#getDirectory() directory}, <code>null</code> if none
	 * is configured or the application may not write it.
	 */
	@Override
	public WritableSecretStore getWritableStore() {
		return _store.getWritableStore();
	}

}
