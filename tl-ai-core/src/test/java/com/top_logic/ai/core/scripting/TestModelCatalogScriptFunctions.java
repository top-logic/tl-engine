/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.util.Date;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.TestModelCatalogLoad;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the TL-Script functions {@code aiModelCatalog()} and {@code aiModelCatalogStatus()}, which
 * the "AI models" section of the administration displays.
 *
 * @see com.top_logic.ai.core.provider.TestModelCatalogUpdate
 */
public class TestModelCatalogScriptFunctions extends TestCase {

	/** A model the bundled catalog lists and no override describes. */
	private static final String BUNDLED_MODEL = "claude-opus-5-5";

	/** The maximum output the bundled catalog gives {@link #BUNDLED_MODEL}. */
	private static final long BUNDLED_MAX_OUTPUT = 128000;

	/** The input price the bundled catalog gives {@link #BUNDLED_MODEL}. */
	private static final double BUNDLED_INPUT_PRICE = 4.0;

	/** The name of the provider {@link TestModelCatalogLoad#start} configures. */
	private static final String PROVIDER = "anthropic";

	/** A catalog URL nothing is loaded from, since no test updates the catalog. */
	private static final String UNUSED_URL = "http://127.0.0.1:1/catalog.json";

	private LLMProviderService _service;

	/**
	 * Instantiating a provider configuration needs the module system.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestModelCatalogScriptFunctions.class));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_service = TestModelCatalogLoad.start(UNUSED_URL,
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
	 * Every configured model is a row, in configuration order, with its provider.
	 */
	public void testOneRowPerConfiguredModel() {
		List<Map<String, Object>> rows = AIScriptFunctions.modelCatalog(_service);

		assertEquals(3, rows.size());
		assertEquals(BUNDLED_MODEL, rows.get(0).get(AIScriptFunctions.MODEL_NAME));
		assertEquals(TestModelCatalogLoad.MODEL, rows.get(1).get(AIScriptFunctions.MODEL_NAME));
		assertEquals(TestModelCatalogLoad.LOCAL_MODEL, rows.get(2).get(AIScriptFunctions.MODEL_NAME));
		for (Map<String, Object> row : rows) {
			assertEquals(PROVIDER, row.get(AIScriptFunctions.MODEL_PROVIDER));
		}
	}

	/**
	 * A model of the bundled catalog shows the bundled origin and the values of the snapshot.
	 */
	public void testBundledModel() {
		Map<String, Object> row = row(BUNDLED_MODEL);

		assertEquals(ResolvedModel.Origin.BUNDLED, row.get(AIScriptFunctions.MODEL_ORIGIN));
		assertEquals(Long.valueOf(BUNDLED_MAX_OUTPUT), row.get(AIScriptFunctions.MODEL_MAX_OUTPUT));
		assertEquals(Double.valueOf(BUNDLED_INPUT_PRICE), row.get(AIScriptFunctions.MODEL_INPUT_PRICE));
		assertEquals(Boolean.TRUE, row.get(AIScriptFunctions.MODEL_TOOL_CALL));
		assertNotNull(row.get(AIScriptFunctions.MODEL_RELEASE_DATE));
	}

	/**
	 * A row tells how the reasoning of the model can be controlled at its provider.
	 */
	public void testReasoningOptions() {
		ModelInfo.ReasoningOptions options =
			_service.getModel(new ModelRef(PROVIDER, BUNDLED_MODEL)).capabilities().reasoningOptions();
		assertFalse("The bundled catalog lists levels for the test model.", options.levels().isEmpty());

		Map<String, Object> row = row(BUNDLED_MODEL);

		assertEquals(options.levels(), row.get(AIScriptFunctions.MODEL_REASONING_LEVELS));
		assertEquals(Boolean.valueOf(options.toggle()), row.get(AIScriptFunctions.MODEL_REASONING_SWITCH));
		assertEquals(Boolean.valueOf(options.budget() != null), row.get(AIScriptFunctions.MODEL_REASONING_BUDGET));
	}

	/**
	 * A model with a model override shows the override origin and the overridden value.
	 */
	public void testOverriddenModel() {
		Map<String, Object> row = row(TestModelCatalogLoad.MODEL);

		assertEquals(ResolvedModel.Origin.OVERRIDE, row.get(AIScriptFunctions.MODEL_ORIGIN));
		assertEquals(Long.valueOf(TestModelCatalogLoad.OVERRIDE_CONTEXT),
			row.get(AIScriptFunctions.MODEL_CONTEXT_WINDOW));
	}

	/**
	 * A configured model the catalog does not describe is a row with a provider and a name only.
	 */
	public void testModelWithoutCatalogEntry() {
		Map<String, Object> row = row(TestModelCatalogLoad.LOCAL_MODEL);

		assertEquals(Map.of(
			AIScriptFunctions.MODEL_PROVIDER, PROVIDER,
			AIScriptFunctions.MODEL_NAME, TestModelCatalogLoad.LOCAL_MODEL), row);
		assertNull(row.get(AIScriptFunctions.MODEL_ORIGIN));
	}

	/**
	 * Without an updated catalog, the status names the bundled copy and the configured URL, and has
	 * no time of an update.
	 */
	public void testStatusBundled() {
		Map<String, Object> status = AIScriptFunctions.modelCatalogStatus(_service);

		assertEquals(CatalogStatus.Source.BUNDLED, status.get(AIScriptFunctions.CATALOG_SOURCE));
		assertEquals(UNUSED_URL, status.get(AIScriptFunctions.CATALOG_URL));
		assertTrue(status.get(AIScriptFunctions.CATALOG_INSTALLED_AT) instanceof Date);
		assertFalse(status.containsKey(AIScriptFunctions.CATALOG_UPDATED_AT));
	}

	/**
	 * Without an administrator acting, the catalog is neither updated nor reset.
	 */
	public void testUpdateAndResetNeedAnAdministrator() {
		try {
			AIScriptFunctions.modelCatalogUpdate();
			fail("Only an administrator updates the catalog.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_MODEL_CATALOG_NOT_ADMIN, ex.getErrorKey().plain());
		}
		try {
			AIScriptFunctions.modelCatalogReset();
			fail("Only an administrator resets the catalog.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_MODEL_CATALOG_NOT_ADMIN, ex.getErrorKey().plain());
		}
	}

	private Map<String, Object> row(String model) {
		return AIScriptFunctions.modelCatalog(_service).stream()
			.filter(row -> model.equals(row.get(AIScriptFunctions.MODEL_NAME)))
			.findFirst()
			.orElseThrow(() -> new AssertionError("No row for " + model));
	}
}
