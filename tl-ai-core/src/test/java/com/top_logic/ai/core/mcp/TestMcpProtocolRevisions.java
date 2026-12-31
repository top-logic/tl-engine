/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.File;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.mcp.FakeMcpServer.McpRequest;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.basic.io.character.CharacterContents;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * Tests that {@link McpClientConnection} finds out which kind of protocol revision a server speaks,
 * and that both kinds work the same way: tools, calls, credentials, refusals and the stop of a run.
 *
 * <p>
 * The server of the revision 2026-07-28 is the one of the MCP library ({@link StatelessTestServer}).
 * The server with sessions is a {@link FakeMcpServer}. The servers that run as a process are
 * {@link StdioTestServer}s.
 * </p>
 */
public class TestMcpProtocolRevisions extends BasicTestCase {

	private static final String TOOL = "echo";

	private static final String DISCOVER = "server/discover";

	private static final String INITIALIZE = "initialize";

	private static final String TOOLS_CALL = "tools/call";

	private static final int TIMEOUT_SECONDS = 10;

	private StatelessTestServer _stateless;

	private FakeMcpServer _session;

	/** The methods the server with sessions received. */
	private final List<String> _sessionMethods = Collections.synchronizedList(new ArrayList<>());

	/** How the server with sessions refuses a request before <code>initialize</code>. */
	private volatile int _refusal = HttpURLConnection.HTTP_BAD_REQUEST;

	private McpClientConnection _connection;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_stateless = new StatelessTestServer();
		_stateless.addTool(TOOL, request -> StatelessTestServer.text("stateless " + request.arguments().get("word")));
		_session = new FakeMcpServer();
		_session.handle("/", exchange -> {
			McpRequest request = FakeMcpServer.read(exchange);
			_sessionMethods.add(request.method());
			if (!request.post()) {
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_BAD_METHOD, null);
			} else if (request.id() == null) {
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_ACCEPTED, null);
			} else if (INITIALIZE.equals(request.method())) {
				exchange.getResponseHeaders().set(FakeMcpServer.SESSION_HEADER, "session-1");
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_OK,
					FakeMcpServer.initializeResult(request, false));
			} else if (request.session() == null) {
				FakeMcpServer.reply(exchange, _refusal, null);
			} else {
				FakeMcpServer.reply(exchange, HttpURLConnection.HTTP_OK,
					FakeMcpServer.result(request.id(), "tools/list".equals(request.method())
						? "{\"tools\":[" + FakeMcpServer.tool(TOOL, "A test tool.") + "]}"
						: FakeMcpServer.textResult("session")));
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		if (_connection != null) {
			_connection.close();
		}
		_session.stop();
		_stateless.close();
		super.tearDown();
	}

	/** A server of the revision 2026-07-28 is used without a session. */
	public void testStatelessServer() throws Exception {
		McpServerProtocol protocol = new McpServerProtocol();
		connect(_stateless.url(), null, protocol);

		assertEquals(McpServerProtocol.Kind.STATELESS, protocol.kind());
		assertTrue(_connection.isConnected());
		assertEquals(List.of(TOOL), toolNames());
		assertEquals("stateless hello", call(Map.of("word", "hello")));
		assertEquals("The first request finds out the revision.", DISCOVER, _stateless.methods().get(0));
		assertFalse("No request of a session.", _stateless.methods().contains("null"));
	}

	/** A server that knows only sessions refuses the first request, in one of several ways. */
	public void testSessionServer() throws Exception {
		for (int refusal : List.of(HttpURLConnection.HTTP_BAD_REQUEST, HttpURLConnection.HTTP_NOT_FOUND,
			HttpURLConnection.HTTP_BAD_METHOD)) {
			_refusal = refusal;
			_sessionMethods.clear();
			McpServerProtocol protocol = new McpServerProtocol();

			connect(_session.baseUrl() + "/mcp", null, protocol);

			assertEquals(McpServerProtocol.Kind.SESSION, protocol.kind());
			assertEquals(List.of(DISCOVER, INITIALIZE), _sessionMethods.subList(0, 2));
			assertEquals(List.of(TOOL), toolNames());
			assertEquals("session", call(Map.of()));

			// The next connection to the same server knows.
			_connection.close();
			_sessionMethods.clear();
			connect(_session.baseUrl() + "/mcp", null, protocol);
			assertEquals(INITIALIZE, _sessionMethods.get(0));
			assertFalse(_sessionMethods.contains(DISCOVER));
			_connection.close();
		}
	}

	/** A server that was updated to the revision 2026-07-28 is found out anew. */
	public void testUpdatedServerIsFoundOutAnew() throws Exception {
		McpServerProtocol protocol = new McpServerProtocol();
		protocol.setKind(McpServerProtocol.Kind.SESSION);

		connect(_stateless.url(), null, protocol);

		assertEquals(McpServerProtocol.Kind.STATELESS, protocol.kind());
		assertEquals("stateless x", call(Map.of("word", "x")));
	}

	/** A server that does not exist is no server of another revision: the failure is reported. */
	public void testUnreachableServer() throws Exception {
		String url = _stateless.url();
		_stateless.close();
		McpServerProtocol protocol = new McpServerProtocol();
		try {
			connect(url, null, protocol);
			fail("Nobody answers.");
		} catch (RuntimeException expected) {
			assertNull(protocol.kind());
		}
	}

	/** A rejected request (HTTP 401) is repeated once, with fresh credentials. */
	public void testRejectedCredentialsAreRenewedOnce() throws Exception {
		TestCredentials credentials = new TestCredentials("old");
		_stateless.requireToken("old");
		connect(_stateless.url(), credentials, new McpServerProtocol());
		_stateless.requireToken("new");
		credentials._next = "new";

		assertEquals("stateless a", call(Map.of("word", "a")));

		assertEquals(1, credentials._invalidated);
		assertEquals(List.of("Bearer old", "Bearer new"), authorizationsOfCalls());

		// Fresh credentials that are refused too: no further repeat, and the failure says why.
		_stateless.requireToken("other");
		int before = authorizationsOfCalls().size();
		try {
			call(Map.of("word", "b"));
			fail("The server refuses the credentials.");
		} catch (RuntimeException ex) {
			assertTrue(McpClientConnection.isUnauthorized(ex));
		}
		assertEquals(before + 2, authorizationsOfCalls().size());
	}

	/** A server that asks for a sign-in says nothing about its revision. */
	public void testRefusedDiscoverIsNoOtherRevision() throws Exception {
		_stateless.requireToken("secret");
		McpServerProtocol protocol = new McpServerProtocol();
		try {
			connect(_stateless.url(), null, protocol);
			fail("The server refuses the request.");
		} catch (RuntimeException ex) {
			assertTrue(McpClientConnection.isUnauthorized(ex));
		}
		assertNull(protocol.kind());
		assertEquals(List.of(DISCOVER), _stateless.methods());
	}

	/** A call refused for missing rights (HTTP 403) names the scope and is not repeated. */
	public void testRefusedPermission() throws Exception {
		connect(_stateless.url(), new TestCredentials("token"), new McpServerProtocol());
		_stateless.refuseCalls("write:issue");

		try {
			call(Map.of());
			fail("The server refuses the call.");
		} catch (RuntimeException ex) {
			assertEquals(HttpURLConnection.HTTP_FORBIDDEN, McpClientConnection.refusalStatus(ex));
			assertEquals("write:issue", McpClientConnection.missingScope(ex));
		}
		assertEquals(1, authorizationsOfCalls().size());
	}

	/** The stop of a run ends the wait for the answer to a call. */
	public void testStopEndsTheCall() throws Exception {
		CountDownLatch received = new CountDownLatch(1);
		CountDownLatch answered = new CountDownLatch(1);
		_stateless.addTool("slow", request -> {
			received.countDown();
			try {
				answered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			return StatelessTestServer.text("late");
		});
		connect(_stateless.url(), null, new McpServerProtocol());
		CancellationToken run = new CancellationToken();
		AtomicReference<Throwable> end = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(run)) {
				_connection.callTool(McpToolCall.unattended("slow", Map.of()));
			} catch (Throwable ex) {
				end.set(ex);
			}
		}, "run");
		thread.start();
		try {
			assertTrue(received.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
			run.cancel();
			thread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS / 2));
			assertFalse("The run still waits.", thread.isAlive());
			assertTrue(String.valueOf(end.get()), end.get() instanceof CancellationException);
		} finally {
			answered.countDown();
		}
	}

	/** Tools that change at the server are asked for anew. */
	public void testChangedTools() throws Exception {
		connect(_stateless.url(), null, new McpServerProtocol());
		waitUntil("No subscription.", () -> _stateless.methods().contains("subscriptions/listen"));

		_stateless.addTool("second", request -> StatelessTestServer.text("2"));

		waitUntil("The new tool is unknown.", () -> toolNames().contains("second"));
	}

	/** A server that runs as a process and speaks the revision 2026-07-28. */
	public void testStatelessProcess() throws Exception {
		assertProcess(StdioTestServer.STATELESS, McpServerProtocol.Kind.STATELESS, TIMEOUT_SECONDS * 2);
	}

	/** A server that runs as a process and answers an unknown request with an error. */
	public void testSessionProcess() throws Exception {
		assertProcess(StdioTestServer.SESSION, McpServerProtocol.Kind.SESSION, TIMEOUT_SECONDS * 2);
	}

	/** A server that runs as a process and does not answer an unknown request at all. */
	public void testSilentSessionProcess() throws Exception {
		assertProcess(StdioTestServer.SILENT, McpServerProtocol.Kind.SESSION, 5);
	}

	private void assertProcess(String server, McpServerProtocol.Kind expected, int timeoutSeconds) throws Exception {
		String java = new File(System.getProperty("java.home"), "bin/java").getPath();
		String xml = "<transport xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + StdioMcpTransport.Config.class.getName() + "'"
			+ " class='" + StdioMcpTransport.class.getName() + "'"
			+ " command='" + java + "' args='" + StdioTestServer.class.getName() + "," + server + "'>"
			+ "<env><entry name='CLASSPATH' value='" + System.getProperty("java.class.path") + "'/></env>"
			+ "</transport>";
		_connection = new McpClientConnection("test", transport(xml, McpTransportConfig.class), timeoutSeconds);
		_connection.connect();

		assertEquals(List.of(StdioTestServer.TOOL), toolNames());
		McpToolOutcome outcome = _connection.callTool(McpToolCall.unattended(StdioTestServer.TOOL, Map.of()));
		assertEquals(server, text(outcome));
		assertEquals(expected, _connection.kind());
	}

	private void connect(String url, CredentialProvider credentials, McpServerProtocol protocol) throws Exception {
		String xml = "<transport xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + HttpMcpTransport.Config.class.getName() + "'"
			+ " class='" + HttpMcpTransport.class.getName() + "' url='" + url + "'/>";
		_connection = new McpClientConnection("test", transport(xml, HttpMcpTransport.class), TIMEOUT_SECONDS,
			credentials, protocol);
		_connection.connect();
	}

	private static <T extends McpTransportConfig> T transport(String xml, Class<T> type) throws Exception {
		return type.cast(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(PolymorphicConfiguration<?>) TypedConfiguration.parse(CharacterContents.newContent(xml))));
	}

	private List<String> toolNames() {
		return _connection.tools().stream().map(McpSchema.Tool::name).toList();
	}

	private String call(Map<String, Object> arguments) {
		return text(_connection.callTool(McpToolCall.unattended(TOOL, arguments)));
	}

	private static String text(McpToolOutcome outcome) {
		McpSchema.CallToolResult result = ((McpToolOutcome.Completed) outcome).result();
		return ((McpSchema.TextContent) result.content().get(0)).text();
	}

	private List<String> authorizationsOfCalls() {
		return _stateless.requests().stream().filter(request -> TOOLS_CALL.equals(request.method()))
			.map(StatelessTestServer.Received::authorization).toList();
	}

	static void waitUntil(String failure, BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (!condition.getAsBoolean()) {
			if (System.nanoTime() > deadline) {
				fail(failure);
			}
			Thread.sleep(20);
		}
	}

	/** Credentials with a token that is replaced when it is invalidated. */
	private static final class TestCredentials implements CredentialProvider {

		private String _token;

		private String _next;

		private int _invalidated;

		TestCredentials(String token) {
			_token = token;
			_next = token;
		}

		@Override
		public synchronized void authenticate(RequestAuthentication request) {
			request.setHeader(AUTHORIZATION, McpTestSupport.bearer(_token));
		}

		@Override
		public synchronized void invalidate() {
			_invalidated++;
			_token = _next;
		}

	}

	/**
	 * Parsing the transport configuration needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestMcpProtocolRevisions.class);
	}

}
