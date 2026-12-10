/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Tests that the HTTP clients of the providers the {@link LLMProviderService} hands out belong to
 * the service: each provider has a client of its own, and the clients that are still in use end
 * when the service shuts down.
 */
public class TestLLMProviderServiceShutdown extends TestCase {

	private static final String PROVIDER = "test";

	private static final String MODEL = "m1";

	private static final long PATIENCE_SECONDS = 20;

	private static final Duration PATIENCE = Duration.ofSeconds(PATIENCE_SECONDS);

	private HttpServer _server;

	private ExecutorService _serverPool;

	private final AtomicInteger _requests = new AtomicInteger();

	/** While set, the server sends the headers of an answer and then keeps its body open. */
	private volatile CountDownLatch _holdBody;

	private final CountDownLatch _bodyOpened = new CountDownLatch(1);

	private LLMProviderService _service;

	/**
	 * Parsing provider configurations resolves their nested configuration types through the
	 * <code>TypeIndex</code>, which needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestLLMProviderServiceShutdown.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_serverPool = Executors.newCachedThreadPool();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.setExecutor(_serverPool);
		_server.createContext("/", this::handle);
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		CountDownLatch held = _holdBody;
		if (held != null) {
			held.countDown();
		}
		if (_service != null) {
			LLMProviderServiceFixture.stop(_service);
		}
		_server.stop(0);
		_serverPool.shutdownNow();
		ModelDiscoveryHelper.clearCache();
		super.tearDown();
	}

	private void handle(HttpExchange exchange) throws IOException {
		_requests.incrementAndGet();
		CountDownLatch held = _holdBody;
		if (held == null) {
			exchange.sendResponseHeaders(HttpURLConnection.HTTP_BAD_REQUEST, -1);
			exchange.close();
			return;
		}
		// Later requests are answered at once.
		_holdBody = null;
		exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
		exchange.sendResponseHeaders(HttpURLConnection.HTTP_OK, 0);
		try (OutputStream body = exchange.getResponseBody()) {
			body.write(": waiting\n\n".getBytes());
			body.flush();
			_bodyOpened.countDown();
			held.await(60, TimeUnit.SECONDS);
		} catch (IOException | InterruptedException ex) {
			// The client gave up, or the test ended.
		}
	}

	/**
	 * Shutting the service down ends the client of a provider that is still referenced and has
	 * sent a request.
	 */
	public void testShutdownEndsClientOfProviderInUse() throws Exception {
		_service = start();
		LLMProvider provider = _service.buildProvider(new ModelRef(PROVIDER, MODEL));
		streamOnce(provider);
		HttpClient client = client(provider);
		assertFalse("The client lives while the service runs.", client.isTerminated());

		stop();

		assertTrue("The client ends with the service.", client.awaitTermination(PATIENCE));
		int before = _requests.get();
		try {
			provider.stream(request(), event -> {
				// Not observed.
			});
			fail("A provider of a stopped service sends no request.");
		} catch (ProviderException ex) {
			assertEquals("No request reached the server.", before, _requests.get());
		}
	}

	/**
	 * Each provider of one configured provider sends with a client of its own, so the requests of
	 * two runs share no connection.
	 */
	public void testProvidersUseDifferentClients() throws Exception {
		_service = start();
		LLMProvider first = _service.buildProvider(new ModelRef(PROVIDER, MODEL));
		LLMProvider second = _service.routeProvider(new ModelRef(null, MODEL));
		assertNotSame(first, second);
		assertNotSame(client(first), client(second));

		streamOnce(first);
		streamOnce(second);

		stop();

		assertTrue(client(first).awaitTermination(PATIENCE));
		assertTrue(client(second).awaitTermination(PATIENCE));
	}

	/**
	 * A provider that a configuration creates without the service is not owned by the service: the
	 * shutdown leaves its client alone (negative case).
	 */
	public void testShutdownLeavesClientOfForeignProvider() throws Exception {
		_service = start();
		LLMProvider foreign =
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(providerConfig()).createProvider();
		HttpClient client = client(foreign);
		try {
			stop();

			streamOnce(foreign);
			assertFalse(client.isTerminated());
		} finally {
			HttpClients.close(client);
		}
	}

	/**
	 * A started service has configurations of its own: after a restart, providers send again, with
	 * a client that ends with the restarted service.
	 */
	public void testRestart() throws Exception {
		_service = start();
		LLMProviderConfig firstConfig = _service.getProvider(PROVIDER);
		LLMProvider first = _service.buildProvider(new ModelRef(PROVIDER, MODEL));
		streamOnce(first);
		stop();
		assertTrue(client(first).awaitTermination(PATIENCE));

		_service = start();
		assertNotSame("A start creates the configurations anew.", firstConfig, _service.getProvider(PROVIDER));
		LLMProvider second = _service.buildProvider(new ModelRef(PROVIDER, MODEL));
		streamOnce(second);
		assertEquals(2, _requests.get());
		assertFalse(client(second).isTerminated());
		stop();

		assertTrue("The client ends with the restarted service.", client(second).awaitTermination(PATIENCE));
	}

	/**
	 * Cancelling the request of one provider leaves the other providers of the configuration
	 * sending.
	 */
	public void testCancellationIsPerRequest() throws Exception {
		_service = start();
		LLMProvider cancelled = _service.buildProvider(new ModelRef(PROVIDER, MODEL));
		LLMProvider other = _service.buildProvider(new ModelRef(PROVIDER, MODEL));

		_holdBody = new CountDownLatch(1);
		CancellationToken token = new CancellationToken();
		AtomicReference<Throwable> outcome = new AtomicReference<>();
		CountDownLatch done = new CountDownLatch(1);
		Thread worker = new Thread(() -> {
			try {
				cancelled.stream(request(), new StreamHandler() {
					@Override
					public void onEvent(StreamEvent event) {
						// Not observed.
					}

					@Override
					public CancellationToken cancellation() {
						return token;
					}
				});
			} catch (Throwable ex) {
				outcome.set(ex);
			} finally {
				done.countDown();
			}
		}, getName());
		worker.start();
		assertTrue("The held answer has started.", _bodyOpened.await(PATIENCE_SECONDS, TimeUnit.SECONDS));

		token.cancel();
		assertTrue("The cancelled request returns.", done.await(PATIENCE_SECONDS, TimeUnit.SECONDS));

		int before = _requests.get();
		streamOnce(other);
		assertEquals("The other provider still reaches the server.", before + 1, _requests.get());
	}

	private static HttpClient client(LLMProvider provider) {
		return ((AbstractStreamingProvider) provider)._httpClient;
	}

	private void streamOnce(LLMProvider provider) {
		int before = _requests.get();
		try {
			provider.stream(request(), event -> {
				// Not observed.
			});
		} catch (ProviderException ex) {
			// The server answers with an error, only the request is of interest.
		}
		assertEquals("The request reached the server.", before + 1, _requests.get());
	}

	private static ProviderRequest request() {
		return new ProviderRequest(MODEL, null, List.of(), List.of(), 100);
	}

	private LLMProviderService start() throws ConfigurationException {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		LLMProviderConfig.Config provider = providerConfig();
		config.getProviders().put(provider.getName(), provider);
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		catalog.update(catalog.descriptor().getProperty(ModelCatalogConfig.FETCH_REMOTE_CATALOG), Boolean.FALSE);
		config.update(config.descriptor().getProperty(LLMProviderService.Config.MODEL_CATALOG), catalog);
		return LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestLLMProviderServiceShutdown.class),
			config);
	}

	private void stop() {
		LLMProviderService service = _service;
		_service = null;
		LLMProviderServiceFixture.stop(service);
	}

	private LLMProviderConfig.Config providerConfig() throws ConfigurationException {
		String type = OpenAICompatibleProviderConfig.class.getName();
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + type + "$Config'"
			+ " class='" + type + "' name='" + PROVIDER + "' base-url='http://127.0.0.1:"
			+ _server.getAddress().getPort() + "' models='" + MODEL + "'/>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

}
