/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import static com.top_logic.ai.core.mcp.TestMcpUserContext.KEY_SECRET;
import static com.top_logic.ai.core.mcp.TestMcpUserContext.assertNoSecret;
import static com.top_logic.ai.core.mcp.TestMcpUserContext.assertNoSecretLogged;
import static com.top_logic.ai.core.mcp.TestMcpUserContext.chat;
import static com.top_logic.ai.core.mcp.TestMcpUserContext.execute;
import static com.top_logic.ai.core.mcp.TestMcpUserContext.executeAnswering;
import static com.top_logic.ai.core.mcp.TestMcpUserContext.newKey;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.mcp.McpServerRegistry.OAuthCompletion;
import com.top_logic.ai.core.mcp.McpServerRegistry.OAuthOutcome;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * Tests the sign-in of a person at an MCP server with OAuth: the authorization code grant with
 * PKCE, the return of the browser, and the renewal of the access token.
 *
 * <p>
 * A local HTTP server plays both the authorization server of the service and the MCP server. The
 * authorization server publishes its metadata (RFC 8414), issues a code for each authorization
 * the test makes in place of the browser, checks the PKCE verifier of the code exchange, and
 * replaces the refresh token on each renewal. The MCP server answers only a request with an
 * access token the authorization server issued and the test did not revoke.
 * </p>
 */
public class TestMcpOAuthSignIn extends BasicTestCase {

	/** The name of the MCP server in the registry of a test. */
	private static final String SERVER = "test";

	private static final String REALM_PATH = "/realm";

	private static final String AUTHORIZE_PATH = "/authorize";

	private static final String TOKEN_PATH = "/token";

	private static final String MCP_PATH = "/mcp";

	private static final String CLIENT_ID = "tl-app";

	/** The variable of the configured public address of the application, see {@link AliasManager#HOST}. */
	private static final String HOST_VARIABLE = "tl_host";

	/** The answer of the tool of the MCP server. */
	private static final String ANSWERED = "answered";

	/** How long a run waits for a sign-in. */
	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\"[^\"]*\"|\\d+)");

	private static final Pattern METHOD = Pattern.compile("\"method\"\\s*:\\s*\"([^\"]*)\"");

	private static final Pattern PROTOCOL_VERSION = Pattern.compile("\"protocolVersion\"\\s*:\\s*\"([^\"]*)\"");

	private static ServletRunner _runner;

	private final List<Person> _persons = new ArrayList<>();

	private ExecutorService _executor;

	private HttpServer _server;

	private McpServerRegistry _registry;

	private Person _anna;

	private Person _bob;

	/** Guards the state of the test server. */
	private final Object _lock = new Object();

	/** The codes the authorization server issued and that were not exchanged yet. */
	private final Map<String, Authorization> _codes = new HashMap<>();

	/** The access tokens the MCP server accepts. */
	private final Set<String> _accessTokens = new HashSet<>();

	/** The refresh tokens the authorization server accepts. */
	private final Set<String> _refreshTokens = new HashSet<>();

	/** The tokens the authorization server issued, the oldest first. */
	private final List<Issued> _issued = new ArrayList<>();

	/** The forms of all token requests. */
	private final List<Map<String, String>> _tokenRequests = new ArrayList<>();

	/** The <code>Authorization</code> header of each <code>tools/call</code> the MCP server answered. */
	private final List<String> _calls = new ArrayList<>();

	/** The lifetime of the issued access tokens in seconds, <code>0</code> for none announced. */
	private int _lifetime;

	/** Whether the metadata announce the parameter <code>iss</code> of the response (RFC 9207). */
	private boolean _announceIssuer;

	/** Opens when the authorization server receives a refresh. */
	private volatile CountDownLatch _refreshReceived = new CountDownLatch(0);

	/** The authorization server holds its answer to a refresh back until this latch opens. */
	private volatile CountDownLatch _refreshAnswered = new CountDownLatch(0);

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_executor = Executors.newCachedThreadPool();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.setExecutor(_executor);
		_server.createContext("/.well-known/oauth-authorization-server" + REALM_PATH,
			exchange -> reply(exchange, HttpURLConnection.HTTP_OK, metadata()));
		_server.createContext(TOKEN_PATH, this::handleToken);
		_server.createContext(MCP_PATH, this::handleMcp);
		_server.start();
		_lifetime = 3600;
		_anna = newPerson("anna");
		_bob = newPerson("bob");
		if (_runner == null) {
			_runner = new ServletRunner();
			// Makes the path info of a request "/callback", as in the application.
			_runner.registerServlet("mcp-sign-in/*", McpSignInServlet.class.getName());
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_refreshAnswered.countDown();
		if (_registry != null) {
			_registry.shutDown();
		}
		_server.stop(0);
		_executor.shutdownNow();
		for (Person person : _persons) {
			if (person.tValid()) {
				TestPerson.deletePersonAndUser(person);
			}
		}
		System.clearProperty(KEY_SECRET);
		super.tearDown();
	}

	/**
	 * The page of the service gets a login with PKCE, a random state, the scope and the address of
	 * the MCP server as resource. The return of the browser exchanges the code with the verifier
	 * and stores the tokens; the calls of the person then carry the access token. No log line and
	 * no message holds the state, the code, the verifier or a token.
	 */
	public void testSignInStoresTheTokensOfTheCode() throws Exception {
		McpServerRegistry registry = startRegistry();
		List<String> told = new ArrayList<>();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		URI page;
		String code;
		OAuthCompletion completion;
		String answer;
		try {
			page = registry.startOAuthSignIn(_anna, SERVER, told::add);
			assertEquals("Nothing is exchanged before the return.", List.of(), tokenRequests());
			assertFalse(registry.isSignedIn(_anna, SERVER));

			code = authorize(page);
			completion = registry.completeOAuthSignIn(_anna, state(page), code, null, null);
			answer = call(_anna);
		} finally {
			log.deactivate();
		}

		Map<String, String> query = parseForm(page.getRawQuery());
		assertEquals(baseUrl() + AUTHORIZE_PATH, page.getScheme() + "://" + page.getRawAuthority() + page.getRawPath());
		assertEquals("code", query.get("response_type"));
		assertEquals(CLIENT_ID, query.get("client_id"));
		assertEquals("S256", query.get("code_challenge_method"));
		assertEquals("read write", query.get("scope"));
		assertEquals(mcpUrl(), query.get("resource"));
		assertTrue(query.get("redirect_uri"), query.get("redirect_uri").endsWith(McpSignInServlet.CALLBACK_PATH));
		assertTrue("The state must be random.", state(page).length() >= 32);

		assertEquals(OAuthOutcome.SIGNED_IN, completion.outcome());
		assertEquals("The card is answered once.", List.of(UserInteractionRequest.SIGNED_IN), told);
		List<Map<String, String>> exchanges = tokenRequests();
		assertEquals(1, exchanges.size());
		Map<String, String> exchange = exchanges.get(0);
		assertEquals("authorization_code", exchange.get("grant_type"));
		assertEquals(code, exchange.get("code"));
		assertEquals(CLIENT_ID, exchange.get("client_id"));
		assertEquals(query.get("redirect_uri"), exchange.get("redirect_uri"));
		assertEquals(mcpUrl(), exchange.get("resource"));
		assertEquals("The verifier belongs to the challenge.", query.get("code_challenge"),
			s256(exchange.get("code_verifier")));

		Issued issued = issued(0);
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertEquals(McpSignInMethod.OAUTH, McpSignInService.getInstance().getSignIn(_anna, SERVER).getMethod());
		McpSignInTokens stored = McpSignInService.getInstance().tokens(_anna, target());
		assertEquals(issued.access(), stored.accessToken());
		assertEquals(issued.refresh(), stored.refreshToken());
		assertEquals(ANSWERED, answer);
		assertEquals(List.of(bearer(issued.access())), calls());

		String message = text(completion);
		for (String secret : List.of(state(page), code, exchange.get("code_verifier"), issued.access(),
			issued.refresh())) {
			assertNoSecret("message", message, secret);
			assertNoSecretLogged(log, secret);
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
			URI page = registry.startOAuthSignIn(_anna, SERVER, null);

			String context = StringServices.nonNull(AliasManager.getInstance().getAlias(AliasManager.APP_CONTEXT));
			assertEquals(configured + context + McpSignInServlet.CALLBACK_PATH,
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
		URI page = registry.startOAuthSignIn(_anna, SERVER, null);
		String code = authorize(page);

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			assertEquals(OAuthOutcome.OTHER_ACCOUNT,
				registry.completeOAuthSignIn(_bob, state(page), code, null, null).outcome());
			assertEquals("The state counts once, whoever returns with it.", OAuthOutcome.UNKNOWN,
				registry.completeOAuthSignIn(_anna, state(page), code, null, null).outcome());
			assertEquals(OAuthOutcome.UNKNOWN,
				registry.completeOAuthSignIn(_anna, "state-" + UUID.randomUUID(), code, null, null).outcome());
			assertEquals(OAuthOutcome.UNKNOWN, registry.completeOAuthSignIn(_anna, null, code, null, null).outcome());
		} finally {
			log.deactivate();
		}

		assertEquals(List.of(), tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertFalse(registry.isSignedIn(_bob, SERVER));
		assertNoSecretLogged(log, state(page));
		assertNoSecretLogged(log, code);
	}

	/**
	 * A response of another issuer, and one without the issuer although the metadata announce it,
	 * are refused before the code is exchanged (RFC 9207).
	 */
	public void testResponseOfAnotherIssuerIsRefused() throws Exception {
		synchronized (_lock) {
			_announceIssuer = true;
		}
		McpServerRegistry registry = startRegistry();

		URI page = registry.startOAuthSignIn(_anna, SERVER, null);
		String code = authorize(page);
		OAuthCompletion other =
			registry.completeOAuthSignIn(_anna, state(page), code, "https://evil.example.com" + REALM_PATH, null);
		assertEquals(OAuthOutcome.FAILED, other.outcome());
		assertNoSecret("message", text(other), code);

		URI second = registry.startOAuthSignIn(_anna, SERVER, null);
		assertEquals("The issuer is announced, so it must be there.", OAuthOutcome.FAILED,
			registry.completeOAuthSignIn(_anna, state(second), authorize(second), null, null).outcome());

		assertEquals(List.of(), tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));

		URI third = registry.startOAuthSignIn(_anna, SERVER, null);
		assertEquals(OAuthOutcome.SIGNED_IN,
			registry.completeOAuthSignIn(_anna, state(third), authorize(third), issuer(), null).outcome());
	}

	/**
	 * A person who refuses at the page of the service: nothing is exchanged or stored, and the run
	 * is told, so that its card does not wait on.
	 */
	public void testRefusalAtTheServiceStoresNothing() throws Exception {
		McpServerRegistry registry = startRegistry();
		List<String> told = new ArrayList<>();
		URI page = registry.startOAuthSignIn(_anna, SERVER, told::add);

		OAuthCompletion completion = registry.completeOAuthSignIn(_anna, state(page), null, null, "access_denied");

		assertEquals(OAuthOutcome.CANCELLED, completion.outcome());
		assertEquals(List.of(UserInteractionRequest.CANCELLED), told);
		assertEquals(List.of(), tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));
	}

	/**
	 * Tokens that cannot be stored after the exchange of the code end the sign-in as failed: the page
	 * of the return tells the person, the run is not told of a sign-in, and no message or log line
	 * holds the code.
	 */
	public void testFailedStoreAfterTheExchangeIsAFailedSignIn() throws Exception {
		McpServerRegistry registry = startRegistry();
		URI page = registry.startOAuthSignIn(_anna, SERVER, response -> fail("The card waits on, not " + response + "."));
		String code = authorize(page);

		String key = System.getProperty(KEY_SECRET);
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		OAuthCompletion completion;
		try {
			System.clearProperty(KEY_SECRET);
			completion = registry.completeOAuthSignIn(_anna, state(page), code, null, null);
		} finally {
			System.setProperty(KEY_SECRET, key);
			log.deactivate();
		}

		assertEquals(OAuthOutcome.FAILED, completion.outcome());
		assertEquals("The code was exchanged.", 1, tokenRequests().size());
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertNoSecret("message", text(completion), code);
		assertNoSecretLogged(log, code);
		assertNoSecretLogged(log, issued(0).access());
		assertNoSecretLogged(log, issued(0).refresh());
	}

	/** A code the authorization server refuses stores nothing, and the failure does not name it. */
	public void testRefusedCodeStoresNothingAndNamesNoSecret() throws Exception {
		McpServerRegistry registry = startRegistry();
		URI page = registry.startOAuthSignIn(_anna, SERVER, response -> fail("The card waits on, not " + response + "."));
		String forged = "code-" + UUID.randomUUID();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		OAuthCompletion completion;
		try {
			completion = registry.completeOAuthSignIn(_anna, state(page), forged, null, null);
		} finally {
			log.deactivate();
		}

		assertEquals(OAuthOutcome.FAILED, completion.outcome());
		assertEquals(1, tokenRequests().size());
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
		synchronized (_lock) {
			_lifetime = 1;
		}
		McpServerRegistry registry = startRegistry();
		signIn(registry, _anna);
		synchronized (_lock) {
			_lifetime = 3600;
		}
		// Half of the lifetime of one second is the margin: the token is due after half a second.
		Thread.sleep(700);

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			assertEquals(ANSWERED, call(_anna));
			assertEquals(ANSWERED, call(_anna));
		} finally {
			log.deactivate();
		}

		List<Map<String, String>> refreshes = refreshRequests();
		assertEquals("One renewal, for the due token only.", 1, refreshes.size());
		assertEquals(issued(0).refresh(), refreshes.get(0).get("refresh_token"));
		assertEquals(mcpUrl(), refreshes.get(0).get("resource"));
		McpSignInTokens stored = storedTokens(_anna);
		assertEquals(issued(1).access(), stored.accessToken());
		assertEquals("The new refresh token is stored.", issued(1).refresh(), stored.refreshToken());
		assertEquals(List.of(bearer(issued(1).access()), bearer(issued(1).access())), calls());
		for (Issued issued : List.of(issued(0), issued(1))) {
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
		synchronized (_lock) {
			// Without a lifetime the token counts as living the default lifetime of five minutes.
			_lifetime = 0;
		}
		McpServerRegistry registry = startRegistry();
		signIn(registry, _anna);
		assertEquals(ANSWERED, call(_anna));
		assertEquals("A token without a lifetime is not due at once.", List.of(), refreshRequests());

		revokeAccess(issued(0));
		_refreshReceived = new CountDownLatch(1);
		_refreshAnswered = new CountDownLatch(1);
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
		assertTrue("No renewal.", _refreshReceived.await(10, TimeUnit.SECONDS));
		// Time for the other call to meet the rejection while the renewal runs.
		Thread.sleep(300);
		_refreshAnswered.countDown();
		for (Thread caller : callers) {
			caller.join(TimeUnit.SECONDS.toMillis(10));
		}

		assertEquals(List.of(ANSWERED, ANSWERED), answers);
		assertEquals("One renewal for both calls.", 1, refreshRequests().size());
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertEquals(issued(1).refresh(), storedTokens(_anna).refreshToken());
	}

	/**
	 * The person signs in anew while a renewal waits for the authorization server: the new sign-in
	 * stays, the renewed tokens are not stored over it.
	 */
	public void testNewSignInDuringARenewalStays() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(registry, _anna);
		assertEquals(ANSWERED, call(_anna));
		revokeAccess(issued(0));
		_refreshReceived = new CountDownLatch(1);
		_refreshAnswered = new CountDownLatch(1);

		AtomicReference<Object> answer = new AtomicReference<>();
		Thread caller = callInBackground(_anna, answer);
		assertTrue("No renewal.", _refreshReceived.await(10, TimeUnit.SECONDS));
		signIn(registry, _anna);
		_refreshAnswered.countDown();
		caller.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals("The call goes on with the new sign-in.", ANSWERED, answer.get());
		assertEquals(1, refreshRequests().size());
		McpSignInTokens stored = storedTokens(_anna);
		assertEquals("The new sign-in stays.", issued(1).access(), stored.accessToken());
		assertEquals(issued(1).refresh(), stored.refreshToken());
		assertEquals(ANSWERED, call(_anna));
	}

	/**
	 * The authorization server refuses the old refresh token of a renewal after the person signed in
	 * anew: the new sign-in stays.
	 */
	public void testRefusedOldRefreshTokenKeepsANewSignIn() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(registry, _anna);
		assertEquals(ANSWERED, call(_anna));
		revokeAccess(issued(0));
		revokeRefresh(issued(0));
		_refreshReceived = new CountDownLatch(1);
		_refreshAnswered = new CountDownLatch(1);

		AtomicReference<Object> answer = new AtomicReference<>();
		Thread caller = callInBackground(_anna, answer);
		assertTrue("No renewal.", _refreshReceived.await(10, TimeUnit.SECONDS));
		signIn(registry, _anna);
		_refreshAnswered.countDown();
		caller.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals("The call goes on with the new sign-in.", ANSWERED, answer.get());
		McpSignInTokens stored = storedTokens(_anna);
		assertNotNull("The new sign-in stays.", stored);
		assertEquals(issued(1).refresh(), stored.refreshToken());
		assertEquals(ANSWERED, call(_anna));
	}

	/**
	 * A call whose token the server rejects joins a renewal that started before, for an older
	 * token. That renewal keeps the token of the call, which a new sign-in stored meanwhile. The
	 * call then renews its rejected token and is answered.
	 */
	public void testJoinedRenewalDoesNotAnswerTheRejectedToken() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(registry, _anna);
		assertEquals(ANSWERED, call(_anna));
		revokeAccess(issued(0));
		_refreshReceived = new CountDownLatch(1);
		_refreshAnswered = new CountDownLatch(1);

		// Only the second call is checked here.
		Thread first = callInBackground(_anna, new AtomicReference<>());
		assertTrue("No renewal.", _refreshReceived.await(10, TimeUnit.SECONDS));
		signIn(registry, _anna);
		revokeAccess(issued(1));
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
		_refreshAnswered.countDown();
		first.join(TimeUnit.SECONDS.toMillis(10));
		second.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals(ANSWERED, answer.get());
		assertEquals(issued(3).access(), storedTokens(_anna).accessToken());
	}

	/**
	 * A refresh token the authorization server no longer accepts (<code>invalid_grant</code>), e.g.
	 * because the person revoked the access at the service, removes the sign-in, and the person is
	 * asked to sign in again with OAuth.
	 */
	public void testRevokedRefreshTokenAsksForANewSignIn() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(registry, _anna);
		assertEquals(ANSWERED, call(_anna));
		revokeAccess(issued(0));
		revokeRefresh(issued(0));
		UserInteractionStore store = new UserInteractionStore();
		List<UserInteractionRequest> cards = Collections.synchronizedList(new ArrayList<>());
		List<Boolean> signedInWhenAsked = Collections.synchronizedList(new ArrayList<>());

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		ToolResult result;
		try {
			result = executeAnswering(_anna, store, tool(registry), chat(new CancellationToken()), card -> {
				cards.add(card);
				signedInWhenAsked.add(McpSignInService.getInstance().isSignedIn(_anna, SERVER));
				store.resolve(card.getId(), UserInteractionRequest.CANCELLED);
			});
		} finally {
			log.deactivate();
		}

		assertTrue(result.failed());
		assertEquals(1, cards.size());
		SignInRequest signIn = cards.get(0).getSignIn();
		assertEquals(SERVER, signIn.server());
		assertEquals(SignInRequest.METHOD_OAUTH, signIn.method());
		assertEquals("The sign-in is removed before the person is asked.", List.of(false), signedInWhenAsked);
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertEquals(1, refreshRequests().size());
		assertNoSecret("tool result", result.text(), issued(0).access());
		assertNoSecret("tool result", result.text(), issued(0).refresh());
		assertNoSecretLogged(log, issued(0).access());
		assertNoSecretLogged(log, issued(0).refresh());
	}

	/**
	 * A run nobody sees in a chat window gets no card when the refresh token is revoked: the call
	 * fails with the sentence that names where the person signs in.
	 */
	public void testRevokedRefreshTokenWithoutChatNamesWhereToSignIn() throws Exception {
		McpServerRegistry registry = startRegistry();
		signIn(registry, _anna);
		revokeAccess(issued(0));
		revokeRefresh(issued(0));
		String settings = TLContextManager.inPersonContext(_anna,
			() -> Resources.getInstance().getString(I18NConstants.SIGN_IN_PATH));
		ToolContext unattended = new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, new CancellationToken());
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = execute(_anna, store, tool(registry), unattended);

		assertTrue(result.failed());
		assertTrue(result.text(), result.text().contains(settings));
		assertEquals(List.of(), store.getPendingRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));
	}

	/**
	 * The return of the browser completes the sign-in only in the session of the person who
	 * started it. The page of another person's session says so and closes nothing; the page of the
	 * person closes its window. No page holds the state or the code, and no cache keeps one.
	 */
	public void testCallbackCompletesOnlyInTheSessionOfThePerson() throws Exception {
		McpServerRegistry registry = startRegistry();
		URI page = registry.startOAuthSignIn(_anna, SERVER, null);
		String code = authorize(page);
		String callback = "http://localhost" + McpSignInServlet.CALLBACK_PATH + "?state=" + state(page) + "&code="
			+ code;

		Page other = callback(registry, callback, _bob);
		assertEquals(HttpServletResponse.SC_FORBIDDEN, other._status);
		assertFalse(other._body.toString(), other._body.toString().contains("<script>"));
		assertEquals(List.of(), tokenRequests());
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertFalse(registry.isSignedIn(_bob, SERVER));

		URI again = registry.startOAuthSignIn(_anna, SERVER, null);
		String code2 = authorize(again);
		Page own = callback(registry,
			"http://localhost" + McpSignInServlet.CALLBACK_PATH + "?state=" + state(again) + "&code=" + code2, _anna);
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

		Page nobody = callback(registry, callback, null);
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, nobody._status);
		Page elsewhere = callback(registry, "http://localhost/mcp-sign-in/other", _anna);
		assertEquals(HttpServletResponse.SC_NOT_FOUND, elsewhere._status);
	}

	/** Signs the given person in, as the browser and the page of the service do. */
	private void signIn(McpServerRegistry registry, Person person) {
		URI page = registry.startOAuthSignIn(person, SERVER, null);
		assertEquals(OAuthOutcome.SIGNED_IN,
			registry.completeOAuthSignIn(person, state(page), authorize(page), null, null).outcome());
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

	/**
	 * Plays the page of the service: the person signs in and agrees, and the authorization server
	 * issues a code for the login of the given address.
	 */
	private String authorize(URI page) {
		Map<String, String> query = parseForm(page.getRawQuery());
		String code = "code-" + UUID.randomUUID();
		synchronized (_lock) {
			_codes.put(code, new Authorization(query.get("code_challenge"), query.get("redirect_uri")));
		}
		return code;
	}

	private static String state(URI page) {
		return parseForm(page.getRawQuery()).get("state");
	}

	/** The return of the browser to the given address, in a session logged in as the given person. */
	private Page callback(McpServerRegistry registry, String url, Person person) throws Exception {
		Page page = new Page();
		HttpServletRequest request =
			_runner.newClient().newInvocation(new GetMethodWebRequest(url)).getRequest();
		if (person != null) {
			ThreadContext.withoutSecurityChecks(() -> {
				SessionService.getInstance().loginUser(request, page.asResponse(), person);
			});
		}
		new Probe(registry).get(request, page.asResponse());
		return page;
	}

	private static String text(OAuthCompletion completion) {
		return Resources.getInstance().getString(completion.message());
	}

	private static McpTool tool(McpServerRegistry registry) {
		return new McpTool(SERVER, "tool", "Answers.", "{}", registry, new McpSignInPrompt(() -> LONG_WAIT));
	}

	private String call(Person person) {
		McpSchema.CallToolResult result = _registry.callTool(person, SERVER, "tool", Map.of());
		return ((McpSchema.TextContent) result.content().get(0)).text();
	}

	private void revokeAccess(Issued issued) {
		synchronized (_lock) {
			_accessTokens.remove(issued.access());
		}
	}

	private void revokeRefresh(Issued issued) {
		synchronized (_lock) {
			_refreshTokens.remove(issued.refresh());
		}
	}

	private Issued issued(int index) {
		synchronized (_lock) {
			return _issued.get(index);
		}
	}

	private List<Map<String, String>> tokenRequests() {
		synchronized (_lock) {
			return new ArrayList<>(_tokenRequests);
		}
	}

	private List<Map<String, String>> refreshRequests() {
		return tokenRequests().stream().filter(form -> "refresh_token".equals(form.get("grant_type"))).toList();
	}

	private List<String> calls() {
		synchronized (_lock) {
			return new ArrayList<>(_calls);
		}
	}

	private McpServerRegistry startRegistry() throws ConfigurationException {
		String xml = "<registry xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.Config.class.getName() + "'"
			+ " class='" + McpServerRegistry.class.getName() + "'>"
			+ "<servers><server name='" + SERVER + "'>"
			+ "<transport class='" + HttpMcpTransport.class.getName() + "' url='" + mcpUrl() + "'>"
			+ "<sign-in class='" + OAuthSignIn.class.getName() + "' description='The test server.'"
			+ " client-id='" + CLIENT_ID + "' issuer='" + issuer() + "' scope='read write'/>"
			+ "</transport></server></servers></registry>";
		McpServerRegistry.Config<?> config =
			(McpServerRegistry.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(xml));
		McpServerRegistry registry = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		registry.startUp();
		_registry = registry;
		return registry;
	}

	private String baseUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	private String issuer() {
		return baseUrl() + REALM_PATH;
	}

	private String mcpUrl() {
		return baseUrl() + MCP_PATH;
	}

	/**
	 * The tokens of the sign-in of the given person, as the last commit left them.
	 *
	 * <p>
	 * The renewal commits in a thread of its own, after the view of this thread was taken.
	 * </p>
	 */
	private McpSignInTokens storedTokens(Person person) throws Exception {
		HistoryUtils.updateSessionRevision();
		return McpSignInService.getInstance().tokens(person, target());
	}

	/** What the sign-ins at the server of the test are bound to. */
	private McpSignInTarget target() {
		return new McpSignInTarget(SERVER, mcpUrl(), issuer());
	}

	private String metadata() {
		boolean announceIssuer;
		synchronized (_lock) {
			announceIssuer = _announceIssuer;
		}
		return "{\"issuer\":\"" + issuer() + "\","
			+ "\"authorization_endpoint\":\"" + baseUrl() + AUTHORIZE_PATH + "\","
			+ "\"token_endpoint\":\"" + baseUrl() + TOKEN_PATH + "\","
			+ "\"response_types_supported\":[\"code\"],"
			+ "\"code_challenge_methods_supported\":[\"S256\"],"
			+ "\"authorization_response_iss_parameter_supported\":" + announceIssuer + "}";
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
			Authorization authorization;
			synchronized (_lock) {
				authorization = _codes.remove(form.get("code"));
			}
			if (authorization == null || !authorization.challenge().equals(s256(form.get("code_verifier")))
				|| !authorization.redirect().equals(form.get("redirect_uri"))) {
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

	/** The MCP server: answers a request only with an access token the authorization server issued. */
	private void handleMcp(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String authorization = exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION);
		boolean accepted;
		synchronized (_lock) {
			accepted = authorization != null && authorization.startsWith(CredentialProvider.BEARER + " ")
				&& _accessTokens.contains(authorization.substring(CredentialProvider.BEARER.length() + 1));
		}
		if (!accepted) {
			exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer error=\"invalid_token\"");
			reply(exchange, HttpURLConnection.HTTP_UNAUTHORIZED, null);
			return;
		}
		if (!"POST".equals(exchange.getRequestMethod())) {
			// The stream of server messages (GET) and the end of a session (DELETE): not offered.
			reply(exchange, HttpURLConnection.HTTP_BAD_METHOD, null);
			return;
		}
		Matcher method = METHOD.matcher(body);
		Matcher id = ID.matcher(body);
		if (!method.find() || !id.find()) {
			reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
			return;
		}
		switch (method.group(1)) {
			case "initialize": {
				Matcher version = PROTOCOL_VERSION.matcher(body);
				String protocolVersion = version.find() ? version.group(1) : "2025-06-18";
				reply(exchange, HttpURLConnection.HTTP_OK, result(id.group(1),
					"{\"protocolVersion\":\"" + protocolVersion + "\",\"capabilities\":{\"tools\":{}},"
						+ "\"serverInfo\":{\"name\":\"mock\",\"version\":\"1.0.0\"}}"));
				return;
			}
			case "tools/list":
				reply(exchange, HttpURLConnection.HTTP_OK, result(id.group(1),
					"{\"tools\":[{\"name\":\"tool\",\"description\":\"Answers.\","
						+ "\"inputSchema\":{\"type\":\"object\",\"properties\":{}}}]}"));
				return;
			case "tools/call":
				synchronized (_lock) {
					_calls.add(authorization);
				}
				reply(exchange, HttpURLConnection.HTTP_OK, result(id.group(1),
					"{\"content\":[{\"type\":\"text\",\"text\":\"" + ANSWERED + "\"}],\"isError\":false}"));
				return;
			default:
				reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
		}
	}

	private static String result(String id, String result) {
		return "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"result\":" + result + "}";
	}

	private static void reply(HttpExchange exchange, int status, String json) throws IOException {
		if (json == null) {
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
			return;
		}
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static Map<String, String> parseForm(String encoded) {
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

	private static String bearer(String token) {
		return CredentialProvider.BEARER + " " + token;
	}

	private Person newPerson(String name) {
		Person person = TestPerson.createPerson("mcp-oauth-" + name + "-" + UUID.randomUUID());
		_persons.add(person);
		return person;
	}

	/**
	 * A login whose code the authorization server issued.
	 *
	 * @param challenge
	 *        The PKCE challenge of the login.
	 * @param redirect
	 *        The redirect URI of the login.
	 */
	record Authorization(String challenge, String redirect) {
		// Pure data.
	}

	/**
	 * Tokens the authorization server issued.
	 */
	record Issued(String access, String refresh) {
		// Pure data.
	}

	/** The servlet with the registry of the test, its dispatch exposed to the test. */
	static final class Probe extends McpSignInServlet {

		private final McpServerRegistry _testRegistry;

		Probe(McpServerRegistry registry) {
			_testRegistry = registry;
		}

		@Override
		protected McpServerRegistry registry() {
			return _testRegistry;
		}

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
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, McpSignInService.Module.INSTANCE,
			SecretStoreService.Module.INSTANCE, SessionService.Module.INSTANCE, Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
