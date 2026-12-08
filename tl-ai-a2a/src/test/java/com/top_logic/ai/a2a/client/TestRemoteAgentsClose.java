/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.client;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.a2a.A2AService;
import com.top_logic.ai.a2a.client.RemoteAgents.RemoteAgent;
import com.top_logic.ai.core.junit.LiveThreads;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.LazyHttpClient;
import com.top_logic.basic.credential.UnclosableHttpClient;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests that the HTTP clients of the remote agents and the thread watching their streams end with
 * {@link RemoteAgents#close()}, which the {@link A2AService} calls when it shuts down, and that a
 * service that is not started leaves no client.
 */
public class TestRemoteAgentsClose extends TestCase {

	private static final String CARD = "{\"name\":\"Alpha\",\"description\":\"Echoes.\"}";

	private static final String STREAM_PATH = "/a2a/alpha/stream";

	private static final Duration PATIENCE = Duration.ofSeconds(20);

	private HttpServer _server;

	private String _cardUrl;

	private Set<Thread> _selectorsBefore;

	/**
	 * Parsing the service configuration needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestRemoteAgentsClose.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
		_cardUrl = "http://127.0.0.1:" + _server.getAddress().getPort() + "/a2a/alpha/agent-card.json";
		_selectorsBefore = LiveThreads.httpClientSelectors().live();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		super.tearDown();
	}

	private void handle(HttpExchange exchange) throws IOException {
		exchange.getRequestBody().readAllBytes();
		boolean stream = STREAM_PATH.equals(exchange.getRequestURI().getPath());
		byte[] answer = (stream ? "data: {\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"kind\":\"message\"}}\n\n" : CARD)
			.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", stream ? "text/event-stream" : "application/json");
		exchange.sendResponseHeaders(200, answer.length);
		exchange.getResponseBody().write(answer);
		exchange.close();
	}

	/**
	 * An agent has no client before its first request; closing the remote agents ends the client
	 * of each agent, and replacing an agent ends the client of the replaced one only.
	 */
	public void testCloseEndsClients() throws Exception {
		RemoteAgents agents = new RemoteAgents(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, List.of());
		HttpClient alphaClient;
		RemoteAgent replacement;
		try {
			agents.add(agent("alpha"));
			RemoteAgent beta = agent("beta");
			agents.add(beta);
			LiveThreads.httpClientSelectors().assertNoneStartedSince("An agent has no client before its first request",
				_selectorsBefore);

			Map<String, Object> card = agents.card(agents.get("alpha"));
			assertEquals("Alpha", card.get("name"));
			alphaClient = agents.get("alpha").httpClient();
			HttpClient betaClient = beta.httpClient();
			assertNotSame("Each agent has a client of its own.", alphaClient, betaClient);

			replacement = agent("beta");
			agents.add(replacement);
			assertSame(replacement, agents.get("beta"));
			assertTrue("The client of the replaced agent ends at once.", betaClient.awaitTermination(PATIENCE));
			assertFalse("The client of another agent lives on.", alphaClient.isTerminated());
			assertEquals("Alpha", agents.card(agents.get("alpha")).get("name"));

			// Adding the same agent again replaces nothing.
			agents.add(replacement);
			assertFalse(replacement.httpClient().isTerminated());
		} finally {
			agents.close();
		}

		assertTrue(alphaClient.awaitTermination(PATIENCE));
		try {
			replacement.httpClient();
			fail("A closed agent sends no request.");
		} catch (IOException ex) {
			// A request to a closed agent fails like one sent with a closed client.
		}
		LiveThreads.httpClientSelectors().assertNoneStartedSince("The clients end with the remote agents",
			_selectorsBefore);
	}

	/**
	 * Closing the remote agents ends the thread that watches the streams of their client.
	 */
	public void testCloseEndsStreamWatchdog() throws Exception {
		Set<Thread> watchdogsBefore = LiveThreads.named(A2AClient.WATCHDOG_THREAD).live();
		RemoteAgents agents = new RemoteAgents(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, List.of());
		try {
			RemoteAgent alpha = agent("alpha");
			agents.add(alpha);
			List<Map<String, Object>> results = new ArrayList<>();
			agents.client().stream("http://127.0.0.1:" + _server.getAddress().getPort() + STREAM_PATH,
				alpha.httpClient(), alpha.credentials(), "SendStreamingMessage", Map.of(), results::add, 10_000,
				() -> false);
			assertEquals(1, results.size());
			LiveThreads.named(A2AClient.WATCHDOG_THREAD).assertSomeStartedSince("The stream was watched",
				watchdogsBefore);
		} finally {
			agents.close();
		}

		LiveThreads.named(A2AClient.WATCHDOG_THREAD).assertNoneStartedSince("The watchdog ends with the remote agents",
			watchdogsBefore);
	}

	/**
	 * An agent whose client fails to end does not keep the clients of the agents after it from
	 * ending.
	 */
	public void testFailingAgentDoesNotKeepTheOthers() throws Exception {
		RemoteAgents agents = new RemoteAgents(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, List.of());
		UnclosableHttpClient failing = new UnclosableHttpClient();
		RemoteAgent first = new RemoteAgent("first", _cardUrl, List.of(), A2AClient.NO_CREDENTIALS,
			new LazyHttpClient(() -> failing));
		RemoteAgent second = agent("second");
		agents.add(first);
		agents.add(second);
		assertSame(failing, first.httpClient());
		HttpClient secondClient = second.httpClient();

		try {
			agents.close();
			fail("The failure is reported.");
		} catch (IllegalStateException ex) {
			assertEquals(UnclosableHttpClient.MESSAGE, ex.getMessage());
		}

		assertEquals(1, failing.attempts());
		assertTrue("The client of the agent after the failing one ends.", secondClient.awaitTermination(PATIENCE));
	}

	/**
	 * Shutting the service down ends the clients of its remote agents.
	 */
	public void testServiceShutdownEndsClients() throws Exception {
		RunningService service = new RunningService(config(""));
		HttpClient client;
		try {
			service.start();
			RemoteAgent alpha = agent("alpha");
			service.remoteAgents().add(alpha);
			assertEquals("Alpha", service.remoteAgents().card(alpha).get("name"));
			client = alpha.httpClient();
			assertFalse(client.isTerminated());
		} finally {
			service.stop();
		}

		assertTrue("The client ends with the service.", client.awaitTermination(PATIENCE));
	}

	/**
	 * A service whose start fails ends the client of a configured remote agent: such a service is
	 * not shut down.
	 */
	public void testFailedStartEndsClients() throws Exception {
		RunningService service = new RunningService(config(
			"<authentications>"
				+ "<basic-authentication domain='login' in-user-context='true'/>"
				+ "</authentications>"
				+ "<remote-agents>"
				+ "<remote-agent name='alpha' card-url='" + _cardUrl + "'/>"
				+ "</remote-agents>"));
		RemoteAgent alpha = service.remoteAgents().get("alpha");
		assertEquals("Alpha", service.remoteAgents().card(alpha).get("name"));
		HttpClient client = alpha.httpClient();

		try {
			service.start();
			fail("The service must not start with HTTP basic authentication.");
		} catch (ConfigurationError ex) {
			// The start failed.
		}

		assertTrue("The client ends with the failed start.", client.awaitTermination(PATIENCE));
	}

	/**
	 * A service that cannot be created leaves no client (negative case): the agents before the
	 * refused one have no client without a request, and the refused agent is not added.
	 */
	public void testFailedConstructionLeavesNoClient() throws Exception {
		A2AService.Config<?> config = config(
			"<remote-agents>"
				+ "<remote-agent name='alpha' card-url='" + _cardUrl + "'/>"
				+ "<remote-agent name='beta' card-url='" + _cardUrl + "' endpoint-origins='not an origin'/>"
				+ "</remote-agents>");

		try {
			new RunningService(config);
			fail("An entry that is not an origin is refused.");
		} catch (RuntimeException ex) {
			// The service is not created.
		}
		LiveThreads.httpClientSelectors().assertNoneStartedSince("A service that is not created has no client",
			_selectorsBefore);

		// A context that collects the errors gets the agents that were accepted only.
		DefaultInstantiationContext collecting = new DefaultInstantiationContext(TestRemoteAgentsClose.class);
		RemoteAgents agents = new RemoteAgents(collecting, config.getRemoteAgents());
		try {
			assertTrue(collecting.hasErrors());
			assertEquals(List.of("alpha"), agents.names());
		} finally {
			agents.close();
		}
		LiveThreads.httpClientSelectors().assertNoneStartedSince("Agents without a request have no client",
			_selectorsBefore);
	}

	private RemoteAgent agent(String name) {
		return new RemoteAgent(name, _cardUrl, List.of(), null, A2AClient.NO_CREDENTIALS);
	}

	private static A2AService.Config<?> config(String content) throws ConfigurationException {
		return (A2AService.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(
			"<service xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + A2AService.Config.class.getName() + "'"
				+ " class='" + A2AService.class.getName() + "' app='beta'>" + content + "</service>"));
	}

	/** The service as a test starts and stops it. */
	private static final class RunningService extends A2AService {

		RunningService(Config<?> config) {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		}

		void start() {
			startUp();
		}

		void stop() {
			shutDown();
		}
	}

}
