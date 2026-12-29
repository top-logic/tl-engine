/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import javax.net.ssl.SSLContext;

/**
 * Client TLS of the connections to an external service: the client certificate the client
 * presents, and the certificates the server is checked against.
 *
 * <p>
 * Client TLS secures the transport and is set once on the client, independently of the
 * {@link CredentialProvider credentials} each request carries. A consumer of an external service
 * therefore declares it as a property of its own next to its credentials, by inheriting
 * {@link ClientTLSConfig}:
 * </p>
 *
 * <pre>
 * &lt;tls class="com.top_logic.credential.tls.SecretClientTLS"&gt;
 *   &lt;ca name="my_service_ca"/&gt;
 *   &lt;cert name="my_service_cert"/&gt;
 *   &lt;key name="my_service_key"/&gt;
 * &lt;/tls&gt;
 * &lt;credentials class="com.top_logic.basic.credential.HeaderCredentials" scheme="Bearer"&gt;
 *   &lt;secret name="my_service_api_key"/&gt;
 * &lt;/credentials&gt;
 * </pre>
 *
 * <p>
 * A consumer with an {@link AuthenticationConfig authentication} list takes the client TLS as one
 * entry of that list instead.
 * </p>
 *
 * <p>
 * The TLS settings are handed over as {@link SSLContext}, which every HTTP library accepts. A
 * consumer using <code>java.net.http</code> creates its client with
 * {@link HttpClients#newBuilder(ClientTLS)}.
 * </p>
 */
public interface ClientTLS extends Authentication {

	/**
	 * The {@link SSLContext} the connections to the service are opened with.
	 *
	 * <p>
	 * Called when a consumer builds its client. Material that may change while the application
	 * runs, e.g. a renewed client certificate, is read by the returned context when a connection is
	 * opened, not by this method, so this method does not fail for absent material; a failure is
	 * reported by the TLS handshake.
	 * </p>
	 */
	SSLContext getSSLContext();

	/**
	 * Whether the material of the TLS connection is available now.
	 *
	 * <p>
	 * Asked each time a consumer chooses whether to offer the external service. The check is local
	 * and cheap: it never contacts a server, never reveals a secret and does not fail for an absent
	 * secret. Whether the material is valid is not checked; a failure is reported by the TLS
	 * handshake.
	 * </p>
	 *
	 * @see SecretSource#isAvailable()
	 */
	@Override
	default boolean isAvailable() {
		return true;
	}

}
