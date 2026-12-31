/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.chartjs;

import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.basic.config.PolymorphicConfiguration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ClickHandlerConfig;
import com.top_logic.layout.view.command.DeclaredClickHandler;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;
import com.top_logic.model.annotate.ui.ValueColor;

/**
 * {@link UIElement} that renders a Chart.js chart via the React control layer.
 *
 * <p>
 * The chart data is computed by a TL-Script expression ({@link Config#getData()}) that sees the
 * values of the input channels as variables. The expression returns a Chart.js
 * configuration map that may contain TL objects in {@code datasets[].metadata}.
 * </p>
 *
 * @see ReactChartJsControl
 */
@InApp
public class ChartElement implements UIElement {

	/**
	 * Configuration for {@link ChartElement}.
	 */
	@TagName("chart")
	@TypeIcon("css:bi bi-bar-chart")
	public interface Config extends UIElement.Config, Inputs {

		@Override
		@ClassDefault(ChartElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getData()}. */
		String DATA = "data";

		/** Configuration name for {@link #getHandlers()}. */
		String HANDLERS = "handlers";

		/** Configuration name for {@link #getTooltips()}. */
		String TOOLTIPS = "tooltips";

		/** Configuration name for {@link #getZoomEnabled()}. */
		String ZOOM_ENABLED = "zoomEnabled";

		/** Configuration name for {@link #getNoDataMessage()}. */
		String NO_DATA_MESSAGE = "noDataMessage";

		/**
		 * TL-Script expression producing the Chart.js configuration map.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names. It must return a map with keys {@code type}, {@code data}, and optionally {@code options}.
		 * Datasets may contain {@code metadata} arrays with TL objects, and {@code onClick},
		 * {@code onLegendClick}, {@code tooltip} string keys referencing configured handlers.
		 * </p>
		 *
		 * <p>
		 * Beside {@code metadata}, a dataset may contain {@code arguments}, a list with a map for
		 * each data point (or no value). It holds further values for the
		 * {@link ClickHandlerConfig#getParameters() parameters} of the handlers and of the tooltip the
		 * dataset refers to: {@code 'arguments': [{'month': $month}]}. The values may be objects, they
		 * stay on the server. A name none of them declares is an error, a parameter missing in the
		 * map has no value.
		 * </p>
		 *
		 * <p>
		 * A click on an entry of the legend runs the {@code onLegendClick} handler. Where the entries
		 * stand for datasets, the values of the entry are fields of the dataset: {@code legendMetadata}
		 * is the object passed to the handler, {@code legendArguments} the map with the values of its
		 * parameters. Where the entries stand for data points ({@code pie}, {@code doughnut},
		 * {@code polarArea}), the handler receives the {@code metadata} and {@code arguments} of the
		 * data point; the handler is the one of the first dataset naming one. These values stay on the
		 * server, too.
		 * </p>
		 *
		 * <p>
		 * A dataset without a color of its own is displayed in a color of the active theme: one of the
		 * eight categories, by the position of the dataset. A dataset whose color has a meaning names
		 * the {@link ValueColor role} in its field {@code colorRole} instead, e.g.
		 * {@code 'colorRole': 'error'} for the failed runs among others.
		 * </p>
		 *
		 * <p>
		 * The data points can be labelled with the options of the library
		 * {@code chartjs-plugin-datalabels}: {@code options.plugins.datalabels} for the whole chart,
		 * {@code datalabels} of a dataset for its points, e.g.
		 * {@code 'datalabels': {'display': true, 'align': 'top'}}. The text of a label is the field
		 * {@code label} of a data point ({@code {'x': 3, 'y': 5, 'label': 'Project A'}}), without
		 * this field its value. Labels are off unless {@code display} is set.
		 * </p>
		 */
		@Mandatory
		@Name(DATA)
		PolymorphicConfiguration<? extends InputFunction> getData();

		/**
		 * Named click handlers. Each handler has a {@link ClickHandlerConfig#getName() name}
		 * that is referenced from dataset {@code onClick} / {@code onLegendClick} keys.
		 */
		@Name(HANDLERS)
		@Key(ClickHandlerConfig.NAME_ATTRIBUTE)
		@EntryTag("handler")
		@TreeProperty
		List<ClickHandlerConfig> getHandlers();

		/**
		 * Named tooltip providers. Each provider has a {@link TooltipProviderConfig#getName() name}
		 * that is referenced from dataset {@code tooltip} keys. A dataset without this key shows the
		 * label and the value of the data point.
		 */
		@Name(TOOLTIPS)
		@Key(TooltipProviderConfig.NAME)
		@EntryTag("tooltip")
		List<TooltipProviderConfig> getTooltips();

		/**
		 * Whether zoom and pan interaction is enabled.
		 */
		@Name(ZOOM_ENABLED)
		@BooleanDefault(false)
		boolean getZoomEnabled();

		/**
		 * Message shown when the chart has no data. If {@code null}, an empty chart is shown.
		 */
		@Name(NO_DATA_MESSAGE)
		@Nullable
		ResKey getNoDataMessage();
	}

	private final InputFunction _dataFun;

	private final List<DeclaredClickHandler> _handlers;

	private final Map<String, ReactChartJsControl.Tooltip> _tooltips;

	private final List<InputRef> _inputs;

	private final boolean _zoomEnabled;

	private final String _cssClass;

	private final ResKey _noDataMessage;

	/**
	 * Creates a new {@link ChartElement} from configuration.
	 */
	@CalledByReflection
	public ChartElement(InstantiationContext context, Config config) {
		_dataFun = context.getInstance(config.getData());
		_inputs = config.getInputs();
		_zoomEnabled = config.getZoomEnabled();
		_cssClass = config.getCssClass();
		_noDataMessage = config.getNoDataMessage();

		_handlers = new ArrayList<>();
		for (ClickHandlerConfig handler : config.getHandlers()) {
			DeclaredClickHandler declared = DeclaredClickHandler.compile(context, handler);
			if (declared != null) {
				_handlers.add(declared);
			}
		}

		_tooltips = new HashMap<>();
		for (TooltipProviderConfig tooltip : config.getTooltips()) {
			_tooltips.put(tooltip.getName(),
				new ReactChartJsControl.Tooltip(context.getInstance(tooltip.getExpr()), tooltip.getParameters()));
		}
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<ViewChannel> channels = ChannelInputs.resolve(context, _inputs);

		InputValues inputValues = ChannelInputs.values(_inputs, channels);

		Map<String, ReactChartJsControl.Handler> handlers = new HashMap<>();
		List<ViewCommandModel> commands = new ArrayList<>();
		for (DeclaredClickHandler handler : _handlers) {
			ViewCommandModel command = handler.createModel(context);
			commands.add(command);
			handlers.put(handler.name(), new ReactChartJsControl.Handler(command, handler.parameters()));
		}

		ReactChartJsControl control = new ReactChartJsControl(
			context, _dataFun, handlers, _tooltips,
			_zoomEnabled, _cssClass, _noDataMessage,
			inputValues);
		ViewCommands.registerLifecycle(context, commands, control);

		// Offer the clicks the commands of the handlers accept at the moment.
		for (ViewCommandModel command : commands) {
			command.followForElements(control, control::updateActivity);
		}

		// Re-evaluate on channel changes.
		for (ViewChannel channel : channels) {
			ViewChannel.ChannelListener listener = (sender, oldVal, newVal) -> {
				control.updateChartData(inputValues);
			};
			Registration registration = channel.addListener(listener);
			control.addCleanupAction(registration::dispose);
		}

		return control;
	}
}
