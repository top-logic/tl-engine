/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.chartjs;

import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.InputFunction;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommands;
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

	private final InputFunction _dataFun;

	private final Map<String, ClickHandlerConfig> _handlers;

	private final Map<String, ItemFunction> _tooltips;

	private final ResKey _noDataMessage;

	/** The values of the inputs the chart was last evaluated with. */
	private InputValues _inputValues = InputValues.NONE;

	/** Atomic snapshot of per-render metadata, handler and tooltip references. */
	private volatile ChartDataSnapshot _snapshot = ChartDataSnapshot.EMPTY;

	private static final class ChartDataSnapshot {
		static final ChartDataSnapshot EMPTY = new ChartDataSnapshot(
			Collections.emptyList(), Collections.emptyList(), Collections.emptyList());

		final List<List<Object>> _metadata;
		final List<Map<String, String>> _handlerRefs;
		final List<String> _tooltipRefs;

		ChartDataSnapshot(List<List<Object>> metadata,
				List<Map<String, String>> handlerRefs,
				List<String> tooltipRefs) {
			_metadata = metadata;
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
	 *        Named click handler configurations keyed by name.
	 * @param tooltips
	 *        Named tooltip expressions keyed by name, each taking the input values followed by the
	 *        metadata object of the data point.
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
			Map<String, ClickHandlerConfig> handlers, Map<String, ItemFunction> tooltips,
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

			ChartConfigExtractor extractor =
				new ChartConfigExtractor(_handlers, _tooltips.keySet());
			extractor.extract(rawConfig);

			_snapshot = new ChartDataSnapshot(
				extractor.getMetadata(),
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
	 * @param arguments
	 *        Contains {@code datasetIndex} (int), {@code index} (int), and
	 *        {@code zone} ("datapoint" or "legend").
	 */
	@ReactCommandHandler("elementClick")
	void handleElementClick(Map<String, Object> arguments) {
		int datasetIndex = ((Number) arguments.get("datasetIndex")).intValue();
		int index = ((Number) arguments.get("index")).intValue();
		String zone = (String) arguments.get("zone");

		String handlerKey = "legend".equals(zone) ? "onLegendClick" : "onClick";

		ChartDataSnapshot snapshot = _snapshot;
		if (datasetIndex < 0 || datasetIndex >= snapshot._handlerRefs.size()) {
			return;
		}

		Map<String, String> dsHandlers = snapshot._handlerRefs.get(datasetIndex);
		String handlerName = dsHandlers.get(handlerKey);
		if (handlerName == null) {
			return;
		}

		ClickHandlerConfig handlerConfig = _handlers.get(handlerName);
		if (handlerConfig == null) {
			return;
		}

		Object targetObject = resolveMetadata(snapshot, datasetIndex, index);

		try {
			ViewCommand command = ViewCommands.instantiate(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				handlerConfig.getAction(), handlerConfig.getAs());
			command.execute(getReactContext(), targetObject);
		} catch (RuntimeException ex) {
			putState(ERROR, ex.getMessage());
		}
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
	 *        Contains {@code datasetIndex} (int) and {@code index} (int).
	 */
	@ReactCommandHandler("tooltip")
	void handleTooltip(Map<String, Object> arguments) {
		int datasetIndex = ((Number) arguments.get("datasetIndex")).intValue();
		int index = ((Number) arguments.get("index")).intValue();

		ChartDataSnapshot snapshot = _snapshot;
		if (datasetIndex < 0 || datasetIndex >= snapshot._tooltipRefs.size()) {
			return;
		}

		String tooltipName = snapshot._tooltipRefs.get(datasetIndex);
		if (tooltipName == null) {
			return;
		}

		ItemFunction tooltipExpr = _tooltips.get(tooltipName);
		if (tooltipExpr == null) {
			return;
		}

		Object targetObject = resolveMetadata(snapshot, datasetIndex, index);

		Object html =
			ReadDenied.orElseGet(() -> tooltipExpr.apply(_inputValues, targetObject), MaskedValues::placeholder);
		if (html != null) {
			putState(TOOLTIP_CONTENT, Map.of(
				"html", html.toString(),
				"datasetIndex", datasetIndex,
				"index", index
			));
		}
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
