/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import com.top_logic.layout.react.control.button.CommandModel;

/**
 * Runtime container for commands owned by a panel or dialog.
 *
 * <p>
 * Holds all commands visible in this scope, whether declared in the panel's {@code <commands>}
 * section or contributed dynamically by child elements. Listeners are notified on every change.
 * </p>
 *
 * <p>
 * The scope knows the one it is nested in, so that an element finds the
 * {@link #resolveCommand(String) declared commands} of every element around it by their name.
 * </p>
 */
public class CommandScope {

	/** The scope this one is nested in, {@code null} for none. */
	private final CommandScope _enclosing;

	private final List<CommandModel> _commands;

	/** Those of the {@link #_commands} that a {@link CommandReference} can name. */
	private final List<CommandModel> _declared;

	private final List<Runnable> _listeners;

	private boolean _dropSurface;

	/**
	 * Creates a new {@link CommandScope} that is not nested in another one.
	 *
	 * @param initialCommands
	 *        The commands to start with, see {@link #CommandScope(CommandScope, List)}.
	 */
	public CommandScope(List<? extends CommandModel> initialCommands) {
		this(null, initialCommands);
	}

	/**
	 * Creates a new {@link CommandScope} with the given initial commands.
	 *
	 * @param enclosing
	 *        The scope of the context the owner of this scope is created in, {@code null} for none.
	 * @param initialCommands
	 *        The {@link #declareCommand(CommandModel) declared} commands to start with (typically
	 *        from the panel's configuration).
	 */
	public CommandScope(CommandScope enclosing, List<? extends CommandModel> initialCommands) {
		_enclosing = enclosing;
		_commands = new CopyOnWriteArrayList<>(initialCommands);
		_declared = new CopyOnWriteArrayList<>(initialCommands);
		_listeners = new CopyOnWriteArrayList<>();
	}

	/**
	 * Adds a command the configuration of an element around the content of this scope declares, so
	 * that it is found by its {@link #resolveCommand(String) name}.
	 *
	 * @param command
	 *        The command model to add.
	 */
	public void declareCommand(CommandModel command) {
		_declared.add(command);
		addCommand(command);
	}

	/**
	 * Adds a command an element within the content of this scope contributes while it is displayed.
	 *
	 * <p>
	 * Such a command comes and goes with its element, so it is not found by its
	 * {@link #resolveCommand(String) name}.
	 * </p>
	 *
	 * @param command
	 *        The command model to add.
	 */
	public void addCommand(CommandModel command) {
		_commands.add(command);
		fireChanged();
	}

	/**
	 * Adds a command to this scope ahead of all commands it already holds.
	 *
	 * <p>
	 * Within its clique, the toolbar shows the commands in the order of the scope, so a command
	 * added this way comes first in its group - for a command that is the primary one of its group,
	 * contributed by a child element after the scope's own commands are in place.
	 * </p>
	 *
	 * @param command
	 *        The command model to add.
	 */
	public void addCommandFirst(CommandModel command) {
		_commands.add(0, command);
		fireChanged();
	}

	/**
	 * Removes a command from this scope.
	 *
	 * @param command
	 *        The command model to remove.
	 */
	public void removeCommand(CommandModel command) {
		_commands.remove(command);
		_declared.remove(command);
		fireChanged();
	}

	/**
	 * Replaces all commands of this scope, reporting a single change - none if the scope holds
	 * exactly the given commands already. A command that was not in the scope before counts as
	 * {@link #addCommand(CommandModel) contributed}.
	 *
	 * @param commands
	 *        The commands to hold, in their order.
	 */
	public void setCommands(List<? extends CommandModel> commands) {
		if (_commands.equals(commands)) {
			return;
		}
		_commands.clear();
		_commands.addAll(commands);
		_declared.retainAll(commands);
		fireChanged();
	}

	/**
	 * All commands in this scope.
	 *
	 * @return Unmodifiable snapshot of all commands.
	 */
	public List<CommandModel> getAllCommands() {
		return Collections.unmodifiableList(new ArrayList<>(_commands));
	}

	/**
	 * Marks the control of this scope as a surface taking files dropped for the
	 * {@link com.top_logic.layout.react.control.button.UploadCommandModel#isDrop() commands} of the
	 * scope.
	 */
	public void setDropSurface() {
		_dropSurface = true;
	}

	/**
	 * Whether the control of this scope takes the files dropped for its commands, so that their
	 * buttons do not.
	 */
	public boolean isDropSurface() {
		return _dropSurface;
	}

	/**
	 * The {@link #declareCommand(CommandModel) declared} command of the given name in this scope or,
	 * where it has none, in the nearest enclosing one that has.
	 *
	 * @param name
	 *        The command name to look up.
	 * @return The command model, or {@code null} if not found.
	 */
	public CommandModel resolveCommand(String name) {
		for (CommandScope scope = this; scope != null; scope = scope._enclosing) {
			for (CommandModel model : scope._declared) {
				if (name.equals(model.getName())) {
					return model;
				}
			}
		}
		return null;
	}

	/**
	 * The names {@link #resolveCommand(String)} finds a command for, those of this scope first.
	 */
	public Set<String> commandNames() {
		Set<String> result = new LinkedHashSet<>();
		for (CommandScope scope = this; scope != null; scope = scope._enclosing) {
			for (CommandModel model : scope._declared) {
				if (model.getName() != null) {
					result.add(model.getName());
				}
			}
		}
		return result;
	}

	/**
	 * Registers a listener for changes to the command list.
	 *
	 * @param listener
	 *        The listener to add.
	 */
	public void addListener(Runnable listener) {
		_listeners.add(listener);
	}

	/**
	 * Removes a previously registered listener.
	 *
	 * @param listener
	 *        The listener to remove.
	 */
	public void removeListener(Runnable listener) {
		_listeners.remove(listener);
	}

	private void fireChanged() {
		for (Runnable listener : _listeners) {
			listener.run();
		}
	}
}
