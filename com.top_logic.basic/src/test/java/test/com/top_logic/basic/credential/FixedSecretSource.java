/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.credential;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.AuthenticationConfig;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;

/**
 * {@link SecretSource} for tests, delivering a fixed plain value given in its configuration.
 *
 * <p>
 * The source exists in the test sources only. A test configuration selects it in a property
 * using the {@link SecretSourceFormat} with the element form:
 * </p>
 *
 * <pre>
 * &lt;api-key class="test.com.top_logic.basic.credential.FixedSecretSource" value="test-key"/&gt;
 * </pre>
 *
 * <p>
 * A test building its configuration in code uses {@link #config(String)}.
 * </p>
 */
public class FixedSecretSource extends AbstractConfiguredInstance<FixedSecretSource.Config>
		implements SecretSource {

	/**
	 * Configuration options for {@link FixedSecretSource}.
	 */
	public interface Config extends PolymorphicConfiguration<FixedSecretSource> {

		/**
		 * @see #getValue()
		 */
		String VALUE = "value";

		/**
		 * The secret, as plain non-empty text.
		 */
		@Name(VALUE)
		@Mandatory
		String getValue();

		/**
		 * @see #getValue()
		 */
		void setValue(String value);

	}

	/**
	 * Creates a {@link FixedSecretSource} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public FixedSecretSource(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * The configuration of a {@link FixedSecretSource} delivering the given secret.
	 *
	 * @param value
	 *        See {@link Config#getValue()}.
	 */
	public static Config config(String value) {
		Config config = TypedConfiguration.newConfigItem(Config.class);
		config.setImplementationClass(FixedSecretSource.class);
		config.setValue(value);
		return config;
	}

	/**
	 * The XML element configuring a {@link FixedSecretSource} delivering the given secret in the
	 * given property, for a test writing its configuration as XML text.
	 *
	 * @param property
	 *        The name of the property holding the {@link SecretSource}.
	 * @param value
	 *        See {@link Config#getValue()}. It is inserted as attribute value without escaping.
	 */
	public static String element(String property, String value) {
		return "<" + property + " class='" + FixedSecretSource.class.getName() + "' " + Config.VALUE + "='" + value
			+ "'/>";
	}

	/**
	 * The XML element of an {@link AuthenticationConfig#getAuthentication() authentication} list
	 * with one {@link ApiKey} entry whose key is a {@link FixedSecretSource} delivering the given
	 * secret, for a test writing the configuration of a consumer as XML text.
	 *
	 * @param value
	 *        See {@link Config#getValue()}. It is inserted as attribute value without escaping.
	 */
	public static String apiKeyAuthentication(String value) {
		return "<" + AuthenticationConfig.AUTHENTICATION + "><" + ApiKey.Config.TAG_NAME + ">"
			+ element(ApiKey.Config.SECRET, value)
			+ "</" + ApiKey.Config.TAG_NAME + "></" + AuthenticationConfig.AUTHENTICATION + ">";
	}

	@Override
	public String getSecret(SecretPhase phase) {
		return getConfig().getValue();
	}

}
