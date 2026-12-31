/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import static com.top_logic.ai.core.mcp.McpTestSupport.bearer;
import static com.top_logic.ai.core.mcp.McpTestSupport.chat;
import static com.top_logic.ai.core.mcp.McpTestSupport.executeAnswering;
import static com.top_logic.service.signin.FakeAuthorizationServer.parseForm;
import static com.top_logic.service.signin.SignInTestSupport.KEY_SECRET;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecret;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecretLogged;
import static com.top_logic.service.signin.SignInTestSupport.completeOAuthSignIn;
import static com.top_logic.service.signin.SignInTestSupport.newKey;
import static com.top_logic.service.signin.SignInTestSupport.stored;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.servletunit.ServletRunner;
import com.nimbusds.oauth2.sdk.util.JSONObjectUtils;
import com.sun.net.httpserver.HttpExchange;

import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.ServiceSignInPrompt;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.mcp.FakeMcpServer.McpRequest;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.credential.oauth.ClientSecretAuthentication;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.FakeAuthorizationServer.Issued;
import com.top_logic.service.signin.FakeAuthorizationServer;
import com.top_logic.service.signin.OAuthOutcome;
import com.top_logic.service.signin.OAuthSignIn;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignInAccount;
import com.top_logic.service.signin.ServiceSignInServlet;
import com.top_logic.service.signin.SignInMethod;
import com.top_logic.service.signin.SignInTestSupport.Completion;
import com.top_logic.service.signin.SignInTestSupport.Stored;
import com.top_logic.service.signin.SignInTestSupport;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * Tests the sign-in of a person at an MCP server with OAuth: the authorization code grant with
 * PKCE, the return of the browser, and the renewal of the access token.
 *
 * <p>
 * A local HTTP server plays both the authorization server of the service
 * ({@link FakeAuthorizationServer}) and the MCP server. The MCP server answers only a request with
 * an access token the authorization server issued and the test did not revoke.
 * </p>
 */
public class TestMcpOAuthSignIn extends BasicTestCase {

	/** The name of the MCP server in the registry of a test. */
	private static final String SERVER = "test";

	private static final String MCP_PATH = "/mcp";

	private static final String CLIENT_ID = "tl-app";

	/** The variable of the configured public address of the application, see {@link AliasManager#HOST}. */
	private static final String HOST_VARIABLE = "tl_host";

	/** The answer of the tool of the MCP server. */
	private static final String ANSWERED = "answered";

	/** How long a run waits for a sign-in. */
	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	private static ServletRunner _runner;

	private final List<Person> _persons = new ArrayList<>();

	private FakeMcpServer _server;

	private FakeAuthorizationServer _authorization;

	private McpServerRegistry _registry;

	private Person _anna;

	private Person _bob;

	/** The <code>Authorization</code> header of each <code>tools/call</code> the MCP server answered. */
	private final List<String> _calls = new ArrayList<>();

	/**
	 * Whether the MCP server names its authorization server in its metadata as protected resource
	 * (RFC 9728).
	 */
	private volatile boolean _announceResource;

	/** Whether the MCP server answers requests without an access token. */
	private volatile boolean _open;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_server = new FakeMcpServer();
		_authorization = new FakeAuthorizationServer(_server);
		_server.handle(MCP_PATH, this::handleMcp);
		_server.handle(McpAuthorizationDiscovery.WELL_KNOWN + MCP_PATH, this::handleResourceMetadata);
		_anna = newPerson("anna");
		_bob = newPerson("bob");
		if (_runner == null) {
			_runner = new ServletRunner();
			// Makes the path info of a request "/callback", as in the application.
			_runner.registerServlet("service-sign-in/*", ServiceSignInServlet.class.getName());
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_authorization.releaseRefresh();
		if (_registry != null) {
			_registry.shutDown();
		}
		_server.stop();
		for (Person person : _persons) {
			if (person.tValid()) {
				TestPerson.deletePersonAndUser(person);
			}
		}
		System.clearProperty(KEY_SECRET);
		super.tearDown();
	}

	/**
	 * The page of the service gets a login with the address of the MCP server as resource. The
	 * return of the browser exchanges the code with the verifier and stores the tokens; the calls of
	 * the person then carry the access token. No log line and no message holds the state, the code,
	 * the verifier or a token.
	 *
	 * <p>
	 * The parameters of the login and of the exchange are those of the OAuth client, which
	 * <code>TestAuthorizationCodeLogin</code> checks; the authorization server of this test refuses
	 * a code without its verifier and redirect URI.
	 * </p>
	 */
	public void testSignInStoresTheTokensOfTheCode() throws Exception {
		McpServerRegistry registry = startRegistry();
		List<OAuthOutcome> told = new ArrayList<>();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		URI page;
		String code;
		Completion completion;
		String answer;
		try {
			page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, told::add);
			assertEquals("Nothing is exchanged before the return.", List.of(), _authorization.tokenRequests());
			assertFalse(registry.isSignedIn(_anna, SERVER));

			code = _authorization.authorize(page);
			completion = completeOAuthSignIn(_anna, state(page), code, null, null);
			answer = call(_anna);
		} finally {
			log.deactivate();
		}

		assertEquals(mcpUrl(), parseForm(page.getRawQuery()).get("resource"));
		assertEquals(OAuthOutcome.SIGNED_IN, completion.outcome());
		assertEquals("The card is answered once.", List.of(OAuthOutcome.SIGNED_IN), told);
		List<Map<String, String>> exchanges = _authorization.tokenRequests();
		assertEquals(1, exchanges.size());
		String verifier = exchanges.get(0).get("code_verifier");

		Issued issued = _authorization.issued(0);
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertEquals(SignInMethod.OAUTH, ServiceSignInService.getInstance().getSignIn(_anna, SERVER, null).getMethod());
		Stored stored = stored(_anna, registry.getService(SERVER));
		assertEquals(issued.access(), stored.access());
		assertEquals(issued.refresh(), stored.refresh());
		assertEquals(ANSWERED, answer);
		assertEquals(List.of(bearer(issued.access())), calls());

		String message = text(completion);
		for (String secret : List.of(state(page), code, verifier, issued.access(), issued.refresh())) {
			assertNoSecret("message", message, secret);
			assertNoSecretLogged(log, secret);
		}
	}

	/** The configured additional parameters are in the address of the sign-in page. */
	public void testAdditionalParametersOfTheSignInPage() throws Exception {
		McpServerRegistry registry = startRegistry("<sign-in class='" + OAuthSignIn.class.getName() + "'"
			+ " client-id='" + CLIENT_ID + "' issuer='" + _authorization.issuer() + "'><authorization-parameters>"
			+ "<parameter name='access_type' value='offline'/><parameter name='prompt' value='consent'/>"
			+ "</authorization-parameters></sign-in>");

		Map<String, String> query = parseForm(signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null).getRawQuery());

		assertEquals("offline", query.get("access_type"));
		assertEquals("consent", query.get("prompt"));
		assertEquals(CLIENT_ID, query.get("client_id"));
	}

	/** A parameter that the sign-in sets itself cannot be configured. */
	public void testReservedParameterIsAConfigurationError() throws Exception {
		try {
			startRegistry("<sign-in class='" + OAuthSignIn.class.getName() + "' client-id='" + CLIENT_ID + "'>"
				+ "<authorization-parameters><parameter name='state' value='x'/></authorization-parameters></sign-in>");
			fail("The state is set by the sign-in.");
		} catch (RuntimeException | AssertionError ex) {
			assertTrue(SignInTestSupport.stackTrace(ex), SignInTestSupport.stackTrace(ex).contains("state"));
		}
	}

	/**
	 * A sign-in with a client authentication but without a client ID is not set up: the server is
	 * left out without an error, no agent gets a tool or a placeholder of it, and no person is
	 * offered the sign-in. Its name stays known, for the access rights that name it.
	 */
	public void testSignInWithoutClientIdIsNotSetUp() throws Exception {
		McpServerRegistry registry = startRegistry("<sign-in class='" + OAuthSignIn.class.getName() + "' client-id=''"
			+ " issuer='" + _authorization.issuer() + "'><client-authentication class='"
			+ ClientSecretAuthentication.class.getName() + "'><secret name='no_such_secret'/></client-authentication>"
			+ "</sign-in>");

		assertFalse(registry.isSetUp(SERVER));
		assertFalse("Agents cannot use the server.", registry.getServerNames().contains(SERVER));
		assertTrue("The name stays known.", registry.getConfiguredServerNames().contains(SERVER));
		assertFalse(registry.isUserContext(SERVER));
		assertFalse(registry.isPlaceholder(SERVER));
		assertNull("No person is offered the sign-in.", signIns().getService(SERVER));
	}

	/**
	 * Without any configuration but the address, the application asks the server which sign-in it
	 * expects. The server names its authorization server and its scopes (RFC 9728), and the
	 * application registers itself there as client (RFC 7591), once for all persons. The tokens
	 * keep the client they were issued to.
	 */
	public void testSignInFindsTheAuthorizationServerAndRegistersTheApplication() throws Exception {
		_announceResource = true;
		_authorization.enableRegistration();
		McpServerRegistry registry = startRegistry("<sign-in/>");

		assertEquals(SignInMethod.OAUTH, ServiceSignInService.getSignInMethod(registry.getService(SERVER)));
		URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
		Map<String, String> login = parseForm(page.getRawQuery());
		assertEquals(FakeAuthorizationServer.registeredClientId(1), login.get("client_id"));
		assertEquals("read write", login.get("scope"));
		assertEquals(OAuthOutcome.SIGNED_IN,
			completeOAuthSignIn(_anna, state(page), _authorization.authorize(page), null, null).outcome());

		assertEquals(_authorization.issuer(), storedTokens(_anna).issuer());
		assertEquals(FakeAuthorizationServer.registeredClientId(1), storedTokens(_anna).clientId());
		assertEquals(ANSWERED, call(_anna));

		signIn(_bob);
		assertEquals("The application registers once.", 1, _authorization.registrations().size());
	}

	/**
	 * At an authorization server that accepts client metadata documents, the address of the
	 * document of the application is its client ID, and the application registers nowhere. The
	 * document names the callback as only redirect URI and is served without a session.
	 */
	public void testApplicationNamesItselfWithItsClientDocument() throws Exception {
		_announceResource = true;
		_authorization.acceptClientDocuments();
		_authorization.enableRegistration();
		String configured = "https://public.example.com";
		String previous = System.getProperty(HOST_VARIABLE);
		System.setProperty(HOST_VARIABLE, configured);
		AliasManager.getInstance().reload();
		URI page;
		String context;
		McpServerRegistry registry;
		try {
			registry = startRegistry("<sign-in/>");
			page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
			context = StringServices.nonNull(AliasManager.getInstance().getAlias(AliasManager.APP_CONTEXT));
		} finally {
			if (previous == null) {
				System.clearProperty(HOST_VARIABLE);
			} else {
				System.setProperty(HOST_VARIABLE, previous);
			}
			AliasManager.getInstance().reload();
		}

		assertEquals(configured + context + ServiceSignInServlet.CLIENT_PATH, parseForm(page.getRawQuery()).get("client_id"));
		assertEquals(List.of(), _authorization.registrations());

		Page document = callback("http://localhost/service-sign-in/client", null);
		assertEquals(HttpServletResponse.SC_OK, document._status);
		Map<String, Object> json = JSONObjectUtils.parse(document._body.toString());
		assertTrue(((String) json.get("client_id")).endsWith(ServiceSignInServlet.CLIENT_PATH));
		assertEquals(1, ((List<?>) json.get("redirect_uris")).size());
		assertTrue(((String) ((List<?>) json.get("redirect_uris")).get(0)).endsWith(ServiceSignInServlet.CALLBACK_PATH));
		assertEquals("none", json.get("token_endpoint_auth_method"));
	}

	/**
	 * A server that names no authorization server takes a token, with the hint of the
	 * configuration. A sign-in configured for OAuth there asks for the issuer.
	 */
	public void testServerWithoutAuthorizationServerTakesAToken() throws Exception {
		McpServerRegistry registry = startRegistry("<sign-in><hint><en>Create a token.</en></hint></sign-in>");

		assertEquals(SignInMethod.TOKEN, ServiceSignInService.getSignInMethod(registry.getService(SERVER)));
		assertNotNull(ServiceSignInService.getHint(registry.getService(SERVER)));
		registry.shutDown();
		_registry = null;

		registry = startRegistry("<sign-in class='" + OAuthSignIn.class.getName() + "'/>");
		try {
			signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
			fail("Without an authorization server there is no OAuth sign-in.");
		} catch (I18NRuntimeException ex) {
			assertEquals(com.top_logic.service.signin.I18NConstants.ERROR_NO_AUTHORIZATION_SERVER__SERVICE, ex.getErrorKey().plain());
		}
	}

	/** The hint is shown for a sign-in with OAuth as well, also when it is given in one language only. */
	public void testHintOfADetectedOAuthSignIn() throws Exception {
		_announceResource = true;
		McpServerRegistry registry = startRegistry("<sign-in><hint><de>Mit dem Konto der Firma.</de></hint></sign-in>");

		assertEquals(SignInMethod.OAUTH, ServiceSignInService.getSignInMethod(registry.getService(SERVER)));
		ResKey hint = ServiceSignInService.getHint(registry.getService(SERVER));
		assertNotNull(hint);
		assertEquals("Mit dem Konto der Firma.", Resources.getInstance(Locale.GERMAN).getString(hint));
	}

	/**
	 * A server that answers without sign-in takes none, also without a sign-in in the
	 * configuration: the agent of each person uses it at once, and no request carries a token.
	 */
	public void testServerThatAnswersWithoutSignInTakesNone() throws Exception {
		_open = true;
		McpServerRegistry registry = startRegistry("");

		assertTrue(registry.isUserContext(SERVER));
		assertNull(ServiceSignInService.getSignInMethod(registry.getService(SERVER)));
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertFalse(registry.needsPlaceholder(SERVER, registry.getTools(_anna, SERVER)));
		assertEquals(ANSWERED, call(_anna));
		assertEquals(Collections.singletonList(null), calls());
	}

	/**
	 * An authorization server at which the application cannot register itself makes the sign-in
	 * ask for a configured client ID.
	 */
	public void testWithoutAClientTheSignInAsksForAClientId() throws Exception {
		_announceResource = true;
		McpServerRegistry registry = startRegistry("<sign-in/>");
		try {
			signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
			fail("Without a client there is no sign-in.");
		} catch (I18NRuntimeException ex) {
			assertEquals(com.top_logic.service.signin.I18NConstants.ERROR_NO_OAUTH_CLIENT__SERVICE_ISSUER, ex.getErrorKey().plain());
		}
	}

	/**
	 * Behind a reverse proxy the application does not see the address the browser uses. A
	 * configured public address of the application (variable <code>tl_host</code>) therefore
	 * decides the address the service sends the browser back to.
	 */
	public void testRedirectUsesTheConfiguredAddressOfTheApplication() throws Exception {
		String configured = "https://public.example.com";
		String previous = System.getProperty(HOST_VARIABLE);
		System.setProperty(HOST_VARIABLE, configured);
		AliasManager.getInstance().reload();
		try {
			McpServerRegistry registry = startRegistry();
			URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);

			String context = StringServices.nonNull(AliasManager.getInstance().getAlias(AliasManager.APP_CONTEXT));
			assertEquals(configured + context + ServiceSignInServlet.CALLBACK_PATH,
				parseForm(page.getRawQuery()).get("redirect_uri"));
		} finally {
			if (previous == null) {
				System.clearProperty(HOST_VARIABLE);
			} else {
				System.setProperty(HOST_VARIABLE, previous);
			}
			AliasManager.getInstance().reload();
		}
	}

	/**
	 * The return completes only the login of the person logged in to the session, and only once.
	 * A return with the state of another person, a used state, and an unknown state store nothing
	 * and exchange no code.
	 */
	public void testReturnCountsOnceAndOnlyForThePersonWhoStarted() throws Exception {
		McpServerRegistry registry = startRegistry();
		URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
		String code = _authorization.authorize(page);

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			assertEquals(OAuthOutcome.OTHER_ACCOUNT,
				completeOAuthSignIn(_bob, state(page), code, null, null).outcome());
			assertEquals("The state counts once, whoever returns with it.", OAuthOutcome.UNKNOWN,
				completeOAuthSignIn(_anna, state(page), code, null, null).outcome());
			assertEquals(OAuthOutcome.UNKNOWN,
				completeOAuthSignIn(_anna, "state-" + UUID.randomUUID(), code, null, null).outcome());
			assertEquals(OAuthOutcome.UNKNOWN, completeOAuthSignIn(_anna, null, code, null, null).outcome());
		} finally {
			log.deactivate();
		}

		assertEquals(List.of(), _authorization.tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertFalse(registry.isSignedIn(_bob, SERVER));
		assertNoSecretLogged(log, state(page));
		assertNoSecretLogged(log, code);
	}

	/**
	 * The return hands the issuer of the response to the check of RFC 9207: a response of another
	 * issuer is refused before the code is exchanged, and nothing is stored; a response of the
	 * issuer of the server signs in. The rules of the check are those of the OAuth client, which
	 * <code>TestAuthorizationCodeLogin</code> checks.
	 */
	public void testResponseOfAnotherIssuerIsRefused() throws Exception {
		_authorization.announceIssuer();
		McpServerRegistry registry = startRegistry();

		URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
		String code = _authorization.authorize(page);
		Completion other =
			completeOAuthSignIn(_anna, state(page), code, "https://evil.example.com/realm", null);
		assertEquals(OAuthOutcome.FAILED, other.outcome());
		assertNoSecret("message", text(other), code);
		assertEquals(List.of(), _authorization.tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));

		URI own = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
		assertEquals(OAuthOutcome.SIGNED_IN, completeOAuthSignIn(_anna, state(own), _authorization.authorize(own), _authorization.issuer(), null)
			.outcome());
	}

	/**
	 * A person who refuses at the page of the service: nothing is exchanged or stored, and the run
	 * is told, so that its card does not wait on.
	 */
	public void testRefusalAtTheServiceStoresNothing() throws Exception {
		McpServerRegistry registry = startRegistry();
		List<OAuthOutcome> told = new ArrayList<>();
		URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, told::add);

		Completion completion = completeOAuthSignIn(_anna, state(page), null, null, "access_denied");

		assertEquals(OAuthOutcome.CANCELLED, completion.outcome());
		assertEquals(List.of(OAuthOutcome.CANCELLED), told);
		assertEquals(List.of(), _authorization.tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));
	}

	/**
	 * Tokens that cannot be stored after the exchange of the code end the sign-in as failed: the page
	 * of the return tells the person, the run is not told of a sign-in, and no message or log line
	 * holds the code.
	 */
	public void testFailedStoreAfterTheExchangeIsAFailedSignIn() throws Exception {
		McpServerRegistry registry = startRegistry();
		URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, response -> fail("The card waits on, not " + response + "."));
		String code = _authorization.authorize(page);

		String key = System.getProperty(KEY_SECRET);
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		Completion completion;
		try {
			System.clearProperty(KEY_SECRET);
			completion = completeOAuthSignIn(_anna, state(page), code, null, null);
		} finally {
			System.setProperty(KEY_SECRET, key);
			log.deactivate();
		}

		assertEquals(OAuthOutcome.FAILED, completion.outcome());
		assertEquals("The code was exchanged.", 1, _authorization.tokenRequests().size());
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertNoSecret("message", text(completion), code);
		assertNoSecretLogged(log, code);
		assertNoSecretLogged(log, _authorization.issued(0).access());
		assertNoSecretLogged(log, _authorization.issued(0).refresh());
	}

	/** A code the authorization server refuses stores nothing, and the failure does not name it. */
	public void testRefusedCodeStoresNothingAndNamesNoSecret() throws Exception {
		McpServerRegistry registry = startRegistry();
		URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, response -> fail("The card waits on, not " + response + "."));
		String forged = "code-" + UUID.randomUUID();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		Completion completion;
		try {
			completion = completeOAuthSignIn(_anna, state(page), forged, null, null);
		} finally {
			log.deactivate();
		}

		assertEquals(OAuthOutcome.FAILED, completion.outcome());
		assertEquals(1, _authorization.tokenRequests().size());
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertNoSecret("message", text(completion), forged);
		assertNoSecretLogged(log, forged);
		assertNoSecretLogged(log, state(page));
	}

	/**
	 * An access token that is about to expire is renewed before the request, with the address of
	 * the MCP server as resource. The new refresh token the authorization server issued replaces the
	 * old one, which it no longer accepts.
	 */
	public void testDueTokenIsRenewedAndTheNewRefreshTokenStored() throws Exception {
		_authorization.setLifetime(1);
		McpServerRegistry registry = startRegistry();
		signIn(_anna);
		_authorization.setLifetime(3600);
		// Half of the lifetime of one second is the margin: the token is due after half a second.
		Thread.sleep(700);

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			assertEquals(ANSWERED, call(_anna));
			assertEquals(ANSWERED, call(_anna));
		} finally {
			log.deactivate();
		}

		List<Map<String, String>> refreshes = _authorization.refreshRequests();
		assertEquals("One renewal, for the due token only.", 1, refreshes.size());
		assertEquals(_authorization.issued(0).refresh(), refreshes.get(0).get("refresh_token"));
		assertEquals(mcpUrl(), refreshes.get(0).get("resource"));
		Stored stored = storedTokens(_anna);
		assertEquals(_authorization.issued(1).access(), stored.access());
		assertEquals("The new refresh token is stored.", _authorization.issued(1).refresh(), stored.refresh());
		assertEquals(List.of(bearer(_authorization.issued(1).access()), bearer(_authorization.issued(1).access())), calls());
		for (Issued issued : List.of(_authorization.issued(0), _authorization.issued(1))) {
			assertNoSecretLogged(log, issued.access());
			assertNoSecretLogged(log, issued.refresh());
		}
	}

	/**
	 * An access token the MCP server rejects (HTTP 401) is renewed, and the call is sent again with
	 * the new token. Calls of the person that meet the rejection at the same time share one renewal:
	 * the authorization server accepts each refresh token only once.
	 */
	public void testRejectedTokenIsRenewedOnceForAllCalls() throws Exception {
		_authorization.setLifetime(0);
		McpServerRegistry registry = startRegistry();
		signIn(_anna);
		assertEquals(ANSWERED, call(_anna));
		assertEquals("A token without a lifetime is not due at once.", List.of(), _authorization.refreshRequests());

		_authorization.revokeAccess(_authorization.issued(0));
		_authorization.holdRefresh();
		List<Object> answers = Collections.synchronizedList(new ArrayList<>());
		List<Thread> callers = new ArrayList<>();
		for (int n = 0; n < 2; n++) {
			Thread caller = new Thread(() -> {
				try {
					answers.add(call(_anna));
				} catch (RuntimeException ex) {
					answers.add(ex);
				}
			}, "caller-" + n);
			callers.add(caller);
			caller.start();
		}
		assertTrue("No renewal.", _authorization.awaitRefresh());
		// Time for the other call to meet the rejection while the renewal runs.
		Thread.sleep(300);
		_authorization.releaseRefresh();
		for (Thread caller : callers) {
			caller.join(TimeUnit.SECONDS.toMillis(10));
		}

		assertEquals(List.of(ANSWERED, ANSWERED), answers);
		assertEquals("One renewal for both calls.", 1, _authorization.refreshRequests().size());
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertEquals(_authorization.issued(1).refresh(), storedTokens(_anna).refresh());
	}

	/**
	 * The person signs in anew while a renewal waits for the authorization server: the new sign-in
	 * stays, the renewed tokens are not stored over it.
	 */
	public void testNewSignInDuringARenewalStays() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(_anna);
		assertEquals(ANSWERED, call(_anna));
		_authorization.revokeAccess(_authorization.issued(0));
		_authorization.holdRefresh();

		AtomicReference<Object> answer = new AtomicReference<>();
		Thread caller = callInBackground(_anna, answer);
		assertTrue("No renewal.", _authorization.awaitRefresh());
		signIn(_anna);
		_authorization.releaseRefresh();
		caller.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals("The call goes on with the new sign-in.", ANSWERED, answer.get());
		assertEquals(1, _authorization.refreshRequests().size());
		Stored stored = storedTokens(_anna);
		assertEquals("The new sign-in stays.", _authorization.issued(1).access(), stored.access());
		assertEquals(_authorization.issued(1).refresh(), stored.refresh());
		assertEquals(ANSWERED, call(_anna));
	}

	/**
	 * The authorization server refuses the old refresh token of a renewal after the person signed in
	 * anew: the new sign-in stays.
	 */
	public void testRefusedOldRefreshTokenKeepsANewSignIn() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(_anna);
		assertEquals(ANSWERED, call(_anna));
		_authorization.revokeAccess(_authorization.issued(0));
		_authorization.revokeRefresh(_authorization.issued(0));
		_authorization.holdRefresh();

		AtomicReference<Object> answer = new AtomicReference<>();
		Thread caller = callInBackground(_anna, answer);
		assertTrue("No renewal.", _authorization.awaitRefresh());
		signIn(_anna);
		_authorization.releaseRefresh();
		caller.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals("The call goes on with the new sign-in.", ANSWERED, answer.get());
		Stored stored = storedTokens(_anna);
		assertNotNull("The new sign-in stays.", stored);
		assertEquals(_authorization.issued(1).refresh(), stored.refresh());
		assertEquals(ANSWERED, call(_anna));
	}

	/**
	 * A call whose token the server rejects joins a renewal that started before, for an older
	 * token. That renewal keeps the token of the call, which a new sign-in stored meanwhile. The
	 * call then renews its rejected token and is answered.
	 */
	public void testJoinedRenewalDoesNotAnswerTheRejectedToken() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(_anna);
		assertEquals(ANSWERED, call(_anna));
		_authorization.revokeAccess(_authorization.issued(0));
		_authorization.holdRefresh();

		// Only the second call is checked here.
		Thread first = callInBackground(_anna, new AtomicReference<>());
		assertTrue("No renewal.", _authorization.awaitRefresh());
		signIn(_anna);
		_authorization.revokeAccess(_authorization.issued(1));
		AtomicReference<Object> answer = new AtomicReference<>();
		Thread second = new Thread(() -> {
			try {
				answer.set(call(_anna));
			} catch (RuntimeException ex) {
				answer.set(ex);
			}
		}, "second");
		second.start();
		// Time for the second call to meet the rejection and to join the renewal.
		Thread.sleep(500);
		_authorization.releaseRefresh();
		first.join(TimeUnit.SECONDS.toMillis(10));
		second.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals(ANSWERED, answer.get());
		assertEquals(_authorization.issued(3).access(), storedTokens(_anna).access());
	}

	/**
	 * A refresh token the authorization server no longer accepts (<code>invalid_grant</code>), e.g.
	 * because the person revoked the access at the service, removes the sign-in, and the person is
	 * asked to sign in again with OAuth.
	 */
	public void testRevokedRefreshTokenAsksForANewSignIn() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(_anna);
		assertEquals(ANSWERED, call(_anna));
		_authorization.revokeAccess(_authorization.issued(0));
		_authorization.revokeRefresh(_authorization.issued(0));
		UserInteractionStore store = new UserInteractionStore();
		List<UserInteractionRequest> cards = Collections.synchronizedList(new ArrayList<>());
		List<Boolean> signedInWhenAsked = Collections.synchronizedList(new ArrayList<>());

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		ToolResult result;
		try {
			result = executeAnswering(_anna, store, tool(registry), chat(new CancellationToken()), card -> {
				cards.add(card);
				signedInWhenAsked.add(registry.isSignedIn(_anna, SERVER));
				store.end(card.getId(), InteractionAnswer.cancelled(), null);
			});
		} finally {
			log.deactivate();
		}

		assertTrue(result.failed());
		assertEquals(1, cards.size());
		SignInRequest signIn = cards.get(0).getSignIn();
		assertEquals(SERVER, signIn.service());
		assertEquals(SignInRequest.METHOD_OAUTH, signIn.method());
		assertEquals("The sign-in is removed before the person is asked.", List.of(false), signedInWhenAsked);
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertEquals(1, _authorization.refreshRequests().size());
		assertNoSecret("tool result", result.text(), _authorization.issued(0).access());
		assertNoSecret("tool result", result.text(), _authorization.issued(0).refresh());
		assertNoSecretLogged(log, _authorization.issued(0).access());
		assertNoSecretLogged(log, _authorization.issued(0).refresh());
	}

	/**
	 * The return of the browser completes the sign-in only in the session of the person who
	 * started it. The page of another person's session says so and closes nothing; the page of the
	 * person closes its window. No page holds the state or the code, and no cache keeps one.
	 */
	public void testCallbackCompletesOnlyInTheSessionOfThePerson() throws Exception {
		McpServerRegistry registry = startRegistry();
		URI page = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
		String code = _authorization.authorize(page);
		String callback = "http://localhost" + ServiceSignInServlet.CALLBACK_PATH + "?state=" + state(page) + "&code="
			+ code;

		Page other = callback(callback, _bob);
		assertEquals(HttpServletResponse.SC_FORBIDDEN, other._status);
		assertFalse(other._body.toString(), other._body.toString().contains("<script>"));
		assertEquals(List.of(), _authorization.tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertFalse(registry.isSignedIn(_bob, SERVER));

		URI again = signIns().startOAuthSignIn(_anna, SERVER, SignInAccount.NONE, null);
		String code2 = _authorization.authorize(again);
		Page own = callback(
			"http://localhost" + ServiceSignInServlet.CALLBACK_PATH + "?state=" + state(again) + "&code=" + code2, _anna);
		assertEquals(HttpServletResponse.SC_OK, own._status);
		assertTrue(own._body.toString(), own._body.toString().contains("<script>window.close();</script>"));
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertEquals("no-store", own._headers.get("Cache-Control"));
		assertEquals("no-referrer", own._headers.get("Referrer-Policy"));
		assertTrue(own._headers.get("Content-Security-Policy").startsWith("default-src 'none'"));
		for (Page answer : List.of(other, own)) {
			for (String secret : List.of(state(page), code, state(again), code2)) {
				assertNoSecret("page", answer._body.toString(), secret);
			}
		}

		Page nobody = callback(callback, null);
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, nobody._status);
		Page elsewhere = callback("http://localhost/service-sign-in/other", _anna);
		assertEquals(HttpServletResponse.SC_NOT_FOUND, elsewhere._status);
	}

	/** Signs the given person in, as the browser and the page of the service do. */
	private void signIn(Person person) {
		URI page = signIns().startOAuthSignIn(person, SERVER, SignInAccount.NONE, null);
		assertEquals(OAuthOutcome.SIGNED_IN,
			completeOAuthSignIn(person, state(page), _authorization.authorize(page), null, null).outcome());
	}

	/**
	 * Calls the tool of the given person on a thread of its own.
	 *
	 * @param answer
	 *        Receives the answer of the call, or its failure.
	 */
	private Thread callInBackground(Person person, AtomicReference<Object> answer) {
		Thread caller = new Thread(() -> {
			try {
				answer.set(call(person));
			} catch (RuntimeException ex) {
				answer.set(ex);
			}
		}, "caller");
		caller.start();
		return caller;
	}

	private static ServiceSignInService signIns() {
		return ServiceSignInService.getInstance();
	}

	private static String state(URI page) {
		return parseForm(page.getRawQuery()).get("state");
	}

	/** The return of the browser to the given address, in a session logged in as the given person. */
	private Page callback(String url, Person person) throws Exception {
		Page page = new Page();
		HttpServletRequest request =
			_runner.newClient().newInvocation(new GetMethodWebRequest(url)).getRequest();
		if (person != null) {
			ThreadContext.withoutSecurityChecks(() -> {
				SessionService.getInstance().loginUser(request, page.asResponse(), person);
			});
		}
		new Probe().get(request, page.asResponse());
		return page;
	}

	private static String text(Completion completion) {
		return Resources.getInstance().getString(completion.message());
	}

	private static McpTool tool(McpServerRegistry registry) {
		return new McpTool(SERVER, "tool", "Answers.", "{}", registry, new ServiceSignInPrompt(() -> LONG_WAIT),
			new McpElicitationPrompt(() -> LONG_WAIT));
	}

	private String call(Person person) {
		McpSchema.CallToolResult result = _registry.callTool(person, SERVER, "tool", Map.of());
		return ((McpSchema.TextContent) result.content().get(0)).text();
	}

	private List<String> calls() {
		synchronized (_calls) {
			return new ArrayList<>(_calls);
		}
	}

	private McpServerRegistry startRegistry() throws ConfigurationException {
		return startRegistry("<sign-in class='" + OAuthSignIn.class.getName() + "' description='The test server.'"
			+ " client-id='" + CLIENT_ID + "' issuer='" + _authorization.issuer() + "' scope='read write'/>");
	}

	/**
	 * Starts a registry with the server of the test, signed in at as the given XML of the sign-in
	 * says. The transport is the default one.
	 */
	private McpServerRegistry startRegistry(String signIn) throws ConfigurationException {
		String xml = "<registry xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.Config.class.getName() + "'"
			+ " class='" + McpServerRegistry.class.getName() + "'>"
			+ "<servers><server name='" + SERVER + "'>"
			+ "<transport url='" + mcpUrl() + "'>" + signIn
			+ "</transport></server></servers></registry>";
		McpServerRegistry.Config<?> config =
			(McpServerRegistry.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(xml));
		McpServerRegistry registry = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		registry.startUp();
		_registry = registry;
		return registry;
	}

	private String mcpUrl() {
		return _server.baseUrl() + MCP_PATH;
	}

	/**
	 * The tokens of the sign-in of the given person, as the last commit left them.
	 *
	 * <p>
	 * The renewal commits in a thread of its own, after the view of this thread was taken.
	 * </p>
	 */
	private Stored storedTokens(Person person) throws Exception {
		HistoryUtils.updateSessionRevision();
		return stored(person, _registry.getService(SERVER));
	}

	private String resourceMetadataUrl() {
		return _server.baseUrl() + McpAuthorizationDiscovery.WELL_KNOWN + MCP_PATH;
	}

	/** The metadata of the MCP server as protected resource, while it announces them. */
	private void handleResourceMetadata(HttpExchange exchange) throws IOException {
		if (!_announceResource) {
			FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_NOT_FOUND, null);
			return;
		}
		FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_OK, "{\"resource\":\"" + mcpUrl() + "\","
			+ "\"authorization_servers\":[\"" + _authorization.issuer() + "\"],"
			+ "\"scopes_supported\":[\"read\",\"write\"]}");
	}

	/** The MCP server: answers a request only with an access token the authorization server issued. */
	private void handleMcp(HttpExchange exchange) throws IOException {
		McpRequest request = FakeMcpServer.read(exchange);
		if (!_open && !_authorization.accepts(request.authorization())) {
			exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer error=\"invalid_token\""
				+ (_announceResource ? ", resource_metadata=\"" + resourceMetadataUrl() + "\"" : ""));
			FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_UNAUTHORIZED, null);
			return;
		}
		if (!request.post()) {
			// The stream of server messages (GET) and the end of a session (DELETE): not offered.
			FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_BAD_METHOD, null);
			return;
		}
		if (request.method() == null || request.id() == null) {
			FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
			return;
		}
		switch (request.method()) {
			case "initialize":
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_OK, FakeMcpServer.initializeResult(request, false));
				return;
			case "tools/list":
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_OK, FakeMcpServer.result(request.id(),
					"{\"tools\":[" + FakeMcpServer.tool("tool", "Answers.") + "]}"));
				return;
			case "tools/call":
				synchronized (_calls) {
					_calls.add(request.authorization());
				}
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_OK,
					FakeMcpServer.result(request.id(), FakeMcpServer.textResult(ANSWERED)));
				return;
			default:
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
		}
	}

	private Person newPerson(String name) {
		Person person = TestPerson.createPerson("mcp-oauth-" + name + "-" + UUID.randomUUID());
		_persons.add(person);
		return person;
	}

	/** The servlet, its dispatch exposed to the test. */
	static final class Probe extends ServiceSignInServlet {

		void get(HttpServletRequest request, HttpServletResponse response) throws IOException {
			doGet(request, response);
		}
	}

	/** Records the page the servlet answered. */
	static final class Page {

		int _status = HttpServletResponse.SC_OK;

		final Map<String, String> _headers = new HashMap<>();

		final StringWriter _body = new StringWriter();

		private HttpServletResponse _view;

		HttpServletResponse asResponse() {
			if (_view == null) {
				_view = (HttpServletResponse) Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(),
					new Class<?>[] { HttpServletResponse.class }, (proxy, method, args) -> {
						switch (method.getName()) {
							case "sendError":
							case "setStatus":
								_status = ((Integer) args[0]).intValue();
								return null;
							case "setHeader":
								_headers.put((String) args[0], (String) args[1]);
								return null;
							case "getHeaders":
								String value = _headers.get(args[0]);
								return value == null ? List.of() : List.of(value);
							case "getWriter":
								return new PrintWriter(_body, true);
							default:
								return null;
						}
					});
			}
			return _view;
		}
	}

	/**
	 * Creates the test suite: the sign-ins need persons, their model and the login of a session.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestMcpOAuthSignIn.class);
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE,
			SecretStoreService.Module.INSTANCE, SessionService.Module.INSTANCE, Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
