/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.lang.invoke.MethodHandles.Lookup;
import java.lang.invoke.MethodHandles;
import java.util.List;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Id;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.view.element.WithBadge;
import com.top_logic.layout.view.channel.NamedInputs;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.button.KeyStroke;
import com.top_logic.layout.react.control.button.KeyStrokeFormat;
import com.top_logic.layout.view.security.AccessCheck;
import com.top_logic.layout.view.security.CommandAccess;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.util.error.TopLogicException;

/**
 * A command that can be executed within the view system.
 *
 * <p>
 * View commands are the declarative replacement for legacy
 * {@link com.top_logic.tool.boundsec.CommandHandler CommandHandler}s. They are configured in
 * {@code .view.xml} files and rendered according to their {@link Config#getPlacement() placement}.
 * </p>
 */
@NoScriptImplementation
public interface ViewCommand {

	/**
	 * Configuration for {@link ViewCommand}.
	 */
	@Id(ViewCommand.class)
	@TypeIcon("css:bi bi-lightning")
	interface Config extends PolymorphicConfiguration<ViewCommand>, ExecutabilityConfig, NamedInputs,
			ActionScopeDefinition, WithBadge {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		/** Configuration name for {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration name for {@link #getLabelExpr()}. */
		String LABEL_EXPR = "label-expr";

		/** Configuration name for {@link #getImage()}. */
		String IMAGE = "image";

		/** Configuration name for {@link #getImageExpr()}. */
		String IMAGE_EXPR = "image-expr";

		/** Configuration name for {@link #getTooltip()}. */
		String TOOLTIP = "tooltip";

		/** Configuration name for {@link #getTooltipExpr()}. */
		String TOOLTIP_EXPR = "tooltip-expr";

		/** Configuration name for {@link #getActiveExpr()}. */
		String ACTIVE_EXPR = "active-expr";

		/** Configuration name for {@link #getCssClasses()}. */
		String CSS_CLASSES = "css-classes";

		/** Configuration name for {@link #getPlacement()}. */
		String PLACEMENT = "placement";

		/** Configuration name for {@link #getDisplay()}. */
		String DISPLAY = "display";

		/** Configuration name for {@link #getClique()}. */
		String CLIQUE = "clique";

		/** Configuration name for {@link #getTone()}. */
		String TONE = "tone";

		/** Configuration name for {@link #getCheckDirty()}. */
		String CHECK_DIRTY = "check-dirty";

		/** Configuration name for {@link #getKey()}. */
		String KEY = "key";

		/** Configuration name for {@link #getAccess()}. */
		String ACCESS = "access";

		/**
		 * The programmatic name of this command.
		 *
		 * <p>
		 * Used for referencing the command in scripts and tests. If not set, the command can only
		 * be invoked through the UI.
		 * </p>
		 */
		@Name(NAME)
		@Nullable
		String getName();

		/**
		 * The user-visible label for this command.
		 *
		 * <p>
		 * Where a {@link #getLabelExpr() label expression} is configured, this is the label shown
		 * while the expression yields nothing.
		 * </p>
		 */
		@Name(LABEL)
		@Nullable
		ResKey getLabel();

		/**
		 * The label of this command, computed from its arguments.
		 *
		 * <p>
		 * The result is a text, an internationalized text written as
		 * <code>#('Text'@en, 'Text'@de)</code>, or any other value shown by its label. Where the
		 * expression yields nothing - no value, or an empty text - the fixed {@link #getLabel()
		 * label} is shown.
		 * </p>
		 *
		 * <p>
		 * The expression uses the arguments of the command as variables, without declaring them,
		 * like the {@link VisibleIf.Config#getExpr() predicate of a visibility rule}. It is evaluated
		 * whenever the executability of the command is evaluated: when an input takes a new value,
		 * or when the object an input holds is changed. A command offered on every row of a table
		 * is labeled by its row.
		 * </p>
		 */
		@Name(LABEL_EXPR)
		@ScriptContextVariables(ActionScriptVariables.class)
		Expr getLabelExpr();

		/**
		 * The icon displayed for this command.
		 *
		 * <p>
		 * Where an {@link #getImageExpr() image expression} is configured, this is the icon shown
		 * while the expression yields no icon.
		 * </p>
		 */
		@Name(IMAGE)
		@Nullable
		ThemeImage getImage();

		/**
		 * The icon of this command, computed from its arguments.
		 *
		 * <p>
		 * The result is an icon, its text form as the fixed {@link #getImage() image} is written,
		 * e.g. <code>css:bi bi-star</code>, or image data: a value of type
		 * <code>tl.core:Binary</code> with an image content type (<code>image/...</code>) of at
		 * most 32 KB. Any other result - <code>null</code>, an empty text, data that is no image or
		 * is too large, a number, a model object, ... - counts as no icon, the fixed
		 * {@link #getImage() image} is shown then.
		 * </p>
		 *
		 * <p>
		 * The expression sees the same variables and is evaluated at the same moments as the
		 * {@link #getLabelExpr() label expression}.
		 * </p>
		 */
		@Name(IMAGE_EXPR)
		@ScriptContextVariables(ActionScriptVariables.class)
		Expr getImageExpr();

		/**
		 * The tooltip shown on hover for this command's button.
		 *
		 * <p>
		 * Where a {@link #getTooltipExpr() tooltip expression} is configured, this is the tooltip
		 * shown while the expression yields nothing.
		 * </p>
		 */
		@Name(TOOLTIP)
		@Nullable
		ResKey getTooltip();

		/**
		 * The tooltip of this command, computed from its arguments.
		 *
		 * <p>
		 * The result is read like the result of the {@link #getLabelExpr() label expression}; where
		 * it is nothing, the fixed {@link #getTooltip() tooltip} is shown. While the command is
		 * disabled, its button explains the reason instead.
		 * </p>
		 *
		 * <p>
		 * The expression sees the same variables and is evaluated at the same moments as the
		 * {@link #getLabelExpr() label expression}.
		 * </p>
		 */
		@Name(TOOLTIP_EXPR)
		@ScriptContextVariables(ActionScriptVariables.class)
		Expr getTooltipExpr();

		/**
		 * Whether the effect of this command is in force, computed from its arguments.
		 *
		 * <p>
		 * While the expression yields a value TL-Script takes as true, the button of the command is
		 * shown pressed and reported pressed to assistive technology - e.g. a button that opens and
		 * closes a panel, while the panel is open. Without an expression, the button is never
		 * pressed.
		 * </p>
		 *
		 * <p>
		 * The expression sees the same variables and is evaluated at the same moments as the
		 * {@link #getLabelExpr() label expression}.
		 * </p>
		 */
		@Name(ACTIVE_EXPR)
		@ScriptContextVariables(ActionScriptVariables.class)
		Expr getActiveExpr();

		/**
		 * Additional CSS classes to apply to the command's UI element.
		 */
		@Name(CSS_CLASSES)
		@Nullable
		String getCssClasses();

		/**
		 * Where to render this command in the UI.
		 */
		@Name(PLACEMENT)
		CommandPlacement getPlacement();

		/**
		 * How this command's button displays icon and label, e.g. {@code icon-only} for a compact
		 * icon button whose label becomes the tooltip.
		 *
		 * <p>
		 * If not set, the default of the enclosing command scope applies, and without one the
		 * button shows the icon (when configured) together with the label.
		 * </p>
		 */
		@Name(DISPLAY)
		@Nullable
		@NullDefault
		ButtonDisplayMode getDisplay();

		/**
		 * The clique name for grouping related commands.
		 *
		 * <p>
		 * The clique decides where the command is placed. Without a {@link #getTone() tone} of its
		 * own, a command in the clique of deleting commands is destructive: its button and the
		 * affirmative answer of a confirmation in its chain are drawn as destructive.
		 * </p>
		 *
		 * @implNote The tone of a command is resolved by
		 *           {@link CommandCliques#tone(ViewCommand.Config)}, the clique of deleting commands
		 *           is {@link CommandCliques#DELETE}.
		 *
		 * @see CommandCliques
		 */
		@Name(CLIQUE)
		@Nullable
		String getClique();

		/**
		 * Whether the command is destructive.
		 *
		 * <p>
		 * The tone of the command's button or menu entry, and of the affirmative answer of every
		 * confirmation in its chain. A tone set here always applies, whatever the
		 * {@link #getClique() clique} of the command and whatever its actions do: the ordinary tone
		 * {@link ButtonTone#DEFAULT} draws also a command deleting an object as an ordinary one.
		 * </p>
		 *
		 * <p>
		 * If not set, the tone follows what the command does: a command with a destructive action,
		 * such as deleting an object, is destructive, and so is a command in the clique of deleting
		 * commands.
		 * </p>
		 *
		 * @implNote The tone of a command is resolved by
		 *           {@link CommandCliques#tone(ViewCommand.Config)}.
		 */
		@Name(TONE)
		@Nullable
		@NullDefault
		ButtonTone getTone();

		/**
		 * Which unsaved changes this command asks about before it runs.
		 *
		 * <p>
		 * When a form in the checked scope holds unsaved changes, the user is asked whether to save
		 * or discard them, or to cancel the command. After saving or discarding, the command runs.
		 * By default, the command runs without asking.
		 * </p>
		 *
		 * @see DirtyCheckScope
		 */
		@Name(CHECK_DIRTY)
		@FormattedDefault(DirtyCheckScope.NONE_NAME)
		DirtyCheckScope getCheckDirty();

		/**
		 * The keyboard gesture that triggers this command, written as a key optionally prefixed
		 * with modifiers, e.g. {@code "Enter"}, {@code "Escape"}, {@code "Ctrl+S"} or
		 * {@code "Shift+ArrowDown"}.
		 *
		 * <p>
		 * When unset, dialogs derive conventional defaults: the sole or
		 * {@link com.top_logic.layout.react.control.button.ButtonAppearance#PRIMARY primary}
		 * button-bar command answers {@code Enter}, and the dialog's cancel action answers
		 * {@code Escape}.
		 * </p>
		 *
		 * <p>
		 * In a multi-line text, Enter inserts a line break and does not trigger a command, while
		 * {@code "Ctrl+Enter"} does.
		 * </p>
		 */
		@Name(KEY)
		@Nullable
		@Format(KeyStrokeFormat.class)
		KeyStroke getKey();

		/**
		 * What this command does in the model, checked in the model access rights of the current
		 * user: the operations it performs on objects ({@code <operation>}) and the objects it
		 * creates ({@code <create>}).
		 *
		 * <p>
		 * The grants deciding the checks are those of the model access rights; the command only
		 * states what is checked. All checks must pass. A command the user can never pass a check
		 * of is hidden; otherwise, the first failing check disables it, giving the refusal as its
		 * reason. The checks decide both the state of the button and whether a dispatched command
		 * is executed. They come after the {@link #getExecutability() configured rules}, so a
		 * rule hiding the command decides before them.
		 * </p>
		 *
		 * <pre>
		 * &lt;access&gt;
		 *   &lt;operation name="Approve" object="$milestones.map(m -&gt; $m.container())"
		 *     type="tl.demo.projectManagement:ProjectScope"/&gt;
		 *   &lt;create type="demo.tickets:Comment" in="$ticket" reference="demo.tickets:Ticket#comments"/&gt;
		 * &lt;/access&gt;
		 * </pre>
		 *
		 * @see CommandAccess
		 */
		@Name(ACCESS)
		List<PolymorphicConfiguration<? extends AccessCheck>> getAccess();

		/**
		 * The names of the parameters of this command: arguments whose values the caller running
		 * the command passes, in addition to its inputs and the value of its trigger.
		 *
		 * <p>
		 * The actions, the executability rules and the expressions of the command see each
		 * parameter as an argument of its name, see {@link CommandArguments}. A command of a button
		 * has none; a command run by another caller - an agent - declares them.
		 * </p>
		 *
		 * @return The names of the parameters, empty for none.
		 */
		default List<String> parameterNames() {
			return List.of();
		}

		/**
		 * The name of the value the trigger of this command supplies.
		 *
		 * @param trigger
		 *        The scope the trigger supplies, {@link ActionScope#NONE} for a trigger supplying no
		 *        value of its own.
		 * @return The name of the trigger's value, {@code null} for none.
		 */
		default String triggerName(ActionScope trigger) {
			return trigger.defaultName();
		}

		/**
		 * The scope the configured rules of this command - its {@link #getExecutability()
		 * executability} and its {@link #getAccess() access} checks - decide over.
		 *
		 * <p>
		 * By default, the rules decide over the {@link CommandArguments arguments} of the command,
		 * like its actions.
		 * </p>
		 *
		 * @param trigger
		 *        The scope the trigger supplies, {@link ActionScope#NONE} for a trigger supplying no
		 *        value of its own.
		 * @return The scope the rules are instantiated in. Its default argument is the one a rule
		 *         deciding over a single value sees.
		 */
		default ActionScope ruleScope(ActionScope trigger) {
			return CommandArguments.of(this, trigger).scope();
		}

		/**
		 * The actions of a command run with its {@link CommandArguments arguments}, its configured
		 * rules decide over their {@link #ruleScope(ActionScope) rule scope}.
		 */
		@Override
		default ActionScope actionScope(ConfigurationItem part, ActionScope outer) {
			if (ActionScopes.contains(getExecutability(), part) || ActionScopes.contains(getAccess(), part)) {
				return ruleScope(outer);
			}
			return CommandArguments.of(this, outer).scope();
		}
	}

	/**
	 * Executes this command.
	 *
	 * @param context
	 *        The view display context providing rendering infrastructure.
	 * @param input
	 *        The main argument of the command, see {@link CommandArguments} (may be {@code null}).
	 * @throws TopLogicException
	 *         If the command fails in a way the user can act on - a refusal of a command that
	 *         cannot be executed included. Any other {@link RuntimeException} reports an internal
	 *         failure.
	 */
	void execute(ReactContext context, Object input);

	/**
	 * Executes this command with the given arguments.
	 *
	 * <p>
	 * The default executes {@link #execute(ReactContext, Object)} with the
	 * {@link ActionArguments#value() main argument}. A command running actions overrides it, so that
	 * they see all arguments.
	 * </p>
	 *
	 * @param context
	 *        The view display context providing rendering infrastructure.
	 * @param arguments
	 *        The arguments of the command, see {@link CommandArguments}; {@code null} for none.
	 * @throws TopLogicException
	 *         If the command fails in a way the user can act on, see
	 *         {@link #execute(ReactContext, Object)}.
	 */
	default void execute(ReactContext context, ActionArguments arguments) {
		execute(context, arguments == null ? null : arguments.value());
	}

	/**
	 * The executability this command brings of its own, decided by what the command knows about
	 * itself rather than by what its use site configured.
	 *
	 * <p>
	 * A command that cannot be carried out in certain circumstances - a dialog's cancel while the
	 * dialog holds a running command, say - says so here, and its button gives that reason instead
	 * of doing nothing when pressed. The rule is appended to the
	 * {@link Config#getExecutability() configured rules} and the {@link Config#getAccess() access}
	 * checks, so these decide before it, and it takes part in the same way: it is
	 * {@link ContextDependentRule#bind(com.top_logic.layout.view.ViewContext) bound} to the
	 * context of the command and {@link ObservableRule observed} while its button is attached.
	 * </p>
	 *
	 * @return A rule of this command's own, {@link ViewExecutabilityRule#ALWAYS_EXECUTABLE} for a
	 *         command that leaves the decision to its use site. A fresh instance per call, since a
	 *         bound rule belongs to the one command model it was built for.
	 */
	default ViewExecutabilityRule getIntrinsicRule() {
		return ViewExecutabilityRule.ALWAYS_EXECUTABLE;
	}

	/**
	 * The kind of action this command stands for, decided by what the command does.
	 *
	 * <p>
	 * {@link ButtonTone#DANGER} for a command that destroys or discards what the user has. This is
	 * the tone of a command without a configured one: a {@link Config#getTone() configured tone},
	 * or the {@link Config#getClique() clique} of deleting commands, decides before it, see
	 * {@link CommandCliques#tone(ViewCommand.Config)}.
	 * </p>
	 *
	 * @return {@link ButtonTone#DEFAULT} for an ordinary command.
	 *
	 * @see ViewAction#getTone()
	 */
	default ButtonTone getTone() {
		return ButtonTone.DEFAULT;
	}

	/**
	 * The label of this command, used e.g. to name the command in the commit messages of its
	 * actions.
	 *
	 * @return {@code null} for a command without a label.
	 *
	 * @see ViewCommitMessage
	 */
	default ResKey getLabel() {
		return null;
	}
}
