/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.KeyGenerator;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.SignInRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.mcp.McpServerRegistry.TokenCheck;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.HeaderCredentials;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * Tests the MCP servers in the context of the person: each person reaches such a server through a
 * connection and an MCP session of their own, whose requests carry the sign-in of this person and of
 * nobody else.
 *
 * <p>
 * A local HTTP server plays the MCP server. It starts a session for each accepted
 * <code>initialize</code>, lists tools that depend on the token of the request, answers a tool call
 * with the owner of the token, and records each request. A request without a token is the request
 * of nobody: the server either refuses it or lists its tools without sign-in.
 * </p>
 *
 * <p>
 * A tool call of a person without a usable sign-in asks the person in the chat window of the run.
 * The tests play that window: they wait for the card in the {@link UserInteractionStore} of the run
 * and answer it as the chat does.
 * </p>
 */
public class TestMcpUserContext extends BasicTestCase {

	/**
	 * Name of the secret holding the key of the sign-ins in the test configuration, delivered as
	 * system property by the environment store.
	 */
	static final String KEY_SECRET = "test_mcp_sign_in_key";

	/** The name of the MCP server in the registry of a test. */
	private static final String SERVER = "test";

	/** The owner of the requests without a token, when the server accepts them. */
	private static final String NOBODY = "anonymous";

	private static final String SIGN_IN = "<sign-in class='" + TokenSignIn.class.getName() + "'"
		+ " description='The test server.'/>";

	private static final String SESSION_HEADER = "Mcp-Session-Id";

	/** How long a run waits for a sign-in, where the test does not wait for the timeout. */
	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\"[^\"]*\"|\\d+)");

	private static final Pattern METHOD = Pattern.compile("\"method\"\\s*:\\s*\"([^\"]*)\"");

	private static final Pattern PROTOCOL_VERSION = Pattern.compile("\"protocolVersion\"\\s*:\\s*\"([^\"]*)\"");

	private final List<Person> _persons = new ArrayList<>();

	private ExecutorService _executor;

	private HttpServer _server;

	private McpServerRegistry _registry;

	private Person _anna;

	private Person _bob;

	private String _annaToken;

	private String _bobToken;

	/** Guards the state of the test server. */
	private final Object _lock = new Object();

	/** All requests the server received. */
	private final List<Request> _requests = new ArrayList<>();

	/** The owner of each <code>Authorization</code> header the server accepts. */
	private final Map<String, String> _owners = new HashMap<>();

	/** Whether the server refuses requests without a token (HTTP 401). */
	private boolean _anonymousRefused;

	/** The <code>Authorization</code> header that started each session. */
	private final Map<String, String> _sessionOwners = new HashMap<>();

	/** The sessions the server still knows. */
	private final Set<String> _liveSessions = new HashSet<>();

	/** The number of sessions the server started. */
	private int _sessionCount;

	/** Requests whose <code>Authorization</code> header is not the one that started their session. */
	private final List<String> _mixups = new ArrayList<>();

	/** The <code>Authorization</code> headers whose tool list has a second tool. */
	private final Set<String> _changedTools = new HashSet<>();

	/**
	 * The <code>Authorization</code> header whose next <code>tools/call</code> adds the second tool
	 * and says that the tools changed, <code>null</code> for none.
	 */
	private String _changeToolsOf;

	/**
	 * The permission the server says is missing when it refuses a <code>tools/call</code> (HTTP 403),
	 * <code>null</code> to answer the call.
	 */
	private String _forbiddenScope;

	/** Whether the server answers every request with an error (HTTP 503). */
	private boolean _unavailable;

	/** Opens when the server receives a <code>tools/call</code>. */
	private volatile CountDownLatch _callReceived = new CountDownLatch(0);

	/** The server holds its answer to a <code>tools/call</code> back until this latch opens. */
	private volatile CountDownLatch _callAnswered = new CountDownLatch(0);

	/** The server holds its answer to an <code>initialize</code> back until this latch opens. */
	private volatile CountDownLatch _initializeAnswered = new CountDownLatch(0);

	/** The timeout of a call to the server of the next registry in seconds, 0 for the default. */
	private int _toolTimeoutSeconds;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_executor = Executors.newCachedThreadPool();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.setExecutor(_executor);
		_server.createContext("/", this::handle);
		_server.start();

		_anna = newPerson("anna");
		_bob = newPerson("bob");
		_annaToken = newToken();
		_bobToken = newToken();
		_owners.put(bearer(_annaToken), "anna");
		_owners.put(bearer(_bobToken), "bob");
	}

	@Override
	protected void tearDown() throws Exception {
		_callAnswered.countDown();
		_initializeAnswered.countDown();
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
	 * The start connects to no server in the context of the person, and asks nobody whether a
	 * person is signed in.
	 */
	public void testNoConnectionAtStartup() throws Exception {
		McpServerRegistry registry = startRegistry(10, 300);

		assertEquals(List.of(), requests());
		assertTrue(registry.isUserContext(SERVER));
		assertFalse("No connection for all persons.", registry.isConnected(SERVER));
		assertTrue("Agents can use the server.", registry.getServerNames().contains(SERVER));
		assertEquals(McpSignInMethod.TOKEN, registry.getSignIn(SERVER).getMethod());
		assertFalse(registry.isSignedIn(_anna, SERVER));

		signIn(_anna, _annaToken);

		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertFalse(registry.isSignedIn(_bob, SERVER));
		assertFalse(registry.isSignedIn(null, SERVER));
		assertEquals(List.of(), requests());
	}

	/**
	 * Two persons call the server at the same time. Each request carries the token of its person,
	 * each person has one session, and each call is answered for its person.
	 */
	public void testConcurrentPersonsSendOnlyTheirOwnToken() throws Exception {
		signIn(_anna, _annaToken);
		signIn(_bob, _bobToken);
		startRegistry(10, 300);

		int rounds = 20;
		CyclicBarrier start = new CyclicBarrier(2);
		List<String> failures = Collections.synchronizedList(new ArrayList<>());
		Thread anna = caller(_anna, "anna", rounds, start, failures);
		Thread bob = caller(_bob, "bob", rounds, start, failures);
		anna.start();
		bob.start();
		anna.join(TimeUnit.SECONDS.toMillis(30));
		bob.join(TimeUnit.SECONDS.toMillis(30));

		assertEquals(List.of(), failures);
		assertNoMixups();
		assertEquals("One session for Anna.", 1, initializations(bearer(_annaToken)));
		assertEquals("One session for Bob.", 1, initializations(bearer(_bobToken)));
		Set<String> tokens = new HashSet<>(List.of(bearer(_annaToken), bearer(_bobToken)));
		for (Request request : requests()) {
			assertTrue("Request without the token of Anna or Bob: " + request.method(),
				tokens.contains(request.authorization()));
		}
	}

	/**
	 * The server forgets the session of Anna. The library starts a new session by itself, with no
	 * caller: its requests carry the token of Anna, and of nobody else.
	 */
	public void testNewSessionKeepsTheTokenOfThePerson() throws Exception {
		signIn(_anna, _annaToken);
		signIn(_bob, _bobToken);
		startRegistry(10, 300);
		assertEquals("anna", call(_anna));
		assertEquals("bob", call(_bob));

		int sessions;
		int before;
		synchronized (_lock) {
			sessions = _sessionCount;
			before = _requests.size();
			_liveSessions.remove(sessionOf(bearer(_annaToken)));
		}
		try {
			call(_anna);
		} catch (RuntimeException expected) {
			// The call that meets the forgotten session fails, and the library starts a new one.
		}
		// No call of the test until the library started the new session.
		waitUntil("The library starts no new session.", () -> sessionCount() > sessions);

		List<Request> after = requests().subList(before, requests().size());
		assertTrue(after.stream().anyMatch(request -> "initialize".equals(request.method())));
		for (Request request : after) {
			assertEquals("Request " + request.method() + " after the loss of the session of Anna.",
				bearer(_annaToken), request.authorization());
		}
		waitUntil("The new session is not ready.", () -> {
			try {
				return "anna".equals(call(_anna));
			} catch (RuntimeException ex) {
				return false;
			}
		});
		assertEquals("bob", call(_bob));
		assertNoMixups();
	}

	/**
	 * The server says that the tools of Anna changed. The library asks for the new list by itself,
	 * with the token of Anna. Bob never gets the tools of Anna.
	 */
	public void testChangedToolsAreListedWithTheTokenOfThePerson() throws Exception {
		signIn(_anna, _annaToken);
		signIn(_bob, _bobToken);
		startRegistry(10, 300);
		assertEquals(List.of("mcp__test__anna_tool"), toolNames(_anna));
		assertEquals(List.of("mcp__test__bob_tool"), toolNames(_bob));

		int before;
		synchronized (_lock) {
			_changeToolsOf = bearer(_annaToken);
			before = _requests.size();
		}
		assertEquals("anna", call(_anna));
		waitUntil("The tools of Anna are not refreshed.", () -> toolNames(_anna).size() == 2);

		assertEquals(List.of("mcp__test__anna_tool", "mcp__test__anna_second"), toolNames(_anna));
		List<Request> lists = requests().subList(before, requests().size()).stream()
			.filter(request -> "tools/list".equals(request.method()))
			.toList();
		assertFalse("The library asks for the new list.", lists.isEmpty());
		for (Request request : lists) {
			assertEquals(bearer(_annaToken), request.authorization());
		}
		assertEquals("Bob never gets the tools of Anna.", List.of("mcp__test__bob_tool"), toolNames(_bob));
		assertNoMixups();
	}

	/**
	 * When the pool is full, the connection that was not used for the longest time closes for a new
	 * one. Its person gets a new session with the next call.
	 */
	public void testFullPoolClosesTheLeastRecentlyUsedConnection() throws Exception {
		signIn(_anna, _annaToken);
		signIn(_bob, _bobToken);
		startRegistry(1, 300);

		assertEquals("anna", call(_anna));
		assertEquals("anna", call(_anna));
		assertEquals("bob", call(_bob));
		assertEquals("anna", call(_anna));

		assertEquals(2, initializations(bearer(_annaToken)));
		assertEquals(1, initializations(bearer(_bobToken)));
		assertNoMixups();
	}

	/** A connection in use never closes for a new one: when all are in use, the new one is refused. */
	public void testFullPoolRefusesWhenAllConnectionsAreInUse() throws Exception {
		signIn(_anna, _annaToken);
		signIn(_bob, _bobToken);
		McpServerRegistry registry = startRegistry(1, 300);
		_callReceived = new CountDownLatch(1);
		_callAnswered = new CountDownLatch(1);

		AtomicReference<Object> annaResult = new AtomicReference<>();
		Thread anna = new Thread(() -> {
			try {
				annaResult.set(call(_anna));
			} catch (RuntimeException ex) {
				annaResult.set(ex);
			}
		}, "anna");
		anna.start();
		assertTrue("The call of Anna does not reach the server.", _callReceived.await(10, TimeUnit.SECONDS));

		try {
			registry.callTool(_bob, SERVER, "bob_tool", Map.of());
			fail("All connections are in use.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_USER_CONNECTIONS_EXHAUSTED__MAX.fill(1), ex.getErrorKey());
		}
		_callAnswered.countDown();
		anna.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals("anna", annaResult.get());
		assertEquals(0, initializations(bearer(_bobToken)));
		assertEquals("Bob gets the connection once it is free.", "bob", call(_bob));
	}

	/**
	 * A new sign-in closes the connection of the person, but not under a call that uses it: the call
	 * ends with the answer of the server, and the next call starts a new session.
	 */
	public void testNewSignInDoesNotCloseAConnectionInUse() throws Exception {
		signIn(_anna, _annaToken);
		McpServerRegistry registry = startRegistry(10, 300);
		assertEquals("anna", call(_anna));
		_callReceived = new CountDownLatch(1);
		_callAnswered = new CountDownLatch(1);

		AtomicReference<Object> result = new AtomicReference<>();
		Thread anna = new Thread(() -> {
			try {
				result.set(call(_anna));
			} catch (RuntimeException ex) {
				result.set(ex);
			}
		}, "anna");
		anna.start();
		assertTrue("The call of Anna does not reach the server.", _callReceived.await(10, TimeUnit.SECONDS));

		registry.disconnect(_anna, SERVER);
		// Time for the pool to close the connection.
		Thread.sleep(500);
		_callAnswered.countDown();
		anna.join(TimeUnit.SECONDS.toMillis(10));

		assertEquals("anna", result.get());
		assertEquals("anna", call(_anna));
		assertEquals("The next call starts a new session.", 2, initializations(bearer(_annaToken)));
	}

	/** After the stop of the MCP client, no call opens a connection any more. */
	public void testNoConnectionAfterTheStop() throws Exception {
		signIn(_anna, _annaToken);
		McpServerRegistry registry = startRegistry(10, 300);

		registry.shutDown();
		try {
			call(_anna);
			fail("The MCP client is stopped.");
		} catch (IllegalStateException ex) {
			// No connection after the stop.
		}

		assertEquals(0, initializations(bearer(_annaToken)));
	}

	/** A connection closes after the time without use. The next call starts a new session. */
	public void testUnusedConnectionCloses() throws Exception {
		signIn(_anna, _annaToken);
		startRegistry(10, 1);

		assertEquals("anna", call(_anna));
		assertEquals("anna", call(_anna));
		assertEquals("A connection in use stays open.", 1, initializations(bearer(_annaToken)));

		// The idle time is one second, and the pool looks for unused connections every second.
		Thread.sleep(3000);

		assertEquals("anna", call(_anna));
		assertEquals(2, initializations(bearer(_annaToken)));
	}

	/**
	 * The server refuses to list its tools without a sign-in. A person without a sign-in gets no
	 * tools, and the server is asked only once.
	 */
	public void testProbeRefused() throws Exception {
		synchronized (_lock) {
			_anonymousRefused = true;
		}
		signIn(_anna, _annaToken);
		McpServerRegistry registry = startRegistry(10, 300);

		assertTrue(registry.isPlaceholder(SERVER));
		int probes = initializations(null);
		assertTrue("The server is asked without sign-in.", probes > 0);

		assertEquals(List.of(), toolNames(null));
		assertEquals(List.of(), toolNames(_bob));
		assertEquals(List.of("mcp__test__anna_tool"), toolNames(_anna));
		assertTrue(registry.isPlaceholder(SERVER));
		assertEquals("The server is asked without sign-in only once.", probes, initializations(null));
	}

	/**
	 * The server lists tools without a sign-in. A person without a sign-in gets these, never the
	 * tools of a person with a sign-in, and the server is asked only once.
	 */
	public void testProbeAnswered() throws Exception {
		signIn(_anna, _annaToken);
		McpServerRegistry registry = startRegistry(10, 300);

		assertEquals(List.of("mcp__test__anonymous_tool"), toolNames(null));
		assertFalse(registry.isPlaceholder(SERVER));
		int probes = initializations(null);

		assertEquals(List.of("mcp__test__anna_tool"), toolNames(_anna));
		assertEquals("Bob never gets the tools of Anna.", List.of("mcp__test__anonymous_tool"), toolNames(_bob));
		assertEquals("The server is asked without sign-in only once.", probes, initializations(null));
		assertNoMixups();
	}

	/**
	 * A server that does not say which tools it lists without a sign-in holds up no caller beyond
	 * the time of the probe: a second caller waits for the same probe, and the server is not asked
	 * again before the back-off ends.
	 */
	public void testSilentServerHoldsUpNoCallerBeyondTheProbeTimeout() throws Exception {
		_toolTimeoutSeconds = 1;
		_initializeAnswered = new CountDownLatch(1);
		McpServerRegistry registry = startRegistry(10, 300);

		AtomicReference<Object> first = new AtomicReference<>(List.of());
		Thread firstCaller = new Thread(() -> first.set(registry.getTools(null, SERVER)), "first");
		long start = System.nanoTime();
		firstCaller.start();
		waitUntil("The probe does not reach the server.", () -> initializations(null) == 1);
		List<Tool> second = registry.getTools(_bob, SERVER);
		firstCaller.join(TimeUnit.SECONDS.toMillis(10));
		long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

		assertNull("The server gave no answer.", first.get());
		assertNull("The server gave no answer.", second);
		assertTrue("The callers waited " + waited + " ms.", waited < 3000);

		_initializeAnswered.countDown();
		assertNull("The back-off has not ended.", registry.getTools(null, SERVER));
		assertEquals("The server is asked once.", 1, initializations(null));
	}

	/**
	 * A run that waits for the probe of another caller, or for the connection that another call of
	 * the same person opens, leaves the wait when it is stopped.
	 */
	public void testStoppedRunLeavesTheWaitForASilentServer() throws Exception {
		signIn(_anna, _annaToken);
		_initializeAnswered = new CountDownLatch(1);
		McpServerRegistry registry = startRegistry(10, 300);

		Thread prober = new Thread(() -> registry.getTools(null, SERVER), "prober");
		prober.start();
		waitUntil("The probe does not reach the server.", () -> initializations(null) == 1);
		assertStopEndsTheWait(() -> registry.getTools(_bob, SERVER));

		Thread opener = new Thread(() -> call(_anna), "opener");
		opener.start();
		waitUntil("The connection of Anna does not reach the server.",
			() -> initializations(bearer(_annaToken)) == 1);
		assertStopEndsTheWait(() -> call(_anna));

		_initializeAnswered.countDown();
		prober.join(TimeUnit.SECONDS.toMillis(10));
		opener.join(TimeUnit.SECONDS.toMillis(10));
		assertEquals("The stopped run opened nothing.", 1, initializations(bearer(_annaToken)));
		assertEquals("anna", call(_anna));
	}

	/**
	 * Runs the given call in a run, stops the run while the call waits, and checks that the call
	 * ends with the stop.
	 */
	private static void assertStopEndsTheWait(Runnable call) throws InterruptedException {
		CancellationToken cancellation = new CancellationToken();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread run = new Thread(() -> {
			try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(cancellation)) {
				call.run();
			} catch (Throwable ex) {
				failure.set(ex);
			}
		}, "run");
		run.start();
		Thread.sleep(300);
		assertTrue("The call did not wait.", run.isAlive());

		cancellation.cancel();
		run.join(TimeUnit.SECONDS.toMillis(3));

		assertFalse("The stopped run still waits.", run.isAlive());
		assertTrue("Not ended by the stop: " + failure.get(), failure.get() instanceof CancellationException);
	}

	/**
	 * A person without a sign-in sees the tools the server lists without one, but cannot call them:
	 * nothing is sent to the server.
	 */
	public void testNoCallWithoutSignIn() throws Exception {
		McpServerRegistry registry = startRegistry(10, 300);
		assertEquals(List.of("mcp__test__anonymous_tool"), toolNames(_bob));

		for (Person person : new Person[] { _bob, null }) {
			try {
				registry.callTool(person, SERVER, "anonymous_tool", Map.of());
				fail("A call without sign-in must not be sent.");
			} catch (McpSignInRequiredException ex) {
				assertFalse(ex.isRejected());
				assertEquals(SERVER, ex.getServer());
				assertEquals(I18NConstants.ERROR_SIGN_IN_MISSING__SERVER.fill(SERVER), ex.getErrorKey());
			}
		}
		assertEquals(0, requests().stream().filter(request -> "tools/call".equals(request.method())).count());
	}

	/**
	 * The server rejects the stored token (HTTP 401). The call fails with an error that says so and
	 * holds no token. After a new sign-in, the same call works.
	 */
	public void testRejectedSignIn() throws Exception {
		String revoked = newToken();
		signIn(_anna, revoked);
		McpServerRegistry registry = startRegistry(10, 300);

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		String errorText;
		List<String> annaTools;
		try {
			errorText = rejectedCall(registry, _anna);
			annaTools = toolNames(_anna);
		} finally {
			log.deactivate();
		}

		assertEquals("Anna gets the tools without sign-in.", List.of("mcp__test__anonymous_tool"), annaTools);
		assertNoSecret("error", errorText, revoked);
		for (LogEntry entry : log.getLogEntries()) {
			assertNoSecret("log", entry.getMessage(), revoked);
			if (entry.getException().hasValue()) {
				assertNoSecret("logged error", stackTrace(entry.getException().get()), revoked);
			}
		}

		signIn(_anna, _annaToken);
		assertEquals("anna", call(_anna));
		for (Request request : requests()) {
			assertTrue("Request with the token of another person.", request.authorization() == null
				|| request.authorization().equals(bearer(revoked))
				|| request.authorization().equals(bearer(_annaToken)));
		}
	}

	/**
	 * Calls a tool for a person whose token the server rejects.
	 *
	 * @return The text of the error and its causes.
	 */
	private String rejectedCall(McpServerRegistry registry, Person person) {
		try {
			registry.callTool(person, SERVER, "tool", Map.of());
		} catch (McpSignInRequiredException ex) {
			assertTrue(ex.isRejected());
			assertEquals(SERVER, ex.getServer());
			assertEquals(I18NConstants.ERROR_SIGN_IN_REJECTED__SERVER.fill(SERVER), ex.getErrorKey());
			assertNull("The failure of the library holds the token.", ex.getCause());
			return stackTrace(ex);
		}
		throw new AssertionError("The server rejects the token.");
	}

	/**
	 * Without the key of the sign-ins, a call fails with an error for the administrator. The sign-in
	 * stays, the person is not asked to sign in again, and no call goes out. The person gets the
	 * tools the server lists without a sign-in. Once the key is back, the sign-in works again.
	 */
	public void testUnavailableKeyKeepsTheSignIn() throws Exception {
		signIn(_anna, _annaToken);
		McpServerRegistry registry = startRegistry(10, 300);
		String key = System.getProperty(KEY_SECRET);

		for (String unavailable : Arrays.asList(null, "not a key")) {
			if (unavailable == null) {
				System.clearProperty(KEY_SECRET);
			} else {
				System.setProperty(KEY_SECRET, unavailable);
			}
			List<SignInRequest> asked = Collections.synchronizedList(new ArrayList<>());
			UserInteractionStore store = new UserInteractionStore() {
				@Override
				public UserInteractionRequest createSignInRequest(SignInRequest signIn, String question, String header) {
					asked.add(signIn);
					return super.createSignInRequest(signIn, question, header);
				}
			};
			CollectingLogListener errors = new CollectingLogListener(EnumSet.of(Level.ERROR), true);
			ToolResult result;
			List<String> tools;
			try {
				result = execute(_anna, store, tool(registry, Duration.ofSeconds(1)), chat(new CancellationToken()));
				tools = toolNames(_anna);
			} finally {
				errors.deactivate();
			}

			assertNotNull("The sign-in stays.", McpSignInService.getInstance().getSignIn(_anna, SERVER));
			assertTrue(result.text(), result.failed());
			assertEquals("Signing in again does not help.", List.of(), asked);
			assertFalse("The error is logged for the administrator.", errors.getLogEntries().isEmpty());
			assertEquals(List.of("mcp__test__anonymous_tool"), tools);
		}
		assertEquals(0, callsWith(bearer(_annaToken)));

		System.setProperty(KEY_SECRET, key);
		assertEquals("anna", call(_anna));
	}

	/**
	 * After the address of the server changed, the stored sign-in counts as none: no request to the
	 * new address carries its token, the person is asked to sign in again, and the new sign-in
	 * replaces the old one.
	 */
	public void testChangedAddressAsksForANewSignIn() throws Exception {
		signIn(_anna, _annaToken);
		String newToken = newToken();
		synchronized (_lock) {
			_owners.put(bearer(newToken), "anna");
		}
		McpServerRegistry registry = newRegistry(10, 300, url().replace("/mcp", "/moved/mcp"), SIGN_IN);
		registry.startUp();
		_registry = registry;
		UserInteractionStore store = new UserInteractionStore();

		assertFalse(registry.isSignedIn(_anna, SERVER));
		ToolResult result = callAnswering(_anna, store, chat(new CancellationToken()),
			card -> signInInWindow(registry, store, card, _anna, newToken));

		assertFalse(result.text(), result.failed());
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertEquals("The new sign-in replaces the old one.", 1, McpSignInService.getInstance().getSignIns(_anna).size());
		assertEquals("No request carries the token of the old address.", 0,
			requests().stream().filter(request -> bearer(_annaToken).equals(request.authorization())).count());
		assertEquals(1, callsWith(bearer(newToken)));
	}

	/** A server with a sign-in and credentials does not start. */
	public void testSignInWithCredentialsIsAConfigurationError() throws Exception {
		String credentials = "<credentials class='" + HeaderCredentials.class.getName() + "' scheme='Bearer'>"
			+ "<secret class='" + EnvironmentSecretSource.class.getName() + "' name='" + KEY_SECRET + "'/>"
			+ "</credentials>";
		try {
			newRegistry(10, 300, SIGN_IN + credentials);
			fail("A sign-in with credentials must not start.");
		} catch (RuntimeException ex) {
			assertTrue(stackTrace(ex), errorKeys(ex).contains(I18NConstants.ERROR_SIGN_IN_WITH_CREDENTIALS__URL.fill(url())));
		}
	}

	/**
	 * A person without a sign-in signs in while the run waits, and the same call is sent again,
	 * with the new token. The token is in no sentence the run hands on and in no log line.
	 */
	public void testSignInDuringTheCallRepeatsTheCall() throws Exception {
		McpServerRegistry registry = startRegistry(10, 300);
		UserInteractionStore store = new UserInteractionStore();
		List<UserInteractionRequest> cards = Collections.synchronizedList(new ArrayList<>());

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		ToolResult result;
		try {
			result = callAnswering(_anna, store, chat(new CancellationToken()), card -> {
				cards.add(card);
				signInInWindow(registry, store, card, _anna, _annaToken);
			});
		} finally {
			log.deactivate();
		}

		assertFalse(result.text(), result.failed());
		assertTrue(result.text(), result.text().contains("anna"));
		assertTrue(registry.isSignedIn(_anna, SERVER));
		assertEquals(1, cards.size());
		UserInteractionRequest card = cards.get(0);
		assertEquals(UserInteractionRequest.TYPE_SIGN_IN, card.getType());
		assertEquals(SERVER, card.getSignIn().server());
		for (String text : List.of(result.text(), card.getQuestion(), card.getHeader(), String.valueOf(card.getSignIn()))) {
			assertNoSecret("sign-in card or tool result", text, _annaToken);
		}
		assertNoSecretLogged(log, _annaToken);
		assertEquals("The call is sent once, with the new token.", 1, callsWith(bearer(_annaToken)));
		assertFalse(store.isPending(card.getId()));
	}

	/**
	 * A stored token the server rejects is removed before the person is asked, and the call that
	 * follows the new sign-in carries the new token.
	 */
	public void testRejectedSignInIsRemovedBeforeThePersonIsAsked() throws Exception {
		String revoked = newToken();
		signIn(_anna, revoked);
		McpServerRegistry registry = startRegistry(10, 300);
		UserInteractionStore store = new UserInteractionStore();
		List<Boolean> signedInWhenAsked = Collections.synchronizedList(new ArrayList<>());

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		ToolResult result;
		try {
			result = callAnswering(_anna, store, chat(new CancellationToken()), card -> {
				signedInWhenAsked.add(McpSignInService.getInstance().isSignedIn(_anna, SERVER));
				signInInWindow(registry, store, card, _anna, _annaToken);
			});
		} finally {
			log.deactivate();
		}

		assertEquals(List.of(false), signedInWhenAsked);
		assertFalse(result.text(), result.failed());
		assertTrue(result.text(), result.text().contains("anna"));
		assertNoSecret("tool result", result.text(), revoked);
		assertNoSecretLogged(log, revoked);
		assertNoSecretLogged(log, _annaToken);
	}

	/**
	 * A run that wrote in its turn meets a sign-in the server rejects. The rejected sign-in is
	 * removed in a commit of its own, the person signs in anew in a window, the call is sent again,
	 * and the turn commits with what it wrote before.
	 */
	public void testSignInDuringATurnKeepsTheWritesOfTheTurn() throws Exception {
		String revoked = newToken();
		signIn(_anna, revoked);
		McpServerRegistry registry = startRegistry(10, 300);
		UserInteractionStore store = new UserInteractionStore();
		CancellationToken cancellation = new CancellationToken();
		TransactionScope turn = new TransactionScope(cancellation);
		TimeZone written = TimeZone.getTimeZone("Pacific/Auckland");
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
		Thread window = new Thread(() -> {
			try {
				signInInWindow(registry, store, awaitCard(store), _anna, _annaToken);
			} catch (Throwable ex) {
				failures.add(ex);
			}
		}, "window");
		window.start();

		ToolResult result;
		try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
			result = TLContextManager.inPersonContext(_anna, () -> {
				turn.begin();
				_bob.setTimeZone(written);
				ToolResult answer = tool(registry, LONG_WAIT).execute(Map.of(), chat(cancellation, turn));
				turn.commit();
				return answer;
			});
		} finally {
			turn.close();
			window.join(TimeUnit.SECONDS.toMillis(10));
		}

		assertEquals(List.of(), failures);
		assertFalse(result.text(), result.failed());
		assertTrue(result.text(), result.text().contains("anna"));
		HistoryUtils.updateSessionRevision();
		assertEquals("The write of the turn is committed.", written, _bob.getTimeZone());
		assertTrue(registry.isSignedIn(_anna, SERVER));
	}

	/** A person who cancels the sign-in: the call fails, says why, and nothing is sent. */
	public void testCancelledSignInNamesTheReason() throws Exception {
		McpServerRegistry registry = startRegistry(10, 300);
		UserInteractionStore store = new UserInteractionStore();

		ToolResult result = callAnswering(_anna, store, chat(new CancellationToken()),
			card -> store.resolve(card.getId(), UserInteractionRequest.CANCELLED));

		assertTrue(result.failed());
		assertTrue(result.text(), result.text().contains("cancelled"));
		assertFalse(registry.isSignedIn(_anna, SERVER));
		assertEquals(0, callsWith(null) + callsWith(bearer(_annaToken)));
	}

	/** A person who does not answer in time: the call fails and says so, and the card is gone. */
	public void testUnansweredSignInTimesOut() throws Exception {
		McpServerRegistry registry = startRegistry(10, 300);
		UserInteractionStore store = new UserInteractionStore();
		McpTool tool = tool(registry, Duration.ofMillis(200));

		ToolResult result = execute(_anna, store, tool, chat(new CancellationToken()));

		assertTrue(result.failed());
		assertTrue(result.text(), result.text().contains("did not sign in"));
		assertEquals(List.of(), store.getPendingRequests());
	}

	/** Stopping the run ends the wait for the sign-in at once, not at its timeout. */
	public void testStoppingTheRunEndsTheWait() throws Exception {
		startRegistry(10, 300);
		UserInteractionStore store = new UserInteractionStore();
		CancellationToken cancellation = new CancellationToken();

		long start = System.nanoTime();
		try {
			callAnswering(_anna, store, chat(cancellation), card -> cancellation.cancel());
			fail("A stopped run must end.");
		} catch (CancellationException ex) {
			// The stop of the run ends the run.
		}

		assertTrue("The wait ended only at its timeout.",
			System.nanoTime() - start < LONG_WAIT.toNanos() / 2);
		assertEquals(List.of(), store.getPendingRequests());
	}

	/**
	 * A run nobody sees in a chat window - a run whose approvals are answered for it, and an
	 * unattended one - gets no card. The call fails with a sentence that names where the person
	 * signs in without a chat.
	 */
	public void testRunWithoutChatGetsNoCard() throws Exception {
		McpServerRegistry registry = startRegistry(10, 300);
		// In the language of the person: the model passes the path on to the person.
		String settings = TLContextManager.inPersonContext(_anna,
			() -> Resources.getInstance().getString(I18NConstants.SIGN_IN_PATH));
		ToolContext autoApproved = new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, new CancellationToken());
		ToolContext unattended = chat(new CancellationToken()).unattended();

		for (ToolContext context : List.of(autoApproved, unattended)) {
			UserInteractionStore store = new UserInteractionStore();
			ToolResult result = execute(_anna, store, tool(registry, LONG_WAIT), context);

			assertTrue(result.failed());
			assertTrue(result.text(), result.text().contains(settings));
			assertEquals(List.of(), store.getPendingRequests());
		}
	}

	/**
	 * The server refuses the call for a missing permission (HTTP 403): the call fails and names the
	 * permission, the person is not asked to sign in again, and the sign-in stays.
	 */
	public void testRefusedPermissionIsNamed() throws Exception {
		signIn(_anna, _annaToken);
		McpServerRegistry registry = startRegistry(10, 300);
		synchronized (_lock) {
			_forbiddenScope = "write:issue";
		}
		UserInteractionStore store = new UserInteractionStore();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		ToolResult result;
		try {
			result = execute(_anna, store, tool(registry, LONG_WAIT), chat(new CancellationToken()));
		} finally {
			log.deactivate();
		}

		assertTrue(result.failed());
		assertTrue(result.text(), result.text().contains("write:issue"));
		assertNoSecret("tool result", result.text(), _annaToken);
		assertNoSecretLogged(log, _annaToken);
		assertEquals(List.of(), store.getPendingRequests());
		assertTrue(registry.isSignedIn(_anna, SERVER));
	}

	/**
	 * A token is stored only once the server has accepted it. A token the server refuses, and a
	 * token that cannot be checked, are not stored, and no log line holds one.
	 */
	public void testSignInWithTokenStoresOnlyAnAcceptedToken() throws Exception {
		McpServerRegistry registry = startRegistry(10, 300);
		String unknown = newToken();

		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			assertEquals(TokenCheck.REJECTED, registry.signInWithToken(_bob, SERVER, unknown));
			assertEquals(TokenCheck.REJECTED, registry.signInWithToken(_bob, SERVER, "  "));
			assertFalse(registry.isSignedIn(_bob, SERVER));

			synchronized (_lock) {
				_unavailable = true;
			}
			assertEquals(TokenCheck.FAILED, registry.signInWithToken(_bob, SERVER, _bobToken));
			assertFalse(registry.isSignedIn(_bob, SERVER));

			synchronized (_lock) {
				_unavailable = false;
			}
			assertEquals(TokenCheck.ACCEPTED, registry.signInWithToken(_bob, SERVER, " " + _bobToken + " "));
			assertTrue(registry.isSignedIn(_bob, SERVER));
		} finally {
			log.deactivate();
		}
		assertEquals("bob", call(_bob));
		assertNoSecretLogged(log, unknown);
		assertNoSecretLogged(log, _bobToken);
	}

	/**
	 * The tool that stands for a server that lists no tools without sign-in asks the person to
	 * sign in, then hands the tools of the server for the person to the run. A person who is signed
	 * in already gets the tools without a card.
	 */
	public void testPlaceholderHandsTheToolsToTheRun() throws Exception {
		synchronized (_lock) {
			_anonymousRefused = true;
		}
		signIn(_bob, _bobToken);
		McpServerRegistry registry = startRegistry(10, 300);
		assertTrue(registry.isPlaceholder(SERVER));
		List<String> added = Collections.synchronizedList(new ArrayList<>());
		McpSignInTool placeholder = new McpSignInTool(SERVER, registry, new McpSignInPrompt(() -> LONG_WAIT),
			tools -> tools.forEach(tool -> added.add(tool.name())));
		assertEquals("mcp__" + SERVER, placeholder.name());

		UserInteractionStore store = new UserInteractionStore();
		ToolResult result = executeAnswering(_anna, store, placeholder, chat(new CancellationToken()),
			card -> signInInWindow(registry, store, card, _anna, _annaToken));

		assertFalse(result.text(), result.failed());
		assertTrue(result.text(), result.text().contains("mcp__test__anna_tool"));
		assertEquals(List.of("mcp__test__anna_tool"), added);
		assertNoSecret("tool result", result.text(), _annaToken);

		added.clear();
		UserInteractionStore bobsStore = new UserInteractionStore();
		ToolResult bobs = execute(_bob, bobsStore, placeholder, chat(new CancellationToken()));
		assertFalse(bobs.text(), bobs.failed());
		assertEquals(List.of("mcp__test__bob_tool"), added);
		assertEquals(List.of(), bobsStore.getPendingRequests());
	}

	/** The tool that calls the tool <code>tool</code> of the test server, asking with the given wait. */
	private static McpTool tool(McpServerRegistry registry, Duration wait) {
		return new McpTool(SERVER, "tool", "Answers with the owner of the token.", "{}", registry,
			new McpSignInPrompt(() -> wait));
	}

	/**
	 * Calls the tool <code>tool</code> as the given person in a run with the given store, while a
	 * window answers the sign-in card of the run.
	 */
	private ToolResult callAnswering(Person person, UserInteractionStore store, ToolContext context,
			Consumer<UserInteractionRequest> answer) throws InterruptedException {
		return executeAnswering(person, store, tool(_registry, LONG_WAIT), context, answer);
	}

	/**
	 * Runs the given tool as the given person in a run with the given store, while a window answers
	 * the sign-in card of the run.
	 */
	static ToolResult executeAnswering(Person person, UserInteractionStore store, Tool tool,
			ToolContext context, Consumer<UserInteractionRequest> answer) throws InterruptedException {
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
		Thread window = new Thread(() -> {
			try {
				answer.accept(awaitCard(store));
			} catch (Throwable ex) {
				failures.add(ex);
			}
		}, "window");
		window.start();
		try {
			return execute(person, store, tool, context);
		} finally {
			window.join(TimeUnit.SECONDS.toMillis(10));
			if (!failures.isEmpty()) {
				throw new AssertionError("The window failed.", failures.get(0));
			}
		}
	}

	/** Runs the given tool as the given person in a run with the given store. */
	static ToolResult execute(Person person, UserInteractionStore store, Tool tool, ToolContext context) {
		try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
			return TLContextManager.inPersonContext(person, () -> tool.execute(Map.of(), context));
		}
	}

	/** The sign-in card of the run, once it is there. */
	static UserInteractionRequest awaitCard(UserInteractionStore store) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (true) {
			for (UserInteractionRequest request : store.getPendingRequests()) {
				if (request.getSignIn() != null) {
					return request;
				}
			}
			if (System.nanoTime() > deadline) {
				throw new AssertionError("No sign-in card.");
			}
			Thread.sleep(10);
		}
	}

	/** Signs in with the given token at the server of the card, then answers the card, as the chat does. */
	private static void signInInWindow(McpServerRegistry registry, UserInteractionStore store,
			UserInteractionRequest card, Person person, String token) {
		assertEquals(TokenCheck.ACCEPTED, registry.signInWithToken(person, card.getSignIn().server(), token));
		store.resolve(card.getId(), UserInteractionRequest.SIGNED_IN);
	}

	/** The context of a run the person sees in a chat window. */
	static ToolContext chat(CancellationToken cancellation) {
		return chat(cancellation, TransactionScope.NOOP);
	}

	/** The context of a run the person sees in a chat window, in the given turn. */
	static ToolContext chat(CancellationToken cancellation, TransactionScope turn) {
		ApprovalCallback window = new ApprovalCallback() {
			@Override
			public ApprovalResult requestApproval(ApprovalRequest request) {
				return new ApprovalResult.Approved();
			}

			@Override
			public boolean hasChat() {
				return true;
			}
		};
		return new ToolContext(SecurityContext.UNRESTRICTED, window, turn, cancellation);
	}

	/** The number of <code>tools/call</code> requests with the given <code>Authorization</code> header. */
	private int callsWith(String authorization) {
		return (int) requests().stream()
			.filter(request -> "tools/call".equals(request.method()))
			.filter(request -> Objects.equals(authorization, request.authorization()))
			.count();
	}

	static void assertNoSecretLogged(CollectingLogListener log, String secret) {
		for (LogEntry entry : log.getLogEntries()) {
			assertNoSecret("log", entry.getMessage(), secret);
			if (entry.getException().hasValue()) {
				assertNoSecret("logged error", stackTrace(entry.getException().get()), secret);
			}
		}
	}

	private Thread caller(Person person, String expected, int rounds, CyclicBarrier start, List<String> failures) {
		return new Thread(() -> {
			try {
				start.await(10, TimeUnit.SECONDS);
				for (int n = 0; n < rounds; n++) {
					String answer = call(person);
					if (!expected.equals(answer)) {
						failures.add("The call of " + expected + " was answered for " + answer + ".");
					}
				}
			} catch (Exception ex) {
				failures.add(expected + ": " + ex);
			}
		}, expected);
	}

	/** Calls the tool of the given person and returns the owner the server answered for. */
	private String call(Person person) {
		McpSchema.CallToolResult result = _registry.callTool(person, SERVER, "tool", Map.of());
		return ((McpSchema.TextContent) result.content().get(0)).text();
	}

	private List<String> toolNames(Person person) {
		return _registry.getTools(person, SERVER).stream().map(Tool::name).toList();
	}

	private McpServerRegistry startRegistry(int maxConnections, int idleSeconds) throws ConfigurationException {
		McpServerRegistry registry = newRegistry(maxConnections, idleSeconds, SIGN_IN);
		registry.startUp();
		_registry = registry;
		return registry;
	}

	/** A registry with one HTTP server, the local test server, with the given transport content. */
	private McpServerRegistry newRegistry(int maxConnections, int idleSeconds, String transportContent)
			throws ConfigurationException {
		return newRegistry(maxConnections, idleSeconds, url(), transportContent);
	}

	/** A registry with one HTTP server at the given address, with the given transport content. */
	private McpServerRegistry newRegistry(int maxConnections, int idleSeconds, String url, String transportContent)
			throws ConfigurationException {
		String xml = "<registry xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.Config.class.getName() + "'"
			+ " class='" + McpServerRegistry.class.getName() + "'"
			+ " max-user-connections='" + maxConnections + "'"
			+ " user-connection-idle-seconds='" + idleSeconds + "'>"
			+ "<servers><server name='" + SERVER + "'"
			+ (_toolTimeoutSeconds > 0 ? " tool-timeout-seconds='" + _toolTimeoutSeconds + "'" : "") + ">"
			+ "<transport class='" + HttpMcpTransport.class.getName() + "' url='" + url + "'>"
			+ transportContent + "</transport>"
			+ "</server></servers></registry>";
		McpServerRegistry.Config<?> config =
			(McpServerRegistry.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(xml));
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	private String url() {
		return "http://127.0.0.1:" + _server.getAddress().getPort() + "/mcp";
	}

	private void signIn(Person person, String token) {
		McpSignInService.getInstance().signIn(person, new McpSignInTarget(SERVER, url(), null), McpSignInMethod.TOKEN,
			McpSignInTokens.token(token));
	}

	private void assertNoMixups() {
		synchronized (_lock) {
			assertEquals(List.of(), _mixups);
		}
	}

	private List<Request> requests() {
		synchronized (_lock) {
			return new ArrayList<>(_requests);
		}
	}

	/** The number of <code>initialize</code> requests with the given <code>Authorization</code> header. */
	private int initializations(String authorization) {
		return (int) requests().stream()
			.filter(request -> "initialize".equals(request.method()))
			.filter(request -> Objects.equals(authorization, request.authorization()))
			.count();
	}

	private int sessionCount() {
		synchronized (_lock) {
			return _sessionCount;
		}
	}

	/** The last session started with the given <code>Authorization</code> header. */
	private String sessionOf(String authorization) {
		String result = null;
		for (Map.Entry<String, String> entry : _sessionOwners.entrySet()) {
			if (authorization.equals(entry.getValue())
				&& (result == null || number(entry.getKey()) > number(result))) {
				result = entry.getKey();
			}
		}
		return result;
	}

	private static int number(String session) {
		return Integer.parseInt(session.substring(session.indexOf('-') + 1));
	}

	private String ownerName(String authorization) {
		if (authorization == null) {
			return "nobody";
		}
		return _owners.getOrDefault(authorization, "an unknown token");
	}

	private void handle(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String authorization = exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION);
		String session = exchange.getRequestHeaders().getFirst(SESSION_HEADER);
		boolean post = "POST".equals(exchange.getRequestMethod());
		Matcher methodMatch = METHOD.matcher(body);
		String method = !post ? exchange.getRequestMethod() : methodMatch.find() ? methodMatch.group(1) : null;
		boolean initialize = "initialize".equals(method);

		String owner;
		boolean knownSession;
		synchronized (_lock) {
			_requests.add(new Request(authorization, method, session));
			String sessionOwner = session == null ? null : _sessionOwners.get(session);
			if (session != null && !Objects.equals(sessionOwner, authorization)) {
				_mixups.add(method + " of " + ownerName(authorization) + " in the session of " + ownerName(sessionOwner));
			}
			owner = authorization == null ? (_anonymousRefused ? null : NOBODY) : _owners.get(authorization);
			knownSession = initialize || session == null || _liveSessions.contains(session);
			if (owner != null && initialize) {
				session = "session-" + ++_sessionCount;
				_sessionOwners.put(session, authorization);
				_liveSessions.add(session);
				exchange.getResponseHeaders().set(SESSION_HEADER, session);
			}
		}
		boolean unavailable;
		String forbiddenScope;
		synchronized (_lock) {
			unavailable = _unavailable;
			forbiddenScope = _forbiddenScope;
		}
		if (unavailable) {
			reply(exchange, HttpURLConnection.HTTP_UNAVAILABLE, null);
			return;
		}
		if (owner == null) {
			reply(exchange, HttpURLConnection.HTTP_UNAUTHORIZED, null);
			return;
		}
		if (!post) {
			// The stream of server messages (GET) and the end of a session (DELETE): not offered.
			reply(exchange, HttpURLConnection.HTTP_BAD_METHOD, null);
			return;
		}
		if (!knownSession) {
			reply(exchange, HttpURLConnection.HTTP_NOT_FOUND, null);
			return;
		}
		Matcher id = ID.matcher(body);
		if (method == null || !id.find()) {
			reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
			return;
		}
		switch (method) {
			case "initialize": {
				try {
					_initializeAnswered.await(10, TimeUnit.SECONDS);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
				Matcher version = PROTOCOL_VERSION.matcher(body);
				String protocolVersion = version.find() ? version.group(1) : "2025-06-18";
				reply(exchange, HttpURLConnection.HTTP_OK, result(id.group(1),
					"{\"protocolVersion\":\"" + protocolVersion + "\",\"capabilities\":{\"tools\":{\"listChanged\":true}},"
						+ "\"serverInfo\":{\"name\":\"mock\",\"version\":\"1.0.0\"}}"));
				return;
			}
			case "tools/list": {
				boolean changed;
				synchronized (_lock) {
					changed = _changedTools.contains(authorization);
				}
				reply(exchange, HttpURLConnection.HTTP_OK, result(id.group(1),
					"{\"tools\":[" + tool(owner + "_tool") + (changed ? "," + tool(owner + "_second") : "") + "]}"));
				return;
			}
			case "tools/call": {
				if (forbiddenScope != null) {
					exchange.getResponseHeaders().set("WWW-Authenticate",
						"Bearer error=\"insufficient_scope\", scope=\"" + forbiddenScope + "\"");
					reply(exchange, HttpURLConnection.HTTP_FORBIDDEN, null);
					return;
				}
				_callReceived.countDown();
				try {
					_callAnswered.await(10, TimeUnit.SECONDS);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
				String answer = result(id.group(1),
					"{\"content\":[{\"type\":\"text\",\"text\":\"" + owner + "\"}],\"isError\":false}");
				boolean change;
				synchronized (_lock) {
					change = authorization != null && authorization.equals(_changeToolsOf);
					if (change) {
						_changeToolsOf = null;
						_changedTools.add(authorization);
					}
				}
				if (change) {
					replyStream(exchange,
						"{\"jsonrpc\":\"2.0\",\"method\":\"" + McpSchema.METHOD_NOTIFICATION_TOOLS_LIST_CHANGED + "\"}",
						answer);
				} else {
					reply(exchange, HttpURLConnection.HTTP_OK, answer);
				}
				return;
			}
			default:
				reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
		}
	}

	private static String tool(String name) {
		return "{\"name\":\"" + name + "\",\"description\":\"Answers with the owner of the token.\","
			+ "\"inputSchema\":{\"type\":\"object\",\"properties\":{}}}";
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

	/** Answers with a stream of server messages (Server-Sent Events). */
	private static void replyStream(HttpExchange exchange, String... messages) throws IOException {
		exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
		exchange.sendResponseHeaders(HttpURLConnection.HTTP_OK, 0);
		try (OutputStream out = exchange.getResponseBody()) {
			for (String message : messages) {
				out.write(("event: message\ndata: " + message + "\n\n").getBytes(StandardCharsets.UTF_8));
			}
		}
	}

	private static void waitUntil(String failure, BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (!condition.getAsBoolean()) {
			if (System.nanoTime() > deadline) {
				fail(failure);
			}
			Thread.sleep(10);
		}
	}

	private static List<ResKey> errorKeys(Throwable ex) {
		List<ResKey> result = new ArrayList<>();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof I18NFailure failure) {
				result.add(failure.getErrorKey());
			}
		}
		return result;
	}

	static void assertNoSecret(String where, String text, String secret) {
		assertFalse("Secret in " + where + ": " + text, text.contains(secret));
	}

	static String stackTrace(Throwable ex) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			result.append(cause).append('\n');
		}
		return result.toString();
	}

	private Person newPerson(String name) {
		Person person = TestPerson.createPerson("mcp-user-context-" + name + "-" + UUID.randomUUID());
		_persons.add(person);
		return person;
	}

	private static String bearer(String token) {
		return CredentialProvider.BEARER + " " + token;
	}

	private static String newToken() {
		return "token-" + UUID.randomUUID();
	}

	static String newKey() throws NoSuchAlgorithmException {
		KeyGenerator generator = KeyGenerator.getInstance("AES");
		generator.init(256);
		return new String(Base64.getEncoder().encode(generator.generateKey().getEncoded()), StandardCharsets.US_ASCII);
	}

	/**
	 * One request the test server received.
	 *
	 * @param authorization
	 *        The <code>Authorization</code> header, <code>null</code> for none.
	 * @param method
	 *        The JSON-RPC method of a POST request, else the HTTP method.
	 * @param session
	 *        The session the request named, <code>null</code> for none.
	 */
	record Request(String authorization, String method, String session) {
		// Pure data.
	}

	/**
	 * Creates the test suite: the sign-ins need persons and their model.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestMcpUserContext.class);
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, McpSignInService.Module.INSTANCE,
			SecretStoreService.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
