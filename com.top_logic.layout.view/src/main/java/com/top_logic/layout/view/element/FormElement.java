/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.lang.invoke.MethodHandles.Lookup;
import java.lang.invoke.MethodHandles;
import com.top_logic.layout.view.command.ActionScopes;
import com.top_logic.layout.view.command.ActionScopeDefinition;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionArguments;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.view.ContainerElement;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ViewExecutabilityRules;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewActionChain;
import com.top_logic.layout.view.command.ViewActions;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.form.FormCommandModel;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.FormModelListener;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;

/**
 * Declarative {@link UIElement} that wraps a {@link FormControl}.
 *
 * <p>
 * Establishes a form scope for child elements. Resolves an input channel to obtain the object to
 * display, creates a {@link FormControl}, and makes it available to nested {@link FieldElement}s
 * via the {@link ViewContext}.
 * </p>
 */
@InApp
public class FormElement extends ContainerElement {

	/**
	 * Configuration for {@link FormElement}.
	 */
	@TagName("form")
	@TypeIcon("css:bi bi-ui-checks")
	public interface Config extends ContainerElement.Config, FormLayoutOptions, LockHandlerOptions, ActionScopeDefinition,
			WithCommitMessage {

	/** Access to the default methods of this interface for the configuration proxy. */
	Lookup LOOKUP = MethodHandles.lookup();

		/** Configuration name for {@link #getInput()}. */
		String INPUT = "input";

		/** Configuration name for {@link #getEditMode()}. */
		String EDIT_MODE = "editMode";

		/** Configuration name for {@link #getDirty()}. */
		String DIRTY = "dirty";

		/** Configuration name for {@link #getNoModelMessage()}. */
		String NO_MODEL_MESSAGE = "noModelMessage";

		/** Configuration name for {@link #getWithEditMode()}. */
		String WITH_EDIT_MODE = "withEditMode";

		/** Configuration name for {@link #getInitialEditMode()}. */
		String INITIAL_EDIT_MODE = "initial-edit-mode";

		/** Configuration name for {@link #getModeSwitch()}. */
		String MODE_SWITCH = "mode-switch";

		/** Configuration name for {@link #getCommands()}. */
		String COMMANDS = "commands";

		/** Configuration name for {@link #getEditExecutability()}. */
		String EDIT_EXECUTABILITY = "edit-executability";

		/** Configuration name for {@link #getEditOperation()}. */
		String EDIT_OPERATION = "edit-operation";

		/** Configuration name for {@link #getEditActions()}. */
		String EDIT_ACTIONS = "edit-action";

		/** Configuration name for {@link #getSaveActions()}. */
		String SAVE_ACTIONS = "save-action";

		/** Configuration name for {@link #getCancelActions()}. */
		String CANCEL_ACTIONS = "cancel-action";

		@Override
		@ClassDefault(FormElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Reference to the channel providing the object to display in the form.
		 */
		@Name(INPUT)
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getInput();

		/**
		 * Optional reference to a channel for publishing edit mode state.
		 */
		@Name(EDIT_MODE)
		@Format(ChannelRefFormat.class)
		ChannelRef getEditMode();

		/**
		 * Optional reference to a channel for publishing the dirty state.
		 */
		@Name(DIRTY)
		@Format(ChannelRefFormat.class)
		ChannelRef getDirty();

		/**
		 * Message to display when no object is available.
		 *
		 * <p>
		 * Defaults to "No object selected." if not specified.
		 * </p>
		 */
		@Name(NO_MODEL_MESSAGE)
		ResKey getNoModelMessage();

		/**
		 * Whether to create edit/save/cancel command models for this form.
		 *
		 * <p>
		 * When {@code true}, command models for edit, save, and cancel are created and contributed
		 * to the enclosing {@link CommandScope}. This allows a parent panel to render toolbar
		 * buttons for switching between view and edit mode without the {@link FormControl} knowing
		 * about UI elements.
		 * </p>
		 */
		@Name(WITH_EDIT_MODE)
		@BooleanDefault(true)
		boolean getWithEditMode();

		/**
		 * Whether the form starts in edit mode immediately.
		 *
		 * <p>
		 * When {@code true}, the form enters edit mode as soon as an object is available, without
		 * requiring the user to click an Edit button. Useful for create dialogs where the object is
		 * always editable.
		 * </p>
		 *
		 * <p>
		 * The form holds its edit session, and the lock of a persistent object, only while it is
		 * displayed. When it goes out of view - a tab or a sidebar item is left, a unit is hidden by
		 * its condition - it leaves edit mode, and enters it again when it is displayed again. So
		 * two forms on the same object, on two tabs of a dialog, say, each edit it while they are
		 * shown. A form holding unsaved changes is not left silently: the container asks the user
		 * to save or discard them first.
		 * </p>
		 */
		@Name(INITIAL_EDIT_MODE)
		@BooleanDefault(false)
		boolean getInitialEditMode();

		/**
		 * Whether to show edit/save/cancel mode switching buttons.
		 *
		 * <p>
		 * When {@code false}, no command models for edit, save, and cancel are created. The form
		 * either stays in view mode or edit mode depending on {@link #getInitialEditMode()}. Useful
		 * for create dialogs where the dialog's own buttons handle submission.
		 * </p>
		 */
		@Name(MODE_SWITCH)
		@BooleanDefault(true)
		boolean getModeSwitch();

		/**
		 * Commands to contribute to the enclosing command scope.
		 *
		 * <p>
		 * These commands execute in the form's context and have access to the form model via
		 * {@link com.top_logic.layout.view.command.ReadFormObjectAction ReadFormObjectAction}. They
		 * are contributed to the parent's {@link CommandScope} and rendered as toolbar buttons by
		 * the enclosing panel or window.
		 * </p>
		 *
		 * @implNote Keyed by {@link ViewCommand.Config#NAME} so that a same-path overlay can
		 *           address a named command.
		 */
		@Key(ViewCommand.Config.NAME)
		@Name(COMMANDS)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<ViewCommand.Config> getCommands();

		/**
		 * The operation the current user needs on the displayed object to edit it.
		 *
		 * <p>
		 * The name of a command group: {@code Write} by default, or an operation declared for the
		 * type of the displayed object in the {@code <security-config>}. The operation is checked
		 * on the displayed object like an
		 * {@link com.top_logic.layout.view.security.OperationAccess operation in the access of a
		 * command}: a user who can never hold it on the type of the object does not see the Edit
		 * button, a user refused on the object sees it disabled with the refusal as its reason.
		 * The draft of a create dialog (a transient object) is always editable.
		 * </p>
		 *
		 * <p>
		 * The {@link #getEditExecutability() edit rules} decide in addition.
		 * </p>
		 */
		@Name(EDIT_OPERATION)
		@FormattedDefault(SimpleBoundCommandGroup.WRITE_NAME)
		CommandGroupReference getEditOperation();

		/**
		 * Rules deciding whether this form offers editing its object.
		 *
		 * <p>
		 * Guards the transition into edit mode, wherever it is triggered: the Edit button is
		 * disabled or hidden according to the rules, and the form refuses the transition when a
		 * client requests it nonetheless. The remaining lifecycle commands (apply, save, cancel)
		 * are reachable only from within an edit session and are therefore guarded through it.
		 * </p>
		 *
		 * <p>
		 * The rules decide in addition to the {@link #getEditOperation() edit operation}. A
		 * {@link com.top_logic.layout.view.command.VisibleIf} evaluates a script predicate over the
		 * displayed object, which it sees as a variable named after the {@link #getInput() input}
		 * channel of the form.
		 * </p>
		 */
		@Name(EDIT_EXECUTABILITY)
		@EntryTag("rule")
		List<PolymorphicConfiguration<? extends ViewExecutabilityRule>> getEditExecutability();

		/**
		 * Optional action chain to execute on edit instead of the default behavior.
		 *
		 * <p>
		 * When configured, the edit button executes this {@link ViewAction} chain instead of the
		 * default edit behavior, which starts the edit session and moves the keyboard focus to the
		 * first input field of the form. A chain that starts the edit session with
		 * {@link com.top_logic.layout.view.command.EnterEditModeAction} and names another element
		 * in a {@link com.top_logic.layout.view.command.FocusAction} puts the cursor there:
		 * </p>
		 *
		 * <pre>
		 * &lt;edit-action&gt;
		 * 	&lt;enter-edit-mode/&gt;
		 * 	&lt;focus element="description"/&gt;
		 * &lt;/edit-action&gt;
		 * </pre>
		 *
		 * <p>
		 * The button stays bound to the {@link #getEditOperation() edit operation} and the
		 * {@link #getEditExecutability() edit rules}, whatever the chain does.
		 * </p>
		 *
		 * @implNote The default behavior calls {@link FormControl#executeEdit()}.
		 */
		@Name(EDIT_ACTIONS)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<PolymorphicConfiguration<? extends ViewAction>> getEditActions();

		/**
		 * Optional action chain to execute on save instead of the default behavior.
		 *
		 * <p>
		 * When configured, the save button executes this {@link ViewAction} chain (similar to
		 * {@link com.top_logic.layout.view.command.GenericViewCommand GenericViewCommand}) instead of
		 * the default save behavior.
		 * </p>
		 *
		 * @implNote The default behavior calls {@link FormControl#executeSave()}.
		 */
		@Name(SAVE_ACTIONS)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<PolymorphicConfiguration<? extends ViewAction>> getSaveActions();

		/**
		 * Optional action chain to execute on cancel instead of the default behavior.
		 *
		 * <p>
		 * When configured, the cancel button executes this {@link ViewAction} chain instead of the
		 * default cancel behavior.
		 * </p>
		 *
		 * @implNote The default behavior calls {@link FormControl#executeCancel()}.
		 */
		@Name(CANCEL_ACTIONS)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<PolymorphicConfiguration<? extends ViewAction>> getCancelActions();

		/**
		 * The message to annotate to the change when the input of the form is stored.
		 *
		 * <p>
		 * If not set, the message names the stored object.
		 * </p>
		 *
		 * <p>
		 * A message may contain the placeholder '{0}' that is replaced with the label of the stored
		 * object.
		 * </p>
		 *
		 * <p>
		 * When the form is stored within the transaction of an action chain, the message of that
		 * transaction is used instead.
		 * </p>
		 */
		@Override
		ResKey1 getCommitMessage();

		/**
		 * The {@link #getEditActions() edit}, {@link #getSaveActions() save} and
		 * {@link #getCancelActions() cancel} actions run without arguments, the
		 * {@link #getEditExecutability() edit rules} decide over the
		 * displayed object, see {@link FormElement#editScope(Config)}.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			if (ActionScopes.contains(getEditActions(), part) || ActionScopes.contains(getSaveActions(), part)
				|| ActionScopes.contains(getCancelActions(), part)) {
				return ActionScope.NONE;
			}
			if (ActionScopes.contains(getEditExecutability(), part)) {
				return editScope(this);
			}
			return outer;
		}
	}

	/**
	 * The scope the {@link Config#getEditExecutability() edit rules} of the given form decide in:
	 * the displayed object, named after the {@link Config#getInput() input} channel.
	 */
	public static ActionScope editScope(Config config) {
		ChannelRef input = config.getInput();
		return input == null ? ActionScope.NONE : ActionScope.single(input.getChannelName());
	}

	private final Config _config;

	private final int _maxColumns;

	private final LabelPosition _labelPosition;

	private final List<ViewCommand> _formCommands;

	private final List<ViewCommand.Config> _formCommandConfigs;

	private final List<ViewAction> _editActions;

	private final List<ViewAction> _saveActions;

	private final List<ViewAction> _cancelActions;

	/**
	 * Creates a new {@link FormElement} from configuration.
	 */
	@CalledByReflection
	public FormElement(InstantiationContext context, Config config) {
		super(context, config);
		_config = config;
		_maxColumns = config.getMaxColumns();
		_labelPosition = FormLayoutOptions.layoutPosition(context, config.getLabelPosition());

		// Each displayed form creates its own handler.
		LockHandlerOptions.checkLockHandler(context, config);

		_formCommands = new ArrayList<>();
		_formCommandConfigs = new ArrayList<>();
		for (ViewCommand.Config cmdConfig : config.getCommands()) {
			ViewCommand cmd = context.getInstance(cmdConfig);
			if (cmd != null) {
				_formCommands.add(cmd);
				_formCommandConfigs.add(cmdConfig);
			}
		}

		if (SecurityConfigurationService.Module.INSTANCE.isActive() && config.getEditOperation().resolve() == null) {
			context.error("The '" + Config.EDIT_OPERATION + "' '" + config.getEditOperation().id()
				+ "' of a form is no registered command group.");
		}

		_editActions = ViewActions.instantiate(context, config.getEditActions(), ActionScope.NONE);
		_saveActions = ViewActions.instantiate(context, config.getSaveActions(), ActionScope.NONE);
		_cancelActions = ViewActions.instantiate(context, config.getCancelActions(), ActionScope.NONE);
	}

	/**
	 * The {@link Config#getEditOperation() edit operation}, {@code null} (reported) when no such
	 * command group is registered.
	 */
	private BoundCommandGroup editOperation() {
		BoundCommandGroup result = _config.getEditOperation().resolve();
		if (result == null) {
			Logger.error("The '" + Config.EDIT_OPERATION + "' '" + _config.getEditOperation().id()
				+ "' of a form is no registered command group; editing is refused.", FormElement.class);
		}
		return result;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		// 1. Resolve input channel.
		ViewChannel inputChannel = context.resolveChannel(_config.getInput());

		// 2. Get initial object from input channel.
		TLObject initialObject = (TLObject) inputChannel.get();

		// 3. Resolve no-model message.
		ResKey messageKey = _config.getNoModelMessage();
		if (messageKey == null) {
			messageKey = I18NConstants.FORM_NO_MODEL;
		}
		String noModelMessage = Resources.getInstance().getString(messageKey);

		// 4. Create FormControl with initial object.
		FormControl formControl =
			new FormControl(context, initialObject, noModelMessage,
				() -> LockHandlerOptions.createLockHandler(_config));
		formControl.setCssClass(_config.getCssClass());
		formControl.setLayout(_maxColumns, _labelPosition);
		formControl.setTitle(TitleScope.titleOf(context));

		// 5. Wire channels and the edit guard.
		formControl.setInputChannel(inputChannel);
		formControl.setEditRule(
			ViewExecutabilityRules.build(_config.getEditExecutability(), context, editScope(_config)));
		formControl.setEditOperation(editOperation());
		formControl.setCommitMessage(_config);

		ChannelRef editModeRef = _config.getEditMode();
		if (editModeRef != null) {
			formControl.setEditModeChannel(context.resolveChannel(editModeRef));
		}

		ChannelRef dirtyRef = _config.getDirty();
		if (dirtyRef != null) {
			formControl.setDirtyChannel(context.resolveChannel(dirtyRef));
		}

		// Bind to scope-level DirtyChannel if one is available (e.g. inside a tab).
		DirtyChannel scopeDirtyChannel = context.getDirtyChannel();
		if (scopeDirtyChannel != null) {
			formControl.setScopeDirtyChannel(scopeDirtyChannel);
		}

		// 6. Create a child context with the form control set, so that
		// nested FieldElements can access it without polluting the parent context.
		ViewContext formContext = context.childContext("form");
		formContext.setFormModel(formControl);

		// 7. Create edit mode command models if configured.
		// Uses parent context for command scope contribution, form context for action chains.
		if (_config.getWithEditMode() && _config.getModeSwitch()) {
			contributeEditCommands(context, formContext, formControl);
		}

		// 8. Create child controls in the form-scoped context.
		List<IReactControl> childControls = createChildControls(formContext);

		// 9. Convert to ReactControl list and put as state.
		List<ReactControl> reactChildren = childControls.stream()
			.map(c -> (ReactControl) c)
			.collect(Collectors.toList());
		formControl.setChildren(reactChildren);

		// 10. Contribute form-level commands to the enclosing command scope.
		if (!_formCommands.isEmpty()) {
			contributeFormCommands(context, formContext, formControl);
		}

		// 11. Auto-enter edit mode if configured (after children are set so listeners receive
		// the formStateChanged event). If an editMode channel is wired and already holds true,
		// honour that; otherwise fall back to the initial-edit-mode config flag. The form enters edit
		// mode only if its edit permission allows and nobody else holds the lock of its object;
		// otherwise it stays in view mode and resets the edit-mode channel to false. It does so when
		// it is displayed, and holds the edit session only while it is: a form created for a tab
		// that replaces another form on the same object must not compete for that object's lock.
		ViewChannel editModeChannel = editModeRef != null ? context.resolveChannel(editModeRef) : null;
		boolean initialEditMode = editModeChannel != null
			? Boolean.TRUE.equals(editModeChannel.get())
			: _config.getInitialEditMode();
		if (initialEditMode) {
			formControl.enterEditModeWhenDisplayed();
		}
		if (editModeChannel == null && _config.getInitialEditMode()) {
			// Without an edit-mode channel governing the mode, initial-edit-mode means "editable
			// whenever an object is available" - including objects arriving via the input channel.
			formControl.setAutoEditMode(true);
		}

		// 12. Model listener registration is tied to the control's attach/detach lifecycle.
		formControl.setModelScope(context.getModelScope());

		return InsetOptions.insetIfRequested(context, _config, formControl);
	}

	/**
	 * Builds {@link ViewCommandModel}s for the configured form commands and contributes them to the
	 * parent's {@link CommandScope}.
	 *
	 * <p>
	 * The commands are built in the form context (so that actions like
	 * {@link com.top_logic.layout.view.command.ReadFormObjectAction ReadFormObjectAction} can access
	 * the {@link com.top_logic.layout.view.form.FormModel FormModel}), but contributed to the
	 * parent context's command scope (so the enclosing window/panel renders them as toolbar
	 * buttons).
	 * </p>
	 *
	 * @param parentContext
	 *        The parent context whose {@link CommandScope} receives the commands.
	 * @param formContext
	 *        The form-scoped context with the {@link com.top_logic.layout.view.form.FormModel
	 *        FormModel} set.
	 * @param formControl
	 *        The form control for cleanup registration.
	 */
	private void contributeFormCommands(ViewContext parentContext, ViewContext formContext,
			FormControl formControl) {
		CommandScope scope = parentContext.getScope(CommandScope.class);
		if (scope == null) {
			return;
		}

		List<ViewCommandModel> models = new ArrayList<>();
		for (int i = 0; i < _formCommands.size() && i < _formCommandConfigs.size(); i++) {
			ViewCommand cmd = _formCommands.get(i);
			ViewCommand.Config cmdConfig = _formCommandConfigs.get(i);

			String trigger = null;
			ViewExecutabilityRule rule = ViewExecutabilityRules.build(cmdConfig, trigger, formContext);

			// Created in the form context, the command runs there wherever the panel shows it.
			models.add(ViewCommandModel.create(formContext, cmd, cmdConfig, trigger, rule));
		}

		FormModelListener validityListener = new FormModelListener() {
			@Override
			public void onFormStateChanged(FormModel source) {
				revalidate(models);
			}

			@Override
			public void onValidityChanged(FormModel source) {
				revalidate(models);
			}
		};

		contributeWhileDisplayed(formControl, scope, models);

		formControl.addAttachListener(() -> {
			for (ViewCommandModel model : models) {
				model.attach(formContext.getModelScope());
			}
			formControl.addFormModelListener(validityListener);
		});
		formControl.addDetachListener(() -> {
			formControl.removeFormModelListener(validityListener);
			for (ViewCommandModel model : models) {
				model.detach();
			}
		});
	}

	/**
	 * Re-evaluates the executability of the given form commands, e.g. after the form's validation
	 * errors appeared or were fixed.
	 */
	private static void revalidate(List<ViewCommandModel> models) {
		for (ViewCommandModel model : models) {
			model.revalidate();
		}
	}

	private void contributeEditCommands(ViewContext parentContext, ViewContext formContext,
			FormControl formControl) {
		CommandScope scope = parentContext.getScope(CommandScope.class);
		if (scope == null) {
			return;
		}

		List<FormCommandModel> models = new ArrayList<>();
		if (!_editActions.isEmpty()) {
			Consumer<ReactContext> editAction = createActionChain(formContext, _editActions);
			models.add(FormCommandModel.editCommand(formControl, editAction));
		} else {
			models.add(FormCommandModel.editCommand(formControl));
		}

		if (!_saveActions.isEmpty()) {
			Consumer<ReactContext> saveAction = createActionChain(formContext, _saveActions);
			models.add(FormCommandModel.saveCommand(formControl, saveAction));
		} else {
			models.add(FormCommandModel.saveCommand(formControl));
		}

		if (!_cancelActions.isEmpty()) {
			Consumer<ReactContext> cancelAction = createActionChain(formContext, _cancelActions);
			models.add(FormCommandModel.cancelCommand(formControl, cancelAction));
		} else {
			models.add(FormCommandModel.cancelCommand(formControl));
		}

		contributeWhileDisplayed(formControl, scope, models);

		formControl.addAttachListener(() -> {
			for (FormCommandModel model : models) {
				model.attach();
			}
		});
		formControl.addDetachListener(() -> {
			for (FormCommandModel model : models) {
				model.detach();
			}
		});
	}

	/**
	 * Puts the given commands into the scope while the form is displayed, and takes them out again
	 * while it is not.
	 *
	 * <p>
	 * Bound to the control's attach/detach rather than to its creation/disposal, because content that
	 * exists but is not displayed - the inactive tab of a {@code <tab-bar>}, the hidden child of any
	 * one-of-N container - keeps its state and thus its controls. Its commands must not stay in the
	 * enclosing panel's toolbar meanwhile: the panel would show a second edit button, operating on a
	 * form the user cannot see.
	 * </p>
	 *
	 * @param formControl
	 *        The control whose display state decides whether the commands are in the scope.
	 * @param scope
	 *        The enclosing scope rendering the commands.
	 * @param models
	 *        The commands to contribute.
	 */
	private static void contributeWhileDisplayed(FormControl formControl, CommandScope scope,
			List<? extends CommandModel> models) {
		formControl.addAttachListener(() -> {
			for (CommandModel model : models) {
				scope.addCommand(model);
			}
		});
		formControl.addDetachListener(() -> {
			for (CommandModel model : models) {
				scope.removeCommand(model);
			}
		});
		formControl.addCleanupAction(() -> {
			// Disposal while not displayed: the detach listener did not run (or ran already), so make
			// sure nothing is left behind.
			for (CommandModel model : models) {
				scope.removeCommand(model);
			}
		});
	}

	/**
	 * Creates a {@link Consumer} that runs the given {@link ViewAction}s as a
	 * {@link ViewActionChain} without arguments.
	 *
	 * <p>
	 * The actions execute in the form's {@link ViewContext} so that they can access the
	 * {@link com.top_logic.layout.view.form.FormModel FormModel}, whatever context the toolbar
	 * button passes.
	 * </p>
	 */
	private Consumer<ReactContext> createActionChain(ViewContext formContext,
			List<ViewAction> actions) {
		return ctx -> ViewActionChain.run(formContext, actions, ActionArguments.NONE, null);
	}
}
