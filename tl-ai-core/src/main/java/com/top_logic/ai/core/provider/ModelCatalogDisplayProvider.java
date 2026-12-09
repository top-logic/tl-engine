/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.catalog.CatalogStatus;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.scripting.AIScriptFunctions;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.layout.configedit.ConfigAnnotationControlProvider;
import com.top_logic.layout.configedit.ConfigCollectionValue;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigStructure;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl.GroupBorder;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.util.Resources;

/**
 * Displays the property annotated with {@link ModelCatalogDisplay}, the settings of the model
 * catalog, as one section of a configuration form of the React UI.
 *
 * <p>
 * The section is always open and shows, from top to bottom:
 * </p>
 * <ul>
 * <li>The configured models with the data the running service uses for them, as the TL-Script
 * function {@link AIScriptFunctions#modelCatalog()} delivers them, and what the service does for a
 * model without data or without price.</li>
 * <li>The own model data. An entry that is added takes the limits and the capabilities the service
 * uses for the model when the model is chosen, so that an entry changes only what the user
 * changes.</li>
 * <li>The state of the remote catalog, as {@link AIScriptFunctions#modelCatalogStatus()} delivers
 * it.</li>
 * <li>The other settings of the catalog.</li>
 * </ul>
 *
 * <p>
 * The table and the state are those of the running service, not of the configuration under edit: a
 * change applies when the service is restarted. They are read when the form is built and when the
 * user refreshes them.
 * </p>
 */
public class ModelCatalogDisplayProvider implements ConfigAnnotationControlProvider<ModelCatalogDisplay> {

	private static final String NO_VALUE = "-";

	private static final List<ResKey> COLUMNS = List.of(
		I18NConstants.MODEL_DATA_PROVIDER,
		I18NConstants.MODEL_DATA_MODEL,
		I18NConstants.MODEL_DATA_SOURCE,
		I18NConstants.MODEL_DATA_CONTEXT_WINDOW,
		I18NConstants.MODEL_DATA_MAX_OUTPUT,
		I18NConstants.MODEL_DATA_PRICE,
		I18NConstants.MODEL_DATA_CAPABILITIES);

	@Override
	public boolean accepts(ConfigFieldModel model, ModelCatalogDisplay annotation) {
		return false;
	}

	@Override
	public ReactControl createControl(ReactContext context, ConfigFieldModel model, ModelCatalogDisplay annotation) {
		throw new UnsupportedOperationException("The settings of the model catalog are not edited in one field.");
	}

	@Override
	public ReactControl createStructureControl(ReactContext context, ConfigStructure structure,
			ModelCatalogDisplay annotation) {
		if (!(structure.getConfig().value(structure.getProperty()) instanceof ModelCatalogConfig catalog)) {
			return null;
		}
		ReactHtmlControl models = html(context);
		ReactHtmlControl state = html(context);
		Runnable refresh = () -> {
			Map<String, Object> status = AIScriptFunctions.modelCatalogStatus();
			models.setHtml(status == null ? "" : modelsHtml(AIScriptFunctions.modelCatalog()));
			state.setHtml(stateHtml(status, fetchesRemoteCatalog()));
		};
		refresh.run();
		ReactButtonControl refreshButton =
			new ReactButtonControl(context, text(I18NConstants.MODEL_DATA_REFRESH), ctx -> refresh.run());

		PropertyDescriptor ownData = catalog.descriptor().getProperty(ModelCatalogConfig.MODEL_OVERRIDES);
		ConfigCollectionValue entries = new ConfigCollectionValue(catalog, ownData,
			entry -> fillWhenModelIsChosen((OverrideConfig) entry, ModelCatalogDisplayProvider::dataInUse));

		ReactFormGroupControl section = new ReactFormGroupControl(context, null, false, false, GroupBorder.SUBTLE,
			true, List.of(refreshButton), List.of(
				wholeLine(context, models),
				structure.createCollectionGroup(context, entries, ownData),
				wholeLine(context, state),
				structure.createEditor(context, catalog, Set.of(ownData))));
		section.setHeader(structure.createHeader(context));
		return section;
	}

	private static ReactHtmlControl html(ReactContext context) {
		return new ReactHtmlControl(context, ReactHtmlControl.DISPLAY_INLINE, false, null, 0, 0);
	}

	/**
	 * A group without heading and frame that gives the given control the whole row of the form.
	 */
	private static ReactControl wholeLine(ReactContext context, ReactControl content) {
		return new ReactFormGroupControl(context, null, false, false, GroupBorder.NONE, true, List.of(),
			List.of(content));
	}

	/**
	 * The data the running service has for the given model, <code>null</code> if it has none or
	 * does not run.
	 */
	private static ModelInfo dataInUse(String model) {
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			return null;
		}
		return LLMProviderService.getInstance().getModel(model);
	}

	/**
	 * Whether the running service is configured to load the remote catalog.
	 */
	private static boolean fetchesRemoteCatalog() {
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			return false;
		}
		ModelCatalogConfig running = LLMProviderService.getInstance().getConfig().getModelCatalog();
		return running != null && running.getFetchRemoteCatalog();
	}

	/**
	 * Gives the given new entry of the own model data the limits and the capabilities the service
	 * uses for its model, each time the model of the entry is chosen.
	 *
	 * <p>
	 * An entry replaces the limits and the capabilities of its model as a whole. Without this, an
	 * entry added to change one value would replace all others by the default values of an entry.
	 * The prices stay empty: an entry without prices keeps the prices of the catalog, while an
	 * entry with prices replaces the whole price list of the catalog.
	 * </p>
	 *
	 * @param data
	 *        Delivers the data in use for a model, <code>null</code> for a model without data.
	 */
	static void fillWhenModelIsChosen(OverrideConfig entry, Function<String, ModelInfo> data) {
		PropertyDescriptor name = entry.descriptor().getProperty(OverrideConfig.NAME_ATTRIBUTE);
		entry.addConfigurationListener(name, change -> {
			String model = (String) change.getNewValue();
			fill(entry, model == null || model.isBlank() ? null : data.apply(model));
		});
	}

	private static void fill(OverrideConfig entry, ModelInfo info) {
		ModelInfo.ModelLimits limits = info == null ? null : info.limits();
		set(entry, OverrideConfig.CONTEXT_WINDOW,
			limits == null || limits.contextWindow() <= 0 ? null : Integer.valueOf(limits.contextWindow()));
		set(entry, OverrideConfig.MAX_OUTPUT,
			limits == null || limits.maxOutput() <= 0 ? null : Integer.valueOf(limits.maxOutput()));

		ModelInfo.ModelCapabilities capabilities = info == null ? null : info.capabilities();
		set(entry, OverrideConfig.REASONING, capabilities == null ? null : Boolean.valueOf(capabilities.reasoning()));
		set(entry, OverrideConfig.TOOL_CALL, capabilities == null ? null : Boolean.valueOf(capabilities.toolCall()));
		set(entry, OverrideConfig.TEMPERATURE,
			capabilities == null ? null : Boolean.valueOf(capabilities.temperature()));
	}

	/**
	 * Sets the given property of the entry to the given value, or to its default value if the value
	 * is <code>null</code>.
	 */
	private static void set(OverrideConfig entry, String propertyName, Object value) {
		PropertyDescriptor property = entry.descriptor().getProperty(propertyName);
		if (value == null) {
			entry.reset(property);
		} else {
			entry.update(property, value);
		}
	}

	/**
	 * The table of the configured models with the texts below it.
	 *
	 * @param rows
	 *        The models as {@link AIScriptFunctions#modelCatalog()} delivers them.
	 */
	static String modelsHtml(List<Map<String, Object>> rows) {
		if (rows.isEmpty()) {
			return paragraph(text(I18NConstants.MODEL_DATA_NO_MODELS));
		}
		NumberFormat tokens = NumberFormat.getIntegerInstance(Resources.getInstance().getLocale());
		NumberFormat price = NumberFormat.getNumberInstance(Resources.getInstance().getLocale());
		price.setMaximumFractionDigits(4);

		StringBuilder html = new StringBuilder("<table><thead><tr>");
		for (ResKey column : COLUMNS) {
			html.append("<th>").append(TagUtil.encodeXML(text(column))).append("</th>");
		}
		html.append("</tr></thead><tbody>");
		boolean dataMissing = false;
		boolean priceMissing = false;
		for (Map<String, Object> row : rows) {
			Object origin = row.get(AIScriptFunctions.MODEL_ORIGIN);
			Object inputPrice = row.get(AIScriptFunctions.MODEL_INPUT_PRICE);
			Object outputPrice = row.get(AIScriptFunctions.MODEL_OUTPUT_PRICE);
			boolean hasData = origin != null;
			boolean hasPrice = inputPrice != null && outputPrice != null;
			dataMissing |= !hasData;
			priceMissing |= !hasPrice;

			html.append("<tr>");
			cell(html, (String) row.get(AIScriptFunctions.MODEL_PROVIDER));
			cell(html, (String) row.get(AIScriptFunctions.MODEL_NAME));
			cell(html, hasData ? text(ResKey.forEnum((Enum<?>) origin)) : text(I18NConstants.MODEL_DATA_NONE));
			cell(html, number(tokens, row.get(AIScriptFunctions.MODEL_CONTEXT_WINDOW)));
			cell(html, number(tokens, row.get(AIScriptFunctions.MODEL_MAX_OUTPUT)));
			if (hasPrice) {
				cell(html, price.format(inputPrice) + " / " + price.format(outputPrice));
			} else {
				cell(html, hasData ? text(I18NConstants.MODEL_DATA_NO_PRICE) : NO_VALUE);
			}
			cell(html, hasData ? capabilities(row) : NO_VALUE);
			html.append("</tr>");
		}
		html.append("</tbody></table>");

		html.append(paragraph(text(I18NConstants.MODEL_DATA_LEGEND)));
		if (dataMissing) {
			html.append(paragraph(text(I18NConstants.MODEL_DATA_MISSING__CONTEXT_OUTPUT.fill(
				tokens.format(ModelCatalogEntry.DEFAULT_CONTEXT_WINDOW),
				tokens.format(ModelCatalogEntry.DEFAULT_MAX_OUTPUT)))));
		}
		if (priceMissing) {
			html.append(paragraph(text(I18NConstants.MODEL_DATA_PRICE_MISSING)));
		}
		return html.toString();
	}

	private static String capabilities(Map<String, Object> row) {
		List<String> supported = new ArrayList<>();
		if (Boolean.TRUE.equals(row.get(AIScriptFunctions.MODEL_REASONING))) {
			supported.add(text(I18NConstants.MODEL_DATA_REASONING));
		}
		if (Boolean.TRUE.equals(row.get(AIScriptFunctions.MODEL_TOOL_CALL))) {
			supported.add(text(I18NConstants.MODEL_DATA_TOOL_CALLS));
		}
		return supported.isEmpty() ? NO_VALUE : String.join(", ", supported);
	}

	private static String number(NumberFormat format, Object value) {
		return value == null ? NO_VALUE : format.format(value);
	}

	private static void cell(StringBuilder html, String text) {
		html.append("<td>").append(TagUtil.encodeXML(text)).append("</td>");
	}

	/**
	 * The state of the remote catalog as a paragraph.
	 *
	 * @param status
	 *        The state as {@link AIScriptFunctions#modelCatalogStatus()} delivers it,
	 *        <code>null</code> while the service does not run.
	 * @param fetchConfigured
	 *        Whether the running service is configured to load the remote catalog.
	 */
	static String stateHtml(Map<String, Object> status, boolean fetchConfigured) {
		return paragraph(stateText(status, fetchConfigured));
	}

	private static String stateText(Map<String, Object> status, boolean fetchConfigured) {
		if (status == null) {
			return text(I18NConstants.CATALOG_SERVICE_NOT_RUNNING);
		}
		Object url = status.get(AIScriptFunctions.CATALOG_URL);
		switch ((CatalogStatus.State) status.get(AIScriptFunctions.CATALOG_STATE)) {
			case LOADING:
				return text(I18NConstants.CATALOG_LOADING__URL.fill(url));
			case LOADED:
				return text(I18NConstants.CATALOG_LOADED__URL_TIME.fill(url, HTMLFormatter.getInstance()
					.formatDateTime((Date) status.get(AIScriptFunctions.CATALOG_INSTALLED_AT))));
			case FAILED:
				return text(I18NConstants.CATALOG_FAILED__URL_REASON.fill(url,
					status.get(AIScriptFunctions.CATALOG_FAILURE)));
			case DISABLED:
			default:
				return text(fetchConfigured ? I18NConstants.CATALOG_NOT_REQUESTED : I18NConstants.CATALOG_SWITCHED_OFF);
		}
	}

	private static String paragraph(String text) {
		return "<p>" + TagUtil.encodeXML(text) + "</p>";
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

}
