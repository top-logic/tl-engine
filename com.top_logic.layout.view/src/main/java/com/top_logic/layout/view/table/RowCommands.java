/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.table.RowCommandColumn.RowCommand;
import com.top_logic.table.Column;
import com.top_logic.tool.execution.ExecutableState;

/**
 * The commands a table offers on every row, with their buttons following the executability of the
 * commands.
 *
 * <p>
 * A command decides for each row when the cell of its button is built. What the decision depends on
 * may be more than the row, see {@link ViewCommandModel#followForRows(ReactControl, Runnable)}. When
 * this changes, the command decides again for the rows that have cells, and only the buttons for
 * which it decides differently are built again. The decision for all other rows is taken when their
 * cells are built.
 * </p>
 *
 * @param <R>
 *        The type of the rows.
 *
 * @see RowCommandColumn
 */
public class RowCommands<R> {

	private final Map<String, RowCommand<R>> _commands = new HashMap<>();

	private final List<Column<R, R>> _columns = new ArrayList<>();

	private final CellStates<R> _states =
		new CellStates<>((column, row) -> _commands.get(column).model().executability(row), true);

	/**
	 * Creates {@link RowCommands}.
	 *
	 * @param commands
	 *        The commands to offer, in display order.
	 */
	public RowCommands(List<? extends RowCommand<R>> commands) {
		for (int n = 0, cnt = commands.size(); n < cnt; n++) {
			RowCommand<R> command = commands.get(n);
			String name = RowCommandColumn.columnName(n);
			_commands.put(name, command);
			_columns.add(RowCommandColumn.column(name, command, row -> _states.decide(name, row)));
		}
	}

	/**
	 * The columns to append to those of the table, one per command, in display order.
	 */
	public List<Column<R, R>> columns() {
		return _columns;
	}

	/**
	 * Keeps the buttons up to date while the given control is displayed.
	 *
	 * @param display
	 *        The control displaying the table.
	 * @param table
	 *        The table with the {@link #columns()}, {@code null} while there is none.
	 * @param evaluation
	 *        Evaluates a decision about a row as it is evaluated when its cell is built.
	 */
	public void follow(ReactControl display, Supplier<? extends TableViewControl<? extends R>> table,
			Function<Supplier<ExecutableState>, ExecutableState> evaluation) {
		_states.follow(display, table, evaluation);
		for (RowCommand<R> command : _commands.values()) {
			command.model().followForRows(display, _states::onChange);
		}
	}

}
