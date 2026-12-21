/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.credential;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.credential.AbstractSecretStore;
import com.top_logic.basic.credential.I18NConstants;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.util.ResKey;

/**
 * Read-only {@link SecretStore} for tests, holding no secret and recording which secrets it is
 * asked for in which {@link SecretPhase}.
 */
public class RecordingSecretStore extends AbstractSecretStore<RecordingSecretStore.Config> {

	/**
	 * Configuration options for {@link RecordingSecretStore}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends AbstractSecretStore.Config<RecordingSecretStore> {

		/**
		 * Tag name of this configuration in a list of {@link SecretStore}s.
		 */
		String TAG_NAME = "recording-store";

	}

	/**
	 * A request for a secret.
	 *
	 * @param key
	 *        The name of the secret with the prefix of the store.
	 * @param phase
	 *        The phase the secret was requested for.
	 */
	public record Request(String key, SecretPhase phase) {
		// Pure data.
	}

	private static final List<Request> REQUESTS = new ArrayList<>();

	/**
	 * Creates a {@link RecordingSecretStore} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public RecordingSecretStore(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * The requests to all stores since the last call, in their order.
	 */
	public static synchronized List<Request> takeRequests() {
		List<Request> result = List.copyOf(REQUESTS);
		REQUESTS.clear();
		return result;
	}

	private static synchronized void record(Request request) {
		REQUESTS.add(request);
	}

	@Override
	protected String lookupKey(String key, SecretPhase phase) {
		record(new Request(key, phase));
		return null;
	}

	@Override
	protected ResKey missing(String key) {
		return I18NConstants.ERROR_SECRET_UNDEFINED__NAME.fill(key);
	}

}
