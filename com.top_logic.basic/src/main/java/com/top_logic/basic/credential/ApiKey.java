/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;

/**
 * {@link Authentication} with a static API key, sent in the header the service expects.
 *
 * <p>
 * The entry names only the secret. Header and scheme are given by the service, e.g.
 * <code>x-api-key</code> for one service, <code>Authorization: Bearer</code> for another.
 * </p>
 *
 * <pre>
 * &lt;authentication&gt;
 *   &lt;api-key&gt;
 *     &lt;secret name="my_service_api_key"/&gt;
 *   &lt;/api-key&gt;
 * &lt;/authentication&gt;
 * </pre>
 *
 * <p>
 * A key in another header is configured as {@link HeaderCredentials} entry instead.
 * </p>
 *
 * @see Authentications#create(InstantiationContext, String, java.util.List, String, String) Turning
 *      the key into {@link HeaderCredentials} with the header and scheme of the consumer.
 */
@Label("API key")
public class ApiKey extends AbstractConfiguredInstance<ApiKey.Config> implements Authentication {

	/**
	 * Configuration options for {@link ApiKey}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<ApiKey> {

		/**
		 * Tag name of this configuration in a list of {@link Authentication}s.
		 */
		String TAG_NAME = "api-key";

		/**
		 * @see #getSecret()
		 */
		String SECRET = "secret";

		/**
		 * The API key, sent in the header the service expects.
		 */
		@Name(SECRET)
		@Mandatory
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getSecret();

		/**
		 * @see #getSecret()
		 */
		void setSecret(PolymorphicConfiguration<? extends SecretSource> value);

	}

	/**
	 * The configuration of an {@link ApiKey} entry with the given key.
	 *
	 * @param secret
	 *        See {@link Config#getSecret()}.
	 */
	public static Config config(PolymorphicConfiguration<? extends SecretSource> secret) {
		Config result = TypedConfiguration.newConfigItem(Config.class);
		result.setSecret(secret);
		return result;
	}

	private final SecretSource _secret;

	/**
	 * Creates an {@link ApiKey} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ApiKey(InstantiationContext context, Config config) {
		super(context, config);
		_secret = context.getInstance(config.getSecret());
	}

	/**
	 * Whether the key is available now.
	 *
	 * @see SecretSource#isAvailable()
	 */
	@Override
	public boolean isAvailable() {
		return _secret.isAvailable();
	}

	/**
	 * Where the key is taken from.
	 *
	 * @see SecretSource#reference()
	 */
	public ResKey reference() {
		return _secret.reference();
	}

}
