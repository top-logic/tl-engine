/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.connection.ConnectionFunctions;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.TLScriptMethod;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The sign-in of a person at an MCP server in the context of the person from the settings
 * ("Connected applications"): what the dialog shows for the chosen server, connecting with the
 * {@link McpSignInWithTokenAction} of the dialog, revoking the sign-in there with
 * {@link ConnectionFunctions#revoke(Object)}, and that no script stores a sign-in.
 *
 * <p>
 * A local HTTP server plays the MCP server: it accepts the token of Anna and refuses every other
 * request. The registry is started with this one server, in the context of the person, with a
 * label and a hint for its sign-in.
 * </p>
 */
public class TestMcpSignInSettings extends BasicTestCase {

	/** The name of the MCP server of the test. */
	private static final String SERVER = "settings-sign-in-test";

	/** What the person calls the server. */
	private static final String LABEL = "Test service";

	/** The attribute of the dialog that shows the hint of the chosen server. */
	private static final String HINT_ATTR = "hint";

	/** The name of a server with a sign-in by OAuth and without a hint, for the dialog only. */
	private static final String OAUTH_SERVER = "settings-sign-in-oauth-test";

	/** The secret holding the key of the sign-ins in the test configuration, a system property. */
	private static final String KEY_SECRET = "test_mcp_sign_in_key";

	/** The timeout of a call to the server, which also limits the check of a token. */
	private static final int TOOL_TIMEOUT_SECONDS = 2;

	private static final String SESSION_HEADER = "Mcp-Session-Id";

	private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\"[^\"]*\"|\\d+)");

	private static final Pattern METHOD = Pattern.compile("\"method\"\\s*:\\s*\"([^\"]*)\"");

	private static final Pattern PROTOCOL_VERSION = Pattern.compile("\"protocolVersion\"\\s*:\\s*\"([^\"]*)\"");

	private final List<Person> _persons = new ArrayList<>();

	/** The requests the server received: the method, or the HTTP method, and the session. */
	private final List<String> _requests = new ArrayList<>();

	private ExecutorService _executor;

	private HttpServer _server;

	private Map<String, McpServerRegistry.McpServerConfig> _serversBefore;

	private Person _anna;

	private Person _bob;

	private String _annaToken;

	/** Whether the server answers every request with an error (HTTP 503). */
	private volatile boolean _unavailable;

	/** How long the server waits before it answers, in milliseconds. */
	private volatile long _delay;

	private int _sessionCount;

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
		_annaToken = "token-" + UUID.randomUUID();
		startRegistry();
	}

	@Override
	protected void tearDown() throws Exception {
		update(registryConfig(), McpServerRegistry.Config.MCP_SERVERS, _serversBefore);
		ModuleUtil.INSTANCE.restart(McpServerRegistry.Module.INSTANCE);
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
	 * The person is offered the server, signs in with a token the server accepts, and finds the
	 * sign-in among the connections by the label of the server. The server is no longer offered.
	 */
	public void testSignInWithAcceptedToken() throws Exception {
		assertTrue(McpSignInFunctions.available());
		assertEquals(List.of(SERVER), as(_anna, McpSignInFunctions::servers));
		assertEquals(LABEL, text(McpSignInFunctions.label(SERVER)));
		assertNotNull(McpSignInFunctions.hint(SERVER));

		TLObject entry = tokenEntry(SERVER, _annaToken);
		assertEquals("The dialog shows the hint of the chosen server.", McpSignInFunctions.hint(SERVER),
			entry.tValueByName(HINT_ATTR));
		assertSame(entry, as(_anna, () -> signIn(entry)));

		assertNull("The token is removed after the sign-in.", entry.tValueByName(McpSignInWithTokenAction.TOKEN_ATTR));
		assertTrue(McpServerRegistry.getInstance().isSignedIn(_anna, SERVER));
		assertEquals(List.of(), as(_anna, McpSignInFunctions::servers));
		assertEquals("Bob is not signed in by the sign-in of Anna.", List.of(SERVER),
			as(_bob, McpSignInFunctions::servers));
		McpSignInConnection signIn = McpSignInService.getInstance().getSignIn(_anna, SERVER);
		assertEquals(LABEL, as(_anna, signIn::getConnectionName));
		assertEquals(McpSignInMethod.TOKEN.getConnectionKind(), signIn.getConnectionKind());
	}

	/**
	 * Until a server is chosen, the dialog shows only the choice. The hint shows only for a server
	 * that has one, and the token field only for a server whose sign-in takes a token, where it is
	 * mandatory.
	 */
	public void testDialogShowsWhatTheChosenServerNeeds() throws Exception {
		useServers(Map.of(SERVER, tokenServer(), OAUTH_SERVER, oauthServer()));

		TLObject nothingChosen = tokenEntry(null, null);
		assertEquals(FormVisibility.HIDDEN, mode(nothingChosen, HINT_ATTR));
		assertEquals(FormVisibility.HIDDEN, mode(nothingChosen, McpSignInWithTokenAction.TOKEN_ATTR));

		TLObject tokenChosen = tokenEntry(SERVER, null);
		assertEquals(FormVisibility.DEFAULT, mode(tokenChosen, HINT_ATTR));
		assertEquals(FormVisibility.MANDATORY, mode(tokenChosen, McpSignInWithTokenAction.TOKEN_ATTR));

		TLObject oauthChosen = tokenEntry(OAUTH_SERVER, null);
		assertEquals(FormVisibility.HIDDEN, mode(oauthChosen, HINT_ATTR));
		assertEquals(FormVisibility.HIDDEN, mode(oauthChosen, McpSignInWithTokenAction.TOKEN_ATTR));
	}

	/**
	 * A token the server refuses, and a token the server does not answer for, are errors that name
	 * the service, and nothing is stored. No log line and no error holds the token.
	 */
	public void testRefusedTokenStoresNothing() throws Exception {
		String wrong = "token-" + UUID.randomUUID();
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			TopLogicException refused = signInFails(_bob, wrong);
			assertEquals(I18NConstants.ERROR_TOKEN_REJECTED__SERVICE.fill(label()), refused.getErrorKey());
			assertNoToken(refused, wrong);

			_unavailable = true;
			TopLogicException unanswered = signInFails(_anna, _annaToken);
			assertEquals(I18NConstants.ERROR_TOKEN_NOT_CHECKED__SERVICE.fill(label()), unanswered.getErrorKey());
			assertNoToken(unanswered, _annaToken);
		} finally {
			log.deactivate();
		}
		assertFalse(McpServerRegistry.getInstance().isSignedIn(_bob, SERVER));
		assertFalse(McpServerRegistry.getInstance().isSignedIn(_anna, SERVER));
		assertNoTokenLogged(log, wrong);
		assertNoTokenLogged(log, _annaToken);
	}

	/**
	 * A server that does not answer in time does not hold the person up: the check ends after the
	 * timeout of a call to the server, as a server that gives no answer.
	 */
	public void testSlowServerEndsTheCheckInTime() throws Exception {
		_delay = TimeUnit.SECONDS.toMillis(4 * TOOL_TIMEOUT_SECONDS);

		long start = System.nanoTime();
		TopLogicException unanswered = signInFails(_anna, _annaToken);
		long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);

		assertEquals(I18NConstants.ERROR_TOKEN_NOT_CHECKED__SERVICE.fill(label()), unanswered.getErrorKey());
		assertTrue("The check took " + seconds + " seconds.", seconds < 2 * TOOL_TIMEOUT_SECONDS);
		_delay = 0;
		assertFalse(McpServerRegistry.getInstance().isSignedIn(_anna, SERVER));
	}

	/** A server that takes no sign-in with a token is refused before anybody is asked. */
	public void testUnknownServerIsRefused() throws Exception {
		TopLogicException ex = signInFails(_anna, "no-such-server", _annaToken);

		assertEquals(I18NConstants.ERROR_NO_TOKEN_SIGN_IN__SERVER.fill("no-such-server"), ex.getErrorKey());
		synchronized (_requests) {
			assertEquals(List.of(), _requests);
		}
	}

	/**
	 * Revoking the sign-in removes it and closes the connection of the person to the server. The
	 * question before it names the service, at which the token stays valid.
	 */
	public void testRevokeRemovesTheSignInAndClosesTheConnection() throws Exception {
		as(_anna, () -> signIn(tokenEntry(SERVER, _annaToken)));
		// Opens the connection of Anna to the server.
		assertNotNull(McpServerRegistry.getInstance().getTools(_anna, SERVER));
		String session = lastSession();
		assertNotNull("Anna has a connection.", session);
		McpSignInConnection signIn = McpSignInService.getInstance().getSignIn(_anna, SERVER);
		assertTrue(as(_anna, () -> text(ConnectionFunctions.revokeConsequence(signIn))).contains(LABEL));

		assertTrue(as(_anna, () -> ConnectionFunctions.revoke(signIn)));

		assertFalse(McpServerRegistry.getInstance().isSignedIn(_anna, SERVER));
		assertNull(McpSignInService.getInstance().getSignIn(_anna, SERVER));
		awaitRequest("DELETE " + session);
	}

	/** Nobody but the person and an administrator revokes the sign-in of the person. */
	public void testOtherPersonCannotRevoke() throws Exception {
		as(_anna, () -> signIn(tokenEntry(SERVER, _annaToken)));
		McpSignInConnection signIn = McpSignInService.getInstance().getSignIn(_anna, SERVER);

		refused(_bob, () -> ConnectionFunctions.revoke(signIn));

		assertTrue(McpServerRegistry.getInstance().isSignedIn(_anna, SERVER));
	}

	/**
	 * No script run as the person stores a sign-in, also not the script of an agent that got hold of
	 * a token the server accepts: the function the dialog used before is gone, no function of the
	 * sign-ins stores one whatever it is passed, and filling the model of the dialog stores nothing.
	 * The server is never asked.
	 */
	public void testNoScriptStoresASignIn() throws Exception {
		String call = "mcpSignInWithToken('" + SERVER + "', '" + _annaToken + "')";
		try {
			as(_anna, () -> TLScriptExecutor.compileChange(call));
			fail("A script signs in: " + call);
		} catch (IllegalArgumentException ex) {
			// Expected: no such function.
		}

		List<Method> functions = signInScriptFunctions();
		assertTrue("No script functions of the sign-ins found.", functions.size() > 0);
		for (Method function : functions) {
			for (Object[] arguments : arguments(function, SERVER, _annaToken)) {
				as(_anna, () -> invoke(function, arguments));
			}
		}

		TLScriptExecutor.Change filling = as(_anna, () -> TLScriptExecutor.compileChange(
			"new(`" + McpSignInWithTokenAction.TOKEN_ENTRY_TYPE + "`, transient: true)"
				+ "..set(`" + McpSignInWithTokenAction.TOKEN_ENTRY_TYPE + "#server`, '" + SERVER + "')"
				+ "..set(`" + McpSignInWithTokenAction.TOKEN_ENTRY_TYPE + "#token`, '" + _annaToken + "')"));
		as(_anna, () -> TLScriptExecutor.executeChange(filling.executor(), entry -> entry));

		assertFalse(McpServerRegistry.getInstance().isSignedIn(_anna, SERVER));
		assertNull(McpSignInService.getInstance().getSignIn(_anna, SERVER));
		synchronized (_requests) {
			assertEquals("No script reached the server.", List.of(), _requests);
		}
	}

	/**
	 * The TL-Script functions of the package of the sign-ins, found the way the script engine finds
	 * them.
	 */
	private static List<Method> signInScriptFunctions() {
		List<Method> result = new ArrayList<>();
		for (Class<?> type : TypeIndex.getInstance().getSpecializations(TLScriptFunctions.class, true, false, true)) {
			if (!type.getPackageName().equals(McpSignInService.class.getPackageName())) {
				continue;
			}
			for (Method method : type.getDeclaredMethods()) {
				if (TLScriptMethod.Builder.isScriptFunction(method)) {
					result.add(method);
				}
			}
		}
		return result;
	}

	private static Object invoke(Method function, Object[] arguments) {
		try {
			return function.invoke(null, arguments);
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError("Cannot call " + function + ".", ex);
		}
	}

	/**
	 * Every way to pass the given server and token to the given function: each text parameter gets
	 * one of them, every other parameter nothing.
	 */
	private static List<Object[]> arguments(Method function, String server, String token) {
		List<Object[]> result = new ArrayList<>();
		result.add(new Object[function.getParameterCount()]);
		Class<?>[] types = function.getParameterTypes();
		for (int n = 0; n < types.length; n++) {
			if (types[n] != String.class) {
				continue;
			}
			List<Object[]> extended = new ArrayList<>();
			for (Object[] arguments : result) {
				for (String value : new String[] { server, token }) {
					Object[] copy = arguments.clone();
					copy[n] = value;
					extended.add(copy);
				}
			}
			result = extended;
		}
		return result;
	}

	/**
	 * The model of the dialog "Sign in to service" as the person filled it.
	 */
	private static TLObject tokenEntry(String server, String token) {
		TLClass type = (TLClass) TLModelUtil.findType(McpSignInWithTokenAction.TOKEN_ENTRY_TYPE);
		TLObject entry = TransientObjectFactory.INSTANCE.createObject(type);
		entry.tUpdateByName(McpSignInWithTokenAction.SERVER_ATTR, server);
		entry.tUpdateByName(McpSignInWithTokenAction.TOKEN_ATTR, token);
		return entry;
	}

	/**
	 * Signs in with what the given entry holds, the way "Sign in" of the dialog does.
	 */
	private static Object signIn(TLObject entry) {
		McpSignInWithTokenAction action = new McpSignInWithTokenAction(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(McpSignInWithTokenAction.Config.class));
		return action.execute(null, entry);
	}

	private static TopLogicException signInFails(Person person, String token) {
		return signInFails(person, SERVER, token);
	}

	/**
	 * Signs in, which must be refused, and checks that the token is removed nevertheless.
	 */
	private static TopLogicException signInFails(Person person, String server, String token) {
		TLObject entry = tokenEntry(server, token);
		TopLogicException ex = refused(person, () -> signIn(entry));
		assertNull("The token is removed after a refusal.", entry.tValueByName(McpSignInWithTokenAction.TOKEN_ATTR));
		return ex;
	}

	/** Runs the given job as the given person, which must refuse it. */
	private static TopLogicException refused(Person person, ComputationEx2<?, RuntimeException, RuntimeException> job) {
		try {
			as(person, job);
		} catch (TopLogicException ex) {
			return ex;
		}
		fail("Not refused.");
		return null;
	}

	private static <T> T as(Person person, ComputationEx2<T, RuntimeException, RuntimeException> job) {
		return TLContextManager.inPersonContext(person, job);
	}

	private static ResKey label() {
		return McpServerRegistry.getInstance().getLabel(SERVER);
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	private static void assertNoToken(Throwable ex, String token) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			assertFalse("Token in error: " + cause, String.valueOf(cause).contains(token));
		}
	}

	private static void assertNoTokenLogged(CollectingLogListener log, String token) {
		for (LogEntry entry : log.getLogEntries()) {
			assertFalse("Token in log: " + entry.getMessage(), entry.getMessage().contains(token));
			if (entry.getException().hasValue()) {
				assertNoToken(entry.getException().get(), token);
			}
		}
	}

	/**
	 * Waits until the server received the given request: the pool closes a connection in the
	 * background.
	 */
	private void awaitRequest(String request) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (true) {
			synchronized (_requests) {
				if (_requests.contains(request)) {
					return;
				}
				if (System.nanoTime() > deadline) {
					fail("The server did not receive " + request + ": " + _requests);
				}
			}
			Thread.sleep(20);
		}
	}

	private String lastSession() {
		synchronized (_requests) {
			return _sessionCount == 0 ? null : "session-" + _sessionCount;
		}
	}

	/**
	 * Starts the registry with the one server of the test, keeping what was configured for
	 * {@link #tearDown()}.
	 */
	private void startRegistry() throws Exception {
		_serversBefore = new HashMap<>(registryConfig().getMcpServers());
		useServers(Map.of(SERVER, tokenServer()));
	}

	/**
	 * Restarts the registry with the given servers.
	 */
	private static void useServers(Map<String, McpServerRegistry.McpServerConfig> servers) throws Exception {
		update(registryConfig(), McpServerRegistry.Config.MCP_SERVERS, servers);
		ModuleUtil.INSTANCE.restart(McpServerRegistry.Module.INSTANCE);
	}

	/**
	 * The server of the test: in the context of the person, with a sign-in by token that has a
	 * label and a hint.
	 */
	private McpServerRegistry.McpServerConfig tokenServer() throws Exception {
		return server(SERVER, "<sign-in class='" + TokenSignIn.class.getName() + "' description='A test service.'>"
			+ "<label><en>" + LABEL + "</en><de>" + LABEL + "</de></label>"
			+ "<hint><en>Create a token at the test service.</en><de>Erstellen Sie ein Token beim Testdienst.</de></hint>"
			+ "</sign-in>");
	}

	/**
	 * A server with a sign-in by OAuth and without a hint. Nobody signs in there: the address of
	 * its authorization server is never asked.
	 */
	private McpServerRegistry.McpServerConfig oauthServer() throws Exception {
		return server(OAUTH_SERVER, "<sign-in class='" + OAuthSignIn.class.getName() + "' description='A test service.'"
			+ " client-id='settings-test' issuer='http://127.0.0.1:" + _server.getAddress().getPort() + "/realm'/>");
	}

	private McpServerRegistry.McpServerConfig server(String name, String signIn) throws Exception {
		String xml = "<server xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + McpServerRegistry.McpServerConfig.class.getName() + "'"
			+ " name='" + name + "' tool-timeout-seconds='" + TOOL_TIMEOUT_SECONDS + "'>"
			+ "<transport class='" + HttpMcpTransport.class.getName() + "' url='http://127.0.0.1:"
			+ _server.getAddress().getPort() + "/mcp'>"
			+ signIn
			+ "</transport></server>";
		return (McpServerRegistry.McpServerConfig) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	/**
	 * How the dialog shows the given attribute of the given entry, which it edits.
	 */
	private static FormVisibility mode(TLObject entry, String attribute) {
		return DynamicVisibility.mode(entry, entry.tType().getPart(attribute), true);
	}

	private static McpServerRegistry.Config<?> registryConfig() throws Exception {
		return (McpServerRegistry.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(McpServerRegistry.class);
	}

	private static void update(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	/**
	 * Plays the MCP server: answers the requests that carry the token of Anna, refuses all others.
	 */
	private void handle(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String authorization = exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION);
		String session = exchange.getRequestHeaders().getFirst(SESSION_HEADER);
		Matcher method = METHOD.matcher(body);
		boolean post = "POST".equals(exchange.getRequestMethod());
		String name = post ? (method.find() ? method.group(1) : null) : exchange.getRequestMethod();
		synchronized (_requests) {
			_requests.add(name + " " + session);
		}
		if (_delay > 0) {
			try {
				Thread.sleep(_delay);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		}
		if (_unavailable) {
			reply(exchange, HttpURLConnection.HTTP_UNAVAILABLE, null);
			return;
		}
		if (!post) {
			// The stream of server messages (GET) and the end of a session (DELETE): not offered.
			reply(exchange, HttpURLConnection.HTTP_BAD_METHOD, null);
			return;
		}
		if (!(CredentialProvider.BEARER + " " + _annaToken).equals(authorization)) {
			reply(exchange, HttpURLConnection.HTTP_UNAUTHORIZED, null);
			return;
		}
		Matcher id = ID.matcher(body);
		if (name == null || !id.find()) {
			reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
		} else if ("initialize".equals(name)) {
			Matcher version = PROTOCOL_VERSION.matcher(body);
			String protocolVersion = version.find() ? version.group(1) : "2025-06-18";
			synchronized (_requests) {
				exchange.getResponseHeaders().set(SESSION_HEADER, "session-" + ++_sessionCount);
			}
			reply(exchange, HttpURLConnection.HTTP_OK, "{\"jsonrpc\":\"2.0\",\"id\":" + id.group(1)
				+ ",\"result\":{\"protocolVersion\":\"" + protocolVersion + "\",\"capabilities\":{\"tools\":{}},"
				+ "\"serverInfo\":{\"name\":\"mock\",\"version\":\"1.0.0\"}}}");
		} else {
			reply(exchange, HttpURLConnection.HTTP_OK,
				"{\"jsonrpc\":\"2.0\",\"id\":" + id.group(1) + ",\"result\":{\"tools\":[]}}");
		}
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

	private Person newPerson(String name) {
		Person person = TestPerson.createPerson("mcp-settings-" + name + "-" + UUID.randomUUID());
		_persons.add(person);
		return person;
	}

	private static String newKey() throws Exception {
		KeyGenerator generator = KeyGenerator.getInstance("AES");
		generator.init(256);
		return new String(Base64.getEncoder().encode(generator.generateKey().getEncoded()), StandardCharsets.US_ASCII);
	}

	/**
	 * Creates the test suite: the sign-ins need persons and their model, and the registry runs as
	 * the service of the application, as the action and the script functions use it.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestMcpSignInSettings.class);
		test = ServiceTestSetup.createSetup(test, TypeIndex.Module.INSTANCE, ModelService.Module.INSTANCE,
			SecretStoreService.Module.INSTANCE, McpSignInService.Module.INSTANCE, McpServerRegistry.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
