/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Instantiation of the {@link AuthenticationConfig authentication} list of a consumer of an
 * external service.
 *
 * @see #create(InstantiationContext, String, List, String, String)
 */
public final class Authentications {

	/**
	 * The authentication of a consumer, as instantiated from its list.
	 *
	 * @param credentials
	 *        The credentials added to each request: {@link NoCredentials} if the list has no
	 *        credentials, the one provider if it has one, a {@link CombinedCredentials} if it has
	 *        several. Never <code>null</code>.
	 * @param tls
	 *        The client TLS the connections are opened with, <code>null</code> for the default TLS
	 *        settings of the JVM.
	 */
	public record Resolved(CredentialProvider credentials, ClientTLS tls) {

		/**
		 * Whether the credentials and the client TLS material are available now.
		 *
		 * @see Authentication#isAvailable()
		 */
		public boolean isAvailable() {
			return credentials.isAvailable() && (tls == null || tls.isAvailable());
		}

	}

	private Authentications() {
		// Static utility.
	}

	/**
	 * Instantiates the authentication list of a consumer.
	 *
	 * <p>
	 * An {@link ApiKey} entry becomes {@link HeaderCredentials} sending the key in the given
	 * header with the given scheme, the header and scheme the service of the consumer expects. The
	 * credentials of all entries are combined in their order.
	 * </p>
	 *
	 * @param context
	 *        The context for instantiating the entries.
	 * @param owner
	 *        Name of the configured consumer, reported in an error message.
	 * @param entries
	 *        The configured entries, see {@link AuthenticationConfig#getAuthentication()}.
	 * @param apiKeyHeader
	 *        The request header in which the service expects an API key, e.g.
	 *        {@link CredentialProvider#AUTHORIZATION}.
	 * @param apiKeyScheme
	 *        The authentication scheme written before an API key, e.g.
	 *        {@link CredentialProvider#BEARER}, <code>null</code> for sending the bare key.
	 * @return The credentials and the client TLS of the consumer.
	 * @throws ConfigurationError
	 *         If more than one entry is a client TLS: a connection presents one client certificate.
	 */
	public static Resolved create(InstantiationContext context, String owner,
			List<? extends PolymorphicConfiguration<? extends Authentication>> entries, String apiKeyHeader,
			String apiKeyScheme) {
		List<CredentialProvider> providers = new ArrayList<>();
		ClientTLS tls = null;
		for (PolymorphicConfiguration<? extends Authentication> entry : entries) {
			if (entry instanceof ApiKey.Config apiKey) {
				providers.add(
					context.getInstance(HeaderCredentials.config(apiKeyHeader, apiKeyScheme, apiKey.getSecret())));
				continue;
			}

			Authentication authentication = context.getInstance(entry);
			if (authentication instanceof CredentialProvider provider) {
				providers.add(provider);
			} else if (authentication instanceof ClientTLS clientTLS) {
				if (tls != null) {
					throw new ConfigurationError(I18NConstants.ERROR_SEVERAL_CLIENT_TLS__OWNER.fill(owner));
				}
				tls = clientTLS;
			} else if (authentication != null) {
				throw new IllegalArgumentException("Authentication of '" + owner + "' is neither a "
					+ CredentialProvider.class.getName() + " nor a " + ClientTLS.class.getName() + ": "
					+ authentication.getClass().getName());
			}
		}
		return new Resolved(combine(context, providers), tls);
	}

	private static CredentialProvider combine(InstantiationContext context, List<CredentialProvider> providers) {
		switch (providers.size()) {
			case 0:
				return context.getInstance(TypedConfiguration.newConfigItem(NoCredentials.Config.class));
			case 1:
				return providers.get(0);
			default:
				return new CombinedCredentials(providers);
		}
	}

}
