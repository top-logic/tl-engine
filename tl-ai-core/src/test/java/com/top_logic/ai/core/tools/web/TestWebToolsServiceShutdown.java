/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.junit.LiveThreads;
import com.top_logic.basic.module.ModuleUtil;

/**
 * Tests that {@link WebToolsService} owns the way out of {@link WebFetchTool}: the proxy and its
 * client start with the first fetch and end with the service.
 */
public class TestWebToolsServiceShutdown extends TestCase {

	/** The name {@link FilteringProxy} gives the thread accepting its connections. */
	private static final String ACCEPT_THREAD = "browser-filter-proxy-accept";

	/** An address the proxy refuses to connect to, so that no request leaves the test. */
	private static final String LOOPBACK_URL = "http://127.0.0.1:9/";

	/** A public address given literally: it passes the checks of the tool without a name lookup. */
	private static final String PUBLIC_URL = "http://8.8.8.8/";

	private static final int CONNECT_TIMEOUT_MILLIS = 5000;

	private Set<Thread> _acceptorsBefore;

	private Set<Thread> _selectorsBefore;

	/**
	 * The setup starts the service with its dependencies; each test restarts it to get a service
	 * nothing was fetched through.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestWebToolsServiceShutdown.class)),
				WebToolsService.Module.INSTANCE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);
		_acceptorsBefore = LiveThreads.named(ACCEPT_THREAD).live();
		_selectorsBefore = LiveThreads.httpClientSelectors().live();
		ModuleUtil.INSTANCE.startUp(WebToolsService.Module.INSTANCE);
	}

	@Override
	protected void tearDown() throws Exception {
		// The setup of the suite expects the service to be running when it stops it.
		ModuleUtil.INSTANCE.startUp(WebToolsService.Module.INSTANCE);
		super.tearDown();
	}

	/**
	 * After a use, shutting the service down ends the accept thread of the proxy, closes its port
	 * and ends the selector thread of its client.
	 */
	public void testShutdownEndsProxyAndClient() throws Exception {
		WebToolsService service = WebToolsService.getInstance();
		assertNull("Nothing is started before the first use.", service.startedEgress());

		WebToolsService.Egress egress = service.egress();
		assertNotNull(egress);
		assertSame("The proxy is started once.", egress, service.egress());

		HttpResponse<Void> response = egress.client()
			.send(HttpRequest.newBuilder(URI.create(LOOPBACK_URL)).GET().build(), BodyHandlers.discarding());
		assertEquals("The request went through the proxy, which refuses a private address.", 403,
			response.statusCode());
		assertTrue(response.headers().firstValue(FilteringProxy.REFUSAL_HEADER).isPresent());

		int port = egress.proxy().port();
		assertTrue("The proxy accepts connections while the service runs.", accepts(port));
		assertEquals(1, LiveThreads.named(ACCEPT_THREAD).startedSince(_acceptorsBefore).size());
		assertEquals(1, LiveThreads.httpClientSelectors().startedSince(_selectorsBefore).size());

		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		assertNull(WebToolsService.getInstance());
		LiveThreads.named(ACCEPT_THREAD).assertNoneStartedSince("The proxy ends with the service",
			_acceptorsBefore);
		LiveThreads.httpClientSelectors().assertNoneStartedSince("The client ends with the service",
			_selectorsBefore);
		assertFalse("The port of the proxy is closed.", accepts(port));
		assertNull("A stopped service starts no proxy.", service.egress());
		assertNull(service.startedEgress());
	}

	/**
	 * A service nothing was fetched through starts neither a proxy nor a client, also when the tool
	 * refuses addresses before connecting.
	 */
	public void testNoProxyWithoutFetch() throws Exception {
		WebToolsService service = WebToolsService.getInstance();
		WebFetchTool tool = new WebFetchTool();

		assertTrue(tool.webFetch(LOOPBACK_URL, null).startsWith("Error:"));
		assertTrue(tool.webFetch("https://nowhere.invalid/", null).contains("could not resolve host"));

		assertNull("A refused address starts no proxy.", service.startedEgress());
		assertTrue(LiveThreads.named(ACCEPT_THREAD).startedSince(_acceptorsBefore).isEmpty());
		assertTrue(LiveThreads.httpClientSelectors().startedSince(_selectorsBefore).isEmpty());

		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		assertNull(service.startedEgress());
		assertTrue(LiveThreads.named(ACCEPT_THREAD).startedSince(_acceptorsBefore).isEmpty());
	}

	/**
	 * Without the service, a fetch is refused with a tool error and starts nothing, while an
	 * address the tool refuses without connecting is still answered with its own reason.
	 */
	public void testNoFetchWithoutService() {
		WebFetchTool tool = new WebFetchTool();
		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		assertEquals(WebFetchTool.NO_SERVICE_REFUSAL, tool.webFetch(PUBLIC_URL, null));
		assertTrue(tool.webFetch("https://nowhere.invalid/", null).contains("could not resolve host"));

		assertTrue(LiveThreads.named(ACCEPT_THREAD).startedSince(_acceptorsBefore).isEmpty());
		assertTrue(LiveThreads.httpClientSelectors().startedSince(_selectorsBefore).isEmpty());
	}

	/**
	 * A tool created before a restart of the service fetches through the proxy of the service
	 * running at the time of the fetch.
	 */
	public void testProxyOfTheRunningService() throws Exception {
		WebToolsService first = WebToolsService.getInstance();
		WebToolsService.Egress firstEgress = first.egress();
		int firstPort = firstEgress.proxy().port();

		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);
		ModuleUtil.INSTANCE.startUp(WebToolsService.Module.INSTANCE);

		WebToolsService second = WebToolsService.getInstance();
		assertNotSame(first, second);
		assertNull("The proxy is not carried over a restart.", second.startedEgress());
		assertFalse(accepts(firstPort));

		WebToolsService.Egress secondEgress = second.egress();
		assertNotSame(firstEgress.proxy(), secondEgress.proxy());
		assertTrue(accepts(secondEgress.proxy().port()));
	}

	private static boolean accepts(int port) {
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MILLIS);
			return true;
		} catch (IOException ex) {
			return false;
		}
	}

}
