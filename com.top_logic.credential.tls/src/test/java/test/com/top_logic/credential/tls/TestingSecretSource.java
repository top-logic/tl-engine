/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.credential.tls;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;

/**
 * {@link SecretSource} for tests, delivering the value a test has {@link #set(String, String) set}
 * for its name.
 */
public class TestingSecretSource extends AbstractConfiguredInstance<TestingSecretSource.Config>
		implements SecretSource {

	/**
	 * Configuration options for {@link TestingSecretSource}.
	 */
	public interface Config extends PolymorphicConfiguration<TestingSecretSource> {

		/**
		 * @see #getName()
		 */
		String NAME = "name";

		/**
		 * The name of the secret.
		 */
		@Name(NAME)
		@Mandatory
		String getName();

	}

	private static final Map<String, String> VALUES = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link TestingSecretSource} from configuration.
	 */
	public TestingSecretSource(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * Sets the secret with the given name, <code>null</code> to remove it.
	 */
	public static void set(String name, String value) {
		if (value == null) {
			VALUES.remove(name);
		} else {
			VALUES.put(name, value);
		}
	}

	/**
	 * Removes all secrets.
	 */
	public static void clear() {
		VALUES.clear();
	}

	@Override
	public String getSecret(SecretPhase phase) {
		String result = lookup(phase);
		if (result == null) {
			throw new I18NRuntimeException(ResKey.text("Secret missing: " + getConfig().getName()));
		}
		return result;
	}

	@Override
	public String lookup(SecretPhase phase) {
		return VALUES.get(getConfig().getName());
	}

	@Override
	public ResKey reference() {
		return ResKey.text(getConfig().getName());
	}

}
