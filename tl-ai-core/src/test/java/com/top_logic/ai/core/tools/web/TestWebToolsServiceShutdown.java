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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.LiveThreads;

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

	private static final Duration PATIENCE = Duration.ofSeconds(20);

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
		TestResources.closeAll();
		// The setup of the suite expects the service to be running when it stops it.
		ModuleUtil.INSTANCE.startUp(WebToolsService.Module.INSTANCE);
		super.tearDown();
	}

	/**
	 * After a use, shutting the service down ends the accept thread of the proxy, closes its
	 * listening socket and ends the selector thread of its client.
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
		assertFalse(egress.client().isTerminated());

		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		assertNull(WebToolsService.getInstance());
		assertTrue("The client ends with the service.", egress.client().awaitTermination(PATIENCE));
		LiveThreads.named(ACCEPT_THREAD).assertNoneStartedSince("The proxy ends with the service",
			_acceptorsBefore);
		LiveThreads.httpClientSelectors().assertNoneStartedSince("The client ends with the service",
			_selectorsBefore);
		assertTrue("The proxy no longer listens.", egress.proxy().isClosed());
		assertNull("A stopped service starts no proxy.", service.egress());
		assertNull(service.startedEgress());
	}

	/**
	 * A service nothing was fetched through starts neither a proxy nor a client, also when the tool
	 * refuses addresses before connecting.
	 */
	public void testNoProxyWithoutFetch() throws Exception {
		WebToolsService service = WebToolsService.getInstance();
		WebFetchTool tool = TestResources.closeAfterTest(new WebFetchTool());

		assertTrue(tool.webFetch(LOOPBACK_URL, null).startsWith("Error:"));
		assertTrue(tool.webFetch("https://nowhere.invalid/", null).contains("could not resolve host"));

		assertNull("A refused address starts no proxy.", service.startedEgress());

		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		assertNull(service.startedEgress());
		LiveThreads.named(ACCEPT_THREAD).assertNoneStartedSince("No proxy without a fetch", _acceptorsBefore);
		LiveThreads.httpClientSelectors().assertNoneStartedSince("No client without a fetch", _selectorsBefore);
	}

	/**
	 * Without the service, a fetch is refused with a tool error and starts nothing, while an
	 * address the tool refuses without connecting is still answered with its own reason.
	 */
	public void testNoFetchWithoutService() throws Exception {
		WebFetchTool tool = TestResources.closeAfterTest(new WebFetchTool());
		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		assertEquals(WebFetchTool.NO_SERVICE_REFUSAL, tool.webFetch(PUBLIC_URL, null));
		assertTrue(tool.webFetch("https://nowhere.invalid/", null).contains("could not resolve host"));

		LiveThreads.named(ACCEPT_THREAD).assertNoneStartedSince("No proxy without the service", _acceptorsBefore);
		LiveThreads.httpClientSelectors().assertNoneStartedSince("No client without the service",
			_selectorsBefore);
	}

	/**
	 * A tool created before a restart of the service fetches through the proxy of the service
	 * running at the time of the fetch.
	 */
	public void testProxyOfTheRunningService() throws Exception {
		WebToolsService first = WebToolsService.getInstance();
		WebToolsService.Egress firstEgress = first.egress();
		assertTrue(accepts(firstEgress.proxy().port()));

		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);
		ModuleUtil.INSTANCE.startUp(WebToolsService.Module.INSTANCE);

		WebToolsService second = WebToolsService.getInstance();
		assertNotSame(first, second);
		assertNull("The proxy is not carried over a restart.", second.startedEgress());
		assertTrue("The proxy of the stopped service no longer listens.", firstEgress.proxy().isClosed());
		LiveThreads.named(ACCEPT_THREAD).assertNoneStartedSince("The proxy ends with its service",
			_acceptorsBefore);

		WebToolsService.Egress secondEgress = second.egress();
		assertNotSame(firstEgress.proxy(), secondEgress.proxy());
		assertTrue(accepts(secondEgress.proxy().port()));
	}

	/**
	 * Shutting the service down ends the client of its search engine.
	 */
	public void testShutdownEndsSearchEngine() throws Exception {
		// The service under test is created here, with a search engine of its own.
		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		HttpServer api = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		AtomicInteger requests = new AtomicInteger();
		api.createContext("/", exchange -> {
			requests.incrementAndGet();
			byte[] answer = "{\"web\":{\"results\":[]}}".getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		api.start();
		try {
			BraveSearchEngine.Config engine = TypedConfiguration.newConfigItem(BraveSearchEngine.Config.class);
			set(engine, BraveSearchEngine.Config.API_KEY, FixedSecretSource.config("test-key"));
			set(engine, BraveSearchEngine.Config.BASE_URL,
				"http://127.0.0.1:" + api.getAddress().getPort() + "/res/v1/web/search");
			@SuppressWarnings("unchecked")
			WebToolsService.Config<WebToolsService> config =
				(WebToolsService.Config<WebToolsService>) TypedConfiguration.newConfigItem(WebToolsService.Config.class);
			set(config, WebToolsService.Config.SEARCH_ENGINE, engine);

			WebToolsService service =
				new WebToolsService(new DefaultInstantiationContext(TestWebToolsServiceShutdown.class), config);
			service.startUp();
			try {
				WebSearchResults results = service.getSearchEngine().search(WebSearchQuery.of("q", 5));
				assertTrue(results.hits().isEmpty());
				assertEquals("The engine has sent a request.", 1, requests.get());
			} finally {
				service.shutDown();
			}

			LiveThreads.httpClientSelectors().assertNoneStartedSince("The client of the search engine ends with the service",
				_selectorsBefore);
		} finally {
			api.stop(0);
		}
	}

	/**
	 * A search engine that fails to close does not keep the service from ending its proxy and the
	 * client of the proxy.
	 */
	public void testFailingSearchEngineDoesNotKeepTheProxy() throws Exception {
		// The service under test is created here, with a search engine of its own.
		ModuleUtil.INSTANCE.shutDown(WebToolsService.Module.INSTANCE);

		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<UnclosableEngine> engine = TypedConfiguration.newConfigItem(PolymorphicConfiguration.class);
		engine.setImplementationClass(UnclosableEngine.class);
		@SuppressWarnings("unchecked")
		WebToolsService.Config<WebToolsService> config =
			(WebToolsService.Config<WebToolsService>) TypedConfiguration.newConfigItem(WebToolsService.Config.class);
		set(config, WebToolsService.Config.SEARCH_ENGINE, engine);

		WebToolsService service =
			new WebToolsService(new DefaultInstantiationContext(TestWebToolsServiceShutdown.class), config);
		service.startUp();
		WebToolsService.Egress egress = service.egress();
		assertTrue(accepts(egress.proxy().port()));
		try {
			service.shutDown();
			fail("The failure of the search engine is reported.");
		} catch (IllegalStateException ex) {
			assertEquals(UnclosableEngine.MESSAGE, ex.getMessage());
		}

		assertTrue("The client of the proxy ends.", egress.client().awaitTermination(PATIENCE));
		assertTrue("The proxy no longer listens.", egress.proxy().isClosed());
		LiveThreads.named(ACCEPT_THREAD).assertNoneStartedSince("The proxy ends with the service",
			_acceptorsBefore);
		assertNull(WebToolsService.getInstance());
	}

	/** A search engine that fails to close. */
	public static class UnclosableEngine implements WebSearchEngine {

		/** The message of the failure. */
		static final String MESSAGE = "The engine does not close.";

		@Override
		public WebSearchResults search(WebSearchQuery query) {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean supportsFreshness() {
			return false;
		}

		@Override
		public boolean supportsLanguage() {
			return false;
		}

		@Override
		public void close() {
			throw new IllegalStateException(MESSAGE);
		}
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/**
	 * Whether a connection to the given port is accepted. Only meaningful for the port of a running
	 * proxy: the port of a closed one is free to be bound again by anyone.
	 */
	private static boolean accepts(int port) {
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MILLIS);
			return true;
		} catch (IOException ex) {
			return false;
		}
	}

}
