/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.tls;

import java.net.http.HttpClient;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.NoCredentials;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.util.ResKey;

/**
 * {@link CredentialProvider} connecting with client TLS (mutual TLS): the client presents a
 * client certificate and checks the server against a CA, the material kept in secrets (see
 * {@link SecretClientTLS}).
 *
 * <p>
 * The client of the consumer is {@link #configure(HttpClient.Builder) configured} with the
 * {@link SecretClientTLS#getSSLContext() SSL context} of the secrets. A service that additionally
 * expects credentials in each request gets them from the nested {@link Config#getCredentials()
 * credentials}, e.g. an API key in a header:
 * </p>
 *
 * <pre>
 * &lt;credentials class="com.top_logic.credential.tls.ClientTLSCredentials"&gt;
 *   &lt;tls&gt;
 *     &lt;ca name="my_service_ca"/&gt;
 *     &lt;cert name="my_service_cert"/&gt;
 *     &lt;key name="my_service_key"/&gt;
 *   &lt;/tls&gt;
 *   &lt;credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer"&gt;
 *     &lt;secret name="my_service_api_key"/&gt;
 *   &lt;/credentials&gt;
 * &lt;/credentials&gt;
 * </pre>
 *
 * <p>
 * Without nested credentials, the requests carry no credentials of their own.
 * </p>
 */
public class ClientTLSCredentials extends AbstractConfiguredInstance<ClientTLSCredentials.Config>
		implements CredentialProvider {

	/**
	 * Configuration options for {@link ClientTLSCredentials}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<ClientTLSCredentials> {

		/**
		 * Tag name of this configuration in a list of {@link CredentialProvider}s.
		 */
		String TAG_NAME = "client-tls";

		/**
		 * @see #getTls()
		 */
		String TLS = "tls";

		/**
		 * @see #getCredentials()
		 */
		String CREDENTIALS = "credentials";

		/**
		 * The TLS material: the CA certificate, the client certificate and its private key.
		 */
		@Name(TLS)
		@Label("TLS material")
		@Mandatory
		@ImplementationClassDefault(SecretClientTLS.class)
		PolymorphicConfiguration<? extends SecretClientTLS> getTls();

		/**
		 * @see #getTls()
		 */
		void setTls(PolymorphicConfiguration<? extends SecretClientTLS> value);

		/**
		 * The credentials added to each request, e.g. a {@link HeaderCredentials} sending an API
		 * key.
		 *
		 * <p>
		 * By default, the requests carry no credentials of their own.
		 * </p>
		 */
		@Name(CREDENTIALS)
		@ItemDefault(NoCredentials.Config.class)
		PolymorphicConfiguration<? extends CredentialProvider> getCredentials();

		/**
		 * @see #getCredentials()
		 */
		void setCredentials(PolymorphicConfiguration<? extends CredentialProvider> value);

	}

	private final SecretClientTLS _tls;

	private final CredentialProvider _credentials;

	/**
	 * Creates a {@link ClientTLSCredentials} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public ClientTLSCredentials(InstantiationContext context, Config config) {
		super(context, config);
		_tls = context.getInstance(config.getTls());
		_credentials = context.getInstance(config.getCredentials());
	}

	/**
	 * Sets the {@link SecretClientTLS#getSSLContext() SSL context} of the TLS material and lets the
	 * nested credentials configure the client.
	 */
	@Override
	public void configure(HttpClient.Builder builder) {
		builder.sslContext(_tls.getSSLContext());
		_credentials.configure(builder);
	}

	@Override
	public void authenticate(RequestAuthentication request) {
		_credentials.authenticate(request);
	}

	@Override
	public void invalidate() {
		_credentials.invalidate();
	}

	/**
	 * Whether the nested credentials are personal: the TLS material belongs to the application,
	 * the credentials of the requests are those of the nested provider.
	 */
	@Override
	public boolean isPersonal() {
		return _credentials.isPersonal();
	}

	/**
	 * Whether the secrets of the TLS material are available now and the nested credentials are
	 * available.
	 *
	 * @see SecretClientTLS#isAvailable()
	 */
	@Override
	public boolean isAvailable() {
		return _tls.isAvailable() && _credentials.isAvailable();
	}

	/**
	 * Where the nested credentials are taken from.
	 */
	@Override
	public ResKey reference() {
		return _credentials.reference();
	}

}
