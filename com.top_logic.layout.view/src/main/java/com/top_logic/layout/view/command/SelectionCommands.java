/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * The commands of a list that work on the object selected in it.
 *
 * <p>
 * An element displaying a list beside the detail of its selected object - an
 * {@link com.top_logic.layout.view.element.AdaptiveDetailElement &lt;adaptive-detail&gt;} -
 * establishes one as {@link ViewContext#withScope(Class, Object) scope} of the list. Every
 * {@link CommandScope} built within the list {@link #contribute(ViewContext, CommandScope, ReactControl)
 * reports} here while it is displayed. Of the commands in these scopes, {@link #getCommands()} holds
 * those that read the selection channel: a {@link ChannelCommandModel} with an
 * {@link ChannelCommandModel#getInputChannels() input} that is the selection channel, or is
 * {@link ChannelInputs#isComputedFrom(ViewChannel, ViewChannel) computed from it}. A selection
 * channel that hands what is written to it on to {@link ChannelInputs#writeTargets(ViewChannel)
 * another channel} - the one object of a multiple selection, say - stands for the same selection as
 * that channel, so a command reading the latter counts as well. A channel the selection is merely
 * computed from does not: a command reading a filter does not work on the selected object.
 * </p>
 *
 * <p>
 * The commands are the very models the list displays. Their life cycle stays with the elements
 * declaring them.
 * </p>
 *
 * <p>
 * A list may contain another list with a selection of its own. The scopes of the inner one are part
 * of the outer list as well, so they are passed on to the {@link SelectionCommands} around it, which
 * picks the commands on its own selection. A dialog or window opened from the list is not part of
 * the list: its context does not have this scope.
 * </p>
 */
public class SelectionCommands {

	private final ViewChannel _selection;

	/**
	 * The commands of the list enclosing this one, {@code null} for none.
	 */
	private final SelectionCommands _enclosing;

	/**
	 * The command scopes currently displayed in the list, in the order they were displayed.
	 */
	private final List<CommandScope> _scopes = new ArrayList<>();

	private final CommandScope _commands = new CommandScope(List.of());

	private final Runnable _scopeListener = this::update;

	/**
	 * Creates a {@link SelectionCommands}.
	 *
	 * @param selection
	 *        The channel holding the object selected in the list.
	 * @param enclosing
	 *        The commands of the list the described list is part of, {@code null} for none.
	 */
	public SelectionCommands(ViewChannel selection, SelectionCommands enclosing) {
		_selection = selection;
		_enclosing = enclosing;
	}

	/**
	 * Reports the given command scope to the list the given context belongs to, for as long as the
	 * given control is displayed. Does nothing outside a list.
	 *
	 * <p>
	 * To be called by every element that creates a {@link CommandScope} for its content.
	 * </p>
	 *
	 * @param context
	 *        The context the element is built in.
	 * @param scope
	 *        The scope the element created.
	 * @param host
	 *        The control displaying the commands of the scope. While it exists without being
	 *        displayed - in the inactive tab of a tab bar - its commands do not follow their inputs
	 *        and do not count as commands of the list.
	 */
	public static void contribute(ViewContext context, CommandScope scope, ReactControl host) {
		SelectionCommands list = context.getScope(SelectionCommands.class);
		if (list == null) {
			return;
		}
		host.addAttachListener(() -> list.addScope(scope));
		host.addDetachListener(() -> list.removeScope(scope));
	}

	/**
	 * The commands on the selected object, in the order of the scopes holding them.
	 *
	 * <p>
	 * The scope is the same at all times. It follows the commands of the list and reports a change
	 * to its {@link CommandScope#addListener(Runnable) listeners}.
	 * </p>
	 */
	public CommandScope getCommands() {
		return _commands;
	}

	private void addScope(CommandScope scope) {
		_scopes.add(scope);
		scope.addListener(_scopeListener);
		update();
		if (_enclosing != null) {
			_enclosing.addScope(scope);
		}
	}

	private void removeScope(CommandScope scope) {
		if (_enclosing != null) {
			_enclosing.removeScope(scope);
		}
		scope.removeListener(_scopeListener);
		_scopes.remove(scope);
		update();
	}

	private void update() {
		Set<CommandModel> commands = new LinkedHashSet<>();
		for (CommandScope scope : _scopes) {
			for (CommandModel command : scope.getAllCommands()) {
				if (readsSelection(command)) {
					commands.add(command);
				}
			}
		}
		_commands.setCommands(List.copyOf(commands));
	}

	private boolean readsSelection(CommandModel command) {
		if (!(command instanceof ChannelCommandModel reading)) {
			return false;
		}
		for (ViewChannel selection : ChannelInputs.writeTargets(_selection)) {
			for (ViewChannel input : reading.getInputChannels()) {
				if (input == selection || ChannelInputs.isComputedFrom(input, selection)) {
					return true;
				}
			}
		}
		return false;
	}

}
