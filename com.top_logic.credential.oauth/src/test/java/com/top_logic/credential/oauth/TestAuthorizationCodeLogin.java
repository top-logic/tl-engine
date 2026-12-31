/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.oauth;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;

import net.minidev.json.JSONObject;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.pkce.CodeChallenge;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.oauth2.sdk.token.RefreshToken;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.exception.I18NRuntimeException;

/**
 * Test case for {@link AuthorizationCodeLogin} and the discovery of the authorization endpoint
 * against a mock authorization server.
 */
@SuppressWarnings("javadoc")
public class TestAuthorizationCodeLogin extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "client";

	private static final String CLIENT_ID = "my-app";

	private static final String REALM_PATH = "/realms/test";

	private static final String TOKEN_PATH = "/token";

	private static final String AUTHORIZE_PATH = "/authorize";

	private static final String CODE = "code-4711-secret";

	private static final URI REDIRECT = URI.create("https://app.example.com/service-sign-in/callback");

	private static final URI RESOURCE = URI.create("https://mcp.example.com/mcp");

	public interface ClientConfig extends OAuthClientConfig {
		// A concrete client configuration for the test.
	}

	private HttpServer _server;

	private ExecutorService _executor;

	private String _baseUrl;

	private final List<Map<String, String>> _tokenRequests = new CopyOnWriteArrayList<>();

	private final AtomicInteger _oauthMetadataRequests = new AtomicInteger();

	private final AtomicInteger _openIdRequests = new AtomicInteger();

	private volatile boolean _serveOAuthMetadata;

	private volatile boolean _announceIssuerParameter;

	private volatile String _announcedIssuer;

	private volatile String _authorizationEndpoint;

	private volatile int _tokenStatus;

	private volatile String _tokenBody;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		_executor = Executors.newCachedThreadPool();
		_server.setExecutor(_executor);
		_baseUrl = "http://localhost:" + _server.getAddress().getPort();
		_serveOAuthMetadata = true;
		_announceIssuerParameter = false;
		_announcedIssuer = issuer();
		_authorizationEndpoint = _baseUrl + AUTHORIZE_PATH;
		_tokenStatus = 200;
		_tokenBody = "{\"access_token\":\"access-1\",\"token_type\":\"Bearer\",\"expires_in\":3600,"
			+ "\"refresh_token\":\"refresh-1\"}";
		_server.createContext("/.well-known/oauth-authorization-server" + REALM_PATH, exchange -> {
			_oauthMetadataRequests.incrementAndGet();
			if (_serveOAuthMetadata) {
				send(exchange, 200, metadata());
			} else {
				send(exchange, 404, "<html>Not found</html>");
			}
		});
		_server.createContext(REALM_PATH + "/.well-known/openid-configuration", exchange -> {
			_openIdRequests.incrementAndGet();
			send(exchange, 200, metadata());
		});
		_server.createContext(TOKEN_PATH, exchange -> {
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			_tokenRequests.add(parseForm(body));
			send(exchange, _tokenStatus, _tokenBody);
		});
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		_executor.shutdownNow();
		super.tearDown();
	}

	public void testAuthorizationRequest() throws Exception {
		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client("scope='read write'"), REDIRECT, RESOURCE);

		URI uri = login.getAuthorizationUri();
		assertEquals(_baseUrl + AUTHORIZE_PATH, uri.getScheme() + "://" + uri.getRawAuthority() + uri.getRawPath());
		Map<String, String> query = parseForm(uri.getRawQuery());
		assertEquals("code", query.get("response_type"));
		assertEquals(CLIENT_ID, query.get("client_id"));
		assertEquals(REDIRECT.toString(), query.get("redirect_uri"));
		assertEquals("read write", query.get("scope"));
		assertEquals(RESOURCE.toString(), query.get("resource"));
		assertEquals("S256", query.get("code_challenge_method"));
		assertNotNull(query.get("code_challenge"));
		assertEquals(login.getState(), query.get("state"));
		assertTrue("State must be random: " + login.getState(), login.getState().length() >= 32);

		assertEquals("Metadata of RFC 8414 first.", 1, _oauthMetadataRequests.get());
		assertEquals("No OpenID Connect discovery when RFC 8414 metadata exist.", 0, _openIdRequests.get());
	}

	/** The configured parameters follow those of the login in the address of the sign-in page. */
	public void testAdditionalParameters() throws Exception {
		OAuthClient client = client("scope='read'", "<authorization-parameters>"
			+ "<parameter name='access_type' value='offline'/><parameter name='hint' value='a b&amp;c'/>"
			+ "</authorization-parameters>");

		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client, REDIRECT, RESOURCE);

		Map<String, String> query = parseForm(login.getAuthorizationUri().getRawQuery());
		assertEquals("offline", query.get("access_type"));
		assertEquals("a b&c", query.get("hint"));
		assertEquals(CLIENT_ID, query.get("client_id"));
		assertEquals("read", query.get("scope"));
		assertEquals(login.getState(), query.get("state"));
	}

	/** A parameter that the login sets itself is an error of the configuration. */
	public void testReservedParametersRejected() throws Exception {
		for (String name : List.of("client_id", "redirect_uri", "scope", "state", "response_type", "code_challenge",
			"code_challenge_method", "resource")) {
			try {
				ClientConfig config = read("<client client-id='" + CLIENT_ID + "' issuer='" + issuer() + "'>"
					+ "<authorization-parameters><parameter name='" + name + "' value='x'/></authorization-parameters>"
					+ "</client>");
				new OAuthClient(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
				fail("Accepted: " + name);
			} catch (ConfigurationError ex) {
				assertEquals(I18NConstants.ERROR_RESERVED_AUTHORIZATION_PARAMETER__NAME.fill(name), ex.getErrorKey());
			}
		}
	}

	public void testLoginsDiffer() throws Exception {
		OAuthClient client = client("");
		AuthorizationCodeLogin first = AuthorizationCodeLogin.start(client, REDIRECT, RESOURCE);
		AuthorizationCodeLogin second = AuthorizationCodeLogin.start(client, REDIRECT, RESOURCE);

		assertFalse(first.getState().equals(second.getState()));
		assertFalse(challenge(first).equals(challenge(second)));
	}

	public void testCodeExchangeSendsVerifierAndResource() throws Exception {
		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client("scope='read write'"), REDIRECT, RESOURCE);

		IssuedToken token = login.complete(CODE, issuer());

		assertEquals("access-1", token.getAccessToken().getValue());
		assertEquals("refresh-1", token.getRefreshToken().getValue());
		assertEquals(1, _tokenRequests.size());
		Map<String, String> request = _tokenRequests.get(0);
		assertEquals("authorization_code", request.get("grant_type"));
		assertEquals(CODE, request.get("code"));
		assertEquals(REDIRECT.toString(), request.get("redirect_uri"));
		assertEquals(RESOURCE.toString(), request.get("resource"));
		assertEquals(CLIENT_ID, request.get("client_id"));
		assertNull("The authorization request fixed the scope.", request.get("scope"));
		String verifier = request.get("code_verifier");
		assertNotNull(verifier);
		assertEquals("The verifier matches the challenge of the authorization request.", challenge(login),
			CodeChallenge.compute(CodeChallengeMethod.S256, new CodeVerifier(verifier)).getValue());
	}

	public void testFallbackToOpenIdConnectDiscovery() throws Exception {
		_serveOAuthMetadata = false;

		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client(""), REDIRECT, null);

		assertTrue(login.getAuthorizationUri().toString().startsWith(_baseUrl + AUTHORIZE_PATH + "?"));
		assertNull(parseForm(login.getAuthorizationUri().getRawQuery()).get("resource"));
		assertEquals(1, _oauthMetadataRequests.get());
		assertEquals(1, _openIdRequests.get());
	}

	public void testMetadataOfAnotherIssuerRejected() throws Exception {
		_announcedIssuer = "https://evil.example.com" + REALM_PATH;

		try {
			AuthorizationCodeLogin.start(client(""), REDIRECT, RESOURCE);
			fail("Metadata of another issuer must not be used.");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_ISSUER_MISMATCH__EXPECTED_ACTUAL.getKey(), ex.getErrorKey().plain().getKey());
		}
	}

	/**
	 * The browser of the person opens the address of the authorization request. An address that is
	 * not one of a web page, e.g. a script, must not reach it.
	 */
	public void testAuthorizationEndpointOtherThanWebPageRejected() throws Exception {
		_authorizationEndpoint = "javascript:alert(document.cookie)";

		try {
			AuthorizationCodeLogin.start(client(""), REDIRECT, RESOURCE);
			fail("An authorization endpoint that is no web address must not be used.");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_INVALID_URL__URL.getKey(), ex.getErrorKey().plain().getKey());
		}
	}

	public void testResponseOfAnotherIssuerRejected() throws Exception {
		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client(""), REDIRECT, RESOURCE);

		try {
			login.complete(CODE, "https://evil.example.com" + REALM_PATH);
			fail("A response of another issuer must be rejected (RFC 9207).");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_RESPONSE_ISSUER_MISMATCH__EXPECTED_ACTUAL.getKey(), ex.getErrorKey().plain().getKey());
			assertNoSecret(ex, CODE);
		}
		assertEquals("The code goes nowhere.", 0, _tokenRequests.size());
	}

	public void testMissingIssuerRejectedWhenAnnounced() throws Exception {
		_announceIssuerParameter = true;
		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client(""), REDIRECT, RESOURCE);

		try {
			login.complete(CODE, null);
			fail("A response without the announced issuer must be rejected (RFC 9207).");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_RESPONSE_ISSUER_MISSING__ISSUER.getKey(), ex.getErrorKey().plain().getKey());
		}
		assertEquals(0, _tokenRequests.size());

		assertEquals("access-1", login.complete(CODE, issuer()).getAccessToken().getValue());
	}

	public void testMissingIssuerAcceptedWhenNotAnnounced() throws Exception {
		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client(""), REDIRECT, RESOURCE);

		assertEquals("access-1", login.complete(CODE, null).getAccessToken().getValue());
	}

	public void testRefusedCodeReportsNoSecret() throws Exception {
		_tokenStatus = 400;
		_tokenBody = "{\"error\":\"invalid_grant\",\"error_description\":\"Code expired.\"}";
		AuthorizationCodeLogin login = AuthorizationCodeLogin.start(client(""), REDIRECT, RESOURCE);

		try {
			login.complete(CODE, issuer());
			fail("A refused code must fail.");
		} catch (OAuthErrorException ex) {
			assertEquals("invalid_grant", ex.getError());
			assertNoSecret(ex, CODE);
			assertNoSecret(ex, _tokenRequests.get(0).get("code_verifier"));
			assertNoSecret(ex, login.getState());
		}
		String description = login.toString();
		assertFalse(description, description.contains(login.getState()));
		assertFalse(description, description.contains(_tokenRequests.get(0).get("code_verifier")));
	}

	public void testRefreshWithResource() throws Exception {
		OAuthClient client = client("scope='read write'");

		IssuedToken token = client.requestToken(
			new RefreshTokenGrant(new RefreshToken("refresh-0")), null, RESOURCE);

		assertEquals("access-1", token.getAccessToken().getValue());
		Map<String, String> request = _tokenRequests.get(0);
		assertEquals("refresh_token", request.get("grant_type"));
		assertEquals("refresh-0", request.get("refresh_token"));
		assertEquals(RESOURCE.toString(), request.get("resource"));
		assertNull(request.get("scope"));
	}

	private String issuer() {
		return _baseUrl + REALM_PATH;
	}

	private String metadata() {
		JSONObject json = new JSONObject();
		json.put("issuer", _announcedIssuer);
		json.put("authorization_endpoint", _authorizationEndpoint);
		json.put("token_endpoint", _baseUrl + TOKEN_PATH);
		json.put("code_challenge_methods_supported", List.of("S256"));
		if (_announceIssuerParameter) {
			json.put("authorization_response_iss_parameter_supported", Boolean.TRUE);
		}
		return json.toJSONString();
	}

	private static String challenge(AuthorizationCodeLogin login) {
		return parseForm(login.getAuthorizationUri().getRawQuery()).get("code_challenge");
	}

	private OAuthClient client(String attributes) throws ConfigurationException {
		return client(attributes, "");
	}

	private OAuthClient client(String attributes, String content) throws ConfigurationException {
		ClientConfig config = read("<client client-id='" + CLIENT_ID + "' issuer='" + issuer() + "' " + attributes + ">"
			+ content + "</client>");
		SimpleInstantiationContext context = new SimpleInstantiationContext(new LogProtocol(TestAuthorizationCodeLogin.class));
		OAuthClient result = new OAuthClient(context, config);
		context.checkErrors();
		return result;
	}

	private static void send(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type",
			body.startsWith("{") ? "application/json" : "text/html");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static Map<String, String> parseForm(String body) {
		Map<String, String> result = new LinkedHashMap<>();
		if (body == null || body.isEmpty()) {
			return result;
		}
		for (String pair : body.split("&")) {
			int sep = pair.indexOf('=');
			result.put(URLDecoder.decode(pair.substring(0, sep), StandardCharsets.UTF_8),
				URLDecoder.decode(pair.substring(sep + 1), StandardCharsets.UTF_8));
		}
		return result;
	}

	private static void assertNoSecret(Throwable ex, String secret) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			String message = cause.getMessage();
			assertTrue("Secret in message: " + message, message == null || !message.contains(secret));
		}
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return Collections.singletonMap(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(ClientConfig.class));
	}

	public static Test suite() {
		return suite(TestAuthorizationCodeLogin.class);
	}

}
