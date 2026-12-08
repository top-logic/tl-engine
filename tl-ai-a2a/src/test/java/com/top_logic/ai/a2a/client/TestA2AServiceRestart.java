/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.client;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.basic.module.ServletContextServiceDecorator;
import test.com.top_logic.knowledge.KBSetup;

import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.a2a.A2AService;
import com.top_logic.ai.a2a.client.RemoteAgents.RemoteAgent;
import com.top_logic.basic.module.ModuleUtil;

/**
 * Tests that a restart of the {@link A2AService} through its module gives a service of its own with
 * remote agents of its own: the clients of the stopped service are gone, and the agents of the
 * started one work with a fresh client.
 */
public class TestA2AServiceRestart extends TestCase {

	private static final String CARD = "{\"name\":\"Alpha\",\"description\":\"Echoes.\"}";

	private static final Duration PATIENCE = Duration.ofSeconds(20);

	private HttpServer _server;

	private String _cardUrl;

	/**
	 * Runs the tests with the {@link A2AService} started by its module, which needs a servlet
	 * context and the knowledge base.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(ServletContextServiceDecorator.INSTANCE,
				new TestSuite(TestA2AServiceRestart.class), A2AService.Module.INSTANCE));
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
		_cardUrl = "http://127.0.0.1:" + _server.getAddress().getPort() + "/a2a/alpha/agent-card.json";
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		super.tearDown();
	}

	/**
	 * The module creates the service anew at each start, so a restart leaves no client of the
	 * stopped service and the started one answers with a client of its own.
	 */
	public void testRestartCreatesFreshClients() throws Exception {
		A2AService first = A2AService.getInstance();
		RemoteAgents firstAgents = first.remoteAgents();
		RemoteAgent firstAgent = agent();
		firstAgents.add(firstAgent);
		assertEquals("Alpha", firstAgents.card(firstAgent).get("name"));
		HttpClient firstClient = firstAgent.httpClient();
		assertFalse(firstClient.isTerminated());

		ModuleUtil.INSTANCE.shutDown(A2AService.Module.INSTANCE);
		try {
			assertTrue("The client ends with the service.", firstClient.awaitTermination(PATIENCE));
		} finally {
			ModuleUtil.INSTANCE.startUp(A2AService.Module.INSTANCE);
		}

		A2AService second = A2AService.getInstance();
		assertNotSame("A start creates the service anew.", first, second);
		RemoteAgents secondAgents = second.remoteAgents();
		assertNotSame(firstAgents, secondAgents);
		assertEquals("The started service knows only its configured agents.", List.of(), secondAgents.names());

		RemoteAgent secondAgent = agent();
		secondAgents.add(secondAgent);
		assertEquals("Alpha", secondAgents.card(secondAgent).get("name"));
		assertNotSame("The client of the stopped service is not used again.", firstClient, secondAgent.httpClient());
		assertFalse(secondAgent.httpClient().isTerminated());
	}

	private RemoteAgent agent() {
		return new RemoteAgent("alpha", _cardUrl, List.of(), null, A2AClient.NO_CREDENTIALS);
	}

}
