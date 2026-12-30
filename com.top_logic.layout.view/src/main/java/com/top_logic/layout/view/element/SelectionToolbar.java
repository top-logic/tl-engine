/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.ToolbarBuilder;
import com.top_logic.layout.view.command.ViewCommandModel;

/**
 * The commands of a list on its selected object, offered a second time in the head of the detail that
 * covers the list.
 *
 * <p>
 * The buttons work on the models of the list. The host displays a toolbar only while there is a
 * command.
 * </p>
 */
class SelectionToolbar {

	/** The placements of the commands shown, in display order. */
	private static final List<CommandPlacement> PLACEMENTS =
		List.of(CommandPlacement.TOOLBAR, CommandPlacement.BUTTON_BAR);

	private final ViewContext _context;

	private final ReactControl _host;

	private final Consumer<ReactToolbarControl> _display;

	private final CommandScope _commands = new CommandScope(List.of());

	/** Whether the toolbar showing the {@link #_commands} exists, which is so from the first one on. */
	private boolean _built;

	/**
	 * Creates a {@link SelectionToolbar} without commands.
	 *
	 * @param context
	 *        The context the buttons are created in.
	 * @param host
	 *        The control displaying the toolbar, which is disposed with it.
	 * @param display
	 *        Puts the toolbar it receives into the state of the host, {@code null} for none.
	 */
	SelectionToolbar(ViewContext context, ReactControl host, Consumer<ReactToolbarControl> display) {
		_context = context;
		_host = host;
		_display = display;
	}

	/**
	 * Offers the given commands instead of the former ones; none after the host is disposed.
	 *
	 * <p>
	 * A command that is among them several times, since a panel of the list offers it by a
	 * {@link com.top_logic.layout.view.command.CommandReference}, is offered once.
	 * </p>
	 */
	void setCommands(List<CommandModel> commands) {
		if (_host.isDisposed()) {
			return;
		}
		_commands.setCommands(distinct(commands));
		if (!_built && !_commands.getAllCommands().isEmpty()) {
			_built = true;
			ToolbarBuilder.buildLive(_context, _commands, PLACEMENTS, CommandCliqueService.getInstance(), null)
				.displayWhileFilled(_host, _display);
		}
	}

	/**
	 * The commands the toolbar shows, each {@link ViewCommandModel#getOriginal() original} once: by
	 * itself where it is shown, otherwise by its first reference.
	 */
	private static List<CommandModel> distinct(List<CommandModel> commands) {
		Map<CommandModel, CommandModel> result = new LinkedHashMap<>();
		for (CommandModel command : commands) {
			if (!PLACEMENTS.contains(command.getPlacement())) {
				continue;
			}
			CommandModel original = command instanceof ViewCommandModel model ? model.getOriginal() : command;
			if (command == original) {
				result.put(original, command);
			} else {
				result.putIfAbsent(original, command);
			}
		}
		return List.copyOf(result.values());
	}

}
