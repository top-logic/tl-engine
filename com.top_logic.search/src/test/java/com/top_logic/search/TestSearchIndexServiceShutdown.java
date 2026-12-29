/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.sun.net.httpserver.HttpServer;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.LiveThreads;
import com.top_logic.search.embed.AbstractEmbedder;
import com.top_logic.search.embed.OpenAiCompatibleEmbedder;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.model.ModelService;

/**
 * Tests that shutting down the {@link SearchIndexService} ends the HTTP client of its configured
 * {@link OpenAiCompatibleEmbedder}, after the embedder has sent a request.
 */
public class TestSearchIndexServiceShutdown extends BasicTestCase {

	private static final int DIMENSIONS = 4;

	private HttpServer _server;

	private final AtomicInteger _requests = new AtomicInteger();

	private Path _dir;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-service");
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", exchange -> {
			exchange.getRequestBody().readAllBytes();
			_requests.incrementAndGet();
			byte[] answer = "{\"object\":\"list\",\"data\":[{\"object\":\"embedding\",\"index\":0,\"embedding\":[1,0,0,0]}]}"
				.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/**
	 * The client of the embedder lives while the service runs and ends with its shutdown.
	 */
	public void testShutdownEndsTheClientOfTheEmbedder() throws Exception {
		Set<Thread> before = LiveThreads.httpClientSelectors().live();

		SearchIndexService service =
			new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config(_dir.toString()));
		assertNull(String.valueOf(service.embedderProblem()), service.embedderProblem());
		LiveThreads.httpClientSelectors().assertNoneStartedSince("A service that is not started has no client",
			before);
		service.startUp();
		try {
			assertEquals(DIMENSIONS, service.index().embedder().embedQuery("pump").length);
			assertEquals("The request reached the server.", 1, _requests.get());
		} finally {
			service.shutDown();
		}

		LiveThreads.httpClientSelectors().assertNoneStartedSince("The client of the embedder ends with the service",
			before);
	}

	/**
	 * A service whose start fails closes its embedder: such a service is not shut down. That holds
	 * for a location that is no path as for one where no index can be opened.
	 */
	public void testFailedStartClosesTheEmbedder() throws Exception {
		Path file = Files.createFile(_dir.resolve("file"));
		for (String location : new String[] { "\u0000", file.resolve("index").toString() }) {
			ClosingEmbedder.CLOSED.set(0);
			SearchIndexService service = new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				config(location, ClosingEmbedder.class));
			assertNull(String.valueOf(service.embedderProblem()), service.embedderProblem());
			assertEquals("A service that is not started keeps its embedder open.", 0, ClosingEmbedder.CLOSED.get());

			try {
				service.startUp();
				fail("No index can be opened in '" + location + "'.");
			} catch (RuntimeException ex) {
				// The start failed.
			}

			assertEquals("The embedder is closed after the failed start in '" + location + "'.", 1,
				ClosingEmbedder.CLOSED.get());
		}
	}

	/**
	 * Shutting a started service down closes its embedder once.
	 */
	public void testShutdownClosesTheEmbedderOnce() throws Exception {
		ClosingEmbedder.CLOSED.set(0);
		SearchIndexService service = new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			config(_dir.toString(), ClosingEmbedder.class));
		service.startUp();
		assertEquals(0, ClosingEmbedder.CLOSED.get());

		service.shutDown();
		assertEquals(1, ClosingEmbedder.CLOSED.get());
	}

	/**
	 * An index that fails to stop does not keep the service from closing its embedder.
	 */
	public void testFailingIndexStopDoesNotKeepTheEmbedder() throws Exception {
		ClosingEmbedder.CLOSED.set(0);
		SearchIndex[] started = new SearchIndex[1];
		SearchIndexService service = new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			config(_dir.toString(), ClosingEmbedder.class)) {
			@Override
			void stopIndex(SearchIndex index) {
				started[0] = index;
				throw new IllegalStateException("The index does not stop.");
			}
		};
		service.startUp();
		try {
			try {
				service.shutDown();
				fail("The failure of the index is reported.");
			} catch (IllegalStateException ex) {
				assertEquals("The index does not stop.", ex.getMessage());
			}

			assertEquals("The embedder is closed.", 1, ClosingEmbedder.CLOSED.get());
		} finally {
			// The index of the test is stopped for real.
			started[0].stop();
		}
	}

	private SearchIndexService.Config<?> config(String location) {
		return config(location, OpenAiCompatibleEmbedder.class);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private SearchIndexService.Config<?> config(String location, Class<? extends AbstractEmbedder<?>> type) {
		AbstractEmbedder.Config embedder;
		if (type == OpenAiCompatibleEmbedder.class) {
			embedder = TypedConfiguration.newConfigItem(OpenAiCompatibleEmbedder.Config.class);
			embedder.update(embedder.descriptor().getProperty(OpenAiCompatibleEmbedder.Config.BASE_URL),
				"http://127.0.0.1:" + _server.getAddress().getPort() + "/v1/");
			embedder.update(embedder.descriptor().getProperty(OpenAiCompatibleEmbedder.Config.MODEL), "test-model");
		} else {
			embedder = TypedConfiguration.newConfigItem(AbstractEmbedder.Config.class);
			embedder.setImplementationClass(type);
		}
		embedder.update(embedder.descriptor().getProperty(AbstractEmbedder.Config.DIMENSIONS), DIMENSIONS);
		embedder.update(embedder.descriptor().getProperty(AbstractEmbedder.Config.NAME_ATTRIBUTE), "test");

		SearchIndexService.Config<?> config = TypedConfiguration.newConfigItem(SearchIndexService.Config.class);
		config.update(config.descriptor().getProperty(SearchIndexConfig.LOCATION), location);
		config.getEmbedders().put("test", embedder);
		config.update(config.descriptor().getProperty(SearchIndexConfig.EMBEDDER), "test");
		return config;
	}

	/** An embedder that counts how often it was closed. */
	public static class ClosingEmbedder extends AbstractEmbedder<AbstractEmbedder.Config<?>> {

		/** How often an embedder of this class was closed. */
		static final AtomicInteger CLOSED = new AtomicInteger();

		/**
		 * Creates the embedder.
		 */
		@CalledByReflection
		public ClosingEmbedder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public String modelId() {
			return "closing";
		}

		@Override
		protected List<float[]> embedBatch(List<String> texts) {
			List<float[]> result = new ArrayList<>();
			for (int n = 0; n < texts.size(); n++) {
				result.add(new float[] { 1, 0, 0, 0 });
			}
			return result;
		}

		@Override
		public void close() {
			CLOSED.incrementAndGet();
		}
	}

	/** The service opens its index on the knowledge base. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestSearchIndexServiceShutdown.class), ModelService.Module.INSTANCE));
	}

}
