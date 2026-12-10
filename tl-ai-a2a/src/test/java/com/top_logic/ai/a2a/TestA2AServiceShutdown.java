/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.a2a.client.A2AClient;
import com.top_logic.ai.a2a.client.RemoteAgents.RemoteAgent;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests that a step of the shutdown of the {@link A2AService} that fails does not keep the steps
 * after it from running.
 */
public class TestA2AServiceShutdown extends TestCase {

	private static final String CARD = "{\"name\":\"Alpha\",\"description\":\"Echoes.\"}";

	private static final String FAILURE = "The runs do not stop.";

	private static final Duration PATIENCE = Duration.ofSeconds(20);

	private HttpServer _server;

	/**
	 * Parsing the service configuration needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestA2AServiceShutdown.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", exchange -> {
			byte[] answer = CARD.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		super.tearDown();
	}

	/**
	 * When stopping the runs fails, the clients of the remote agents end all the same, and the
	 * failure is reported.
	 */
	public void testFailingStepDoesNotKeepTheRemoteAgents() throws Exception {
		A2AService.Config<?> config = (A2AService.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(
			"<service xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + A2AService.Config.class.getName() + "'"
				+ " class='" + A2AService.class.getName() + "' app='beta'/>"));
		A2AService service = new A2AService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config) {
			@Override
			void stopRuns() {
				super.stopRuns();
				throw new IllegalStateException(FAILURE);
			}
		};
		service.startUp();
		RemoteAgent alpha = new RemoteAgent("alpha",
			"http://127.0.0.1:" + _server.getAddress().getPort() + "/a2a/alpha/agent-card.json", List.of(), null,
			A2AClient.NO_CREDENTIALS);
		service.remoteAgents().add(alpha);
		assertEquals("Alpha", service.remoteAgents().card(alpha).get("name"));
		HttpClient client = alpha.httpClient();
		assertFalse(client.isTerminated());

		try {
			service.shutDown();
			fail("The failure of the step is reported.");
		} catch (IllegalStateException ex) {
			assertEquals(FAILURE, ex.getMessage());
		}

		assertTrue("The clients of the remote agents end.", client.awaitTermination(PATIENCE));
		assertNull(A2AService.getInstance());
	}

}
