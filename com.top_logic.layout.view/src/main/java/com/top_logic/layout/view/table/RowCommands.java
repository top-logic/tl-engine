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
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.view.channel.DeletedObjects;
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

	/** The states the buttons of a command were built with, by the row they belong to. */
	private final Map<String, Map<R, Shown>> _shown = new HashMap<>();

	private final Map<String, RowCommand<R>> _commands = new HashMap<>();

	private final List<Column<R, R>> _columns = new ArrayList<>();

	/**
	 * Identifies the decisions still up to date: those taken since the last change, in the current
	 * interaction.
	 */
	private int _round;

	/** Whether the commands have to decide again at the end of the interaction. */
	private boolean _outdated;

	private boolean _scheduled;

	private ReactControl _display;

	private Supplier<? extends TableViewControl<? extends R>> _table;

	private Function<Supplier<ExecutableState>, ExecutableState> _evaluation;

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
			_shown.put(name, new HashMap<>());
			_columns.add(RowCommandColumn.column(name, command, row -> decide(name, row)));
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
		_display = display;
		_table = table;
		_evaluation = evaluation;
		for (RowCommand<R> command : _commands.values()) {
			command.model().followForRows(display, this::onChange);
		}
	}

	private ExecutableState decide(String column, R row) {
		ExecutableState state = _commands.get(column).model().executability(row);
		if (_table != null) {
			_shown.get(column).put(row, new Shown(state, _round));
			schedule();
		}
		return state;
	}

	private void onChange() {
		_round++;
		_outdated = true;
		schedule();
	}

	private void schedule() {
		if (_scheduled) {
			return;
		}
		_scheduled = true;
		DeliveryScope.afterInteraction(() -> {
			_scheduled = false;
			if (_outdated) {
				_outdated = false;
				update();
			}
			_round++;
		});
	}

	private void update() {
		TableViewControl<? extends R> table = _table.get();
		if (table == null || !_display.isAttached()) {
			return;
		}
		Map<String, Map<R, Shown>> before = new HashMap<>();
		for (Map.Entry<String, Map<R, Shown>> entry : _shown.entrySet()) {
			before.put(entry.getKey(), new HashMap<>(entry.getValue()));
			// Forgets the rows that have no cells any more.
			entry.getValue().clear();
		}
		table.rebuildCells(_shown.keySet(), (row, column) -> isOutdated(before.get(column), column, row));
	}

	private boolean isOutdated(Map<R, Shown> before, String column, R row) {
		Shown shown = before.get(row);
		if (DeletedObjects.isDeleted(row)) {
			// The row vanishes with the next update of the table.
			return false;
		}
		if (shown == null) {
			return true;
		}
		if (shown.round() != _round) {
			ExecutableState state =
				_evaluation.apply(() -> _commands.get(column).model().executability(row));
			if (!state.equals(shown.state())) {
				return true;
			}
			shown = new Shown(state, _round);
		}
		_shown.get(column).put(row, shown);
		return false;
	}

	/**
	 * The state a button was built with.
	 *
	 * @param round
	 *        The {@link RowCommands#_round} the command decided in.
	 */
	private record Shown(ExecutableState state, int round) {
		// Pure data.
	}

}
