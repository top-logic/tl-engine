/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.net.http.HttpClient;

/**
 * Creation of the <code>java.net.http</code> {@link HttpClient} of a consumer of an external
 * service with its {@link ClientTLS}.
 */
public final class HttpClients {

	private HttpClients() {
		// Static utility.
	}

	/**
	 * Creates a builder of an {@link HttpClient} connecting with the given client TLS.
	 *
	 * @param tls
	 *        The client TLS of the connections, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @return A builder the consumer adds its further settings to.
	 */
	public static HttpClient.Builder newBuilder(ClientTLS tls) {
		HttpClient.Builder builder = HttpClient.newBuilder();
		if (tls != null) {
			builder.sslContext(tls.getSSLContext());
		}
		return builder;
	}

}
