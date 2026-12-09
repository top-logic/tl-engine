/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.ai.core.scripting.AIScriptFunctions;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.configedit.ConfigCollectionValue;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigListEditorControl;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;

/**
 * Test of the section a configuration form displays for the property annotated with
 * {@link ModelCatalogDisplay}, see {@link ModelCatalogDisplayProvider}.
 */
@SuppressWarnings("javadoc")
public class TestModelCatalogDisplay extends TestCase {

	private static final String KNOWN = "known-model";

	private static final ModelInfo KNOWN_DATA = new ModelInfo(KNOWN, null,
		new ModelInfo.ModelLimits(400_000, 64_000, 0),
		new ModelInfo.ModelCapabilities(true, false, false, false, false, null, null),
		new ModelInfo.ModelCost(3, 15, null, null, null, null, null, List.of()), null, false, null);

	/**
	 * A new entry of the own model data takes the limits and capabilities in use for its model,
	 * so that the entry replaces nothing the user did not change. The prices stay empty, since an
	 * entry with prices replaces the price list of the catalog.
	 */
	public void testNewEntryTakesTheDataInUse() {
		OverrideConfig entry = newEntry();

		entry.setName(KNOWN);

		assertEquals(400_000, entry.getContextWindow());
		assertEquals(64_000, entry.getMaxOutput());
		assertTrue(entry.getReasoning());
		assertFalse(entry.getToolCall());
		assertFalse(entry.getTemperature());
		assertNull(entry.getInputPrice());
		assertNull(entry.getOutputPrice());
	}

	/** A model without data gets the default values again, not the data of the model chosen before. */
	public void testModelWithoutDataGetsTheDefaults() {
		OverrideConfig defaults = TypedConfiguration.newConfigItem(OverrideConfig.class);
		OverrideConfig entry = newEntry();
		entry.setName(KNOWN);

		entry.setName("unknown-model");

		assertEquals(defaults.getContextWindow(), entry.getContextWindow());
		assertEquals(defaults.getMaxOutput(), entry.getMaxOutput());
		assertEquals(defaults.getReasoning(), entry.getReasoning());
		assertEquals(defaults.getToolCall(), entry.getToolCall());
		assertEquals(defaults.getTemperature(), entry.getTemperature());
	}

	private static OverrideConfig newEntry() {
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		PropertyDescriptor ownData = catalog.descriptor().getProperty(ModelCatalogConfig.MODEL_OVERRIDES);
		ConfigCollectionValue entries = new ConfigCollectionValue(catalog, ownData,
			entry -> ModelCatalogDisplayProvider.fillWhenModelIsChosen((OverrideConfig) entry,
				model -> KNOWN.equals(model) ? KNOWN_DATA : null));
		return (OverrideConfig) entries.newElement();
	}

	/**
	 * What the service does for a model without data and for a model without price is said only
	 * if the table lists such a model.
	 */
	public void testConsequencesAreSaidForTheModelsTheyApplyTo() {
		String complete = ModelCatalogDisplayProvider.modelsHtml(List.of(row("complete", true, true)));
		assertFalse(complete.contains(text(I18NConstants.MODEL_DATA_NONE)));
		assertFalse(complete.contains(text(I18NConstants.MODEL_DATA_PRICE_MISSING)));
		assertTrue(complete.contains("400"));

		String unpriced = ModelCatalogDisplayProvider.modelsHtml(List.of(row("unpriced", true, false)));
		assertFalse(unpriced.contains(text(I18NConstants.MODEL_DATA_NONE)));
		assertTrue(unpriced.contains(text(I18NConstants.MODEL_DATA_NO_PRICE)));
		assertTrue(unpriced.contains(text(I18NConstants.MODEL_DATA_PRICE_MISSING)));

		String unknown = ModelCatalogDisplayProvider.modelsHtml(
			List.of(row("complete", true, true), row("unknown", false, false)));
		assertTrue(unknown.contains(text(I18NConstants.MODEL_DATA_NONE)));
		assertTrue(unknown.contains(text(I18NConstants.MODEL_DATA_PRICE_MISSING)));
		assertTrue("The default values are named.", unknown.contains("128"));
	}

	/** A model ID is text of the administrator, not markup of the page. */
	public void testModelIdIsNotMarkup() {
		String html = ModelCatalogDisplayProvider.modelsHtml(List.of(row("<b>model</b>", false, false)));

		assertFalse(html.contains("<b>model</b>"));
		assertTrue(html.contains("&lt;b&gt;model&lt;/b&gt;"));
	}

	/** The state says why the current catalog is not in use. */
	public void testStateSaysWhyTheCurrentCatalogIsNotInUse() {
		Map<String, Object> failed = status(CatalogStatus.State.FAILED, "connection refused");
		String failure = ModelCatalogDisplayProvider.stateHtml(failed, true);
		assertTrue(failure.contains("connection refused"));
		assertTrue(failure.contains("http://catalog.invalid/api.json"));

		Map<String, Object> disabled = status(CatalogStatus.State.DISABLED, null);
		assertFalse("A catalog that is switched on is not said to be switched off.",
			ModelCatalogDisplayProvider.stateHtml(disabled, true)
				.equals(ModelCatalogDisplayProvider.stateHtml(disabled, false)));

		assertTrue(ModelCatalogDisplayProvider.stateHtml(null, false)
			.contains(text(I18NConstants.CATALOG_SERVICE_NOT_RUNNING)));
	}

	/**
	 * The form displays the settings of the model catalog as one open section, also for a
	 * configuration that does not name them, with the list of the own model data in it.
	 */
	public void testFormDisplaysTheCatalogAsOpenSection() {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		LLMProviderService.Config<?> service = TypedConfiguration.newConfigItem(LLMProviderService.Config.class);
		ModelCatalogConfig catalog = service.getModelCatalog();
		assertNotNull("A configuration without the section has the default settings.", catalog);
		OverrideConfig entry = TypedConfiguration.newConfigItem(OverrideConfig.class);
		entry.setName(KNOWN);
		catalog.getModelOverrides().put(KNOWN, entry);

		ConfigEditorControl editor = new ConfigEditorControl(context, service);

		ReactFormGroupControl section = null;
		for (ReactControl child : editor.displayedChildren()) {
			if (child instanceof ReactFormGroupControl group && contains(group, ConfigEditorControl.class, 0)) {
				section = group;
			}
		}
		assertNotNull("The catalog is displayed by its own provider.", section);
		assertEquals(Boolean.FALSE, section.scriptingScalarState().get("collapsible"));
		assertTrue("The section holds the list of the own model data.",
			contains(section, ConfigListEditorControl.class, 1));
	}

	/**
	 * Whether the given control has a child of the given type at the given depth below its
	 * children.
	 */
	private static boolean contains(ReactControl control, Class<?> type, int depth) {
		for (ReactControl child : control.displayedChildren()) {
			if (depth == 0 ? type.isInstance(child) : contains(child, type, depth - 1)) {
				return true;
			}
		}
		return false;
	}

	private static Map<String, Object> row(String model, boolean data, boolean price) {
		Map<String, Object> row = new LinkedHashMap<>();
		row.put(AIScriptFunctions.MODEL_PROVIDER, "provider");
		row.put(AIScriptFunctions.MODEL_NAME, model);
		if (data) {
			row.put(AIScriptFunctions.MODEL_ORIGIN, ResolvedModel.Origin.BUNDLED);
			row.put(AIScriptFunctions.MODEL_CONTEXT_WINDOW, Long.valueOf(400_000));
			row.put(AIScriptFunctions.MODEL_MAX_OUTPUT, Long.valueOf(64_000));
			row.put(AIScriptFunctions.MODEL_TOOL_CALL, Boolean.TRUE);
		}
		if (price) {
			row.put(AIScriptFunctions.MODEL_INPUT_PRICE, Double.valueOf(3));
			row.put(AIScriptFunctions.MODEL_OUTPUT_PRICE, Double.valueOf(15));
		}
		return row;
	}

	private static Map<String, Object> status(CatalogStatus.State state, String failure) {
		Map<String, Object> status = new LinkedHashMap<>();
		status.put(AIScriptFunctions.CATALOG_STATE, state);
		status.put(AIScriptFunctions.CATALOG_URL, "http://catalog.invalid/api.json");
		status.put(AIScriptFunctions.CATALOG_FAILURE, failure);
		return status;
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(
				ServiceTestSetup.withThreadContext(new TestSuite(TestModelCatalogDisplay.class)),
				ResourcesModule.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ConfigControlService.Module.INSTANCE));
	}

}
