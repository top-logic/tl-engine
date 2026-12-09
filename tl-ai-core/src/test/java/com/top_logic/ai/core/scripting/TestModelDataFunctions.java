/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.TestModelCatalogLoad;
import com.top_logic.ai.core.provider.catalog.AttachmentStatement;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Tests {@link ModelDataFunctions}: the own model data a view edits, what it does to the
 * configuration of the {@link LLMProviderService}, and that the running service takes it without a
 * restart.
 */
public class TestModelDataFunctions extends TestCase {

	/** A model the bundled catalog lists with a price and with attachments, without own data. */
	private static final String BUNDLED_MODEL = "claude-opus-5-5";

	/** A catalog URL nothing is loaded from, since the remote catalog is switched off. */
	private static final String UNUSED_URL = "http://127.0.0.1:1/catalog.json";

	private LLMProviderService _service;

	/**
	 * Instantiating a provider configuration needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestModelDataFunctions.class));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_service = TestModelCatalogLoad.start(UNUSED_URL, false,
			List.of(BUNDLED_MODEL, TestModelCatalogLoad.MODEL, TestModelCatalogLoad.LOCAL_MODEL),
			TestModelCatalogLoad.MODEL);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			TestModelCatalogLoad.stop(_service);
			_service = null;
		}
		super.tearDown();
	}

	/**
	 * The entry of a catalog model starts with the limits and capabilities in use, without prices
	 * and without a statement about attachments, so that storing it unchanged keeps both as the
	 * catalog says them.
	 */
	public void testEntryOfCatalogModelTakesValuesInUseWithoutPrices() {
		ModelInfo inUse = _service.getModel(BUNDLED_MODEL);
		assertNotNull("The catalog prices the model.", inUse.cost());

		OverrideConfig entry = entry(BUNDLED_MODEL);

		assertEquals(BUNDLED_MODEL, entry.getName());
		assertEquals(inUse.limits().contextWindow(), entry.getContextWindow());
		assertEquals(inUse.limits().maxOutput(), entry.getMaxOutput());
		assertEquals(inUse.capabilities().reasoning(), entry.getReasoning());
		assertEquals(inUse.capabilities().toolCall(), entry.getToolCall());
		assertEquals(inUse.capabilities().temperature(), entry.getTemperature());
		assertNull(entry.getInputPrice());
		assertNull(entry.getOutputPrice());
		assertNull(entry.getCacheReadPrice());
		assertNull(entry.getCacheWritePrice());
		assertNull(entry.getReasoningPrice());
		assertEquals(AttachmentStatement.NOT_STATED, entry.getAttachment());
	}

	/**
	 * The entry of a model with own data is a copy of that data.
	 */
	public void testEntryOfModelWithOwnDataIsTheStoredData() {
		OverrideConfig entry = entry(TestModelCatalogLoad.MODEL);

		assertEquals(TestModelCatalogLoad.OVERRIDE_CONTEXT, entry.getContextWindow());
		assertNotSame(_service.getConfig().getModelCatalog().getModelOverrides().get(TestModelCatalogLoad.MODEL),
			entry);
	}

	/**
	 * The entry of a model nothing is known about starts with the default values the service uses
	 * for it.
	 */
	public void testEntryOfUnknownModelTakesTheDefaults() {
		OverrideConfig entry = entry(TestModelCatalogLoad.LOCAL_MODEL);

		assertEquals(ModelCatalogEntry.DEFAULT_CONTEXT_WINDOW, entry.getContextWindow());
		assertEquals(ModelCatalogEntry.DEFAULT_MAX_OUTPUT, entry.getMaxOutput());
		assertNull(entry.getInputPrice());
	}

	/**
	 * Own data without prices changes the limits of the running service at once, and keeps the
	 * prices and what own data cannot name of the catalog.
	 */
	public void testOwnDataWithoutPricesAppliesWithoutRestart() {
		ModelInfo catalog = _service.getModel(BUNDLED_MODEL);
		assertTrue("The catalog says the model takes attachments.", catalog.capabilities().attachment());
		OverrideConfig entry = entry(BUNDLED_MODEL);
		set(entry, OverrideConfig.MAX_OUTPUT, Integer.valueOf(5000));

		store(entry);

		ResolvedModel inUse = _service.getCatalogEntry(BUNDLED_MODEL);
		assertEquals(ResolvedModel.Origin.OVERRIDE, inUse.origin());
		assertEquals(5000, inUse.info().limits().maxOutput());
		assertEquals(catalog.limits().contextWindow(), inUse.info().limits().contextWindow());
		assertSame("The prices of the catalog stay.", catalog.cost(), inUse.info().cost());
		assertTrue("A changed limit does not stop the model from taking attachments.",
			inUse.info().capabilities().attachment());
		assertEquals(catalog.capabilities().modalities(), inUse.info().capabilities().modalities());
		assertEquals(catalog.dates(), inUse.info().dates());

		Map<String, Object> row = row(BUNDLED_MODEL);
		assertEquals(Long.valueOf(5000), row.get(AIScriptFunctions.MODEL_MAX_OUTPUT));
		assertEquals(ResolvedModel.Origin.OVERRIDE, row.get(AIScriptFunctions.MODEL_ORIGIN));
	}

	/**
	 * An own statement about attachments replaces the one of the catalog at once, and the row of the
	 * model shows it.
	 */
	public void testOwnAttachmentStatementAppliesWithoutRestart() {
		assertEquals(Boolean.TRUE, row(BUNDLED_MODEL).get(AIScriptFunctions.MODEL_ATTACHMENT));
		OverrideConfig entry = entry(BUNDLED_MODEL);
		set(entry, OverrideConfig.ATTACHMENT, AttachmentStatement.NO);

		store(entry);

		assertEquals(Boolean.FALSE, _service.getModel(BUNDLED_MODEL).capabilities().attachment());
		assertEquals(Boolean.FALSE, row(BUNDLED_MODEL).get(AIScriptFunctions.MODEL_ATTACHMENT));
	}

	/**
	 * Own data without a statement about attachments, for a model the catalog does not know, leaves
	 * the attachments of the row empty: nothing is known.
	 */
	public void testOwnDataOfUnknownModelLeavesAttachmentsOpen() {
		OverrideConfig entry = entry(TestModelCatalogLoad.LOCAL_MODEL);
		set(entry, OverrideConfig.CONTEXT_WINDOW, Integer.valueOf(32_000));

		store(entry);

		Map<String, Object> row = row(TestModelCatalogLoad.LOCAL_MODEL);
		assertEquals(Long.valueOf(32_000), row.get(AIScriptFunctions.MODEL_CONTEXT_WINDOW));
		assertFalse(row.containsKey(AIScriptFunctions.MODEL_ATTACHMENT));
	}

	/**
	 * Own data with an input price replaces every price of the catalog for the model.
	 */
	public void testOwnInputPriceReplacesAllCatalogPrices() {
		assertNotNull("The catalog gives the model a cache price.", _service.getModel(BUNDLED_MODEL).cost().cacheRead());
		OverrideConfig entry = entry(BUNDLED_MODEL);
		set(entry, OverrideConfig.INPUT_PRICE, Double.valueOf(1.5));

		store(entry);

		ModelInfo.ModelCost cost = _service.getModel(BUNDLED_MODEL).cost();
		assertEquals(1.5, cost.input());
		assertEquals(0.0, cost.output());
		assertNull(cost.cacheRead());
	}

	/**
	 * Storing own data for a model again replaces the data stored before.
	 */
	public void testStoringAgainReplacesTheOwnData() {
		LLMProviderService.Config<?> config = configuration();
		OverrideConfig entry = entry(TestModelCatalogLoad.MODEL);
		set(entry, OverrideConfig.CONTEXT_WINDOW, Integer.valueOf(1234));

		ModelDataFunctions.put(config, entry);
		_service.useModelOverrides(config.getModelCatalog().getModelOverrides());

		assertEquals(1, config.getModelCatalog().getModelOverrides().size());
		assertEquals(1234, _service.getModel(TestModelCatalogLoad.MODEL).limits().contextWindow());
	}

	/**
	 * A model whose own data is removed uses the data of the catalog again.
	 */
	public void testRemovedOwnDataReturnsToTheCatalog() {
		LLMProviderService.Config<?> config = configuration();

		ModelDataFunctions.remove(config, TestModelCatalogLoad.MODEL);
		_service.useModelOverrides(config.getModelCatalog().getModelOverrides());

		ResolvedModel inUse = _service.getCatalogEntry(TestModelCatalogLoad.MODEL);
		assertEquals(ResolvedModel.Origin.BUNDLED, inUse.origin());
		assertTrue(inUse.info().limits().contextWindow() != TestModelCatalogLoad.OVERRIDE_CONTEXT);
	}

	/**
	 * Own data can be removed only from a configured model that has some.
	 */
	public void testRemoveProblem() {
		assertNull(ModelDataFunctions.removeProblem(_service, row(TestModelCatalogLoad.MODEL)));
		assertEquals(I18NConstants.MODEL_DATA_NO_OWN_DATA__MODEL.fill(BUNDLED_MODEL),
			ModelDataFunctions.removeProblem(_service, row(BUNDLED_MODEL)));
		assertEquals(I18NConstants.MODEL_DATA_NOT_CONFIGURED,
			ModelDataFunctions.removeProblem(_service, catalogRowOfOtherModel()));
	}

	/**
	 * The data of a model of the whole catalog can be changed only if a provider is configured with
	 * the model.
	 */
	public void testChangeProblem() {
		assertNull(ModelDataFunctions.changeProblem(row(TestModelCatalogLoad.LOCAL_MODEL)));
		assertNull("No selection is not reported here.", ModelDataFunctions.changeProblem(null));
		assertEquals(I18NConstants.MODEL_DATA_NOT_CONFIGURED,
			ModelDataFunctions.changeProblem(catalogRowOfOtherModel()));
	}

	/**
	 * Own data is stored as an entry of the own model data of the service, the stored file holds
	 * nothing else, and storing again and removing change that entry only.
	 */
	public void testStoredConfigurationHoldsOnlyTheOwnData() throws IOException, ConfigurationException {
		File file = BasicTestCase.createNamedTestFile(getName() + InAppServiceConfigStore.FILE_SUFFIX);
		try {
			LLMProviderService.Config<?> first = effective(file);
			int providers = first.getProviders().size();
			OverrideConfig entry = TypedConfiguration.newConfigItem(OverrideConfig.class);
			entry.setName(TestModelCatalogLoad.LOCAL_MODEL);
			set(entry, OverrideConfig.MAX_OUTPUT, Integer.valueOf(5000));
			ModelDataFunctions.put(first, entry);
			InAppServiceConfigStore.store(file, LLMProviderService.class, first);

			String written = FileUtilities.readFileToString(file);
			assertTrue(written, written.contains("<model-overrides>"));
			assertTrue(written, written.contains("<model name=\"" + TestModelCatalogLoad.LOCAL_MODEL + "\""));
			assertTrue(written, written.contains("max-output=\"5000\""));
			assertFalse("The stored file holds only the difference: " + written, written.contains("<providers>"));
			assertFalse("A value that was not changed is not stored: " + written,
				written.contains(OverrideConfig.CONTEXT_WINDOW));

			LLMProviderService.Config<?> second = effective(file);
			assertEquals(providers, second.getProviders().size());
			set(entry, OverrideConfig.MAX_OUTPUT, Integer.valueOf(6000));
			ModelDataFunctions.put(second, entry);
			InAppServiceConfigStore.store(file, LLMProviderService.class, second);

			Map<String, OverrideConfig> stored = effective(file).getModelCatalog().getModelOverrides();
			assertEquals(1, stored.size());
			assertEquals(6000, stored.get(TestModelCatalogLoad.LOCAL_MODEL).getMaxOutput());

			LLMProviderService.Config<?> third = effective(file);
			ModelDataFunctions.remove(third, TestModelCatalogLoad.LOCAL_MODEL);
			InAppServiceConfigStore.store(file, LLMProviderService.class, third);

			assertTrue(effective(file).getModelCatalog().getModelOverrides().isEmpty());
		} finally {
			file.delete();
		}
	}

	/**
	 * The configuration of the service in effect with the given stored file, as the store function
	 * loads it.
	 */
	private static LLMProviderService.Config<?> effective(File stored) throws ConfigurationException {
		ApplicationConfig.Config config =
			InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(stored), stored);
		return (LLMProviderService.Config<?>) config.getServices().get(LLMProviderService.class).getInstance();
	}

	/** An editable copy of the configuration the service was started with. */
	private LLMProviderService.Config<?> configuration() {
		return TypedConfiguration.copy(_service.getConfig());
	}

	private OverrideConfig entry(String model) {
		return ModelDataFunctions.entry(_service, _service.getConfig().getModelCatalog(), model);
	}

	/** Stores the given entry as the store function does, without the file of the application. */
	private void store(OverrideConfig entry) {
		LLMProviderService.Config<?> config = configuration();
		ModelDataFunctions.put(config, entry);
		_service.useModelOverrides(config.getModelCatalog().getModelOverrides());
	}

	private Map<String, Object> row(String model) {
		return AIScriptFunctions.modelCatalog(_service).stream()
			.filter(row -> model.equals(row.get(AIScriptFunctions.MODEL_NAME)))
			.findFirst()
			.orElseThrow(() -> new AssertionError("No row for " + model));
	}

	/** A row of the whole catalog for a model no provider of the service is configured with. */
	private Map<String, Object> catalogRowOfOtherModel() {
		return AIScriptFunctions.modelCatalogEntries(_service).stream()
			.filter(row -> !row.containsKey(AIScriptFunctions.MODEL_CONFIGURED))
			.findFirst()
			.orElseThrow(() -> new AssertionError("Every model of the catalog is configured."));
	}

	private static void set(OverrideConfig entry, String property, Object value) {
		entry.update(entry.descriptor().getProperty(property), value);
	}
}
