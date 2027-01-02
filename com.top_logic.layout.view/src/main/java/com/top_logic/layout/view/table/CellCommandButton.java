/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.table.CellControlFactory;

/**
 * The button of a command in the cell of a table. It stays when the cell is updated, so that a press
 * already on its way still runs the command, see {@link CellControlFactory#update(ReactControl)}.
 *
 * @param <R>
 *        The type of the rows.
 */
final class CellCommandButton<R> extends ReactButtonControl {

	private final Object _command;

	private final RowRef<R> _row;

	private CellCommandButton(ReactContext context, Object command, RowRef<R> row, Consumer<? super R> action) {
		super(context, "", unused -> action.accept(row._value));
		_command = command;
		_row = row;
	}

	/**
	 * The content of a cell with such a button.
	 *
	 * @param command
	 *        Identifies the command the button runs.
	 * @param row
	 *        The row of the cell.
	 * @param action
	 *        Runs the command for a row.
	 * @param display
	 *        Lets the button, a new one or that of the cell, show the command for the given row.
	 */
	static <R> CellControlFactory factory(Object command, R row, Consumer<? super R> action,
			BiConsumer<? super ReactButtonControl, ? super R> display) {
		return new CellControlFactory() {
			@Override
			public ReactControl create(ReactContext context) {
				CellCommandButton<R> button = new CellCommandButton<>(context, command, new RowRef<>(row), action);
				display.accept(button, row);
				return button;
			}

			@Override
			public boolean update(ReactControl control) {
				if (!(control instanceof CellCommandButton<?> button) || button._command != command) {
					return false;
				}
				// The buttons of a command are built for the rows of its table.
				@SuppressWarnings("unchecked")
				CellCommandButton<R> own = (CellCommandButton<R>) button;
				own._row._value = row;
				display.accept(own, row);
				return true;
			}
		};
	}

	/** The row the command runs for, which may be represented by another object after an update. */
	private static final class RowRef<R> {

		R _value;

		RowRef(R value) {
			_value = value;
		}
	}

}
