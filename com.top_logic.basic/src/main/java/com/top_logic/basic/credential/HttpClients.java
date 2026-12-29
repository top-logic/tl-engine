/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.net.http.HttpClient;
import java.security.NoSuchAlgorithmException;

import javax.net.ssl.SSLContext;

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

	/**
	 * The base address of a service whose resources are addressed below the path {@code /v1}:
	 * without surrounding white space, without trailing slashes and without a trailing {@code /v1}.
	 *
	 * <p>
	 * A consumer appends the versioned path of its resource (e.g. {@code /v1/models}), whether the
	 * configured address names the version or not.
	 * </p>
	 *
	 * @param baseUrl
	 *        The configured address, may be <code>null</code>.
	 * @return The normalized address, <code>null</code> for <code>null</code>.
	 */
	public static String normalizeBaseUrl(String baseUrl) {
		if (baseUrl == null) {
			return null;
		}
		String trimmed = baseUrl.trim();
		while (trimmed.endsWith("/")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		if (trimmed.endsWith("/v1")) {
			trimmed = trimmed.substring(0, trimmed.length() - 3);
		}
		return trimmed;
	}

	/**
	 * Creates a builder of an {@link HttpClient} that is built later, e.g. by a
	 * {@link LazyHttpClient} with the first request, and connects with the TLS settings of this
	 * call.
	 *
	 * <p>
	 * A builder without TLS settings takes the default TLS settings of the JVM when the client is
	 * built. This builder takes them now, so a client that is built later connects as one that is
	 * built at once.
	 * </p>
	 *
	 * @param tls
	 *        The client TLS of the connections, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @return A builder the consumer adds its further settings to.
	 */
	public static HttpClient.Builder newPinnedBuilder(ClientTLS tls) {
		HttpClient.Builder builder = newBuilder(tls);
		if (tls == null) {
			try {
				builder.sslContext(SSLContext.getDefault());
			} catch (NoSuchAlgorithmException ex) {
				// The JVM has no default TLS settings; building the client reports that.
			}
		}
		return builder;
	}

	/**
	 * Ends the given client: its running requests are aborted, and the call returns when the
	 * threads of the client are gone.
	 *
	 * <p>
	 * Called by the owner of a client when the owner itself is shut down, so that no thread of the
	 * client outlives the application.
	 * </p>
	 *
	 * @param client
	 *        The client to end, <code>null</code> for none.
	 */
	public static void close(HttpClient client) {
		if (client == null) {
			return;
		}
		client.shutdownNow();
		client.close();
	}

}
