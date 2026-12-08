/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.oauth.server;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import com.nimbusds.oauth2.sdk.AuthorizationRequest;
import com.nimbusds.oauth2.sdk.AuthorizationResponse;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.Scope;
import com.nimbusds.oauth2.sdk.TokenResponse;
import com.nimbusds.oauth2.sdk.http.HTTPRequest;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.oauth2.sdk.token.RefreshToken;
import com.nimbusds.oauth2.sdk.token.Tokens;
import com.meterware.httpunit.WebResponse;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.oauth.server.OAuthFunctions;
import com.top_logic.oauth.server.ProtectedResources;

/**
 * The scopes of a protected resource: what the person is offered on the consent page, what the
 * grant stores, and what a refresh may ask for.
 *
 * <p>
 * The resource {@link #RESOURCE_PATH} declares the scope prefix {@link #PREFIX}: its scopes are the
 * access token permissions {@link #READ} (preselected) and {@link #WRITE} of the test
 * configuration, not {@link #OTHER}.
 * </p>
 */
public class TestOAuthScopes extends AbstractOAuthServerTest {

	private static final String PREFIX = "test-scope:";

	private static final String READ = "test-scope:read";

	private static final String WRITE = "test-scope:write";

	private static final String OTHER = "other:ui";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ProtectedResources.register(RESOURCE_PATH, PREFIX);
	}

	@Override
	protected void tearDown() throws Exception {
		ProtectedResources.register(RESOURCE_PATH);
		super.tearDown();
	}

	/** The metadata of the resource lists its scopes. */
	public void testMetadataListsTheScopes() throws Exception {
		WebResponse response = get(ProtectedResources.metadataPath(RESOURCE_PATH));
		assertEquals(200, response.getResponseCode());
		String text = response.getText();
		assertTrue(text, text.contains("\"scopes_supported\""));
		assertTrue(text, text.contains(READ));
		assertTrue(text, text.contains(WRITE));
		assertFalse("A permission outside the prefix is no scope: " + text, text.contains(OTHER));
	}

	/** Without a scope request the person chooses among all scopes, the preselected ones in advance. */
	public void testAllScopesOfTheResourceAreOffered() throws Exception {
		String pending = pending(null);

		assertEquals(List.of(READ, WRITE), names(server().offeredScopes(pending, root())));
		assertEquals(List.of(READ, WRITE), names(OAuthFunctions.scopes(pending)));
		assertEquals(List.of(READ), names(OAuthFunctions.preselectedScopes(pending)));
	}

	/** The grant stores what the person chose, not what the client asked for. */
	public void testTheChosenScopeIsStored() throws Exception {
		Tokens tokens = signInChoosing(new Scope(READ, WRITE), List.of(READ));

		assertEquals(READ, grantOf(tokens.getAccessToken().getValue()).getScope());
		assertEquals(List.of(READ),
			new ArrayList<>(OAuthAuthorizationServer.scopeNames(grantOf(tokens.getAccessToken().getValue()).getScope())));
	}

	/** A scope of the resource the client did not ask for is not offered, and not granted. */
	public void testAnUnrequestedScopeIsNotOffered() throws Exception {
		String pending = pending(new Scope(READ));
		assertEquals(List.of(READ), names(server().offeredScopes(pending, root())));

		Tokens tokens = signInChoosing(new Scope(READ), List.of(READ, WRITE));
		assertEquals(READ, grantOf(tokens.getAccessToken().getValue()).getScope());
	}

	/**
	 * A scope outside the resource is dropped: neither offered, if the client asks for it, nor
	 * granted, if it is chosen.
	 */
	public void testAScopeOutsideTheResourceIsDropped() throws Exception {
		String pending = pending(new Scope(OTHER, "openid"));
		assertEquals("Only foreign scopes asked for: all scopes of the resource are offered.",
			List.of(READ, WRITE), names(server().offeredScopes(pending, root())));

		Tokens tokens = signInChoosing(new Scope(OTHER, READ), List.of(OTHER, READ));
		assertEquals(READ, grantOf(tokens.getAccessToken().getValue()).getScope());
	}

	/** A refresh cannot widen the scope of the grant. */
	public void testARefreshDoesNotWiden() throws Exception {
		Tokens tokens = signInChoosing(null, List.of(READ));
		String clientId = grantOf(tokens.getAccessToken().getValue()).getClientId();

		TokenResponse response = refresh(clientId, tokens.getRefreshToken(), new Scope(READ, WRITE));
		assertFalse("A refresh asking for more than the grant must be refused.", response.indicatesSuccess());
		assertEquals(OAuth2Error.INVALID_SCOPE.getCode(), response.toErrorResponse().getErrorObject().getCode());
	}

	/** A resource without a scope prefix offers no choice, and its grants carry no scope. */
	public void testAResourceWithoutScopesOffersNothing() throws Exception {
		ProtectedResources.register(RESOURCE_PATH);
		String pending = pending(new Scope(READ));

		assertEquals(List.of(), server().offeredScopes(pending, root()));
		assertEquals(List.of(), OAuthFunctions.scopes(pending));

		Tokens tokens = signInChoosing(null, List.of(READ));
		assertNull(grantOf(tokens.getAccessToken().getValue()).getScope());
	}

	private String pending(Scope scope) throws Exception {
		return pending(register(REDIRECT_URI), new CodeVerifier(), scope);
	}

	private String pending(String clientId, CodeVerifier verifier, Scope scope) throws Exception {
		AuthorizationRequest request = new AuthorizationRequest.Builder(ResponseType.CODE, new ClientID(clientId))
			.redirectionURI(REDIRECT_URI)
			.codeChallenge(verifier, CodeChallengeMethod.S256)
			.resource(resource(RESOURCE_PATH))
			.scope(scope)
			.state(new State())
			.build();
		return server().createPendingAuthorization(server().validateAuthorizationRequest(request, context()));
	}

	/**
	 * Signs the root account in at {@link #RESOURCE_PATH}, with the given scope request, choosing
	 * the given scopes on the consent page.
	 */
	private Tokens signInChoosing(Scope requested, List<String> chosen) throws Exception {
		String clientId = register(REDIRECT_URI);
		CodeVerifier verifier = new CodeVerifier();
		String pending = pending(clientId, verifier, requested);
		URI callback = server().approve(pending, root(), chosen);
		String code = AuthorizationResponse.parse(callback).toSuccessResponse().getAuthorizationCode().getValue();
		TokenResponse response = exchange(code, clientId, REDIRECT_URI, verifier, resource(RESOURCE_PATH));
		assertTrue(String.valueOf(response), response.indicatesSuccess());
		return response.toSuccessResponse().getTokens();
	}

	private TokenResponse refresh(String clientId, RefreshToken refreshToken, Scope scope) throws Exception {
		com.nimbusds.oauth2.sdk.TokenRequest request = new com.nimbusds.oauth2.sdk.TokenRequest.Builder(
			tokenEndpoint(), new ClientID(clientId), new RefreshTokenGrant(refreshToken))
				.resources(resource(RESOURCE_PATH))
				.scope(scope)
				.build();
		HTTPRequest httpRequest = request.toHTTPRequest();
		WebResponse response = post(OAuthAuthorizationServer.TOKEN_PATH, httpRequest.getBody(), FORM_MEDIA_TYPE);
		return TokenResponse.parse(com.nimbusds.oauth2.sdk.util.JSONObjectUtils.parse(response.getText()));
	}

	private static List<String> names(List<PermissionConfig> scopes) {
		List<String> result = new ArrayList<>();
		for (PermissionConfig scope : scopes) {
			result.add(scope.getName());
		}
		return result;
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return suite(TestOAuthScopes.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE);
	}

}
