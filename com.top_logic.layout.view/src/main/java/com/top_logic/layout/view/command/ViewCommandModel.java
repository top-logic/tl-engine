/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.util.Resources;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.button.KeyStroke;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.element.BadgeBinding;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.layout.view.table.AbstractColumnDeclaration;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.metrics.OperationMetrics.Operation;

/**
 * Runtime bridge between a stateless {@link ViewCommand} and the UI running it - its button, or a
 * gesture like a table row activation that supplies the main argument itself
 * ({@link #execute(Object)}).
 *
 * <p>
 * The command runs in the {@link ViewContext} it was declared in - the context the model was
 * created with - wherever its button or menu entry is shown: a command of a form's
 * {@link com.top_logic.layout.view.element.FormElement.Config#getCommands() commands} sees the
 * form's {@link com.top_logic.layout.view.form.FormModel} although the enclosing panel shows its
 * button, and a context menu entry sees the scopes and channels of the element declaring it. The
 * {@link ReactContext} a button hands to {@link #executeCommand(ReactContext)} is not used.
 * </p>
 *
 * <p>
 * The model reads the {@link ViewCommand.Config#getInputs() inputs} of the command and hands them
 * to the command as its {@link CommandArguments arguments}. Without a trigger supplying a value,
 * the first input is the main argument. The executability rules decide over the same arguments,
 * whether the state of the button is computed, a single row of a table is checked, or the command
 * is about to run; before a trigger supplied its value, its argument is {@code null}. The configured
 * rules see the default argument their {@link ViewCommand.Config#ruleScope(ActionScope) rule
 * scope} names - the value of the trigger or the first input for an {@link UploadCommand}, not the file.
 * </p>
 *
 * <p>
 * Created by the panel at setup time, one per command. While
 * {@link #attach(ModelScope) attached}, the model follows its inputs in both directions a rule can
 * decide by: any input channel taking a new value, and the
 * object such a value points to being edited. A rule testing an attribute of the input object -
 * a workflow command offered only while a ticket is open, say - therefore re-evaluates when that
 * attribute is stored, although the channel keeps pointing to the same object. A rule that decides
 * by more than the input - the step a surrounding wizard displays, the validation state of the form
 * it sits in - reports its changes itself ({@link ObservableRule}), and the model follows those
 * reports for as long as it is attached.
 * </p>
 *
 * <p>
 * Label, tooltip and icon of the command are the fixed values of its configuration, unless it
 * computes them from its arguments ({@link ViewCommand.Config#getLabelExpr()},
 * {@link ViewCommand.Config#getTooltipExpr()}, {@link ViewCommand.Config#getImageExpr()}). Computed
 * values are evaluated together with the executability, so they follow the same changes; a
 * computation yielding nothing falls back to the fixed value. A UI supplying the main argument
 * itself - a button on every row of a table - asks {@link #label(Object)}, {@link #tooltip(Object)}
 * and {@link #image(Object)} for that argument.
 * </p>
 *
 * @see LiveExecutability
 */
public class ViewCommandModel implements ChannelCommandModel {

	private final ViewContext _context;

	private final ViewCommand _command;

	private final ViewCommand.Config _config;

	/** The model of the declared command this one offers a second time, {@code null} for none. */
	private ViewCommandModel _original;

	/**
	 * The command's rule applied to its arguments, followed while this model is attached.
	 */
	private final LiveExecutability _executability;

	/**
	 * The dirty-tracked scope the command is displayed in, {@code null} for a command built outside
	 * a view.
	 */
	private final DirtyChannel _scopeDirty;

	/**
	 * The {@link ViewCommand.Config#getLabelExpr() label expression}, {@code null} for none.
	 */
	private final ActionScript _labelScript;

	/**
	 * The {@link ViewCommand.Config#getTooltipExpr() tooltip expression}, {@code null} for none.
	 */
	private final ActionScript _tooltipScript;

	/**
	 * The {@link ViewCommand.Config#getImageExpr() image expression}, {@code null} for none.
	 */
	private final ActionScript _imageScript;

	/**
	 * The {@link ViewCommand.Config#getActiveExpr() active expression}, {@code null} for none.
	 */
	private final ActionScript _activeScript;

	/** The metrics of the command, {@code null} before its first run. */
	private Operation _metrics;

	private ExecutableState _executableState;

	/**
	 * The label for the current arguments, {@code null} for none.
	 */
	private String _label;

	/**
	 * The command's own tooltip for the current arguments, {@code null} for none.
	 */
	private String _tooltip;

	/**
	 * The icon for the current arguments, {@code null} for none.
	 */
	private ThemeImage _image;

	/**
	 * Whether the effect of the command is in force for the current arguments.
	 */
	private boolean _active;

	private final List<Runnable> _stateChangeListeners = new ArrayList<>();

	/**
	 * The badge declared at the command, {@code null} for a command without one.
	 */
	private final BadgeBinding _badgeBinding;

	/**
	 * The badge shown at the command's button, {@code null} for none.
	 */
	private BadgeDisplay _badge;

	/**
	 * Creates a new {@link ViewCommandModel}.
	 *
	 * @param context
	 *        The context the command runs in.
	 * @param command
	 *        The stateless command handler.
	 * @param config
	 *        The command configuration (provides label, image, placement, etc.).
	 * @param inputChannel
	 *        The channel of the main argument (may be {@code null} without one).
	 * @param rule
	 *        The combined executability rule.
	 */
	public ViewCommandModel(ViewContext context, ViewCommand command, ViewCommand.Config config,
			ViewChannel inputChannel, ViewExecutabilityRule rule) {
		this(context, command, config, inputChannel, rule, null);
	}

	/**
	 * Creates a new {@link ViewCommandModel} for a command displayed in a dirty-tracked scope.
	 *
	 * @param context
	 *        The context the command runs in.
	 * @param command
	 *        The stateless command handler.
	 * @param config
	 *        The command configuration (provides label, image, placement, etc.).
	 * @param inputChannel
	 *        The channel of the main argument (may be {@code null} without one).
	 * @param rule
	 *        The combined executability rule.
	 * @param scopeDirty
	 *        The channel of the scope the command is displayed in, which its
	 *        {@link ViewCommand.Config#getCheckDirty() dirty check} asks. {@code null} for a command
	 *        built outside a view, which runs without asking.
	 */
	public ViewCommandModel(ViewContext context, ViewCommand command, ViewCommand.Config config,
			ViewChannel inputChannel, ViewExecutabilityRule rule, DirtyChannel scopeDirty) {
		this(context, command, config, inputChannel == null ? List.of() : List.of(inputChannel),
			ActionScope.NONE, rule,
			scopeDirty);
	}

	/**
	 * Creates a new {@link ViewCommandModel} for a command reading the given input channels.
	 *
	 * @param context
	 *        The context the command runs in.
	 * @param command
	 *        The stateless command handler.
	 * @param config
	 *        The command configuration (provides label, image, placement, etc.).
	 * @param inputChannels
	 *        The channels of the {@link ViewCommand.Config#getInputs() inputs}, in their order.
	 * @param trigger
	 *        The scope the trigger of the command supplies, {@link ActionScope#NONE} for a trigger
	 *        supplying nothing, see {@link CommandArguments#of(ViewCommand.Config, ActionScope)}.
	 * @param rule
	 *        The combined executability rule.
	 * @param scopeDirty
	 *        The channel of the scope the command is displayed in, see
	 *        {@link #ViewCommandModel(ViewContext, ViewCommand, ViewCommand.Config, ViewChannel, ViewExecutabilityRule, DirtyChannel)}.
	 */
	public ViewCommandModel(ViewContext context, ViewCommand command, ViewCommand.Config config,
			List<ViewChannel> inputChannels, ActionScope trigger, ViewExecutabilityRule rule,
			DirtyChannel scopeDirty) {
		_context = context;
		_command = command;
		_config = config;
		_scopeDirty = scopeDirty;
		_executableState = ExecutableState.EXECUTABLE;
		CommandArguments arguments = CommandArguments.of(config, trigger);
		_executability = new LiveExecutability(rule, arguments,
			inputChannels, ObservedTypes.resolve(config.getObservedTypes()), this::updateExecutableState);
		InstantiationContext scoped =
			arguments.scope().bind(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY);
		_labelScript = script(scoped, config.getLabelExpr());
		_tooltipScript = script(scoped, config.getTooltipExpr());
		_imageScript = script(scoped, config.getImageExpr());
		_activeScript = script(scoped, config.getActiveExpr());
		Object input = resolveInput();
		_label = label(input);
		_tooltip = tooltip(input);
		_image = image(input);
		_active = active(input);
		_badgeBinding = BadgeBinding.create(context, config);
		_badge = _badgeBinding == null ? null : _badgeBinding.current();
	}

	/**
	 * Instantiates a function over the arguments of the command, {@code null} for none.
	 *
	 * @param scoped
	 *        A context bound to the scope of the arguments of the command.
	 */
	private static ActionScript script(InstantiationContext scoped,
			PolymorphicConfiguration<? extends ActionFunction> function) {
		return function == null ? null : ActionScript.of(scoped.getInstance(function), List.of());
	}

	/**
	 * Creates the {@link ViewCommandModel} matching the given command, choosing a specialized model
	 * for commands that need one (e.g. a {@link ViewUploadCommandModel} for an {@link UploadCommand},
	 * which asks the user for files).
	 *
	 * <p>
	 * Every model is built here, so that the rule a command
	 * {@link ViewCommand#getIntrinsicRule() brings of its own} is taken into account whichever way
	 * the model was asked for.
	 * </p>
	 *
	 * @param context
	 *        The build-time context of the hosting element, resolving the input channels, binding a
	 *        rule that needs it, and running the command.
	 * @param trigger
	 *        The scope the trigger of the command supplies, {@link ActionScope#NONE} for a trigger
	 *        supplying nothing.
	 * @param rule
	 *        The rule built from the command's configuration, possibly extended by the hosting
	 *        element.
	 */
	public static ViewCommandModel create(ViewContext context, ViewCommand command, ViewCommand.Config config,
			ActionScope trigger, ViewExecutabilityRule rule) {
		ViewExecutabilityRule deciding = ViewExecutabilityRules.withIntrinsicRule(context, command, rule);
		List<ViewChannel> inputChannels = new ArrayList<>();
		for (InputRef input : config.getInputs()) {
			inputChannels.add(context.resolveChannel(input.getChannel()));
		}
		if (config instanceof UploadCommand.Config uploadConfig) {
			return new ViewUploadCommandModel(context, (UploadCommand) command, uploadConfig, inputChannels,
				trigger, deciding);
		}
		return new ViewCommandModel(context, command, config, inputChannels, trigger, deciding,
			context.getDirtyChannel());
	}

	/**
	 * Creates the {@link ViewCommandModel} for a command an element has instantiated from its
	 * configuration: resolves the command's {@link ViewCommand.Config#getInputs() input channels} in
	 * the given context, builds its executability rule there, and picks the matching model.
	 *
	 * <p>
	 * This is the one construction path for a configured command, shared by every element that
	 * hosts commands. For a {@link CommandReference}, the model offers the command of the enclosing
	 * element it names, which runs in the context of that element.
	 * </p>
	 *
	 * @param context
	 *        The build-time context of the hosting element, resolving the input channels and binding
	 *        the rules.
	 * @param command
	 *        The instantiated command.
	 * @param config
	 *        The configuration the command was instantiated from.
	 */
	public static ViewCommandModel forCommand(ViewContext context, ViewCommand command,
			ViewCommand.Config config) {
		return forCommand(context, command, config, ActionScope.NONE);
	}

	/**
	 * Creates the {@link ViewCommandModel} for a command run by a trigger supplying a value of its
	 * own, see {@link #forCommand(ViewContext, ViewCommand, ViewCommand.Config)}.
	 *
	 * @param trigger
	 *        The name of the value the trigger supplies, {@code null} for a trigger supplying none.
	 *        The command must have been instantiated in the {@link ActionScope#single(String) scope}
	 *        of that name, see {@link ViewCommands#instantiate(com.top_logic.basic.config.InstantiationContext, com.top_logic.basic.config.PolymorphicConfiguration, String)}.
	 */
	public static ViewCommandModel forCommand(ViewContext context, ViewCommand command,
			ViewCommand.Config config, String trigger) {
		return forCommand(context, command, config, ActionScope.ofTrigger(trigger));
	}

	/**
	 * Creates the {@link ViewCommandModel} for a command run by a trigger that may supply several
	 * values, see {@link #forCommand(ViewContext, ViewCommand, ViewCommand.Config)}.
	 *
	 * @param trigger
	 *        The scope the trigger supplies, see
	 *        {@link CommandArguments#of(ViewCommand.Config, ActionScope)}. The command must have been
	 *        instantiated in it, see
	 *        {@link ViewCommands#instantiate(com.top_logic.basic.config.InstantiationContext, com.top_logic.basic.config.PolymorphicConfiguration, ActionScope)}.
	 *        The values besides the default one are passed to {@link #execute(Object, Map)}.
	 */
	public static ViewCommandModel forCommand(ViewContext context, ViewCommand command,
			ViewCommand.Config config, ActionScope trigger) {
		if (command instanceof CommandReference reference) {
			return reference.createModel(context, trigger);
		}
		ViewExecutabilityRule rule = ViewExecutabilityRules.build(config, trigger, context);
		return create(context, command, config, trigger, rule);
	}

	/**
	 * Resolves the current value of the main argument from its channel: the value of the first
	 * input, {@code null} for a command whose trigger supplies the main argument.
	 */
	public Object resolveInput() {
		return _executability.getInput();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The channels of the {@link ViewCommand.Config#getInputs() inputs} of the command.
	 * </p>
	 */
	@Override
	public List<ViewChannel> getInputChannels() {
		return _executability.getInputChannels();
	}

	/**
	 * The current values of the {@link ViewCommand.Config#getInputs() input channels}, in their
	 * order, without the objects deleted meanwhile.
	 */
	protected List<Object> inputValues() {
		return _executability.inputValues();
	}

	/**
	 * Follows what the {@link #executability(Object) executability} for the rows of a table depends
	 * on besides the rows themselves, while the given control is displayed.
	 *
	 * @param display
	 *        The control displaying the rows.
	 * @param onChange
	 *        Run while the control is displayed whenever the executability for a row may have
	 *        changed.
	 */
	public void followForRows(ReactControl display, Runnable onChange) {
		_executability.forRows(onChange).followWhileDisplayed(_context, display, onChange);
	}

	/**
	 * Follows everything the {@link #executability(Object, Map) executability} for the elements of a
	 * display depends on besides the values of the elements themselves, while the given control is
	 * displayed.
	 *
	 * <p>
	 * In contrast to {@link #followForRows(ReactControl, Runnable)}, a new value of an
	 * {@link #getInputChannels() input channel} is reported, too.
	 * </p>
	 *
	 * @param display
	 *        The control displaying the elements.
	 * @param onChange
	 *        Run while the control is displayed whenever the executability for an element may have
	 *        changed.
	 */
	public void followForElements(ReactControl display, Runnable onChange) {
		_executability.forElements(onChange).followWhileDisplayed(_context, display, onChange);
	}

	/**
	 * The arguments of a run of the command for the given main argument.
	 */
	protected ActionArguments arguments(Object main) {
		return _executability.arguments(main);
	}

	/**
	 * The arguments of a run of the command for the given main argument and values of its
	 * {@link ViewCommand.Config#parameterNames() parameters}.
	 */
	protected ActionArguments arguments(Object main, Map<String, ?> parameterValues) {
		return _executability.arguments(main, parameterValues);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The {@link #label(Object) label} for the current {@link #resolveInput() input}, as last
	 * evaluated together with the {@link #getExecutableState() state}; empty for none.
	 * </p>
	 */
	@Override
	public String getLabel() {
		return _label == null ? "" : _label;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The {@link #image(Object) icon} for the current {@link #resolveInput() input}, as last
	 * evaluated together with the {@link #getExecutableState() state}.
	 * </p>
	 */
	@Override
	public ThemeImage getImage() {
		return _image;
	}

	/**
	 * The label of the command for a main argument the caller supplies instead of the
	 * {@link #resolveInput() channel value} - a single row of a table, say.
	 *
	 * @param input
	 *        The command's main argument, see {@link #executability(Object)}.
	 * @return The text the {@link ViewCommand.Config#getLabelExpr() label expression} computes for
	 *         the arguments of a run with that main argument; where it yields nothing, the
	 *         configured {@link ViewCommand.Config#getLabel() label}. {@code null} for neither. The
	 *         {@link MaskedValues#placeholder()} where the expression reads a value the user must
	 *         not read ({@link ReadDenied}).
	 */
	public String label(Object input) {
		String computed = text(evaluate(_labelScript, input, MaskedValues::placeholder));
		return computed != null ? computed : resolve(_config.getLabel());
	}

	/**
	 * The tooltip of the command for a main argument the caller supplies, see
	 * {@link #label(Object)}.
	 *
	 * <p>
	 * This is the command's own tooltip, regardless of whether the command is executable for the
	 * given argument; {@link #getTooltip()} explains the reason of a disabled command instead.
	 * </p>
	 *
	 * @return The text the {@link ViewCommand.Config#getTooltipExpr() tooltip expression} computes;
	 *         where it yields nothing, the configured {@link ViewCommand.Config#getTooltip()
	 *         tooltip}. {@code null} for neither. The {@link MaskedValues#placeholder()} where the
	 *         expression reads a value the user must not read ({@link ReadDenied}).
	 */
	public String tooltip(Object input) {
		String computed = text(evaluate(_tooltipScript, input, MaskedValues::placeholder));
		return computed != null ? computed : resolve(_config.getTooltip());
	}

	/**
	 * The icon of the command for a main argument the caller supplies, see {@link #label(Object)}.
	 *
	 * @return The icon the {@link ViewCommand.Config#getImageExpr() image expression} computes;
	 *         where it yields no icon or reads a value the user must not read
	 *         ({@link ReadDenied}), the configured {@link ViewCommand.Config#getImage() image}.
	 *         {@code null} for neither.
	 */
	public ThemeImage image(Object input) {
		ThemeImage computed = ThemeImage.fromValue(evaluate(_imageScript, input, () -> null));
		return computed != null ? computed : _config.getImage();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Whether the {@link ViewCommand.Config#getActiveExpr() active expression} holds for the current
	 * {@link #resolveInput() input}, as last evaluated together with the
	 * {@link #getExecutableState() state}.
	 * </p>
	 */
	@Override
	public boolean isActive() {
		return _active;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A command with an {@link ViewCommand.Config#getActiveExpr() active expression} is a toggle.
	 * </p>
	 */
	@Override
	public boolean isToggle() {
		return _activeScript != null;
	}

	/**
	 * Whether the effect of the command is in force for a main argument the caller supplies, see
	 * {@link #label(Object)}.
	 *
	 * @return Whether the {@link ViewCommand.Config#getActiveExpr() active expression} yields a value
	 *         TL-Script takes as true; {@code false} without one and where it reads a value the
	 *         user must not read ({@link ReadDenied}).
	 */
	public boolean active(Object input) {
		return _activeScript != null && SearchExpression.isTrue(evaluate(_activeScript, input, () -> null));
	}

	/**
	 * Evaluates the given script over the arguments of a run with the given main argument,
	 * {@code null} for no script.
	 *
	 * @param denied
	 *        Computes the result where the script reads a value the user must not read
	 *        ({@link ReadDenied}).
	 */
	private Object evaluate(ActionScript script, Object input, Supplier<?> denied) {
		if (script == null) {
			return null;
		}
		return ReadDenied.orElseGet(() -> script.execute(_context, arguments(DeletedObjects.withoutDeleted(input))),
			denied);
	}

	/**
	 * The text a script computed, {@code null} for nothing to show.
	 *
	 * @see AbstractColumnDeclaration#tooltipText(Object)
	 */
	private static String text(Object result) {
		String text = AbstractColumnDeclaration.tooltipText(result);
		return text == null || text.isEmpty() ? null : text;
	}

	/**
	 * The text explaining the button, re-read by its control whenever the model's state changes.
	 *
	 * <p>
	 * While the command is visible but not executable, this is the reason its rules gave for
	 * disabling it ({@link ExecutableState#getI18NReasonKey()}) - the button then says why it cannot
	 * be used. Otherwise, and whenever the state carries no reason to show, it is the command's own
	 * {@link #tooltip(Object) tooltip} for the current {@link #resolveInput() input}, as last
	 * evaluated together with the state.
	 * </p>
	 */
	@Override
	public String getTooltip() {
		if (_executableState.isVisible() && !_executableState.isExecutable()) {
			String reason = resolve(_executableState.getI18NReasonKey());
			if (reason != null && !reason.isEmpty()) {
				return reason;
			}
		}
		return _tooltip;
	}

	/**
	 * The text of the given key, {@code null} if there is no key to resolve.
	 */
	private static String resolve(ResKey key) {
		if (key == null || key == ResKey.NONE) {
			return null;
		}
		return Resources.getInstance().getString(key);
	}

	@Override
	public String getCssClasses() {
		return _config.getCssClasses();
	}

	@Override
	public CommandPlacement getPlacement() {
		CommandPlacement placement = _config.getPlacement();
		return placement == null ? CommandPlacement.NONE : placement;
	}

	@Override
	public ButtonDisplayMode getDisplayMode() {
		return _config.getDisplay();
	}

	/**
	 * The command's clique.
	 */
	@Override
	public String getClique() {
		return _config.getClique();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The tone the command takes from its configuration - its {@link ViewCommand.Config#getTone()
	 * tone}, or the {@link ViewCommand.Config#getClique() clique} of deleting commands, see
	 * {@link CommandCliques#tone(ViewCommand.Config)} -, otherwise the tone the command
	 * {@link ViewCommand#getTone() takes from what it does}.
	 * </p>
	 */
	@Override
	public ButtonTone getTone() {
		ButtonTone configured = CommandCliques.tone(_config);
		if (configured != null) {
			return configured;
		}
		return _command.getTone();
	}

	@Override
	public String getName() {
		return _config.getName();
	}

	@Override
	public KeyStroke getKeyGesture() {
		return _config.getKey();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The state the command's rules assign to the current {@link #resolveInput() input}, as last
	 * evaluated while the model is {@link #attach(ModelScope) attached}, with the reason the
	 * deciding rule gave.
	 * </p>
	 */
	@Override
	public ExecutableState getExecutableState() {
		return _executableState;
	}

	@Override
	public boolean isExecutable() {
		return _executableState.isExecutable();
	}

	@Override
	public boolean isVisible() {
		return _executableState.isVisible();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Runs the command for the current {@link #resolveInput() input}, see {@link #execute(Object)}:
	 * the command runs in {@link #getContext() its own context}, not in the given one. The rules
	 * decide once more over the input as it is now, so that a command whose
	 * {@link #getExecutableState() last evaluated state} did not keep up with its input - a model
	 * not {@link #attach(ModelScope) attached}, say - is refused as well.
	 * </p>
	 */
	@Override
	public void perform(ReactContext context) {
		execute(resolveInput());
	}

	/**
	 * The context the command runs in: the one the model was created with.
	 */
	public ViewContext getContext() {
		return _context;
	}

	/**
	 * The command this model runs.
	 */
	ViewCommand getCommand() {
		return _command;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * For a model created for a {@link CommandReference}, the one of the referenced command.
	 * </p>
	 */
	@Override
	public ViewCommandModel getOriginal() {
		return _original == null ? this : _original;
	}

	/**
	 * Marks this model as a further offer of the given one, see {@link #getOriginal()}.
	 */
	void initOriginal(ViewCommandModel original) {
		_original = original.getOriginal();
	}

	/**
	 * The configuration of the command as this model offers it. For a {@link CommandReference}, the
	 * one of the referenced command with the appearance of the reference.
	 */
	public ViewCommand.Config getConfig() {
		return _config;
	}

	/**
	 * The command's executability for a main argument the caller supplies instead of the
	 * {@link #resolveInput() channel value} - a single row of a table, say.
	 *
	 * <p>
	 * This is what {@link #execute(Object)} decides by, offered separately for a UI
	 * that shows the state before the command runs: the button a table puts on every row reads it
	 * per row, and is disabled or omitted accordingly. The rules decide over the
	 * {@link #arguments(Object) arguments} of a run with that main argument.
	 * </p>
	 *
	 * @param input
	 *        The command's main argument.
	 * @return The state the command's rules assign to the arguments of a run with it.
	 */
	public ExecutableState executability(Object input) {
		return _executability.getState(input);
	}

	/**
	 * The command's executability for a main argument and values of its
	 * {@link ViewCommand.Config#parameterNames() parameters} the caller supplies, see
	 * {@link #executability(Object)}.
	 *
	 * @param input
	 *        The command's main argument.
	 * @param parameterValues
	 *        The values of the parameters by name.
	 * @return The state the command's rules assign to the arguments of a run with them.
	 */
	public ExecutableState executability(Object input, Map<String, ?> parameterValues) {
		return _executability.getState(input, parameterValues);
	}

	/**
	 * Executes the command with a main argument the caller supplies instead of the
	 * {@link #resolveInput() channel value} - the row a table activation opens, say. The command
	 * receives it together with the values of its inputs, see {@link CommandArguments}, and runs in
	 * {@link #getContext() the context the model was created with}.
	 *
	 * <p>
	 * The command's executability rules decide over that same input: a rule that rejects it
	 * keeps the command from running, and the call reports the rule's state as refusal.
	 * </p>
	 *
	 * <p>
	 * Before the command runs, the forms of the scope its
	 * {@link ViewCommand.Config#getCheckDirty() dirty check} names are asked for unsaved changes.
	 * If there are any, the command does not run: a {@link ChannelVetoException} names the forms
	 * holding them, and its continuation runs the command once the user has saved or discarded
	 * them.
	 * </p>
	 *
	 * @param input
	 *        The command's input value.
	 * @throws TopLogicException
	 *         The {@link CommandErrors#notExecutable(ExecutableState) refusal} carrying the rules'
	 *         state when they reject the input, or the failure of the command.
	 */
	public void execute(Object input) {
		execute(input, Map.of());
	}

	/**
	 * Executes the command with a main argument and values of the
	 * {@link CommandArguments#getParameters() parameters} the caller supplies, see
	 * {@link #execute(Object)}.
	 *
	 * <p>
	 * The parameters are arguments of the command under their names: the executability rules
	 * decide over them, and the actions see them.
	 * </p>
	 *
	 * @param input
	 *        The command's input value.
	 * @param parameterValues
	 *        The values of the parameters by name; a parameter without a value is {@code null}.
	 * @throws TopLogicException
	 *         See {@link #execute(Object)}.
	 */
	public void execute(Object input, Map<String, ?> parameterValues) {
		measured(() -> checkedExecute(input, parameterValues));
	}

	private void checkedExecute(Object input, Map<String, ?> parameterValues) {
		ExecutableState state = executability(input, parameterValues);
		if (!state.isExecutable()) {
			throw CommandErrors.notExecutable(state);
		}

		run(input, parameterValues);
	}

	/**
	 * Executes the command for a gesture of the user activating the given input - a double-click on
	 * a table row, say - like {@link #execute(Object)} does, except that the command's
	 * executability rules rejecting the input end the activation silently.
	 *
	 * <p>
	 * A gesture activating an object is no explicit request for the command: the user may just pick
	 * the object. An input the rules hide or disable the command for therefore activates nothing,
	 * without a refusal. An input the rules accept runs the command as {@link #execute(Object)}
	 * does, including the check for unsaved changes. A user who has answered the question about them
	 * has decided to go on, and is told the reason if the command is refused then.
	 * </p>
	 *
	 * @param input
	 *        The command's input value.
	 * @throws TopLogicException
	 *         The failure of the command.
	 */
	public void activate(Object input) {
		if (!executability(input).isExecutable()) {
			return;
		}

		measured(() -> run(input, Map.of()));
	}

	/**
	 * Runs the command and counts it in the {@link CommandMetrics}.
	 */
	final void measured(Runnable command) {
		CommandRun.measure(this::metrics, command);
	}

	private Operation metrics() {
		if (_metrics == null) {
			_metrics = CommandMetrics.operation(_config);
		}
		return _metrics;
	}

	/**
	 * Runs the command with arguments its rules accepted, unless the forms its
	 * {@link ViewCommand.Config#getCheckDirty() dirty check} names hold unsaved changes. The
	 * continuation of the {@link ChannelVetoException} reporting them runs the command for the same
	 * arguments, unless an object among them is deleted by then.
	 */
	private void run(Object input, Map<String, ?> parameterValues) {
		List<StateHandler> unsaved = unsavedChanges();
		if (!unsaved.isEmpty()) {
			throw new ChannelVetoException(unsaved, () -> {
				if (arguments(input, parameterValues).hasDeleted()) {
					throw TopLogicException.warning(
						com.top_logic.layout.react.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE);
				}
				execute(input, parameterValues);
			});
		}

		// Confirmation is a chain concern: place a <confirm> guard in the command's action chain
		// (see ConfirmAction), which can suspend/resume the chain and inspect already-stored form
		// state - rather than gating the whole command here.
		runCommand(input, parameterValues);
	}

	/**
	 * Runs the command with arguments its rules accepted. The arguments carry the rules, so that a
	 * chain asking the user can check them again after the answer, see
	 * {@link ActionArguments#executability()}.
	 *
	 * @param input
	 *        See {@link #execute(Object, Map)}.
	 * @param parameterValues
	 *        See {@link #execute(Object, Map)}.
	 */
	protected void runCommand(Object input, Map<String, ?> parameterValues) {
		ActionArguments arguments = arguments(input, parameterValues);
		_command.execute(_context, arguments.withRules(() -> _executability.getRule().isExecutableFor(arguments)));
	}

	/**
	 * Whether the model follows its inputs, see {@link #attach(ModelScope)}.
	 */
	protected final boolean isAttached() {
		return _executability.isAttached();
	}

	/**
	 * The forms holding unsaved changes in the scope the {@link ViewCommand.Config#getCheckDirty()
	 * dirty check} of the command names.
	 */
	private List<StateHandler> unsavedChanges() {
		if (_scopeDirty == null) {
			return List.of();
		}
		switch (_config.getCheckDirty()) {
			case SELF:
				return _scopeDirty.getDirtyHandlers();
			case VIEW:
				return _scopeDirty.root().getDirtyHandlers();
			case NONE:
				return List.of();
		}
		throw new IllegalStateException("Unknown dirty check scope: " + _config.getCheckDirty());
	}

	/**
	 * Begins following the input - the channel's value and the object that value holds - and
	 * evaluates the executability for what the input currently is.
	 *
	 * @param scope
	 *        The scope the object observation registers on, {@code null} for a button built outside
	 *        a browser window, which follows the channel value alone.
	 */
	public void attach(ModelScope scope) {
		_executability.attach(scope);
		if (_badgeBinding != null) {
			_badgeBinding.attach(scope, this::updateBadge);
		}
		updateExecutableState();
	}

	/**
	 * Re-evaluates the executability, e.g. after state a rule inspects changed without the input
	 * channel changing.
	 */
	public void revalidate() {
		updateExecutableState();
	}

	/**
	 * Stops following the input.
	 */
	public void detach() {
		_executability.detach();
		if (_badgeBinding != null) {
			_badgeBinding.detach();
		}
	}

	@Override
	public BadgeDisplay getBadge() {
		return _badge;
	}

	/**
	 * Takes the badge to show, and reports it if it changed.
	 */
	private void updateBadge(BadgeDisplay badge) {
		if (Objects.equals(badge, _badge)) {
			return;
		}
		_badge = badge;
		fireStateChanged();
	}

	@Override
	public void addStateChangeListener(Runnable listener) {
		_stateChangeListeners.add(listener);
	}

	@Override
	public void removeStateChangeListener(Runnable listener) {
		_stateChangeListeners.remove(listener);
	}

	/**
	 * Re-evaluates the state together with label, tooltip, icon and whether the command is active,
	 * and reports a change of any of them.
	 */
	private void updateExecutableState() {
		ExecutableState newState = _executability.getState();
		Object input = resolveInput();
		String newLabel = label(input);
		String newTooltip = tooltip(input);
		ThemeImage newImage = image(input);
		boolean newActive = active(input);
		if (newState.equals(_executableState) && Objects.equals(newLabel, _label)
			&& Objects.equals(newTooltip, _tooltip) && Objects.equals(newImage, _image) && newActive == _active) {
			return;
		}
		_executableState = newState;
		_label = newLabel;
		_tooltip = newTooltip;
		_image = newImage;
		_active = newActive;
		fireStateChanged();
	}

	private void fireStateChanged() {
		for (Runnable listener : _stateChangeListeners) {
			listener.run();
		}
	}
}
