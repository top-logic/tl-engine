/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import static com.top_logic.service.signin.FakeHttpServer.reply;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpExchange;

import com.top_logic.basic.credential.CredentialProvider;

/**
 * The authorization server of a service in a test, served by the {@link FakeHttpServer} beside the
 * service.
 *
 * <p>
 * It publishes its metadata (RFC 8414), issues a code for each login the test authorizes in place
 * of the browser ({@link #authorize(URI)}), checks the PKCE verifier and the redirect URI of the
 * code exchange, and replaces the refresh token on each renewal.
 * </p>
 */
public final class FakeAuthorizationServer {

	private static final String REALM_PATH = "/realm";

	private static final String AUTHORIZE_PATH = "/authorize";

	private static final String TOKEN_PATH = "/token";

	private static final String REGISTER_PATH = "/register";

	private final FakeHttpServer _host;

	/** Guards the state of the server. */
	private final Object _lock = new Object();

	/** The codes the server issued and that were not exchanged yet. */
	private final Map<String, Login> _codes = new HashMap<>();

	/** The access tokens the server issued and the test did not revoke. */
	private final Set<String> _accessTokens = new HashSet<>();

	/** The refresh tokens the server accepts. */
	private final Set<String> _refreshTokens = new HashSet<>();

	/** The tokens the server issued, the oldest first. */
	private final List<Issued> _issued = new ArrayList<>();

	/** The forms of all token requests. */
	private final List<Map<String, String>> _tokenRequests = new ArrayList<>();

	/** The lifetime of the issued access tokens in seconds, <code>0</code> for none announced. */
	private int _lifetime = 3600;

	/** Whether the metadata announce the parameter <code>iss</code> of the response (RFC 9207). */
	private boolean _announceIssuer;

	/** Whether the server lets clients register themselves (RFC 7591). */
	private boolean _registration;

	/** Whether the server accepts the address of a client metadata document as client ID. */
	private boolean _clientDocuments;

	/** The bodies of all registrations of clients. */
	private final List<String> _registrations = new ArrayList<>();

	/** Opens when the server receives a refresh. */
	private volatile CountDownLatch _refreshReceived = new CountDownLatch(0);

	/** The server holds its answer to a refresh back until this latch opens. */
	private volatile CountDownLatch _refreshAnswered = new CountDownLatch(0);

	/** Serves the authorization server by the given HTTP server. */
	public FakeAuthorizationServer(FakeHttpServer host) {
		_host = host;
		host.handle("/.well-known/oauth-authorization-server" + REALM_PATH,
			exchange -> reply(exchange, HttpURLConnection.HTTP_OK, metadata()));
		host.handle(TOKEN_PATH, this::handleToken);
		host.handle(REGISTER_PATH, this::handleRegister);
	}

	/** The issuer of the server, as an OAuth sign-in configures it. */
	public String issuer() {
		return _host.baseUrl() + REALM_PATH;
	}

	/** Sets the lifetime of the access tokens issued from now on, <code>0</code> to announce none. */
	public void setLifetime(int seconds) {
		synchronized (_lock) {
			_lifetime = seconds;
		}
	}

	/** Lets clients register themselves (RFC 7591). */
	public void enableRegistration() {
		synchronized (_lock) {
			_registration = true;
		}
	}

	/** Makes the server accept the address of a client metadata document as client ID. */
	public void acceptClientDocuments() {
		synchronized (_lock) {
			_clientDocuments = true;
		}
	}

	/** The bodies of all registrations of clients, the oldest first. */
	public List<String> registrations() {
		synchronized (_lock) {
			return new ArrayList<>(_registrations);
		}
	}

	/** Makes the metadata announce the parameter <code>iss</code> of the response (RFC 9207). */
	public void announceIssuer() {
		synchronized (_lock) {
			_announceIssuer = true;
		}
	}

	/**
	 * Plays the page of the service: the person signs in and agrees, and the server issues a code
	 * for the login of the given address.
	 */
	public String authorize(URI page) {
		Map<String, String> query = parseForm(page.getRawQuery());
		String code = "code-" + UUID.randomUUID();
		synchronized (_lock) {
			_codes.put(code, new Login(query.get("code_challenge"), query.get("redirect_uri")));
		}
		return code;
	}

	/** Whether the given <code>Authorization</code> header carries an access token of this server. */
	public boolean accepts(String authorization) {
		String prefix = CredentialProvider.BEARER + " ";
		synchronized (_lock) {
			return authorization != null && authorization.startsWith(prefix)
				&& _accessTokens.contains(authorization.substring(prefix.length()));
		}
	}

	/** The tokens the server issued with the given index, counted from the first issued. */
	public Issued issued(int index) {
		synchronized (_lock) {
			return _issued.get(index);
		}
	}

	/** Makes the service reject the access token of the given tokens. */
	public void revokeAccess(Issued issued) {
		synchronized (_lock) {
			_accessTokens.remove(issued.access());
		}
	}

	/** Makes the server refuse the refresh token of the given tokens. */
	public void revokeRefresh(Issued issued) {
		synchronized (_lock) {
			_refreshTokens.remove(issued.refresh());
		}
	}

	/** The forms of all token requests so far. */
	public List<Map<String, String>> tokenRequests() {
		synchronized (_lock) {
			return new ArrayList<>(_tokenRequests);
		}
	}

	/** The forms of all renewals so far. */
	public List<Map<String, String>> refreshRequests() {
		return tokenRequests().stream().filter(form -> "refresh_token".equals(form.get("grant_type"))).toList();
	}

	/** Makes the server hold its answer to the next refresh back until {@link #releaseRefresh()}. */
	public void holdRefresh() {
		_refreshReceived = new CountDownLatch(1);
		_refreshAnswered = new CountDownLatch(1);
	}

	/** Whether the server received the refresh {@link #holdRefresh()} holds, within 10 seconds. */
	public boolean awaitRefresh() throws InterruptedException {
		return _refreshReceived.await(10, TimeUnit.SECONDS);
	}

	/** Lets the server answer the refresh it holds. */
	public void releaseRefresh() {
		_refreshAnswered.countDown();
	}

	/** The parameters of the given form or query, decoded. */
	public static Map<String, String> parseForm(String encoded) {
		Map<String, String> result = new HashMap<>();
		if (encoded == null || encoded.isEmpty()) {
			return result;
		}
		for (String pair : encoded.split("&")) {
			int separator = pair.indexOf('=');
			String name = separator < 0 ? pair : pair.substring(0, separator);
			String value = separator < 0 ? "" : pair.substring(separator + 1);
			result.put(URLDecoder.decode(name, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
		}
		return result;
	}

	private String metadata() {
		boolean announceIssuer;
		boolean registration;
		boolean clientDocuments;
		synchronized (_lock) {
			announceIssuer = _announceIssuer;
			registration = _registration;
			clientDocuments = _clientDocuments;
		}
		String base = _host.baseUrl();
		return "{\"issuer\":\"" + issuer() + "\","
			+ (registration ? "\"registration_endpoint\":\"" + base + REGISTER_PATH + "\"," : "")
			+ (clientDocuments ? "\"client_id_metadata_document_supported\":true," : "")
			+ "\"authorization_endpoint\":\"" + base + AUTHORIZE_PATH + "\","
			+ "\"token_endpoint\":\"" + base + TOKEN_PATH + "\","
			+ "\"response_types_supported\":[\"code\"],"
			+ "\"code_challenge_methods_supported\":[\"S256\"],"
			+ "\"authorization_response_iss_parameter_supported\":" + announceIssuer + "}";
	}

	/** The registration endpoint: registers a public client under a new client ID. */
	private void handleRegister(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		int number;
		synchronized (_lock) {
			if (!_registration) {
				number = -1;
			} else {
				_registrations.add(body);
				number = _registrations.size();
			}
		}
		if (number < 0) {
			reply(exchange, HttpURLConnection.HTTP_NOT_FOUND, null);
			return;
		}
		reply(exchange, HttpURLConnection.HTTP_CREATED,
			"{\"client_id\":\"" + registeredClientId(number) + "\",\"token_endpoint_auth_method\":\"none\"}");
	}

	/** The client ID the server gives the registration with the given number, counted from 1. */
	public static String registeredClientId(int number) {
		return "registered-" + number;
	}

	/** The token endpoint: exchanges a code with its verifier, and replaces a refresh token. */
	private void handleToken(HttpExchange exchange) throws IOException {
		Map<String, String> form =
			parseForm(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		synchronized (_lock) {
			_tokenRequests.add(form);
		}
		String grant = form.get("grant_type");
		if ("authorization_code".equals(grant)) {
			Login login;
			synchronized (_lock) {
				login = _codes.remove(form.get("code"));
			}
			if (login == null || !login.challenge().equals(s256(form.get("code_verifier")))
				|| !login.redirect().equals(form.get("redirect_uri"))) {
				reply(exchange, HttpURLConnection.HTTP_BAD_REQUEST, "{\"error\":\"invalid_grant\"}");
				return;
			}
			reply(exchange, HttpURLConnection.HTTP_OK, issue());
			return;
		}
		if ("refresh_token".equals(grant)) {
			_refreshReceived.countDown();
			try {
				_refreshAnswered.await(10, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			boolean valid;
			synchronized (_lock) {
				// The refresh token counts once: each renewal issues a new one.
				valid = _refreshTokens.remove(form.get("refresh_token"));
			}
			if (!valid) {
				reply(exchange, HttpURLConnection.HTTP_BAD_REQUEST, "{\"error\":\"invalid_grant\"}");
				return;
			}
			reply(exchange, HttpURLConnection.HTTP_OK, issue());
			return;
		}
		reply(exchange, HttpURLConnection.HTTP_BAD_REQUEST, "{\"error\":\"unsupported_grant_type\"}");
	}

	private String issue() {
		synchronized (_lock) {
			Issued issued = new Issued("access-" + UUID.randomUUID(), "refresh-" + UUID.randomUUID());
			_issued.add(issued);
			_accessTokens.add(issued.access());
			_refreshTokens.add(issued.refresh());
			return "{\"access_token\":\"" + issued.access() + "\",\"token_type\":\"Bearer\","
				+ (_lifetime > 0 ? "\"expires_in\":" + _lifetime + "," : "")
				+ "\"refresh_token\":\"" + issued.refresh() + "\"}";
		}
	}

	/** The PKCE challenge of the given verifier with the method S256. */
	private static String s256(String verifier) {
		if (verifier == null) {
			return null;
		}
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

	/** A login whose code the server issued: its PKCE challenge and its redirect URI. */
	private record Login(String challenge, String redirect) {
		// Pure data.
	}

	/** Tokens the server issued. */
	public record Issued(String access, String refresh) {
		// Pure data.
	}

}
