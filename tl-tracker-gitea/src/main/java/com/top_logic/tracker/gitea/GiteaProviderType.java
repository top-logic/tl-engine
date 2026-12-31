/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.gitea;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AbstractTrackerProviderType;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;

/**
 * {@link TrackerProviderType} of Gitea: the URL of a connection is the one of the server. A place is
 * a repository, named {@code owner/repository}.
 *
 * <p>
 * A connection has an access token with the scopes {@code write:issue}, {@code read:repository} and
 * {@code read:user}. Its user needs write access to a repository for labelling and changing issues of
 * other users.
 * </p>
 *
 * @see GiteaProvider
 */
public class GiteaProviderType extends AbstractTrackerProviderType<GiteaProviderType.Config<?>> {

	/**
	 * Configuration options for {@link GiteaProviderType}.
	 */
	public interface Config<I extends GiteaProviderType> extends AbstractTrackerProviderType.Config<I> {
		// No additional properties.
	}

	/**
	 * The {@link #getName() name} the type is registered under in the configuration of
	 * {@code tl-tracker-gitea}.
	 */
	public static final String NAME = "gitea";

	/**
	 * The scheme of the header {@link CredentialProvider#AUTHORIZATION} for an access token.
	 */
	private static final String TOKEN_SCHEME = "token";

	/**
	 * Creates a {@link GiteaProviderType} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public GiteaProviderType(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public ResKey getLabel() {
		return I18NConstants.GITEA;
	}

	/**
	 * Gitea expects an access token with a scheme of its own.
	 */
	@Override
	public CredentialProvider credentials(String user, PolymorphicConfiguration<? extends SecretSource> secret) {
		return TypedConfigUtil
			.createInstance(HeaderCredentials.config(CredentialProvider.AUTHORIZATION, TOKEN_SCHEME, secret));
	}

	@Override
	public TrackerProvider createProvider(TrackerConnectionSettings settings) {
		return new GiteaProvider(settings, timeout());
	}

}
