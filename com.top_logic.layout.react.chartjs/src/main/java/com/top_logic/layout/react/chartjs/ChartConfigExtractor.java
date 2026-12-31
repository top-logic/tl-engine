/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.chartjs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.layout.view.command.ElementArguments;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Extracts metadata and handler/tooltip references from a TL-Script-produced
 * Chart.js configuration, producing clean JSON for the client.
 *
 * <p>
 * The TL-Script data function may return datasets containing:
 * </p>
 * <ul>
 *   <li>{@code metadata} — array of arbitrary objects parallel to the data array</li>
 *   <li>{@code arguments} — array of maps parallel to the data array, with further values for the
 *   parameters of the handlers and the tooltip</li>
 *   <li>{@code onClick} — string referencing a configured click handler name</li>
 *   <li>{@code onLegendClick} — string referencing a configured click handler name</li>
 *   <li>{@code tooltip} — string referencing a configured tooltip provider name</li>
 * </ul>
 *
 * <p>
 * After extraction, these keys are removed from the config. Any TLObject found
 * outside of these fields causes a {@link TopLogicException}.
 * </p>
 */
public class ChartConfigExtractor {

	/** Key of a dataset: the objects of its data points. */
	public static final String METADATA = "metadata";

	/** Key of a dataset: the further values of its data points, a map for each. */
	public static final String ARGUMENTS = "arguments";

	/** Key of a dataset: the object of its entry in the legend. */
	public static final String LEGEND_METADATA = "legendMetadata";

	/** Key of a dataset: the map with the further values of its entry in the legend. */
	public static final String LEGEND_ARGUMENTS = "legendArguments";

	/** Key of a dataset: the name of the handler of a click on a data point. */
	public static final String ON_CLICK = "onClick";

	/** Key of a dataset: the name of the handler of a click on the entry in the legend. */
	public static final String ON_LEGEND_CLICK = "onLegendClick";

	/** Key of a dataset: the name of the provider of its tooltips. */
	public static final String TOOLTIP = "tooltip";

	/** Key of the configuration: the type of the chart. */
	private static final String TYPE = "type";

	/** Key of the configuration: the labels and the datasets. */
	private static final String DATA = "data";

	/** Key of the data: the labels of the data points. */
	private static final String LABELS = "labels";

	/** The types of charts whose legend lists the data points instead of the datasets. */
	private static final Set<String> TYPES_WITH_LEGEND_OF_POINTS = Set.of("pie", "doughnut", "polarArea");

	/**
	 * The values of the entry in the legend that stands for a dataset.
	 *
	 * @param metadata
	 *        The object of the entry.
	 * @param arguments
	 *        The further values of the entry by parameter name.
	 */
	public record LegendEntry(Object metadata, Map<String, Object> arguments) {
		// Pure data.
	}

	private final Map<String, List<String>> _configuredHandlers;

	private final Map<String, List<String>> _configuredTooltips;

	/** Extracted metadata: metadata[datasetIndex][dataIndex] -> arbitrary object. */
	private final List<List<Object>> _metadata = new ArrayList<>();

	/** Extracted arguments: arguments[datasetIndex][dataIndex] -> values by parameter name. */
	private final List<List<Map<String, Object>>> _arguments = new ArrayList<>();

	/** Extracted values of the entries in the legend, by dataset. */
	private final List<LegendEntry> _legendEntries = new ArrayList<>();

	/** Extracted handler mapping: handlerMap[datasetIndex] -> { onClick, onLegendClick }. */
	private final List<Map<String, String>> _handlerRefs = new ArrayList<>();

	/** Extracted tooltip mapping: tooltipRef[datasetIndex] -> tooltip name. */
	private final List<String> _tooltipRefs = new ArrayList<>();

	/** Number of data points, by dataset. */
	private final List<Integer> _pointCounts = new ArrayList<>();

	private boolean _legendOfPoints;

	private int _labelCount;

	/** The cleaned config (no TL objects, no handler/tooltip keys). */
	private Map<String, Object> _cleanConfig;

	/**
	 * Creates a new extractor.
	 *
	 * @param configuredHandlers
	 *        The names of the click handlers declared in the view configuration, with their
	 *        parameters.
	 * @param configuredTooltips
	 *        The tooltip provider names declared in the view configuration, with their parameters.
	 */
	public ChartConfigExtractor(Map<String, List<String>> configuredHandlers,
			Map<String, List<String>> configuredTooltips) {
		_configuredHandlers = configuredHandlers;
		_configuredTooltips = configuredTooltips;
	}

	/**
	 * Extracts metadata and handler references from the given raw chart config.
	 *
	 * @param rawConfig
	 *        The chart configuration as returned by the TL-Script function.
	 * @throws TopLogicException
	 *         if the config is invalid.
	 */
	@SuppressWarnings("unchecked")
	public void extract(Object rawConfig) {
		if (!(rawConfig instanceof Map)) {
			throw new TopLogicException(
				I18NConstants.ERROR_INVALID_CHART_CONFIG__DETAIL.fill("Expected a map, got: " + rawConfig));
		}

		Map<String, Object> config = new HashMap<>((Map<String, Object>) rawConfig);

		Object type = config.get(TYPE);
		if (!(type instanceof CharSequence)) {
			throw new TopLogicException(
				I18NConstants.ERROR_INVALID_CHART_CONFIG__DETAIL.fill("Missing or invalid 'type' key."));
		}

		Object data = config.get(DATA);
		if (!(data instanceof Map)) {
			throw new TopLogicException(
				I18NConstants.ERROR_INVALID_CHART_CONFIG__DETAIL.fill("Missing or invalid 'data' key."));
		}

		Map<String, Object> dataMap = new HashMap<>((Map<String, Object>) data);
		Object datasets = dataMap.get("datasets");
		if (datasets instanceof List) {
			List<?> datasetList = (List<?>) datasets;
			List<Object> cleanDatasets = new ArrayList<>(datasetList.size());
			for (int i = 0; i < datasetList.size(); i++) {
				cleanDatasets.add(extractDataset(i, datasetList.get(i)));
			}
			dataMap.put("datasets", cleanDatasets);
		}

		config.put(DATA, dataMap);
		_legendOfPoints = TYPES_WITH_LEGEND_OF_POINTS.contains(type.toString());
		_labelCount = size(dataMap.get(LABELS));

		// Validate: no TL objects remaining anywhere in the config.
		validateNoTLObjects(config, "");

		_cleanConfig = config;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> extractDataset(int index, Object dataset) {
		if (!(dataset instanceof Map)) {
			return Map.of();
		}

		Map<String, Object> dsMap = new HashMap<>((Map<String, Object>) dataset);

		// Extract metadata.
		List<Object> metadataList = new ArrayList<>();
		Object metadata = dsMap.remove(METADATA);
		if (metadata instanceof List) {
			for (Object item : (List<?>) metadata) {
				metadataList.add(item);
			}
		}
		_metadata.add(metadataList);

		// Extract handler references.
		Map<String, String> handlers = new HashMap<>();
		extractHandlerRef(dsMap, ON_CLICK, handlers);
		extractHandlerRef(dsMap, ON_LEGEND_CLICK, handlers);
		_handlerRefs.add(handlers);

		// Extract tooltip reference.
		String tooltipRef = null;
		Object tooltip = dsMap.remove(TOOLTIP);
		if (tooltip instanceof String) {
			tooltipRef = (String) tooltip;
			if (!_configuredTooltips.containsKey(tooltipRef)) {
				throw new TopLogicException(
					I18NConstants.ERROR_UNKNOWN_TOOLTIP__NAME.fill(tooltipRef));
			}
		}
		_tooltipRefs.add(tooltipRef);

		String legendHandler = handlers.get(ON_LEGEND_CLICK);
		_legendEntries.add(new LegendEntry(dsMap.remove(LEGEND_METADATA),
			ElementArguments.check(dsMap.remove(LEGEND_ARGUMENTS),
				legendHandler == null ? List.of() : List.of(legendHandler),
				legendHandler == null ? List.of() : _configuredHandlers.get(legendHandler))));

		_arguments.add(extractArguments(dsMap.remove(ARGUMENTS), handlers.values(), tooltipRef));

		_pointCounts.add(size(dsMap.get(DATA)));

		return dsMap;
	}

	/** The number of entries of a list, or of an object with an entry for each data point. */
	private static int size(Object entries) {
		return entries instanceof Collection<?> list ? list.size()
			: entries instanceof Map<?, ?> map ? map.size() : 0;
	}

	/**
	 * The arguments of the data points of a dataset, checked against the parameters of the handlers
	 * and the tooltip the dataset refers to.
	 */
	private List<Map<String, Object>> extractArguments(Object arguments, Collection<String> handlerRefs,
			String tooltipRef) {
		if (arguments == null) {
			return List.of();
		}
		if (!(arguments instanceof List<?> list)) {
			throw new TopLogicException(I18NConstants.ERROR_ARGUMENTS_NOT_A_LIST__VALUE.fill(arguments));
		}
		Set<String> names = new LinkedHashSet<>(handlerRefs);
		Set<String> parameters = new LinkedHashSet<>();
		for (String handler : handlerRefs) {
			parameters.addAll(_configuredHandlers.get(handler));
		}
		if (tooltipRef != null) {
			names.add(tooltipRef);
			parameters.addAll(_configuredTooltips.get(tooltipRef));
		}
		List<Map<String, Object>> result = new ArrayList<>(list.size());
		for (Object entry : list) {
			result.add(ElementArguments.check(entry, names, parameters));
		}
		return result;
	}

	private void extractHandlerRef(Map<String, Object> dsMap, String key, Map<String, String> handlers) {
		Object ref = dsMap.remove(key);
		if (ref instanceof String) {
			String name = (String) ref;
			if (!_configuredHandlers.containsKey(name)) {
				throw new TopLogicException(
					I18NConstants.ERROR_UNKNOWN_HANDLER__NAME.fill(name));
			}
			handlers.put(key, name);
		}
	}

	@SuppressWarnings("unchecked")
	private void validateNoTLObjects(Object value, String path) {
		if (value instanceof TLObject) {
			throw new TopLogicException(
				I18NConstants.ERROR_OBJECT_OUTSIDE_METADATA__PATH.fill(path));
		}
		if (value instanceof Map) {
			Map<String, Object> map = (Map<String, Object>) value;
			for (Map.Entry<String, Object> entry : map.entrySet()) {
				validateNoTLObjects(entry.getValue(), path + "." + entry.getKey());
			}
		}
		if (value instanceof List) {
			List<?> list = (List<?>) value;
			for (int i = 0; i < list.size(); i++) {
				validateNoTLObjects(list.get(i), path + "[" + i + "]");
			}
		}
	}

	/** The cleaned Chart.js config (safe for client). */
	public Map<String, Object> getCleanConfig() {
		return _cleanConfig;
	}

	/** Metadata lookup: {@code metadata[datasetIndex][dataIndex]}. */
	public List<List<Object>> getMetadata() {
		return _metadata;
	}

	/**
	 * Arguments lookup: {@code arguments[datasetIndex][dataIndex]}, the values by the names of the
	 * parameters. A dataset may have fewer entries than data points.
	 */
	public List<List<Map<String, Object>>> getArguments() {
		return _arguments;
	}

	/** The values of the entry in the legend of each dataset. */
	public List<LegendEntry> getLegendEntries() {
		return _legendEntries;
	}

	/** The number of data points of each dataset. */
	public List<Integer> getPointCounts() {
		return _pointCounts;
	}

	/**
	 * Whether the legend of the chart lists the data points, named by the labels of the chart,
	 * instead of the datasets.
	 */
	public boolean isLegendOfPoints() {
		return _legendOfPoints;
	}

	/** The number of labels of the chart. */
	public int getLabelCount() {
		return _labelCount;
	}

	/** Handler references per dataset. */
	public List<Map<String, String>> getHandlerRefs() {
		return _handlerRefs;
	}

	/** Tooltip provider name per dataset (null if none). */
	public List<String> getTooltipRefs() {
		return _tooltipRefs;
	}

	/**
	 * Builds the interaction descriptor sent to the client.
	 */
	public Map<String, Object> buildInteractions() {
		List<Map<String, Object>> dsInteractions = new ArrayList<>();
		for (int i = 0; i < _handlerRefs.size(); i++) {
			Map<String, String> handlers = _handlerRefs.get(i);
			String tooltip = i < _tooltipRefs.size() ? _tooltipRefs.get(i) : null;
			dsInteractions.add(Map.of(
				"clickable", handlers.containsKey(ON_CLICK),
				"legendClickable", handlers.containsKey(ON_LEGEND_CLICK),
				"hasTooltip", tooltip != null
			));
		}
		return Map.of("datasets", dsInteractions);
	}
}
