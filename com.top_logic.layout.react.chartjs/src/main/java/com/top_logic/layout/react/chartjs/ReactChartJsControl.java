/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.chartjs;

import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.InputFunction;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.chartjs.ChartConfigExtractor.LegendEntry;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.util.TLContext;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ReactControl} that renders a Chart.js chart via the {@code TLChart} React component.
 *
 * <p>
 * Manages the server-side state including metadata lookup tables, handler mappings,
 * and tooltip providers. Communicates with the client via SSE state/patch events.
 * </p>
 *
 * @see ChartElement
 * @see ChartConfigExtractor
 */
public class ReactChartJsControl extends ReactControl {

	private static final String CHART_CONFIG = "chartConfig";

	private static final String INTERACTIONS = "interactions";

	private static final String ZOOM_ENABLED = "zoomEnabled";

	/** State key for the locale of the user (language tag) the numbers of the chart are formatted with. */
	private static final String LOCALE = "locale";

	private static final String ERROR = "error";

	private static final String NO_DATA_MESSAGE = "noDataMessage";

	private static final String TOOLTIP_CONTENT = "tooltipContent";

	/** Argument of a click and a tooltip request: the index of the dataset. */
	private static final String DATASET_INDEX = "datasetIndex";

	/** Argument of a click and a tooltip request: the index of the data point in its dataset. */
	private static final String INDEX = "index";

	/** Argument of a click: the part of the chart that was clicked. */
	private static final String ZONE = "zone";

	/** Value of {@link #ZONE}: an entry in the legend. */
	private static final String ZONE_LEGEND = "legend";

	private final InputFunction _dataFun;

	private final Map<String, Handler> _handlers;

	private final Map<String, Tooltip> _tooltips;

	private final ResKey _noDataMessage;

	/** The values of the inputs the chart was last evaluated with. */
	private InputValues _inputValues = InputValues.NONE;

	/**
	 * What a click on an element of the chart runs.
	 *
	 * @param command
	 *        The command to run. Its main argument is the metadata object of the clicked element.
	 * @param parameters
	 *        The names of the further values of the data point the command uses.
	 */
	public record Handler(ViewCommandModel command, List<String> parameters) {
		// Pure data.
	}

	/**
	 * What computes the tooltips of data points.
	 *
	 * @param expr
	 *        The function computing the tooltip from the metadata object of the data point.
	 * @param parameters
	 *        The names of the further values of the data point the function uses beside the inputs.
	 */
	public record Tooltip(ItemFunction expr, List<String> parameters) {
		// Pure data.
	}

	/** Atomic snapshot of per-render metadata, arguments, handler and tooltip references. */
	private volatile ChartDataSnapshot _snapshot = ChartDataSnapshot.EMPTY;

	private static final class ChartDataSnapshot {
		static final ChartDataSnapshot EMPTY = new ChartDataSnapshot(
			List.of(), List.of(), List.of(), List.of(), List.of());

		final List<List<Object>> _metadata;
		final List<List<Map<String, Object>>> _arguments;
		final List<LegendEntry> _legendEntries;
		final List<Map<String, String>> _handlerRefs;
		final List<String> _tooltipRefs;

		ChartDataSnapshot(List<List<Object>> metadata,
				List<List<Map<String, Object>>> arguments,
				List<LegendEntry> legendEntries,
				List<Map<String, String>> handlerRefs,
				List<String> tooltipRefs) {
			_metadata = metadata;
			_arguments = arguments;
			_legendEntries = legendEntries;
			_handlerRefs = handlerRefs;
			_tooltipRefs = tooltipRefs;
		}
	}

	/**
	 * Creates a new {@link ReactChartJsControl}.
	 *
	 * @param context
	 *        The React context.
	 * @param dataFun
	 *        Compiled TL-Script expression producing the chart configuration.
	 * @param handlers
	 *        The commands run by a click, keyed by the name of their handler.
	 * @param tooltips
	 *        The functions computing tooltips, keyed by name.
	 * @param zoomEnabled
	 *        Whether zoom/pan interaction is enabled.
	 * @param cssClass
	 *        Optional extra CSS class for the chart container.
	 * @param noDataMessage
	 *        Message shown when there is no chart data, or {@code null}.
	 * @param initialInputValues
	 *        The initial input channel values to evaluate the data function with.
	 */
	public ReactChartJsControl(ReactContext context, InputFunction dataFun,
			Map<String, Handler> handlers, Map<String, Tooltip> tooltips,
			boolean zoomEnabled, String cssClass, ResKey noDataMessage,
			InputValues initialInputValues) {
		super(context, null, "TLChart");

		_dataFun = dataFun;
		_handlers = handlers;
		_tooltips = tooltips;
		_noDataMessage = noDataMessage;

		putState(ZOOM_ENABLED, zoomEnabled);
		putState(LOCALE, TLContext.getLocale().toLanguageTag());
		setCssClass(cssClass);

		evaluateAndSetChartData(initialInputValues);
	}

	/**
	 * Re-evaluates the TL-Script data function and updates the chart state.
	 *
	 * <p>
	 * Called when input channels change.
	 * </p>
	 */
	public void updateChartData(InputValues inputValues) {
		evaluateAndSetChartData(inputValues);
	}

	private void evaluateAndSetChartData(InputValues inputValues) {
		_inputValues = inputValues;
		try {
			Object rawConfig = _dataFun.compute(inputValues);

			Map<String, List<String>> handlers = new HashMap<>();
			_handlers.forEach((name, handler) -> handlers.put(name, handler.parameters()));
			Map<String, List<String>> tooltips = new HashMap<>();
			_tooltips.forEach((name, tooltip) -> tooltips.put(name, tooltip.parameters()));
			ChartConfigExtractor extractor = new ChartConfigExtractor(handlers, tooltips);
			extractor.extract(rawConfig);

			_snapshot = new ChartDataSnapshot(
				extractor.getMetadata(),
				extractor.getArguments(),
				extractor.getLegendEntries(),
				extractor.getHandlerRefs(),
				extractor.getTooltipRefs());

			putState(CHART_CONFIG, extractor.getCleanConfig());
			putState(INTERACTIONS, extractor.buildInteractions());
			putState(ERROR, null);

			if (_noDataMessage != null) {
				putState(NO_DATA_MESSAGE, Resources.getInstance().getString(_noDataMessage));
			}
		} catch (TopLogicException ex) {
			putState(ERROR, ex.getMessage());
			putState(CHART_CONFIG, null);
		}
	}

	/**
	 * Handles click events from the React component.
	 *
	 * <p>
	 * A click asks for the command explicitly: a command its rules reject is refused with the reason,
	 * see {@link ViewCommandModel#execute(Object, Map)}. The command receives the metadata object of the
	 * clicked element, and the arguments the chart script attached to it as values of its parameters.
	 * </p>
	 *
	 * <p>
	 * An entry of the legend stands for a dataset, or for a data point in the chart types drawing one
	 * slice per data point. For a dataset, the command receives the values of its
	 * {@link ChartConfigExtractor#getLegendEntries() legend entry}, for a data point the same values as
	 * for a click on the data point itself.
	 * </p>
	 *
	 * @param arguments
	 *        Contains {@link #DATASET_INDEX} (missing for a legend entry standing for a data point),
	 *        {@link #INDEX} (missing for a legend entry standing for a dataset), and {@link #ZONE}
	 *        ("datapoint" or {@value #ZONE_LEGEND}). A click naming no element of the chart is
	 *        ignored.
	 */
	@ReactCommandHandler("elementClick")
	void handleElementClick(Map<String, Object> arguments) {
		ChartDataSnapshot snapshot = _snapshot;
		boolean legend = ZONE_LEGEND.equals(arguments.get(ZONE));
		int index = index(arguments, INDEX);
		int datasetIndex = index(arguments, DATASET_INDEX);
		boolean legendOfDataset = legend && datasetIndex >= 0;
		if (legend && !legendOfDataset) {
			datasetIndex = datasetWithLegendHandler(snapshot);
		}
		if (datasetIndex < 0 || datasetIndex >= snapshot._handlerRefs.size() || (index < 0 && !legendOfDataset)) {
			return;
		}

		String handlerName = snapshot._handlerRefs.get(datasetIndex)
			.get(legend ? ChartConfigExtractor.ON_LEGEND_CLICK : ChartConfigExtractor.ON_CLICK);
		if (handlerName == null) {
			return;
		}

		ViewCommandModel command = _handlers.get(handlerName).command();
		if (legendOfDataset) {
			LegendEntry entry = snapshot._legendEntries.get(datasetIndex);
			command.execute(entry.metadata(), entry.arguments());
		} else {
			command.execute(resolveMetadata(snapshot, datasetIndex, index),
				resolveArguments(snapshot, datasetIndex, index));
		}
	}

	/** The index of the first dataset with a handler for its legend, {@code -1} for none. */
	private static int datasetWithLegendHandler(ChartDataSnapshot snapshot) {
		for (int n = 0; n < snapshot._handlerRefs.size(); n++) {
			if (snapshot._handlerRefs.get(n).containsKey(ChartConfigExtractor.ON_LEGEND_CLICK)) {
				return n;
			}
		}
		return -1;
	}

	/** The index the client reports under the given name, {@code -1} for none. */
	private static int index(Map<String, Object> arguments, String name) {
		return arguments.get(name) instanceof Number number ? number.intValue() : -1;
	}

	/**
	 * Handles tooltip requests from the React component.
	 *
	 * <p>
	 * Where the tooltip script reads a value the user must not read ({@link ReadDenied}), the
	 * tooltip is the {@link MaskedValues#placeholder()}.
	 * </p>
	 *
	 * @param arguments
	 *        Contains {@link #DATASET_INDEX} and {@link #INDEX}.
	 */
	@ReactCommandHandler("tooltip")
	void handleTooltip(Map<String, Object> arguments) {
		int datasetIndex = index(arguments, DATASET_INDEX);
		int index = index(arguments, INDEX);

		ChartDataSnapshot snapshot = _snapshot;
		if (datasetIndex < 0 || datasetIndex >= snapshot._tooltipRefs.size()) {
			return;
		}

		String tooltipName = snapshot._tooltipRefs.get(datasetIndex);
		if (tooltipName == null) {
			return;
		}

		Tooltip tooltip = _tooltips.get(tooltipName);
		if (tooltip == null) {
			return;
		}

		Object targetObject = resolveMetadata(snapshot, datasetIndex, index);

		InputValues values =
			_inputValues.with(tooltip.parameters(), resolveArguments(snapshot, datasetIndex, index));

		Object html =
			ReadDenied.orElseGet(() -> tooltip.expr().apply(values, targetObject), MaskedValues::placeholder);
		if (html != null) {
			putState(TOOLTIP_CONTENT, Map.of(
				"html", html.toString(),
				DATASET_INDEX, datasetIndex,
				INDEX, index
			));
		}
	}

	private static Map<String, Object> resolveArguments(ChartDataSnapshot snapshot, int datasetIndex, int dataIndex) {
		List<Map<String, Object>> arguments = snapshot._arguments.get(datasetIndex);
		return dataIndex < 0 || dataIndex >= arguments.size() ? Map.of() : arguments.get(dataIndex);
	}

	private Object resolveMetadata(ChartDataSnapshot snapshot, int datasetIndex, int dataIndex) {
		if (datasetIndex < 0 || datasetIndex >= snapshot._metadata.size()) {
			return null;
		}
		List<Object> dsMetadata = snapshot._metadata.get(datasetIndex);
		if (dataIndex < 0 || dataIndex >= dsMetadata.size()) {
			return null;
		}
		return dsMetadata.get(dataIndex);
	}
}
