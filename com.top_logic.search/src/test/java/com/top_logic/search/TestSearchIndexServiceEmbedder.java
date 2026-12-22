/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResKey;
import com.top_logic.search.embed.AbstractEmbedder;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.embed.EmbeddingException;
import com.top_logic.search.embed.HashingEmbedder;

/**
 * The embedder of the {@link SearchIndexService} is the entry of
 * {@link SearchIndexConfig#getEmbedders()} that {@link SearchIndexConfig#getEmbedder()} names; one
 * that is not there or cannot be created leaves the index searching words only, and the application
 * starts.
 */
public class TestSearchIndexServiceEmbedder extends TestCase {

	/** The embedder named by {@link SearchIndexConfig#getEmbedder()} is created and used. */
	public void testSelectedByName() throws Exception {
		SearchIndexService service = service(read(SHIPPED.formatted("hashing")));

		assertNull(String.valueOf(service.embedderProblem()), service.embedderProblem());
		Embedder embedder = service.embedder();
		assertTrue(String.valueOf(embedder), embedder instanceof HashingEmbedder);
		assertEquals("shipped", embedder.modelId());
		assertEquals(8, embedder.dimensions());
	}

	/**
	 * Only the selected entry is created: an entry that cannot be created, or that is incomplete
	 * because its variables are not set, does not matter as long as another one is selected.
	 */
	public void testUnselectedEntriesAreNotCreated() throws Exception {
		SearchIndexService service = service(read(SHIPPED.formatted("hashing")));

		assertNull(String.valueOf(service.embedderProblem()), service.embedderProblem());
		assertEquals(Set.of("hashing", "missing", "remote"), service.getConfig().getEmbedders().keySet());
	}

	/** Without a name the index searches words only, and that is no problem. */
	public void testEmptyNameMeansWordsOnly() throws Exception {
		SearchIndexService service = service(read(SHIPPED.formatted("")));

		assertNull(service.embedder());
		assertNull(String.valueOf(service.embedderProblem()), service.embedderProblem());
	}

	/** A name that is not configured leaves words only and is named in the status. */
	public void testUnknownName() throws Exception {
		SearchIndexService service = service(read(SHIPPED.formatted("nowhere")));

		assertNull(service.embedder());
		assertEquals("The service must say why it searches words only.",
			I18NConstants.ERROR_NO_EMBEDDER__NAME_CONFIGURED.fill("nowhere", "hashing, missing, remote"),
			service.embedderProblem());
	}

	/**
	 * An application's entry with the name of a shipped one is merged into it, an entry with
	 * another name is added.
	 */
	public void testApplicationEntryMergesIntoShippedOne() throws Exception {
		SearchIndexService.Config<?> config = read(SHIPPED.formatted("hashing"), """
			<service embedder="own">
				<embedders>
					<embedder name="hashing" model="application"/>
					<embedder class="com.top_logic.search.embed.HashingEmbedder" dimensions="4" name="own"/>
				</embedders>
			</service>
			""");

		Embedder.Config<?> merged = config.getEmbedders().get("hashing");
		assertEquals(HashingEmbedder.class, merged.getImplementationClass());
		assertEquals("application", ((HashingEmbedder.Config<?>) merged).getModel());
		assertEquals(8, ((HashingEmbedder.Config<?>) merged).getDimensions());
		assertEquals(Set.of("hashing", "missing", "remote", "own"), config.getEmbedders().keySet());

		SearchIndexService service = service(config);
		assertNull(String.valueOf(service.embedderProblem()), service.embedderProblem());
		assertEquals(4, service.embedder().dimensions());
	}

	/**
	 * A native library that does not load - ONNX Runtime on a musl image, say - is an {@link Error},
	 * not an exception.
	 */
	public void testNativeLibraryThatDoesNotLoad() {
		SearchIndexService service = service(config(NativeLessEmbedder.class));

		assertNull(service.embedder());
		assertNotCreated(service.embedderProblem(), "test", "libnative-less.so");
	}

	/** A model whose files are not there is refused with an exception. */
	public void testModelThatIsNotThere() throws Exception {
		SearchIndexService service = service(read(SHIPPED.formatted("missing")));

		assertNull(service.embedder());
		assertNotCreated(service.embedderProblem(), "missing", "model.onnx");
	}

	/**
	 * Embedders as a module ships them: one that works, one whose model is not there, and a remote
	 * one whose variables are not set. The name of the selected one is filled in.
	 */
	private static final String SHIPPED = """
		<service class="com.top_logic.search.SearchIndexService" embedder="%s">
			<embedders>
				<embedder class="com.top_logic.search.embed.HashingEmbedder" dimensions="8" model="shipped"
					name="hashing"/>
				<embedder class="com.top_logic.search.TestSearchIndexServiceEmbedder$MissingModelEmbedder"
					dimensions="8" name="missing"/>
				<embedder class="com.top_logic.search.embed.OpenAiCompatibleEmbedder" base-url="" model=""
					dimensions="768" name="remote">
					<api-key name="tl_search_test_unset_api_key"/>
				</embedder>
			</embedders>
		</service>
		""";

	/**
	 * Asserts that the given problem says that the embedder of the given name cannot be created,
	 * with a cause containing the given technical detail.
	 */
	private static void assertNotCreated(ResKey problem, String name, String detail) {
		assertNotNull("The service must say why it searches words only.", problem);
		assertEquals(I18NConstants.ERROR_EMBEDDER_NOT_CREATED__NAME_CAUSE.getKey(), problem.plain().getKey());
		Object[] arguments = problem.arguments();
		assertEquals(name, arguments[0]);
		assertTrue("The cause names the technical detail: " + arguments[1],
			((String) arguments[1]).contains(detail));
	}

	private static SearchIndexService service(SearchIndexService.Config<?> config) {
		return new SearchIndexService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	/**
	 * Reads the configuration of the service from the given layers, each one overlaying the ones
	 * before as the configuration of a module overlays the modules it depends on.
	 */
	private static SearchIndexService.Config<?> read(String... layers) throws Exception {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(SearchIndexService.Config.class);
		ConfigurationReader reader = new ConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap("service", descriptor));
		reader.setSources(Arrays.stream(layers).map(CharacterContents::newContent).toList());
		return (SearchIndexService.Config<?>) reader.read();
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static SearchIndexService.Config<?> config(Class<? extends AbstractEmbedder<?>> embedder) {
		SearchIndexService.Config<?> config = TypedConfiguration.newConfigItem(SearchIndexService.Config.class);
		AbstractEmbedder.Config embedderConfig = TypedConfiguration.newConfigItem(AbstractEmbedder.Config.class);
		embedderConfig.setImplementationClass(embedder);
		embedderConfig.update(embedderConfig.descriptor().getProperty(AbstractEmbedder.Config.DIMENSIONS), 8);
		embedderConfig.update(embedderConfig.descriptor().getProperty(AbstractEmbedder.Config.NAME_ATTRIBUTE), "test");
		config.getEmbedders().put("test", embedderConfig);
		config.update(config.descriptor().getProperty(SearchIndexConfig.EMBEDDER), "test");
		return config;
	}

	/**
	 * An embedder whose native library does not load, as {@link System#loadLibrary(String)} reports
	 * it.
	 */
	public static class NativeLessEmbedder extends FailingEmbedder {

		/**
		 * Fails as a native library that does not load.
		 */
		@CalledByReflection
		public NativeLessEmbedder(InstantiationContext context, Config<?> config) {
			super(context, config);
			throw new UnsatisfiedLinkError(
				"/tmp/libnative-less.so: Error loading shared library libstdc++.so.6: No such file or directory");
		}
	}

	/**
	 * An embedder whose model files are not there.
	 */
	public static class MissingModelEmbedder extends FailingEmbedder {

		/**
		 * Fails as a model that is not installed.
		 */
		@CalledByReflection
		public MissingModelEmbedder(InstantiationContext context, Config<?> config) {
			super(context, config);
			throw new IllegalArgumentException("The embedding model needs /models/model.onnx.");
		}
	}

	/**
	 * Base of the embedders above; none of them is ever asked to embed.
	 */
	public abstract static class FailingEmbedder extends AbstractEmbedder<AbstractEmbedder.Config<?>> {

		/**
		 * Creates the embedder.
		 */
		protected FailingEmbedder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public String modelId() {
			return "failing";
		}

		@Override
		protected List<float[]> embedBatch(List<String> texts) throws EmbeddingException {
			throw new EmbeddingException("Not created.");
		}
	}

	/** The services the {@link SearchIndexService} constructor reads from. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestSearchIndexServiceEmbedder.class)));
	}

}
