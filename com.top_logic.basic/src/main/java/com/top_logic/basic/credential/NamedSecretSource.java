/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;

/**
 * Reads the secret from the secret storage of the application.
 *
 * <p>
 * Enter the name of the secret here and set its value under System &gt; Secrets after this
 * configuration is saved. This setting holds the name only, never the secret itself.
 * </p>
 *
 * @implNote
 * {@link SecretSource} fetching a secret by its name from the secret storage of the installation.
 *
 * <p>
 * It is the default {@link SecretSource}: an element without <code>class</code> attribute names
 * the secret:
 * </p>
 *
 * <pre>
 * &lt;api-key name="tl_openai_api_key"/&gt;
 * </pre>
 *
 * <p>
 * Where the named secrets live is configured once per installation in the
 * {@link SecretStoreService}: by
 * default, the secret is read from the system property or environment variable with its name
 * (see {@link EnvironmentSecretStore}).
 * </p>
 *
 * <p>
 * A service reading a named secret declares a dependency on the {@link SecretStoreService}; the
 * secret cannot be read while that service is not started.
 * </p>
 *
 * @see SecretStoreService#getSecret(String)
 */
@Label("Secret store")
public class NamedSecretSource extends AbstractConfiguredInstance<NamedSecretSource.Config>
		implements SecretSource {

	/**
	 * Configuration options for {@link NamedSecretSource}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<NamedSecretSource> {

		/**
		 * Tag name of this configuration in a list of {@link SecretSource}s.
		 */
		String TAG_NAME = "named-secret";

		/**
		 * @see #getName()
		 */
		String NAME = "name";

		/**
		 * The name of the secret, e.g. <code>tl_openai_api_key</code>. The value of the secret is
		 * not entered here.
		 *
		 * <p>
		 * After this configuration is saved, the secret is listed in the administration under
		 * System &gt; Secrets, where its value is set. A secret can also come from an environment
		 * variable of the same name.
		 * </p>
		 */
		@Name(NAME)
		@Mandatory
		String getName();

		/**
		 * @see #getName()
		 */
		void setName(String value);

	}

	/**
	 * Creates a {@link NamedSecretSource} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public NamedSecretSource(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public String getSecret() {
		return SecretStoreService.secret(getConfig().getName());
	}

	@Override
	public String lookup() {
		return SecretStoreService.lookupSecret(getConfig().getName());
	}

	@Override
	public ResKey reference() {
		return ResKey.text(getConfig().getName());
	}

}
