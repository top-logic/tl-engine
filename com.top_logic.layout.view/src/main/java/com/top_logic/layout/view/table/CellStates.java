/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.tool.execution.ExecutableState;

/**
 * The executability the command buttons in the cells of a table were built with.
 *
 * <p>
 * A command decides for each cell when its button is built. When something else the decision depends
 * on {@link #onChange() changes}, the commands decide again for the cells the table has built, and
 * only the cells with another decision are brought up to date. The decision for all other cells is taken
 * when they are built.
 * </p>
 *
 * @param <R>
 *        The type of the rows.
 *
 * @see RowCommands
 * @see CellCommands
 */
class CellStates<R> {

	/** The states the buttons were built with, by their column and row. */
	private final Map<String, Map<R, Shown>> _shown = new HashMap<>();

	private final BiFunction<String, R, ExecutableState> _executability;

	private final boolean _unknownOutdated;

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
	 * Creates {@link CellStates}.
	 *
	 * @param executability
	 *        Decides for the cell in the column of the given name and the given row.
	 * @param unknownOutdated
	 *        Whether a cell no decision was taken for is built again.
	 */
	CellStates(BiFunction<String, R, ExecutableState> executability, boolean unknownOutdated) {
		_executability = executability;
		_unknownOutdated = unknownOutdated;
	}

	/**
	 * Builds outdated cells again while the given control is displayed.
	 *
	 * @param display
	 *        The control displaying the table.
	 * @param table
	 *        The table with the cells, {@code null} while there is none.
	 * @param evaluation
	 *        Evaluates a decision about a cell as it is evaluated when the cell is built.
	 */
	void follow(ReactControl display, Supplier<? extends TableViewControl<? extends R>> table,
			Function<Supplier<ExecutableState>, ExecutableState> evaluation) {
		_display = display;
		_table = table;
		_evaluation = evaluation;
	}

	/**
	 * The decision for a cell that is being built.
	 */
	ExecutableState decide(String column, R row) {
		ExecutableState state = _executability.apply(column, row);
		// Also before the table is followed: it builds its first cells when it is created.
		_shown.computeIfAbsent(column, unused -> new HashMap<>()).put(row, new Shown(state, _round));
		schedule();
		return state;
	}

	/**
	 * Lets the commands decide again at the end of the interaction.
	 */
	void onChange() {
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
			return _unknownOutdated;
		}
		if (shown.round() != _round) {
			ExecutableState state = _evaluation.apply(() -> _executability.apply(column, row));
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
	 *        The {@link CellStates#_round} the command decided in.
	 */
	private record Shown(ExecutableState state, int round) {
		// Pure data.
	}

}
