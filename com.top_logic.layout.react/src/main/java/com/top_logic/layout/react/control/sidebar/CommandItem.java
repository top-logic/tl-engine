/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.sidebar;

import java.util.Map;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.CommandIds;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * A sidebar item that executes a server-side command when clicked.
 */
public class CommandItem extends SidebarItem {

	/** Type discriminator for command items. */
	public static final String TYPE_COMMAND = "command";

	/**
	 * State key holding the {@link FileChooserDisplay#toState() state} of the
	 * {@link #getFileChooser() file chooser}.
	 */
	public static final String FILE_CHOOSER = "fileChooser";

	/** State key holding the {@link #getCommandId() ID of the command}. */
	public static final String COMMAND_ID = "commandId";

	private String _label;

	private String _icon;

	private final Command _action;

	private boolean _hidden;

	private boolean _disabled;

	/**
	 * The state last {@link #setExecutableState(ExecutableState) set}, {@code null} if the item's
	 * state was only set through its flags.
	 */
	private ExecutableState _executableState;

	private String _tooltip;

	private FileChooserDisplay _fileChooser;

	private String _commandId;

	/**
	 * Functional interface for the server-side command action.
	 */
	@FunctionalInterface
	public interface Command {

		/**
		 * Executes the command.
		 *
		 * @param context
		 *        The view display context.
		 * @throws TopLogicException
		 *         If the command fails in a way the user can act on.
		 */
		void execute(ReactContext context);
	}

	/**
	 * Creates a new {@link CommandItem}.
	 *
	 * @param id
	 *        The unique identifier.
	 * @param label
	 *        The display label.
	 * @param icon
	 *        The icon CSS class, or {@code null} for no icon.
	 * @param action
	 *        The server-side action to execute.
	 */
	public CommandItem(String id, String label, String icon, Command action) {
		super(id);
		_label = label;
		_icon = icon;
		_action = action;
	}

	/**
	 * The display label.
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * @see #getLabel()
	 */
	public void setLabel(String label) {
		_label = label;
	}

	/**
	 * The icon CSS class, or {@code null}.
	 */
	public String getIcon() {
		return _icon;
	}

	/**
	 * @see #getIcon()
	 */
	public void setIcon(String icon) {
		_icon = icon;
	}

	/**
	 * The server-side action.
	 */
	public Command getAction() {
		return _action;
	}

	/**
	 * Whether this item is withheld from the sidebar UI.
	 *
	 * <p>
	 * A hidden item is neither displayed nor reachable by keyboard, and its action is refused.
	 * This is the state an item takes while the command it hosts reports itself as invisible.
	 * </p>
	 */
	public boolean isHidden() {
		return _hidden;
	}

	/**
	 * @see #isHidden()
	 */
	public void setHidden(boolean hidden) {
		_hidden = hidden;
	}

	/**
	 * Sets {@link #isHidden()}.
	 *
	 * @param hidden
	 *        {@code true} to withhold this item from the sidebar.
	 * @return This instance for fluent chaining.
	 */
	public CommandItem withHidden(boolean hidden) {
		setHidden(hidden);
		return this;
	}

	/**
	 * Whether this item is displayed, but cannot be activated.
	 *
	 * <p>
	 * A disabled item is shown greyed out and skipped by keyboard navigation, and its action is
	 * refused. This is the state an item takes while the command it hosts reports itself as not
	 * executable: the user sees what is offered and that it is out of reach right now.
	 * </p>
	 */
	public boolean isDisabled() {
		return _disabled;
	}

	/**
	 * @see #isDisabled()
	 */
	public void setDisabled(boolean disabled) {
		_disabled = disabled;
	}

	/**
	 * Sets {@link #isDisabled()}.
	 *
	 * @param disabled
	 *        {@code true} to show this item without allowing its activation.
	 * @return This instance for fluent chaining.
	 */
	public CommandItem withDisabled(boolean disabled) {
		setDisabled(disabled);
		return this;
	}

	/**
	 * The state that decides whether this item is offered, and why not.
	 *
	 * <p>
	 * Agrees with {@link #isHidden()} and {@link #isDisabled()}. While the item is refused, this is
	 * the state {@link #setExecutableState(ExecutableState) set} for the hosted command, whose
	 * {@link ExecutableState#getI18NReasonKey() reason} explains the refusal, or the generic
	 * {@link ExecutableState#NOT_EXEC_HIDDEN} or {@link ExecutableState#NOT_EXEC_DISABLED} if the
	 * item's flags were set without a state.
	 * </p>
	 */
	public ExecutableState getExecutableState() {
		if (_hidden) {
			return _executableState != null && _executableState.isHidden() ? _executableState
				: ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (_disabled) {
			return _executableState != null && _executableState.isDisabled() ? _executableState
				: ExecutableState.NOT_EXEC_DISABLED;
		}
		return ExecutableState.EXECUTABLE;
	}

	/**
	 * Sets the {@link #getExecutableState() state} of the hosted command, and with it
	 * {@link #isHidden()} and {@link #isDisabled()}.
	 *
	 * @param state
	 *        The state the hosted command's rules assign.
	 */
	public void setExecutableState(ExecutableState state) {
		_executableState = state;
		_hidden = state.isHidden();
		_disabled = !state.isExecutable();
	}

	/**
	 * The text explaining this item, shown when the pointer rests on it, or {@code null} for none.
	 *
	 * <p>
	 * While the command the item hosts is shown out of reach, this is the reason its rules gave for
	 * disabling it: the item says why it cannot be used, as the button of the same command does.
	 * </p>
	 */
	public String getTooltip() {
		return _tooltip;
	}

	/**
	 * @see #getTooltip()
	 */
	public void setTooltip(String tooltip) {
		_tooltip = tooltip;
	}

	/**
	 * Sets {@link #getTooltip()}.
	 *
	 * @param tooltip
	 *        The explaining text, or {@code null} for none.
	 * @return This instance for fluent chaining.
	 */
	public CommandItem withTooltip(String tooltip) {
		setTooltip(tooltip);
		return this;
	}

	/**
	 * The file chooser opened when this item is chosen, for an item whose command uploads files, or
	 * {@code null} for none.
	 */
	public FileChooserDisplay getFileChooser() {
		return _fileChooser;
	}

	/**
	 * @see #getFileChooser()
	 */
	public void setFileChooser(FileChooserDisplay fileChooser) {
		_fileChooser = fileChooser;
	}

	/**
	 * The {@link CommandIds#idOf(CommandModel) ID} of the command the item runs, by which the client
	 * recognizes it at its other places, or {@code null} for an item that is none.
	 */
	public String getCommandId() {
		return _commandId;
	}

	/**
	 * @see #getCommandId()
	 */
	public void setCommandId(String commandId) {
		_commandId = commandId;
	}

	@Override
	public String getType() {
		return TYPE_COMMAND;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * {@link #HIDDEN}, {@link #DISABLED}, {@link #TOOLTIP}, {@link #FILE_CHOOSER} and
	 * {@link #COMMAND_ID} are written only while set, so an item in its ordinary state costs no extra field on the wire.
	 * </p>
	 */
	@Override
	public Map<String, Object> toStateMap() {
		Map<String, Object> map = super.toStateMap();
		map.put(LABEL, _label);
		if (_icon != null) {
			map.put(ICON, _icon);
		}
		if (_hidden) {
			map.put(HIDDEN, Boolean.TRUE);
		}
		if (_disabled) {
			map.put(DISABLED, Boolean.TRUE);
		}
		if (_tooltip != null) {
			map.put(TOOLTIP, _tooltip);
		}
		if (_fileChooser != null) {
			map.put(FILE_CHOOSER, _fileChooser.toState());
		}
		if (_commandId != null) {
			map.put(COMMAND_ID, _commandId);
		}
		return map;
	}

}
