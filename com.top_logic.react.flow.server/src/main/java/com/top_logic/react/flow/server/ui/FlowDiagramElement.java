/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.server.ui;

import com.top_logic.model.search.script.ImplicitVariables;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.ComplexDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.layout.form.values.edit.ValueModel;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.VetoForwarder;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.layout.view.command.ElementArguments;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.dnd.DropArguments;
import com.top_logic.layout.view.model.ChannelObjectObserver;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.model.search.ui.ScriptContextVariablesProvider;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.react.flow.callback.DiagramHandler;
import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.DropRegion;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.react.flow.server.control.DiagramSelectionBinding;
import com.top_logic.react.flow.server.control.FlowDiagramControl;
import com.top_logic.table.SelectionMode;

/**
 * {@link UIElement} for embedding a flow diagram in the React View framework.
 *
 * <p>
 * The diagram is created by evaluating a TL-Script expression ({@link Config#getCreateChart()})
 * that sees the current values of the configured {@link Config#getInputs() input channels} and the
 * configured {@link Config#getHandlers() handlers} as variables.
 * </p>
 *
 * <p>
 * The {@link Config#getDrops() drops} make the diagram a target of the view layer's drag and drop:
 * a drop onto a node - the innermost box under the pointer that is a drop region or has a user
 * object - or on the diagram as a whole, with the point of the drop in diagram units.
 * </p>
 */
@InApp
public class FlowDiagramElement implements UIElement {

	/**
	 * Configuration for {@link FlowDiagramElement}.
	 */
	@TagName("flow-diagram")
	@TypeIcon("css:bi bi-bezier2")
	public interface Config extends UIElement.Config, Inputs, ActionScopeDefinition {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		@Override
		@ClassDefault(FlowDiagramElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getCreateChart()}. */
		String CREATE_CHART = "createChart";

		/** Configuration name for {@link #getHandlers()}. */
		String HANDLERS = "handlers";

		/** Configuration name for {@link #getSelection()}. */
		String SELECTION = "selection";

		/** Configuration name for {@link #getEmptyAreaSelection()}. */
		String EMPTY_AREA_SELECTION = "empty-area-selection";

		/** Configuration name for {@link #getSelectionMode()}. */
		String SELECTION_MODE = "selection-mode";

		/** Configuration name for {@link #getObservedTypes()}. */
		String OBSERVED_TYPES = "observed-types";

		/** Configuration name for {@link #getDrops()}. */
		String DROPS = "drops";

		/**
		 * TL-Script expression that creates a {@link Diagram}.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, followed by the {@link #getHandlers()
		 * handlers}, each as the variable named like the handler. An input named like a handler is
		 * a configuration error and is renamed with {@code as}.
		 * </p>
		 */
		@Name(CREATE_CHART)
		@NonNullable
		@FormattedDefault("flowChart()")
		@ScriptContextVariables(ScriptVariables.class)
		Expr getCreateChart();

		/**
		 * Specification of interactions with the diagram contents.
		 *
		 * <p>
		 * An entry runs a command when an element is clicked, see {@link CommandClickHandler}. An
		 * entry with a {@code class} is a handler implemented in Java.
		 * </p>
		 *
		 * <p>
		 * The handlers defined here can be bound to diagram elements in the
		 * {@link #getCreateChart() create chart script} by referencing them as implicitly defined
		 * variables.
		 * </p>
		 */
		@Name(HANDLERS)
		@Key(HandlerDefinition.NAME_ATTRIBUTE)
		@ImplementationClassDefault(CommandClickHandler.class)
		Map<String, HandlerDefinition<? extends DiagramHandler>> getHandlers();

		/**
		 * Optional reference to the {@link ViewChannel} holding the selection the diagram shares
		 * with the other elements of the view.
		 *
		 * <p>
		 * The diagram follows the channel in both directions. A selection made in the diagram
		 * becomes the value: one selected node as its user object, several as the set of them, none
		 * as no value at all. A value written by another element marks the nodes carrying it as
		 * user object - a single object, or each of the objects of a set in a diagram that shows
		 * several selected nodes.
		 * </p>
		 *
		 * <p>
		 * A value no node of this diagram carries is shown as no selection and left alone: it is
		 * the selection of whoever wrote it, an object of a different set of elements, which this
		 * diagram simply has nothing to mark for.
		 * </p>
		 */
		@Name(SELECTION)
		@Format(ChannelRefFormat.class)
		ChannelRef getSelection();

		/**
		 * TL-Script expression computing the object the empty area of the diagram stands for.
		 *
		 * <p>
		 * When the user leaves no element of the diagram selected - a click on the empty area, or a
		 * click with {@code Ctrl} giving up the last selected element - the {@link #getSelection()
		 * selection channel} receives this object instead of no value, e.g. the object the diagram
		 * displays, so that the commands of that object apply. A {@code <context-menu>} around the
		 * diagram opened on the empty area acts on this object, too, and leaves the selection as it
		 * is. The
		 * expression sees the same variables as the {@link #getCreateChart() create chart script}:
		 * the values of the {@link #getInputs() inputs}, followed by the {@link #getHandlers()
		 * handlers}. It is evaluated at the moment of the click or when the menu opens.
		 * </p>
		 *
		 * <p>
		 * Without the expression, or when it evaluates to <code>null</code>, a click on the empty area
		 * clears the selection, and a menu opened there acts on no object.
		 * </p>
		 */
		@Name(EMPTY_AREA_SELECTION)
		@ScriptContextVariables(ScriptVariables.class)
		Expr getEmptyAreaSelection();

		/**
		 * Whether the user may select one diagram element at a time, or any number of them.
		 *
		 * <p>
		 * {@link SelectionMode#SINGLE} (the default) replaces the selection with every click, and
		 * a click on a selected element with {@code Ctrl} gives it up again.
		 * </p>
		 *
		 * <p>
		 * {@link SelectionMode#MULTI} adds an element to the selection by a click with
		 * {@code Ctrl} or {@code Shift}, and takes a selected one out again by a click with
		 * {@code Ctrl}. Dragging with {@code Ctrl} held draws a rectangle and adds every element
		 * lying completely inside it to the selection. A click or drag with {@code Ctrl} keeps the
		 * objects of the {@link #getSelection() selection channel} no element of the diagram
		 * carries, a click without a modifier replaces the whole selection.
		 * </p>
		 *
		 * <p>
		 * The mode applies to every diagram the {@link #getCreateChart() create chart script}
		 * builds, the script need not set it.
		 * </p>
		 */
		@Name(SELECTION_MODE)
		@ComplexDefault(SelectionMode.SingleDefault.class)
		SelectionMode getSelectionMode();

		/**
		 * Types whose object changes (create / update / delete) redraw the diagram, in addition to
		 * the objects on the {@link #getInputs() input} channels, which are always observed.
		 *
		 * <p>
		 * Configure this for a diagram that draws more than its input objects - the parts of a
		 * product, their names and the connections between them: a part created, edited or deleted
		 * then shows in the diagram right away.
		 * </p>
		 */
		@Name(OBSERVED_TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getObservedTypes();

		/**
		 * What this diagram accepts a drop of, and what it does with the dropped objects.
		 *
		 * <p>
		 * A drop is made onto a node or on the diagram as a whole, see
		 * {@link FlowDropOperationConfig#getTarget()}. A node is the innermost box under the pointer that is
		 * a drop region ({@code reactFlowDropRegion}) or has a user object; the user object is the
		 * target of the drop, and a drop region without one stands for the diagram as a whole. A drop
		 * region may carry further values for the drop, see
		 * {@link FlowDropOperationConfig#getParameters()}. The
		 * point of the drop is the argument {@value DropArguments#X} / {@value DropArguments#Y}:
		 * relative to the upper left corner of the node, or to the origin of the diagram, in diagram
		 * units independent of zoom and scrolling - so that an action can place a new node exactly
		 * where the drop was made. A drop is applied by the first declared entry that accepts it.
		 * Beside a {@code <drop>} taking objects dragged out of another element, the entries may be a
		 * {@code <file-drop>} taking files dragged from outside the browser. Empty (default) leaves
		 * the diagram accepting no drop.
		 * </p>
		 */
		@Name(DROPS)
		@DefaultContainer
		@TreeProperty
		List<FlowDropOperationConfig> getDrops();

		/**
		 * A {@link #getDrops() drop} runs its actions with the {@link DropArguments arguments} of
		 * its signature.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			ActionScope drop =
				DropArguments.scopeOf(part, getDrops(), dropConfig -> dropConfig.getTarget().signature());
			if (drop != null) {
				return drop;
			}
			return outer;
		}

		/**
		 * Common super-interface for configurations of a {@link DiagramHandler}.
		 */
		@Abstract
		interface HandlerDefinition<T extends DiagramHandler>
				extends PolymorphicConfiguration<T>, NamedConfigMandatory {
			/**
			 * Unique name of the defined handler.
			 *
			 * <p>
			 * The defined handler is available to the {@link Config#getCreateChart() create chart
			 * script} as an implicitly defined variable with that name. When defining a handler
			 * with name <code>onClick</code>, this handler is available to the script as variable
			 * <code>$onClick</code>.
			 * </p>
			 */
			@Override
			String getName();
		}
	}

	private final Config _config;

	private final QueryExecutor _createChart;

	/** The compiled {@link Config#getEmptyAreaSelection()}, <code>null</code> if not configured. */
	private final QueryExecutor _emptyAreaSelection;

	/**
	 * The declared {@link Config#getHandlers() handlers}, in the order of their variables.
	 *
	 * @see #bindHandlers(ViewContext)
	 */
	private final List<DiagramHandler> _handlers;

	/** The declared {@link Config#getDrops() drops} with their actions, in declaration order. */
	private final List<DeclaredDrop> _drops;

	/**
	 * Creates a {@link FlowDiagramElement} from configuration.
	 *
	 * @param context
	 *        The instantiation context for resolving nested configuration.
	 * @param config
	 *        The configuration for this element.
	 */
	@CalledByReflection
	public FlowDiagramElement(InstantiationContext context, Config config) {
		_config = config;

		Map<String, DiagramHandler> handlerMap =
			TypedConfiguration.getInstanceMap(context, config.getHandlers());
		List<String> handlerNames = handlerNames(config);
		_handlers = handlerNames.stream().map(handlerMap::get).toList();

		InputScript.checkInputNames(config.getInputs(), handlerNames);
		_createChart = ImplicitVariables.compile(config.getCreateChart(), variables(config),
			com.top_logic.layout.view.channel.I18NConstants.HINT_DECLARE_INPUT);
		_emptyAreaSelection = ImplicitVariables.compileOptional(config.getEmptyAreaSelection(), variables(config),
			com.top_logic.layout.view.channel.I18NConstants.HINT_DECLARE_INPUT);
		_drops = config.getDrops().stream()
			.map(drop -> DeclaredDrop.compile(context, drop, drop.getTarget().signature()))
			.toList();
	}

	/**
	 * The variables the {@link Config#getCreateChart() create chart script} of the given
	 * configuration sees.
	 *
	 * @return The names of the {@link Config#getInputs() inputs}, followed by the names of the
	 *         {@link Config#getHandlers() handlers}.
	 */
	public static List<String> variables(Config config) {
		List<String> result = new ArrayList<>(InputRef.names(config.getInputs()));
		result.addAll(handlerNames(config));
		return result;
	}

	private static List<String> handlerNames(Config config) {
		return new ArrayList<>(config.getHandlers().keySet());
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		// 1. Resolve input channels.
		List<ViewChannel> inputChannels = ChannelInputs.resolve(context, _config.getInputs());

		// 2. Build initial diagram from current channel values.
		Object[] handlers = bindHandlers(context);
		Diagram diagram = buildDiagram(inputChannels, handlers);

		// 3. Create FlowDiagramControl.
		FlowDiagramControl control = new FlowDiagramControl(context, diagram);
		control.setCssClass(_config.getCssClass());

		// 4. Listen for input channel changes and rebuild diagram. Another object is displayed, so
		// the diagram is fitted into the control again.
		ViewChannel.ChannelListener listener =
			(sender, oldValue, newValue) -> control.setModel(buildDiagram(inputChannels, handlers), false);
		for (ViewChannel channel : inputChannels) {
			channel.addListener(listener);
		}

		// Rebuild as well when the objects on the input channels or objects of the observed types
		// change. The same objects are displayed, so the section the user has panned and zoomed to
		// is kept.
		ChannelObjectObserver observer = new ChannelObjectObserver(inputChannels,
			ObservedTypes.resolve(_config.getObservedTypes()),
			() -> control.setModel(buildDiagram(inputChannels, handlers), true));
		control.addAttachListener(() -> observer.attach(context.getModelScope()));
		control.addDetachListener(observer::detach);

		// Offer the clicks the commands of the handlers accept at the moment.
		for (Object handler : handlers) {
			if (handler instanceof CommandClickHandler.Bound command) {
				command.follow(control, control::pushDiagramChanges);
			}
		}

		// 5. Accept the declared drops.
		if (!_drops.isEmpty()) {
			control.setDropTarget(DeclaredDrop.bind(context, control, control::refreshDropTarget, _drops));
		}

		// 6. Wire selection channel if configured.
		ChannelRef selectionRef = _config.getSelection();
		if (selectionRef != null) {
			ViewChannel selectionChannel = context.resolveChannel(selectionRef);
			DiagramSelectionBinding selectionBinding =
				new DiagramSelectionBinding(control, selectionChannel, () -> emptyAreaSelection(inputChannels, handlers));
			control.addCleanupAction(selectionBinding::dispose);

			// Rebuilding the diagram drops the selection, so the unsaved changes blocking the
			// selection are reported when an input is asked, before the input is written.
			for (ViewChannel channel : inputChannels) {
				control.addCleanupAction(VetoForwarder.forward(channel, selectionChannel));
			}
		} else {
			control.setContextMenuTargets(null, () -> emptyAreaSelection(inputChannels, handlers));
		}

		return control;
	}

	/**
	 * The {@link Config#getHandlers() handlers} the scripts of one display of the diagram see: those
	 * running a command are bound to the given context.
	 */
	private Object[] bindHandlers(ViewContext context) {
		return _handlers.stream()
			.map(handler -> handler instanceof CommandClickHandler command ? command.bind(context) : handler)
			.toArray();
	}

	/**
	 * The object the empty area of the diagram stands for, <code>null</code> if none.
	 */
	private Object emptyAreaSelection(List<ViewChannel> inputChannels, Object[] handlers) {
		if (_emptyAreaSelection == null) {
			return null;
		}
		return _emptyAreaSelection.execute(ChannelInputs.arguments(inputChannels, handlers));
	}

	private Diagram buildDiagram(List<ViewChannel> inputChannels, Object[] handlers) {
		Diagram diagram = createDiagram(inputChannels, handlers);
		diagram.setMultiSelect(_config.getSelectionMode() == SelectionMode.MULTI);
		checkDropArguments(diagram);
		return diagram;
	}

	/**
	 * Checks the {@link DropRegion#getArguments() arguments} the script attached to the drop regions
	 * against the {@link FlowDropOperationConfig#getParameters() parameters} of the drops.
	 */
	private void checkDropArguments(Diagram diagram) {
		Set<String> tags = new LinkedHashSet<>();
		Set<String> parameters = new LinkedHashSet<>();
		for (FlowDropOperationConfig drop : _config.getDrops()) {
			tags.add(DropArguments.tagName(drop));
			parameters.addAll(drop.getParameters());
		}
		WidgetTraversal.visitAll(diagram, widget -> {
			if (widget instanceof DropRegion region && region.getArguments() != null) {
				region.setArguments(ElementArguments.check(region.getArguments(), tags, parameters));
			}
		});
	}

	private Diagram createDiagram(List<ViewChannel> inputChannels, Object[] handlers) {
		Object result = _createChart.execute(ChannelInputs.arguments(inputChannels, handlers));
		if (result instanceof Diagram) {
			return (Diagram) result;
		}
		if (result instanceof Box) {
			return Diagram.create().setRoot((Box) result);
		}
		return Diagram.create();
	}

	/**
	 * {@link ScriptContextVariablesProvider} offering the {@link FlowDiagramElement#variables(Config)
	 * variables} of the {@link Config#getCreateChart() create chart script}.
	 */
	public static class ScriptVariables implements ScriptContextVariablesProvider {

		@Override
		public List<String> getVariables(ValueModel valueModel) {
			return variables((Config) valueModel.getModel());
		}
	}

}
