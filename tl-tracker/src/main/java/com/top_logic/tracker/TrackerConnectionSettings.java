/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;

import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.util.error.TopLogicException;

/**
 * What the {@link TrackerProvider} of a connection is created from.
 *
 * @param url
 *        The HTTP or HTTPS URL of the server, ending with a slash. It contains no credentials, so it
 *        can be shown to a user and written to the log.
 * @param credentials
 *        The credentials of the connection. A provider sends requests from any thread.
 * @param tls
 *        The client TLS of the connection, <code>null</code> for the default TLS settings of the JVM.
 */
public record TrackerConnectionSettings(String url, CredentialProvider credentials, ClientTLS tls) {

	private static final String HTTP = "http";

	private static final String HTTPS = "https";

	private static final String USER_SEPARATOR = "@";

	/** The {@link #USER_SEPARATOR} encoded. */
	private static final String ENCODED_USER_SEPARATOR = "%40";

	/**
	 * Creates {@link TrackerConnectionSettings}.
	 *
	 * @param url
	 *        The URL as entered; a missing final slash is added.
	 * @throws TopLogicException
	 *         If the URL is not the address of a server, or contains a user name or password. The
	 *         message does not repeat the URL, which could contain a secret.
	 */
	public TrackerConnectionSettings {
		Objects.requireNonNull(url, "url");
		Objects.requireNonNull(credentials, "credentials");
		url = serverUrl(url);
	}

	/**
	 * Creates {@link TrackerConnectionSettings} with the default TLS settings of the JVM.
	 */
	public TrackerConnectionSettings(String url, CredentialProvider credentials) {
		this(url, credentials, null);
	}

	private static String serverUrl(String input) {
		String url = input.strip();
		URI uri;
		try {
			uri = new URI(url);
		} catch (URISyntaxException ex) {
			// The exception quotes the URL, so it is no cause of the refusal.
			throw new TopLogicException(I18NConstants.ERROR_INVALID_URL);
		}
		String authority = uri.getRawAuthority();
		if (authority != null
			&& (authority.contains(USER_SEPARATOR) || authority.contains(ENCODED_USER_SEPARATOR))) {
			throw new TopLogicException(I18NConstants.ERROR_CREDENTIALS_IN_URL);
		}
		String scheme = uri.getScheme();
		if (uri.getHost() == null || !(HTTP.equalsIgnoreCase(scheme) || HTTPS.equalsIgnoreCase(scheme))
			|| uri.getRawQuery() != null || uri.getRawFragment() != null) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_URL);
		}
		return url.endsWith("/") ? url : url + "/";
	}

	/**
	 * Adds the {@link #credentials()} to the given request.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_CREDENTIALS_UNAVAILABLE__TRACKER}, if the credentials
	 *         cannot be read, e.g. because their secret is missing. The cause names the secret, never
	 *         its value.
	 */
	public void authenticate(RequestAuthentication request) {
		try {
			credentials.authenticate(request);
		} catch (I18NRuntimeException ex) {
			throw new TopLogicException(I18NConstants.ERROR_CREDENTIALS_UNAVAILABLE__TRACKER.fill(url), ex);
		}
	}

}
