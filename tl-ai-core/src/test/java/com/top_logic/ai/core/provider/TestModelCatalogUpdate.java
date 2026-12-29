/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.TestFactory;
import test.com.top_logic.basic.db.schema.properties.DBPropertiesTableSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.top_logic.ai.core.provider.catalog.CatalogProvider;
import com.top_logic.ai.core.provider.catalog.CatalogProviderNaming;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelCatalog;
import com.top_logic.ai.core.provider.catalog.ModelCatalogStore;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelsDevFetcher;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the update of the model catalog of {@link LLMProviderService}: the download is stored in
 * the database table of {@link DBProperties}, one property per catalog provider, applies at once and
 * after a restart, and can be reset to the bundled copy.
 */
public class TestModelCatalogUpdate extends BasicTestCase {

	/** A model both the bundled and the test catalog list. */
	private static final String MODEL = TestModelCatalogLoad.MODEL;

	/** A model the bundled catalog lists and the test catalog does not. */
	private static final String BUNDLED_ONLY_MODEL = "claude-opus-5-5";

	/** The catalog provider ID of the configured provider. */
	private static final String PROVIDER_ID = "anthropic";

	/** A provider of the test catalog no configured provider uses. */
	private static final String OTHER_PROVIDER_ID = "other-vendor";

	/** The context window the test catalog gives {@link #MODEL}, which the bundled one does not. */
	private static final int UPDATED_CONTEXT = 424242;

	/** The context window the second test catalog gives {@link #MODEL}. */
	private static final int SECOND_CONTEXT = 515151;

	/** The path of the test server answering with {@link #_answer}. */
	private static final String CATALOG_PATH = "/catalog.json";

	/** A catalog URL where nobody answers. */
	private static final String UNREACHABLE_URL = "http://127.0.0.1:1/catalog.json";

	private HttpServer _server;

	/** The body the test server answers with. */
	private volatile String _answer;

	private LLMProviderService _service;

	/**
	 * The suite, on the default test database with the table of {@link DBProperties}.
	 */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(
			DatabaseTestSetup.getDBTest(TestModelCatalogUpdate.class, DatabaseTestSetup.DEFAULT_DB, new TestFactory() {
				@Override
				public Test createSuite(Class<? extends TestCase> testCase, String suiteName) {
					Test test = new TestSuite(testCase);
					test = DBPropertiesTableSetup.setup(test);
					test = ServiceTestSetup.createSetup(test, ConnectionPoolRegistry.Module.INSTANCE);
					return ServiceTestSetup.withThreadContext(test);
				}
			}));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		store().clear();
		_answer = catalog(UPDATED_CONTEXT, true);
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext(CATALOG_PATH, this::answer);
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			_service.shutDown();
			_service = null;
		}
		_server.stop(0);
		store().clear();
		super.tearDown();
	}

	/**
	 * An update stores one property per provider of the catalog, applies at once, and still
	 * applies after a restart of the service.
	 */
	public void testUpdateIsStoredAndApplies() {
		_service = start(url(), null);
		assertEquals(CatalogStatus.Source.BUNDLED, _service.catalogStatus().source());

		Instant before = Instant.now();
		CatalogStatus status = _service.updateCatalog();

		assertEquals(CatalogStatus.Source.UPDATE, status.source());
		assertEquals(url(), status.catalogUrl());
		assertFalse(status.updatedAt().isBefore(before.minusSeconds(1)));
		assertSame(status, _service.catalogStatus());
		assertUpdated(UPDATED_CONTEXT);

		assertNotNull(property(ModelCatalogStore.META_KEY));
		assertNotNull(property(ModelCatalogStore.PROVIDER_KEY_PREFIX + PROVIDER_ID));
		assertNotNull(property(ModelCatalogStore.PROVIDER_KEY_PREFIX + OTHER_PROVIDER_ID));

		restart(url(), null);
		CatalogStatus restarted = _service.catalogStatus();
		assertEquals(CatalogStatus.Source.UPDATE, restarted.source());
		assertEquals(status.updatedAt(), restarted.updatedAt());
		assertEquals(url(), restarted.catalogUrl());
		assertUpdated(UPDATED_CONTEXT);
	}

	/**
	 * A provider the next update no longer lists loses its property.
	 */
	public void testProviderAbsentFromTheNextUpdateIsRemoved() {
		_service = start(url(), null);
		_service.updateCatalog();
		assertNotNull(property(ModelCatalogStore.PROVIDER_KEY_PREFIX + OTHER_PROVIDER_ID));

		_answer = catalog(SECOND_CONTEXT, false);
		_service.updateCatalog();

		assertNull(property(ModelCatalogStore.PROVIDER_KEY_PREFIX + OTHER_PROVIDER_ID));
		assertNotNull(property(ModelCatalogStore.PROVIDER_KEY_PREFIX + PROVIDER_ID));
		assertUpdated(SECOND_CONTEXT);
	}

	/**
	 * An answer that is no readable catalog is reported and changes neither the stored nor the
	 * applied catalog.
	 */
	public void testUnreadableCatalogChangesNothing() {
		_service = start(url(), null);
		_service.updateCatalog();
		String stored = property(ModelCatalogStore.PROVIDER_KEY_PREFIX + PROVIDER_ID);
		String meta = property(ModelCatalogStore.META_KEY);
		ModelCatalog applied = _service.catalog();

		// Readable up to the second provider: the first one must not be written either.
		_answer = "{\"" + PROVIDER_ID + "\": " + providerEntry(SECOND_CONTEXT) + ", \"" + OTHER_PROVIDER_ID
			+ "\": {\"models\": {";
		assertUpdateFails(I18NConstants.ERROR_MODEL_CATALOG_UNREADABLE__URL_REASON);

		_answer = "<html>Please log in.</html>";
		assertUpdateFails(I18NConstants.ERROR_MODEL_CATALOG_UNREADABLE__URL_REASON);

		assertEquals(stored, property(ModelCatalogStore.PROVIDER_KEY_PREFIX + PROVIDER_ID));
		assertEquals(meta, property(ModelCatalogStore.META_KEY));
		assertSame(applied, _service.catalog());
		assertUpdated(UPDATED_CONTEXT);
	}

	/**
	 * A catalog URL nobody answers at is reported and changes neither the stored nor the applied
	 * catalog.
	 */
	public void testUnreachableCatalogChangesNothing() {
		_service = start(url(), null);
		_service.updateCatalog();
		String meta = property(ModelCatalogStore.META_KEY);

		restart(UNREACHABLE_URL, null);
		ModelCatalog applied = _service.catalog();
		assertUpdateFails(I18NConstants.ERROR_MODEL_CATALOG_DOWNLOAD_FAILED__URL_REASON);

		assertEquals(meta, property(ModelCatalogStore.META_KEY));
		assertSame(applied, _service.catalog());
		assertEquals(url(), _service.catalogStatus().catalogUrl());
		assertUpdated(UPDATED_CONTEXT);
	}

	/**
	 * A reset removes the stored catalog, and the bundled copy applies at once and after a restart.
	 */
	public void testResetAppliesTheBundledCatalog() {
		ModelInfo bundled = ModelsDevFetcher.loadSnapshot(Map.of(PROVIDER_ID, Set.of(MODEL)))
				.get(PROVIDER_ID).get(MODEL);
		_service = start(url(), null);
		_service.updateCatalog();

		CatalogStatus status = _service.resetCatalog();

		assertEquals(CatalogStatus.Source.BUNDLED, status.source());
		assertNull(status.updatedAt());
		assertEquals(url(), status.catalogUrl());
		ResolvedModel entry = _service.getCatalogEntry(MODEL);
		assertEquals(ResolvedModel.Origin.BUNDLED, entry.origin());
		assertEquals(bundled, entry.info());
		assertNull(property(ModelCatalogStore.META_KEY));
		assertNull(property(ModelCatalogStore.PROVIDER_KEY_PREFIX + PROVIDER_ID));
		assertNull(property(ModelCatalogStore.PROVIDER_KEY_PREFIX + OTHER_PROVIDER_ID));

		restart(url(), null);
		assertEquals(CatalogStatus.Source.BUNDLED, _service.catalogStatus().source());
		assertEquals(ResolvedModel.Origin.BUNDLED, _service.getCatalogEntry(MODEL).origin());
	}

	/**
	 * A model the updated catalog does not list keeps the metadata of the bundled copy.
	 */
	public void testModelMissingInTheUpdateKeepsTheBundledMetadata() {
		ModelInfo bundled =
			ModelsDevFetcher.loadSnapshot(Map.of(PROVIDER_ID, Set.of(BUNDLED_ONLY_MODEL)))
				.get(PROVIDER_ID).get(BUNDLED_ONLY_MODEL);
		assertNotNull("The bundled catalog lists the test model.", bundled);
		_service = start(url(), null);
		_service.updateCatalog();

		ResolvedModel entry = _service.getCatalogEntry(BUNDLED_ONLY_MODEL);
		assertEquals(ResolvedModel.Origin.BUNDLED, entry.origin());
		assertEquals(bundled, entry.info());
		assertUpdated(UPDATED_CONTEXT);
	}

	/**
	 * A model override still takes precedence over the updated catalog.
	 */
	public void testOverrideWinsOverTheUpdate() {
		_service = start(url(), MODEL);
		_service.updateCatalog();

		ResolvedModel entry = _service.getCatalogEntry(MODEL);
		assertEquals(ResolvedModel.Origin.OVERRIDE, entry.origin());
		assertEquals(TestModelCatalogLoad.OVERRIDE_CONTEXT, entry.info().limits().contextWindow());

		restart(url(), MODEL);
		assertEquals(ResolvedModel.Origin.OVERRIDE, _service.getCatalogEntry(MODEL).origin());
	}

	/**
	 * The catalog providers come from the bundled catalog, from the updated one after an update,
	 * also after a restart, and from the bundled one again after a reset.
	 */
	public void testCatalogProvidersFollowTheUpdate() {
		_service = start(url(), null);
		assertNotNull(_service.getCatalogProvider("hetzner"));
		assertNull(_service.getCatalogProvider(OTHER_PROVIDER_ID));
		assertEquals(ModelsDevFetcher.loadSnapshotProviders(), _service.catalogProviders());

		_service.updateCatalog();
		assertEquals(List.of(PROVIDER_ID, OTHER_PROVIDER_ID), providerIds());
		CatalogProvider other = _service.getCatalogProvider(OTHER_PROVIDER_ID);
		assertEquals(List.of("other-model"), other.chatModels().stream().map(m -> m.id()).toList());
		assertNull(_service.getCatalogProvider("hetzner"));

		restart(url(), null);
		assertEquals(List.of(PROVIDER_ID, OTHER_PROVIDER_ID), providerIds());

		_service.resetCatalog();
		assertNull(_service.getCatalogProvider(OTHER_PROVIDER_ID));
		assertNotNull(_service.getCatalogProvider("hetzner"));
	}

	/**
	 * The stored copy of the bundled catalog yields the same providers as the bundled catalog.
	 */
	public void testStoredCatalogYieldsTheSameProviders() throws Exception {
		Path file = Files.createTempFile("model-catalog", ".json");
		try {
			try (InputStream in = ModelsDevFetcher.class.getResourceAsStream("models-dev-snapshot.json")) {
				Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
			}
			store().store(file, url(), Instant.now(), Map.of());
		} finally {
			Files.deleteIfExists(file);
		}

		assertEquals(ModelsDevFetcher.loadSnapshotProviders(), store().readProviders());
	}

	/**
	 * Without a stored catalog, the store names no providers.
	 */
	public void testNoStoredProviders() throws Exception {
		assertNull(store().readProviders());
	}

	/**
	 * A catalog provider is named by its ID, and the name resolves to the provider of the applied
	 * catalog.
	 */
	public void testCatalogProviderNaming() {
		_service = start(url(), null);
		CatalogProviderNaming naming = new CatalogProviderNaming();
		CatalogProvider hetzner = _service.getCatalogProvider("hetzner");

		CatalogProviderNaming.Name name = naming.buildName(hetzner).get();
		assertEquals("hetzner", name.getProviderId());
		assertEquals(hetzner, naming.locateModel(null, name));

		name.setProviderId(OTHER_PROVIDER_ID);
		try {
			naming.locateModel(null, name);
			fail("The bundled catalog lists no provider '" + OTHER_PROVIDER_ID + "'.");
		} catch (AssertionError | RuntimeException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(OTHER_PROVIDER_ID));
		}

		_service.updateCatalog();
		assertEquals(_service.getCatalogProvider(OTHER_PROVIDER_ID), naming.locateModel(null, name));
	}

	private List<String> providerIds() {
		return _service.catalogProviders().stream().map(CatalogProvider::id).toList();
	}

	private void assertUpdated(int contextWindow) {
		ResolvedModel entry = _service.getCatalogEntry(MODEL);
		assertEquals(ResolvedModel.Origin.REMOTE, entry.origin());
		assertEquals(contextWindow, entry.info().limits().contextWindow());
	}

	private void assertUpdateFails(Object expectedKey) {
		try {
			_service.updateCatalog();
			fail("The update must fail.");
		} catch (TopLogicException ex) {
			assertEquals(ex.getMessage(), expectedKey, ex.getErrorKey().plain());
		}
	}

	private void restart(String catalogUrl, String overridden) {
		_service.shutDown();
		_service = null;
		_service = start(catalogUrl, overridden);
	}

	private static LLMProviderService start(String catalogUrl, String overridden) {
		return TestModelCatalogLoad.start(catalogUrl, List.of(MODEL, BUNDLED_ONLY_MODEL), overridden);
	}

	private static ModelCatalogStore store() {
		return new ModelCatalogStore(ConnectionPoolRegistry.getDefaultConnectionPool());
	}

	private static String property(String key) {
		return new DBProperties(ConnectionPoolRegistry.getDefaultConnectionPool()).getProperty(key);
	}

	/**
	 * A catalog listing {@link #MODEL} with the given context window, and optionally a provider no
	 * configured provider uses.
	 */
	private static String catalog(int contextWindow, boolean withOther) {
		return "{\"" + PROVIDER_ID + "\": " + providerEntry(contextWindow)
			+ (withOther ? ", \"" + OTHER_PROVIDER_ID + "\": {\"id\": \"" + OTHER_PROVIDER_ID
				+ "\", \"models\": {\"other-model\": {\"id\": \"other-model\", \"limit\": {\"context\": 1000}}}}"
				: "")
			+ "}";
	}

	private static String providerEntry(int contextWindow) {
		return "{\"id\": \"" + PROVIDER_ID + "\", \"models\": {\"" + MODEL + "\": {\"id\": \"" + MODEL
			+ "\", \"limit\": {\"context\": " + contextWindow + ", \"output\": 1000}}}}";
	}

	private void answer(HttpExchange exchange) throws IOException {
		byte[] body = _answer.getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(200, body.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(body);
		}
	}

	private String url() {
		return "http://127.0.0.1:" + _server.getAddress().getPort() + CATALOG_PATH;
	}
}
