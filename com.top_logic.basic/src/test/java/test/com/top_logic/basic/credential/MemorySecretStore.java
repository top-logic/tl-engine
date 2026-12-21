/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.credential;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.credential.AbstractSecretStore;
import com.top_logic.basic.credential.ChainSecretStore;
import com.top_logic.basic.credential.I18NConstants;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.credential.WritableSecretStore;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.ResKey;

/**
 * {@link WritableSecretStore} for tests, holding its secrets in memory.
 *
 * <p>
 * The store exists in the test sources only. It starts with the plain secrets of its
 * configuration; secrets written to it are kept until the store is discarded, e.g. when the
 * {@link SecretStoreService} is restarted.
 * </p>
 *
 * <pre>
 * &lt;store class="test.com.top_logic.basic.credential.MemorySecretStore"&gt;
 *   &lt;secrets&gt;
 *     &lt;secret name="db_password" value="test-password"/&gt;
 *   &lt;/secrets&gt;
 * &lt;/store&gt;
 * </pre>
 *
 * <p>
 * In the stores of a {@link ChainSecretStore} it is written with its tag name
 * {@link Config#TAG_NAME}.
 * </p>
 */
public class MemorySecretStore extends AbstractSecretStore<MemorySecretStore.Config>
		implements WritableSecretStore {

	/**
	 * Configuration options for {@link MemorySecretStore}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends AbstractSecretStore.Config<MemorySecretStore> {

		/**
		 * Tag name of this configuration in a list of {@link SecretStore}s.
		 */
		String TAG_NAME = "memory-store";

		/**
		 * @see #getSecrets()
		 */
		String SECRETS = "secrets";

		/**
		 * The secrets the store starts with, by their names (including the
		 * {@link #getPrefix() prefix}).
		 */
		@Name(SECRETS)
		@Key(Secret.NAME_ATTRIBUTE)
		@EntryTag(Secret.TAG_NAME)
		Map<String, Secret> getSecrets();

	}

	/**
	 * A secret of the {@link Config#getSecrets() initial secrets} together with its name.
	 */
	public interface Secret extends NamedConfigMandatory {

		/**
		 * Tag name of a {@link Secret} in {@link Config#getSecrets()}.
		 */
		String TAG_NAME = "secret";

		/**
		 * @see #getValue()
		 */
		String VALUE = "value";

		/**
		 * The secret, as plain text.
		 */
		@Name(VALUE)
		@Mandatory
		String getValue();

		/**
		 * @see #getValue()
		 */
		void setValue(String value);

	}

	private final Map<String, String> _secrets = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link MemorySecretStore} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public MemorySecretStore(InstantiationContext context, Config config) {
		super(context, config);
		for (Secret secret : config.getSecrets().values()) {
			String value = secret.getValue();
			if (!StringServices.isEmpty(value)) {
				_secrets.put(secret.getName(), value);
			}
		}
	}

	@Override
	protected String lookupKey(String key, SecretPhase phase) {
		return _secrets.get(key);
	}

	@Override
	protected ResKey missing(String key) {
		return I18NConstants.ERROR_SECRET_UNDEFINED__NAME.fill(key);
	}

	@Override
	public void store(String name, String secret) {
		String key = key(name);
		if (StringServices.isEmpty(secret)) {
			throw new I18NRuntimeException(I18NConstants.ERROR_SECRET_EMPTY__NAME.fill(key));
		}
		_secrets.put(key, secret);
	}

	@Override
	public boolean remove(String name) {
		return _secrets.remove(key(name)) != null;
	}

}
