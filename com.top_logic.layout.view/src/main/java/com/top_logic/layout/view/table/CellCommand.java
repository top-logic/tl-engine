/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;

/**
 * The {@link CellCommandConfig#getOnActivate() command} the cells of a column run, instantiated once
 * for the declaration of the column.
 *
 * <p>
 * All columns of one declaration share the {@link #command()}, and with it the
 * {@link CellCommands model} a table runs it through. What a single column adds are the
 * {@link #arguments(Object) arguments} it supplies for a row.
 * </p>
 *
 * @param command
 *        The command to run.
 * @param config
 *        The configuration of the command.
 * @param names
 *        The names of the values a cell supplies, see
 *        {@link CellCommandConfig#suppliedNames(CellCommandConfig)}.
 * @param row
 *        The object the command sees as row, by the row of the table.
 * @param column
 *        The object the column stands for, {@code null} for a column standing for none.
 */
public record CellCommand(ViewCommand command, ViewCommand.Config config, List<String> names,
		Function<Object, Object> row, Object column) {

	/** Index of the name of the cell value in {@link #names()}. */
	private static final int VALUE = 0;

	/** Index of the name of the row in {@link #names()}. */
	private static final int ROW = 1;

	/** Index of the name of the column object in {@link #names()}. */
	private static final int COLUMN = 2;

	/**
	 * Instantiates the command of the given column.
	 *
	 * <p>
	 * Two values of the command with the same name - among the values its cell supplies and the inputs
	 * and parameters of the command - are reported as configuration error.
	 * </p>
	 *
	 * @param context
	 *        The context the command is instantiated in, and where problems are reported.
	 * @param config
	 *        The declaration of the column.
	 * @return The command, {@code null} for a column without one and for a command that cannot be
	 *         created. The problem is reported then.
	 */
	public static CellCommand compile(InstantiationContext context, CellCommandConfig config) {
		if (config.getOnActivate() == null) {
			return null;
		}
		List<String> names = CellCommandConfig.suppliedNames(config);
		ViewCommand command = ViewCommands.instantiate(context, config.getOnActivate(), scope(names));
		if (command == null) {
			return null;
		}
		String owner = "The '" + CellCommandConfig.ON_ACTIVATE + "' command of a column";
		if (!(config.getOnActivate() instanceof ViewCommand.Config commandConfig)) {
			context.error("The configuration of the command must extend " + ViewCommand.Config.class.getName() + ": "
				+ owner + " (at " + config.location() + ").");
			return null;
		}
		ViewCommands.checkNames(context, owner, names, commandConfig, config.location());
		return new CellCommand(command, commandConfig, names, Function.identity(), null);
	}

	private static ActionScope scope(List<String> names) {
		return ActionScope.of(names, names.get(VALUE));
	}

	/**
	 * This command for the column standing for the given object.
	 */
	public CellCommand forColumn(Object columnObject) {
		return new CellCommand(command, config, names, row, columnObject);
	}

	/**
	 * This command for a column showing an object embedded in the row of the table, which the command
	 * sees as its row.
	 *
	 * @param navigation
	 *        Finds the embedded object of a row.
	 */
	public CellCommand embedded(Function<Object, Object> navigation) {
		return new CellCommand(command, config, names, tableRow -> row.apply(navigation.apply(tableRow)), column);
	}

	/**
	 * The values the cell of the given row supplies besides its value, by their names.
	 *
	 * @param tableRow
	 *        The row of the table.
	 */
	public Map<String, Object> arguments(Object tableRow) {
		Map<String, Object> result = new HashMap<>();
		result.put(names.get(ROW), row.apply(tableRow));
		if (names.size() > COLUMN) {
			result.put(names.get(COLUMN), column);
		}
		return result;
	}

	/**
	 * Creates the model running the command in one table.
	 *
	 * @param context
	 *        The context of the table.
	 */
	public ViewCommandModel createModel(ViewContext context) {
		return ViewCommandModel.forCommand(context, command, config, scope(names));
	}

}
