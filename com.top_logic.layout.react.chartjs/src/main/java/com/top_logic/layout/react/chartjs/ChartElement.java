/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.chartjs;

import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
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
import com.top_logic.layout.view.command.ViewCommand;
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
		@EntryTag("handler")
		@TreeProperty
		List<ClickHandlerConfig> getHandlers();

		/**
		 * Named tooltip providers. Each provider has a {@link TooltipProviderConfig#getName() name}
		 * that is referenced from dataset {@code tooltip} keys.
		 */
		@Name(TOOLTIPS)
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

	/**
	 * The command of a {@link ClickHandlerConfig}.
	 *
	 * @param name
	 *        The {@link ClickHandlerConfig#getName() name} the datasets refer to.
	 * @param command
	 *        The command to run.
	 * @param config
	 *        The configuration of the command.
	 * @param as
	 *        The {@link ClickHandlerConfig#getAs() name} of the object of the clicked element.
	 */
	private record ClickHandler(String name, ViewCommand command, ViewCommand.Config config, String as) {

		ViewCommandModel createModel(ViewContext context) {
			return ViewCommandModel.forCommand(context, command, config, as);
		}
	}

	private final InputFunction _dataFun;

	private final List<ClickHandler> _handlers;

	private final Map<String, ItemFunction> _tooltips;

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
			ViewCommand command = ViewCommands.instantiate(context, handler.getAction(), handler.getAs());
			if (command == null) {
				// The problem is reported.
				continue;
			}
			if (handler.getAction() instanceof ViewCommand.Config commandConfig) {
				_handlers.add(new ClickHandler(handler.getName(), command, commandConfig, handler.getAs()));
			} else {
				context.error("The configuration of the command of the click handler '" + handler.getName()
					+ "' must extend " + ViewCommand.Config.class.getName() + ".");
			}
		}

		_tooltips = new HashMap<>();
		for (TooltipProviderConfig tooltip : config.getTooltips()) {
			_tooltips.put(tooltip.getName(), context.getInstance(tooltip.getExpr()));
		}
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<ViewChannel> channels = ChannelInputs.resolve(context, _inputs);

		InputValues inputValues = ChannelInputs.values(_inputs, channels);

		Map<String, ViewCommandModel> commands = new HashMap<>();
		for (ClickHandler handler : _handlers) {
			commands.put(handler.name(), handler.createModel(context));
		}

		ReactChartJsControl control = new ReactChartJsControl(
			context, _dataFun, commands, _tooltips,
			_zoomEnabled, _cssClass, _noDataMessage,
			inputValues);
		ViewCommands.registerLifecycle(context, List.copyOf(commands.values()), control);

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
