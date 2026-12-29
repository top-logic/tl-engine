/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationOverlay;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.thread.LiveThreads;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelsDevFetcher;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Tests that the start of {@link LLMProviderService} sends no request for the model catalog, that
 * the download of a catalog update ends at its deadline, and that the catalog the service resolves
 * is service state - with the origin of every entry - rather than part of its configuration.
 *
 * <p>
 * Without a database, as here, no updated catalog is stored and the bundled copy applies.
 * </p>
 *
 * @see TestModelCatalogUpdate
 */
public class TestModelCatalogLoad extends TestCase {

	/** A model the bundled catalog knows. */
	public static final String MODEL = "claude-sonnet-5-5";

	/**
	 * The context window the test catalog gives {@link #MODEL}, which the bundled one does not.
	 *
	 * <p>
	 * The number has more digits than a port, so that the address of the test server never contains
	 * it.
	 * </p>
	 */
	private static final int REMOTE_CONTEXT = 424242;

	/** A configured model that neither catalog lists. */
	public static final String LOCAL_MODEL = "local-test-model";

	/** The context window the model overrides of a test give a model. */
	public static final int OVERRIDE_CONTEXT = 777;

	/** The path of the test server that sends the start of a catalog and then nothing more. */
	private static final String STALLED_PATH = "/stalled.json";

	/** The path of the test server that answers every request with a server error. */
	private static final String BROKEN_PATH = "/broken.json";

	private HttpServer _server;

	private ExecutorService _serverThreads;

	private final AtomicInteger _requests = new AtomicInteger();

	/** Counted down when the client of the slow catalog has gone away. */
	private final CountDownLatch _slowClientGone = new CountDownLatch(1);

	/** Counted down when the stalled answer may end, at the end of a test. */
	private final CountDownLatch _releaseStalled = new CountDownLatch(1);

	private LLMProviderService _service;

	/** The file a test downloads to. */
	private Path _file;

	/**
	 * Instantiating a provider configuration needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestModelCatalogLoad.class));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/catalog.json", this::answerCatalog);
		_server.createContext("/slow.json", this::answerSlowly);
		_server.createContext(BROKEN_PATH, this::answerError);
		_server.createContext(STALLED_PATH, this::answerStalled);
		_serverThreads = Executors.newCachedThreadPool();
		_server.setExecutor(_serverThreads);
		_server.start();
		_file = Files.createTempFile("catalog", ".json");
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			_service.shutDown();
			_service = null;
		}
		_releaseStalled.countDown();
		_server.stop(0);
		_serverThreads.shutdownNow();
		Files.deleteIfExists(_file);
		super.tearDown();
	}

	/**
	 * The whole download, body included, ends at its deadline, and the request is cancelled.
	 */
	public void testDeadlineCoversTheBody() throws Exception {
		long start = System.nanoTime();
		try {
			ModelsDevFetcher.download(url("/slow.json"), _file, Duration.ofSeconds(1));
			fail("A body that never ends must not be read to its end.");
		} catch (IOException expected) {
			// The deadline.
		}
		long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
		assertTrue("The download took " + millis + " ms.", millis < 3000);
		assertTrue("The cancelled request must close its connection.", _slowClientGone.await(10, TimeUnit.SECONDS));
	}

	/**
	 * The client of a download ends with the download, whether it succeeds or runs into its
	 * deadline.
	 */
	public void testDownloadLeavesNoClient() throws Exception {
		Set<Thread> before = LiveThreads.httpClientSelectors().live();
		ModelsDevFetcher.download(url("/catalog.json"), _file, Duration.ofSeconds(10));
		LiveThreads.httpClientSelectors().assertNoneStartedSince("The client ends with the download", before);
		assertTrue(Files.readString(_file).contains(String.valueOf(REMOTE_CONTEXT)));

		try {
			ModelsDevFetcher.download(url(STALLED_PATH), _file, Duration.ofSeconds(1));
			fail("A body that stops arriving must not be waited for.");
		} catch (IOException expected) {
			// The deadline.
		}

		LiveThreads.httpClientSelectors().assertNoneStartedSince("The client ends with the timed out download", before);
	}

	/**
	 * A body that stops arriving after its first part ends the download at its deadline, with the
	 * deadline as reason.
	 */
	public void testDeadlineEndsAStalledBody() throws Exception {
		long start = System.nanoTime();
		try {
			ModelsDevFetcher.download(url(STALLED_PATH), _file, Duration.ofSeconds(1));
			fail("A body that stops arriving must not be waited for.");
		} catch (IOException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().startsWith("no complete answer within"));
		}
		long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
		assertTrue("The download took " + millis + " ms.", millis < 5000);
	}

	/**
	 * A server answering with an error fails the download, naming the status.
	 */
	public void testDownloadReportsAnError() throws Exception {
		try {
			ModelsDevFetcher.download(url(BROKEN_PATH), _file, Duration.ofSeconds(10));
			fail("An error answer is no catalog.");
		} catch (IOException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains("500"));
		}
	}

	/**
	 * The start of the service sends no request for the catalog.
	 */
	public void testStartSendsNoRequest() throws InterruptedException {
		_service = start(url("/catalog.json"), List.of(MODEL), null);

		assertNotNull(_service.getModel(MODEL));
		Thread.sleep(500);
		assertEquals(0, _requests.get());
	}

	/**
	 * Without an updated catalog, every model the bundled catalog lists is marked as bundled, and
	 * the status says that the bundled copy applies.
	 */
	public void testBundledCatalogApplies() {
		ModelInfo snapshot =
			ModelsDevFetcher.loadSnapshot(Map.of("anthropic", Set.of(MODEL))).get("anthropic").get(MODEL);
		assertNotNull("The bundled catalog lists the test model.", snapshot);

		_service = start(url("/catalog.json"), List.of(MODEL), null);

		ResolvedModel entry = _service.getCatalogEntry(MODEL);
		assertEquals(ResolvedModel.Origin.BUNDLED, entry.origin());
		assertEquals(snapshot, entry.info());

		CatalogStatus status = _service.catalogStatus();
		assertEquals(CatalogStatus.Source.BUNDLED, status.source());
		assertNull(status.updatedAt());
		assertEquals(url("/catalog.json"), status.catalogUrl());
		assertNotNull(status.installedAt());
		assertSame(status, _service.catalog().status());
	}

	/**
	 * A model override takes precedence over the catalog and is marked as such; a configured model
	 * nothing describes is listed with its provider but has no catalog entry.
	 */
	public void testOverrideTakesPrecedence() {
		_service = start(url("/catalog.json"), List.of(MODEL, LOCAL_MODEL), MODEL);

		ResolvedModel entry = _service.getCatalogEntry(MODEL);
		assertEquals(ResolvedModel.Origin.OVERRIDE, entry.origin());
		assertEquals(OVERRIDE_CONTEXT, entry.info().limits().contextWindow());

		assertNull(_service.getCatalogEntry(LOCAL_MODEL));
		assertEquals(List.of(MODEL, LOCAL_MODEL), _service.getModelsOf("anthropic"));
		assertEquals(List.of(), _service.getModelsOf("no-such-provider"));
	}

	/**
	 * Saving the configuration of the running service writes no model metadata: the catalog is not
	 * part of the configuration.
	 */
	public void testSavedConfigurationHoldsNoCatalog() {
		_service = start(url("/catalog.json"), List.of(MODEL), null);

		ApplicationConfig.Config application = TypedConfiguration.newConfigItem(ApplicationConfig.Config.class);
		application.getServices().put(LLMProviderService.class,
			InAppServiceConfigStore.newServiceEntry(LLMProviderService.class, _service.getConfig()));
		String written = InAppServiceConfigStore.toXml(InAppServiceConfigStore.APPLICATION_TAG,
			ConfigurationOverlay.create(TypedConfiguration.newConfigItem(ApplicationConfig.Config.class), application));

		assertTrue(written, written.contains(LLMProviderService.class.getName()));
		assertFalse(written, written.contains("<model "));
		assertFalse(written, written.contains(ModelCatalogEntry.OverrideConfig.CONTEXT_WINDOW));
		assertFalse(written, written.contains(ModelCatalogEntry.OverrideConfig.MAX_OUTPUT));
		assertFalse(written, written.contains("context-window"));
	}

	private void answerCatalog(HttpExchange exchange) throws IOException {
		_requests.incrementAndGet();
		byte[] body = ("{\"anthropic\": {\"models\": {\"" + MODEL + "\": {\"id\": \"" + MODEL
			+ "\", \"limit\": {\"context\": " + REMOTE_CONTEXT + ", \"output\": 1000}}}}}")
				.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(200, body.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(body);
		}
	}

	private void answerError(HttpExchange exchange) throws IOException {
		_requests.incrementAndGet();
		exchange.sendResponseHeaders(500, -1);
		exchange.close();
	}

	private void answerStalled(HttpExchange exchange) throws IOException {
		_requests.incrementAndGet();
		exchange.sendResponseHeaders(200, 0);
		OutputStream out = exchange.getResponseBody();
		try {
			out.write("{\"anthropic\": {".getBytes(StandardCharsets.UTF_8));
			out.flush();
			_releaseStalled.await(30, TimeUnit.SECONDS);
		} catch (IOException ex) {
			// Client gone.
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		} finally {
			exchange.close();
		}
	}

	private void answerSlowly(HttpExchange exchange) throws IOException {
		_requests.incrementAndGet();
		exchange.sendResponseHeaders(200, 0);
		OutputStream out = exchange.getResponseBody();
		try {
			while (true) {
				out.write(' ');
				out.flush();
				Thread.sleep(1000);
			}
		} catch (IOException ex) {
			_slowClientGone.countDown();
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		} finally {
			exchange.close();
		}
	}

	private String url(String path) {
		return "http://127.0.0.1:" + _server.getAddress().getPort() + path;
	}

	/**
	 * Starts a service with one Anthropic provider named "anthropic" exposing the given models.
	 *
	 * <p>
	 * The caller shuts the service down.
	 * </p>
	 *
	 * @param catalogUrl
	 *        The URL an update of the catalog downloads from.
	 * @param models
	 *        The models the provider is configured to serve.
	 * @param overridden
	 *        The model to give a model override with the context window {@link #OVERRIDE_CONTEXT},
	 *        or <code>null</code> for none.
	 */
	public static LLMProviderService start(String catalogUrl, List<String> models, String overridden) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> config =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);

		AnthropicProviderConfig.Config provider = TypedConfiguration.newConfigItem(AnthropicProviderConfig.Config.class);
		set(provider, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, AnthropicProviderConfig.class);
		provider.setName("anthropic");
		set(provider, LLMProviderConfig.Config.MODELS, models);
		provider.getAuthentication().add(ApiKey.config(FixedSecretSource.config("test")));
		config.getProviders().put(provider.getName(), provider);

		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		set(catalog, ModelCatalogConfig.CATALOG_URL, catalogUrl);
		if (overridden != null) {
			ModelCatalogEntry.OverrideConfig override =
				TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class);
			set(override, ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, overridden);
			set(override, ModelCatalogEntry.OverrideConfig.CONTEXT_WINDOW, OVERRIDE_CONTEXT);
			catalog.getModelOverrides().put(overridden, override);
		}
		set(config, LLMProviderService.Config.MODEL_CATALOG, catalog);

		LLMProviderService service =
			new LLMProviderService(new DefaultInstantiationContext(TestModelCatalogLoad.class), config);
		service.startUp();
		return service;
	}

	/**
	 * Stops a service {@link #start(String, List, String) started} by a test.
	 */
	public static void stop(LLMProviderService service) {
		service.shutDown();
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}
}
