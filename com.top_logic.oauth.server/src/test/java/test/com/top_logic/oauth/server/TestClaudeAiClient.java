/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.oauth.server;

import java.net.URI;
import java.util.Date;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import com.meterware.httpunit.HttpUnitOptions;
import com.meterware.httpunit.WebResponse;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.oauth2.sdk.AuthorizationRequest;
import com.nimbusds.oauth2.sdk.GrantType;
import com.nimbusds.oauth2.sdk.JWTBearerGrant;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.TokenResponse;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.oauth2.sdk.util.JSONObjectUtils;
import com.nimbusds.oauth2.sdk.util.URLUtils;

import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.util.ResKey;
import com.top_logic.oauth.server.AuthorizationRefusal;
import com.top_logic.oauth.server.I18NConstants;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.oauth.server.OAuthClientInfo;
import com.top_logic.oauth.server.OAuthException;
import com.top_logic.oauth.server.OAuthFunctions;
import com.top_logic.oauth.server.ValidatedAuthorization;

/**
 * Test of the sign-in of claude.ai, which identifies itself with a client ID metadata document
 * listing a grant type the {@link OAuthAuthorizationServer} does not offer, and of the refusal page
 * telling why such a document is rejected or could not be fetched.
 */
public class TestClaudeAiClient extends AbstractOAuthServerTest {

	/** The client ID of claude.ai, the URL of its metadata document. */
	private static final String CLAUDE_CLIENT_ID = "https://claude.ai/oauth/mcp-oauth-client-metadata";

	/** The redirect URI claude.ai registers. */
	private static final URI CLAUDE_REDIRECT_URI = URI.create("https://claude.ai/api/mcp/auth_callback");

	/** The client name in the document of claude.ai. */
	private static final String CLAUDE_CLIENT_NAME = "Claude";

	/** The grant types listed in {@link #CLAUDE_DOCUMENT}, as they appear there. */
	private static final String CLAUDE_GRANT_TYPES =
		"\"grant_types\": [\"authorization_code\", \"refresh_token\", \"urn:ietf:params:oauth:grant-type:jwt-bearer\"]";

	/** The client ID metadata document claude.ai publishes, verbatim. */
	private static final String CLAUDE_DOCUMENT = """
		{
		 "client_id": "https://claude.ai/oauth/mcp-oauth-client-metadata",
		 "client_name": "Claude",
		 "client_uri": "https://claude.ai",
		 "redirect_uris": ["https://claude.ai/api/mcp/auth_callback"],
		 "grant_types": ["authorization_code", "refresh_token", "urn:ietf:params:oauth:grant-type:jwt-bearer"],
		 "response_types": ["code"],
		 "token_endpoint_auth_method": "none"
		}
		""";

	/** The consent page configured for the test. */
	private static final String CONSENT_PAGE = "/view/oauth-consent.view.xml";

	/** A client ID other than the URL of the document, which a document may wrongly name. */
	private static final String OTHER_CLIENT_ID = "https://claude.ai/oauth/other-client";

	/** The client ID in {@link #CLAUDE_DOCUMENT}, as it appears there. */
	private static final String CLAUDE_CLIENT_ID_ENTRY = "\"client_id\": \"" + CLAUDE_CLIENT_ID + "\"";

	private boolean _autoRedirect;

	@Override
	protected void setUp() throws Exception {
		_autoRedirect = HttpUnitOptions.getAutoRedirect();
		// The redirect of the endpoint is what is tested, not its target. Set before the client is
		// created, which takes the option over.
		HttpUnitOptions.setAutoRedirect(false);
		super.setUp();
		StaticFetcher.DOCUMENTS.put(CLAUDE_CLIENT_ID, CLAUDE_DOCUMENT);
	}

	@Override
	protected void tearDown() throws Exception {
		HttpUnitOptions.setAutoRedirect(_autoRedirect);
		super.tearDown();
	}

	/**
	 * The document of claude.ai is accepted: its authorization request reaches the consent page.
	 */
	public void testAuthorizationReachesConsentPage() throws Exception {
		OAuthClientInfo client = server().resolveClient(CLAUDE_CLIENT_ID);
		assertEquals(CLAUDE_CLIENT_NAME, client.clientName());
		assertEquals(Set.of(CLAUDE_REDIRECT_URI), client.redirectUris());

		URI resource = resource(RESOURCE_PATH);
		State state = new State();
		WebResponse response = authorizationRequest(CLAUDE_CLIENT_ID, state);

		assertEquals(response.getText(), 302, response.getResponseCode());
		String location = response.getHeaderField(LOCATION_HEADER);
		URI target = URI.create(location);
		assertTrue(location, target.getPath().endsWith(CONSENT_PAGE));
		List<String> pending =
			URLUtils.parseParameters(target.getRawQuery()).get(OAuthAuthorizationServer.PENDING_PARAMETER);
		assertEquals(location, 1, pending.size());

		ValidatedAuthorization authorization = server().pendingAuthorization(pending.get(0));
		assertEquals(CLAUDE_CLIENT_ID, authorization.client().clientId());
		assertEquals(CLAUDE_CLIENT_NAME, authorization.client().clientName());
		assertEquals(CLAUDE_REDIRECT_URI, authorization.redirectUri());
		assertEquals(resource, authorization.resource());
		assertEquals(state, authorization.state());
	}

	/**
	 * The JWT bearer grant claude.ai lists is refused at the token endpoint.
	 */
	public void testJwtBearerGrantIsUnsupported() throws Exception {
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
			.issuer(CLAUDE_CLIENT_ID)
			.subject(CLAUDE_CLIENT_ID)
			.audience(tokenEndpoint().toString())
			.expirationTime(new Date(System.currentTimeMillis() + 60_000))
			.build();
		SignedJWT assertion = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
		assertion.sign(new MACSigner(new byte[32]));
		TokenRequest request =
			new TokenRequest.Builder(tokenEndpoint(), new ClientID(CLAUDE_CLIENT_ID), new JWTBearerGrant(assertion))
				.build();

		WebResponse response =
			post(OAuthAuthorizationServer.TOKEN_PATH, request.toHTTPRequest().getBody(), FORM_MEDIA_TYPE);

		assertEquals(response.getText(), 400, response.getResponseCode());
		TokenResponse parsed = TokenResponse.parse(JSONObjectUtils.parse(response.getText()));
		assertFalse(parsed.indicatesSuccess());
		assertEquals(OAuth2Error.UNSUPPORTED_GRANT_TYPE.getCode(),
			parsed.toErrorResponse().getErrorObject().getCode());
	}

	/**
	 * The same document without the grant type <code>authorization_code</code> is refused.
	 */
	public void testDocumentWithoutAuthorizationCodeIsRefused() throws Exception {
		String grantTypes = "\"grant_types\": [\"" + GrantType.REFRESH_TOKEN.getValue() + "\", \""
			+ GrantType.JWT_BEARER.getValue() + "\"]";
		assertTrue(CLAUDE_DOCUMENT.contains(CLAUDE_GRANT_TYPES));
		StaticFetcher.DOCUMENTS.put(CLAUDE_CLIENT_ID, CLAUDE_DOCUMENT.replace(CLAUDE_GRANT_TYPES, grantTypes));

		try {
			server().resolveClient(CLAUDE_CLIENT_ID);
			fail("A document without authorization_code must be refused.");
		} catch (OAuthException ex) {
			assertEquals(ex.description(), OAuth2Error.INVALID_CLIENT.getCode(), ex.getError().getCode());
			Object problem = ex.getErrorKey().arguments()[1];
			assertTrue(String.valueOf(problem), problem instanceof ResKey);
			assertEquals(I18NConstants.ERROR_UNSUPPORTED_GRANT_TYPES__TYPES.fill("").getKey(),
				((ResKey) problem).getKey());
		}
	}

	/**
	 * A document without the grant type <code>authorization_code</code> sends the browser to the
	 * refusal page as {@link AuthorizationRefusal#REJECTED_CLIENT}, whose message names the reason.
	 */
	public void testRejectedDocumentShowsReason() throws Exception {
		String grantTypes = "\"grant_types\": [\"" + GrantType.REFRESH_TOKEN.getValue() + "\"]";
		StaticFetcher.DOCUMENTS.put(CLAUDE_CLIENT_ID, CLAUDE_DOCUMENT.replace(CLAUDE_GRANT_TYPES, grantTypes));

		ResKey reason = assertRejected();
		assertEquals(I18NConstants.ERROR_INVALID_CLIENT_METADATA__CLIENT_PROBLEM.fill("", "").getKey(), reason.getKey());
		assertEquals(CLAUDE_CLIENT_ID, reason.arguments()[0]);
		assertEquals(I18NConstants.ERROR_UNSUPPORTED_GRANT_TYPES__TYPES
			.fill(Set.of(GrantType.REFRESH_TOKEN).toString()), reason.arguments()[1]);
		assertEquals(I18NConstants.REFUSAL_HINT_REJECTED_CLIENT,
			OAuthFunctions.refusalHint(AuthorizationRefusal.REJECTED_CLIENT.name(), CLAUDE_CLIENT_ID));
	}

	/**
	 * A document naming another client ID than its URL is rejected with that reason.
	 */
	public void testDocumentWithOtherClientIdShowsReason() throws Exception {
		assertTrue(CLAUDE_DOCUMENT.contains(CLAUDE_CLIENT_ID_ENTRY));
		StaticFetcher.DOCUMENTS.put(CLAUDE_CLIENT_ID,
			CLAUDE_DOCUMENT.replace(CLAUDE_CLIENT_ID_ENTRY, "\"client_id\": \"" + OTHER_CLIENT_ID + "\""));

		assertEquals(I18NConstants.ERROR_CLIENT_ID_MISMATCH__URL_CLIENT.fill(CLAUDE_CLIENT_ID, OTHER_CLIENT_ID),
			assertRejected());
	}

	/**
	 * A document with a client secret is rejected with that reason.
	 */
	public void testDocumentWithSecretShowsReason() throws Exception {
		StaticFetcher.DOCUMENTS.put(CLAUDE_CLIENT_ID,
			CLAUDE_DOCUMENT.replace(CLAUDE_CLIENT_ID_ENTRY, CLAUDE_CLIENT_ID_ENTRY + ", \"client_secret\": \"secret\""));

		assertEquals(I18NConstants.ERROR_CLIENT_METADATA_WITH_SECRET__CLIENT.fill(CLAUDE_CLIENT_ID), assertRejected());
	}

	/**
	 * A document that is no JSON object is rejected with that reason.
	 */
	public void testDocumentNotJsonShowsReason() throws Exception {
		StaticFetcher.DOCUMENTS.put(CLAUDE_CLIENT_ID, "<html>Not a client ID metadata document</html>");

		ResKey reason = assertRejected();
		assertEquals(I18NConstants.ERROR_INVALID_CLIENT_METADATA__CLIENT_PROBLEM.fill("", "").getKey(), reason.getKey());
		assertEquals(CLAUDE_CLIENT_ID, reason.arguments()[0]);
	}

	/**
	 * A document that cannot be fetched is rejected with the reason of the
	 * {@link com.top_logic.oauth.server.ClientMetadataFetcher}.
	 */
	public void testUnreachableDocumentShowsReason() throws Exception {
		StaticFetcher.DOCUMENTS.remove(CLAUDE_CLIENT_ID);

		assertEquals(I18NConstants.ERROR_CLIENT_METADATA_STATUS__URL_STATUS.fill(CLAUDE_CLIENT_ID, Integer.valueOf(404)),
			assertRejected());
	}

	/**
	 * A client ID that is neither a registered client nor the URL of a client ID metadata document
	 * is an {@link AuthorizationRefusal#UNKNOWN_CLIENT}.
	 */
	public void testOtherClientIdIsUnknown() throws Exception {
		for (String clientId : new String[] { "http://claude.ai/oauth/mcp-oauth-client-metadata",
			OAuthAuthorizationServer.CLIENT_ID_PREFIX + "unknown" }) {
			assertEquals(clientId,
				assertRefusalPage(authorizationRequest(clientId, new State()), AuthorizationRefusal.UNKNOWN_CLIENT));
			assertEquals(I18NConstants.REFUSAL_UNKNOWN_CLIENT__CLIENT.fill(clientId),
				OAuthFunctions.refusalMessage(AuthorizationRefusal.UNKNOWN_CLIENT.name(), clientId));
			assertEquals(I18NConstants.REFUSAL_HINT_RETRY,
				OAuthFunctions.refusalHint(AuthorizationRefusal.UNKNOWN_CLIENT.name(), clientId));
		}
	}

	/**
	 * Once the reason has expired, the message says only that the document was rejected or could
	 * not be fetched.
	 */
	public void testExpiredReasonGivesGeneralMessage() throws Exception {
		StaticFetcher.DOCUMENTS.remove(CLAUDE_CLIENT_ID);
		OAuthAuthorizationServer.Config config = server().getConfig();
		PropertyDescriptor property =
			config.descriptor().getProperty(OAuthAuthorizationServer.Config.REFUSAL_REASON_LIFETIME);
		Object lifetime = config.value(property);
		config.update(property, Long.valueOf(0));
		try {
			assertEquals(CLAUDE_CLIENT_ID, assertRefusalPage(authorizationRequest(CLAUDE_CLIENT_ID, new State()),
				AuthorizationRefusal.REJECTED_CLIENT));
			assertNull(server().refusalReason(CLAUDE_CLIENT_ID));
			assertEquals(I18NConstants.REFUSAL_REJECTED_CLIENT__CLIENT.fill(CLAUDE_CLIENT_ID),
				OAuthFunctions.refusalMessage(AuthorizationRefusal.REJECTED_CLIENT.name(), CLAUDE_CLIENT_ID));
		} finally {
			config.update(property, lifetime);
		}
	}

	/**
	 * A rejected document is fetched again with the next request: once it is fixed, the sign-in
	 * reaches the consent page and no reason is remembered any more.
	 */
	public void testFixedDocumentIsAccepted() throws Exception {
		StaticFetcher.DOCUMENTS.remove(CLAUDE_CLIENT_ID);
		assertRejected();

		StaticFetcher.DOCUMENTS.put(CLAUDE_CLIENT_ID, CLAUDE_DOCUMENT);
		WebResponse response = authorizationRequest(CLAUDE_CLIENT_ID, new State());

		assertEquals(response.getText(), 302, response.getResponseCode());
		String location = response.getHeaderField(LOCATION_HEADER);
		assertTrue(location, URI.create(location).getPath().endsWith(CONSENT_PAGE));
		assertNull(server().refusalReason(CLAUDE_CLIENT_ID));
	}

	/**
	 * Sends an authorization request of claude.ai, checks that it is refused on the refusal page as
	 * {@link AuthorizationRefusal#REJECTED_CLIENT}, and that its message names the reason the
	 * server remembers.
	 *
	 * @return The reason the message names.
	 */
	private ResKey assertRejected() throws Exception {
		String detail = assertRefusalPage(authorizationRequest(CLAUDE_CLIENT_ID, new State()),
			AuthorizationRefusal.REJECTED_CLIENT);
		assertEquals(CLAUDE_CLIENT_ID, detail);

		ResKey reason = server().refusalReason(CLAUDE_CLIENT_ID);
		assertNotNull(reason);
		assertEquals(I18NConstants.REFUSAL_REJECTED_CLIENT__CLIENT_REASON.fill(CLAUDE_CLIENT_ID, reason),
			OAuthFunctions.refusalMessage(AuthorizationRefusal.REJECTED_CLIENT.name(), detail));
		return reason;
	}

	/**
	 * Sends an authorization request of the given client with the redirect URI of claude.ai.
	 */
	private WebResponse authorizationRequest(String clientId, State state) throws Exception {
		AuthorizationRequest request = new AuthorizationRequest.Builder(ResponseType.CODE, new ClientID(clientId))
			.redirectionURI(CLAUDE_REDIRECT_URI)
			.codeChallenge(new CodeVerifier(), CodeChallengeMethod.S256)
			.resource(resource(RESOURCE_PATH))
			.state(state)
			.build();
		return get(OAuthAuthorizationServer.AUTHORIZATION_PATH + '?' + request.toQueryString());
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return suite(TestClaudeAiClient.class);
	}

}
