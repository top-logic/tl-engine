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
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
import com.top_logic.search.embed.AbstractEmbedder;
import com.top_logic.search.embed.ModelFiles;
import com.top_logic.search.embed.TestModelDownloader;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.util.model.ModelService;

/**
 * Tests the download of the model files that {@link SearchIndexService} starts on its own when
 * {@link SearchIndexConfig#isDownloadModel()} is set.
 */
public class TestSearchIndexServiceModelDownload extends BasicTestCase {

	private static final byte[] CONTENT = "the weights of a model".getBytes(StandardCharsets.UTF_8);

	private HttpServer _server;

	private final AtomicInteger _requests = new AtomicInteger();

	private Path _dir;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-model-download");
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/model.bin", exchange -> {
			_requests.incrementAndGet();
			exchange.sendResponseHeaders(200, CONTENT.length);
			exchange.getResponseBody().write(CONTENT);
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

	/** Without the switch, the service never downloads on its own. */
	public void testNoDownloadWithoutSwitch() throws Exception {
		SearchIndexService service = new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			config(false));
		assertEquals("The problem tells where the model files belong.",
			I18NConstants.ERROR_MODEL_FILES_MISSING__NAME_DIR.fill("test", modelDir().toString()),
			service.embedderProblem());
		assertNotNull(service.modelFiles());
		assertFalse(service.modelDownloader().isInstalled());

		service.startUp();
		try {
			assertNull("No download was started.", service.downloadThread());
		} finally {
			service.shutDown();
		}
		assertEquals(0, _requests.get());
		assertFalse(Files.exists(modelDir().resolve("model.bin")));
	}

	/**
	 * With the switch, the service downloads the missing files in the background when it starts,
	 * and restarts afterwards.
	 */
	public void testDownloadWithSwitch() throws Exception {
		CountDownLatch restarted = new CountDownLatch(1);
		SearchIndexService service = new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			config(true)) {
			@Override
			void restartAfterDownload() {
				restarted.countDown();
			}
		};
		assertNotNull("The embedder needs its model file.", service.embedderProblem());

		service.startUp();
		try {
			assertNotNull("A download was started.", service.downloadThread());
			assertTrue("The service restarts after the download.", restarted.await(30, TimeUnit.SECONDS));
			assertTrue(service.modelDownloader().isInstalled());
		} finally {
			service.shutDown();
		}
		assertEquals(1, _requests.get());

		SearchIndexService next = new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			config(true));
		assertNull("The restarted service creates the embedder.", next.embedderProblem());
	}

	private Path modelDir() {
		return _dir.resolve("model");
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private SearchIndexService.Config<?> config(boolean download) throws Exception {
		FileModelEmbedder.Config embedder = TypedConfiguration.newConfigItem(FileModelEmbedder.Config.class);
		embedder.setImplementationClass(FileModelEmbedder.class);
		embedder.update(embedder.descriptor().getProperty(AbstractEmbedder.Config.DIMENSIONS), 4);
		embedder.update(embedder.descriptor().getProperty(AbstractEmbedder.Config.NAME_ATTRIBUTE), "test");
		embedder.update(embedder.descriptor().getProperty(ModelFiles.MODEL_DIR), modelDir().toString());
		embedder.getFiles().put("model.bin", TestModelDownloader.modelFile("model.bin",
			"http://127.0.0.1:" + _server.getAddress().getPort() + "/model.bin", TestModelDownloader.sha256(CONTENT)));

		SearchIndexService.Config<?> config = TypedConfiguration.newConfigItem(SearchIndexService.Config.class);
		config.update(config.descriptor().getProperty(SearchIndexConfig.LOCATION), _dir.resolve("index").toString());
		config.getEmbedders().put("test", embedder);
		config.update(config.descriptor().getProperty(SearchIndexConfig.EMBEDDER), "test");
		config.update(config.descriptor().getProperty(SearchIndexConfig.DOWNLOAD_MODEL), download);
		return config;
	}

	/**
	 * An embedder that reads a model file from its directory and cannot be created without it.
	 */
	public static class FileModelEmbedder extends AbstractEmbedder<FileModelEmbedder.Config<?>> {

		/**
		 * Configuration of a {@link FileModelEmbedder}.
		 */
		public interface Config<I extends FileModelEmbedder> extends AbstractEmbedder.Config<I>, ModelFiles {
			// Model files only.
		}

		/**
		 * Creates the embedder, when its model files are there.
		 */
		@CalledByReflection
		public FileModelEmbedder(InstantiationContext context, Config<?> config) {
			super(context, config);
			for (String name : config.getFiles().keySet()) {
				Path file = Path.of(config.getModelDir()).resolve(name);
				if (!Files.isRegularFile(file)) {
					throw new IllegalArgumentException("The embedding model needs " + file + ".");
				}
			}
		}

		@Override
		public String modelId() {
			return "file-model";
		}

		@Override
		protected List<float[]> embedBatch(List<String> texts) {
			return texts.stream().map(text -> new float[] { 1, 0, 0, 0 }).toList();
		}
	}

	/** The service opens its index on the knowledge base. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestSearchIndexServiceModelDownload.class),
				ModelService.Module.INSTANCE));
	}

}
