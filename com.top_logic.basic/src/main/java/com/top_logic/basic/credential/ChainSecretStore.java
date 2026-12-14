/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;

/**
 * {@link SecretStore} asking several stores in turn: the first store holding the secret delivers
 * it.
 *
 * <p>
 * A secret held by a store but not deliverable, e.g. an unreadable file, is an error and does not
 * fall through to the next store.
 * </p>
 *
 * <pre>
 * &lt;store class="com.top_logic.basic.credential.ChainSecretStore"&gt;
 *   &lt;stores&gt;
 *     &lt;env-store id="env"/&gt;
 *     &lt;directory-store id="directory" directory="/run/secrets"/&gt;
 *   &lt;/stores&gt;
 * &lt;/store&gt;
 * </pre>
 *
 * <p>
 * Secrets are written to the first of the stores that is currently writable, with the
 * {@link Config#getPrefix() prefix} of this store. Only the order of the stores decides, so a store
 * the application writes to is placed in front of every other store that is writable as well. A
 * {@link DirectorySecretStore} is also writable while its directory is missing but can be created.
 * </p>
 *
 * <p>
 * The stores in front of the writable store take precedence for the names they hold, and a secret
 * the application writes cannot shadow them. Such a name cannot be written, because a written
 * secret would not be delivered. A store in front of the writable store that fails to look the name
 * up counts as holding it.
 * </p>
 *
 * <p>
 * The {@link AbstractSecretStore.Config#getId() id} of a store lets another configuration file
 * change the store or place a store next to it, without repeating the list:
 * </p>
 *
 * <pre>
 * &lt;stores&gt;
 *   &lt;directory-store id="mounted" directory="/run/secrets"
 *     config:position="before" config:reference="directory"
 *   /&gt;
 * &lt;/stores&gt;
 * </pre>
 *
 * @see #getWritableStore()
 * @see WritableSecretStore#storeProblem(String, SecretPhase)
 */
@Label("Several secret stores")
public class ChainSecretStore extends AbstractSecretStore<ChainSecretStore.Config> {

	/**
	 * Configuration options for {@link ChainSecretStore}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends AbstractSecretStore.Config<ChainSecretStore> {

		/**
		 * Tag name of this configuration in a list of {@link SecretStore}s.
		 */
		String TAG_NAME = "chain-store";

		/**
		 * @see #getStores()
		 */
		String STORES = "stores";

		/**
		 * The stores asked for a secret, in this order.
		 *
		 * <p>
		 * Each store gets the name of the secret with the {@link #getPrefix() prefix} of this
		 * store. A secret is written to the first store that is writable.
		 * </p>
		 */
		@Name(STORES)
		@Key(AbstractSecretStore.Config.ID)
		List<AbstractSecretStore.Config<?>> getStores();

	}

	private final List<SecretStore> _stores;

	/**
	 * Creates a {@link ChainSecretStore} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ChainSecretStore(InstantiationContext context, Config config) {
		super(context, config);
		_stores = TypedConfiguration.getInstanceListReadOnly(context, config.getStores());
	}

	/**
	 * The writable store of the first of the {@link Config#getStores() stores} that currently has
	 * one, with the {@link Config#getPrefix() prefix} of this store put in front of each name.
	 *
	 * <p>
	 * {@link WritableSecretStore#storeProblem(String, SecretPhase)} of the result reports a name
	 * one of the stores in front of the writable store holds.
	 * </p>
	 */
	@Override
	public WritableSecretStore getWritableStore() {
		for (int index = 0, cnt = _stores.size(); index < cnt; index++) {
			WritableSecretStore writable = _stores.get(index).getWritableStore();
			if (writable != null) {
				return new ChainWriter(_stores.subList(0, index), writable);
			}
		}
		return null;
	}

	@Override
	protected String lookupKey(String key, SecretPhase phase) {
		for (SecretStore store : _stores) {
			String secret = store.lookup(key, phase);
			if (secret != null) {
				return secret;
			}
		}
		return null;
	}

	@Override
	protected ResKey missing(String key) {
		return I18NConstants.ERROR_SECRET_UNDEFINED__NAME.fill(key);
	}

	/**
	 * View of the writable store of the chain that puts the prefix of the chain in front of each
	 * name, so that a written secret is found under the name the chain is asked for.
	 */
	private final class ChainWriter implements WritableSecretStore {

		private final List<SecretStore> _preceding;

		private final WritableSecretStore _inner;

		/**
		 * Creates a {@link ChainWriter}.
		 *
		 * @param preceding
		 *        The stores of the chain in front of the writable store.
		 * @param inner
		 *        The writable store.
		 */
		ChainWriter(List<SecretStore> preceding, WritableSecretStore inner) {
			_preceding = preceding;
			_inner = inner;
		}

		@Override
		public String lookup(String name, SecretPhase phase) {
			return _inner.lookup(key(name), phase);
		}

		@Override
		public String getSecret(String name, SecretPhase phase) {
			return _inner.getSecret(key(name), phase);
		}

		/**
		 * {@link I18NConstants#ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME}, if a store in front of
		 * the writable store holds the name in the given phase, otherwise the reason of the writable store.
		 */
		@Override
		public ResKey storeProblem(String name, SecretPhase phase) {
			String key = key(name);
			for (SecretStore store : _preceding) {
				if (holds(store, key, phase)) {
					return I18NConstants.ERROR_SECRET_HELD_BY_PRECEDING_STORE__NAME.fill(name);
				}
			}
			return _inner.storeProblem(key, phase);
		}

		private boolean holds(SecretStore store, String key, SecretPhase phase) {
			try {
				return store.lookup(key, phase) != null;
			} catch (RuntimeException ex) {
				// The store holds the secret but cannot deliver it, it still takes precedence.
				return true;
			}
		}

		@Override
		public void store(String name, String secret) {
			_inner.store(key(name), secret);
		}

		@Override
		public boolean remove(String name) {
			return _inner.remove(key(name));
		}

	}

}
