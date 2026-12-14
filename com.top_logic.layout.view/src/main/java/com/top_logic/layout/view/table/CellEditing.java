/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.function.Predicate;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.form.AttributeChanges;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.EditLevel;
import com.top_logic.layout.view.form.RowSetOwner;

/**
 * How the cells of a table column are edited: which rows offer an edited cell at all, what holds
 * the edited value, and which control the user enters it with.
 *
 * <p>
 * This is the only thing a table asks about editing a cell, so what a column shows and where it
 * writes an edit back to are described together, by the column itself. A column that declares none
 * of this is displayed but not edited.
 * </p>
 *
 * @see ColumnSetup#editing()
 */
public interface CellEditing {

	/**
	 * Whether the cell of the given row can be edited.
	 *
	 * <p>
	 * Asked for every row of an edited table, so a column can offer the edit on some of its rows
	 * and not on others.
	 * </p>
	 *
	 * @param row
	 *        The row whose cell is displayed.
	 */
	boolean canEdit(Object row);

	/**
	 * Creates the field model holding the edited value of the given row's cell.
	 *
	 * <p>
	 * Created once per row and column and asked again whenever that cell is displayed, so the model
	 * carries the state of the edit - the value entered, whether it is valid, whether it changed
	 * anything.
	 * </p>
	 *
	 * @param row
	 *        The row whose cell is edited, for which {@link #canEdit(Object)} holds.
	 * @param owner
	 *        The owner of the row set the row belongs to: a form, or a table editing its rows
	 *        itself; {@code null} for a cell edited outside a row set.
	 * @param level
	 *        The level the row is edited in, holding the row's buffer: the level a cell editing a
	 *        composition of the row opens its own level on.
	 */
	BoundFieldModel createModel(Object row, RowSetOwner owner, EditLevel level);

	/**
	 * Creates the control the given row's cell is edited with.
	 *
	 * @param context
	 *        The React context the control is created in.
	 * @param row
	 *        The row whose cell is edited.
	 * @param model
	 *        The field model of that cell, created by {@link #createModel(Object, RowSetOwner, EditLevel)}.
	 */
	ReactControl createControl(ReactContext context, Object row, BoundFieldModel model);

	/**
	 * Lets the field model of the given row's cell follow the edit of the row, once the model takes
	 * part in it: what the cell offers may depend on other values of the row.
	 *
	 * <p>
	 * Called once per model, after {@link #createModel(Object, RowSetOwner, EditLevel)}. Whatever
	 * the model is registered with here is released when the model is
	 * {@link BoundFieldModel#dispose() disposed}. Nothing to follow by default.
	 * </p>
	 *
	 * @param row
	 *        The row whose cell is edited.
	 * @param model
	 *        The field model of that cell.
	 * @param rowChanges
	 *        The edit of the row: the changes of its values entered in its cells or written by
	 *        others.
	 */
	default void followRow(Object row, BoundFieldModel model, AttributeChanges rowChanges) {
		// Nothing to follow.
	}

	/**
	 * Adjusts the field model of the given row's cell to the rights of the user, which a commit may
	 * have changed since the model was created.
	 *
	 * <p>
	 * Called only while {@link #canEdit(Object)} holds. A cell that cannot be edited any longer
	 * loses its model. Nothing to adjust by default.
	 * </p>
	 *
	 * @param row
	 *        The row whose cell is edited.
	 * @param model
	 *        The field model of that cell.
	 */
	default void updateRights(Object row, BoundFieldModel model) {
		// What the model offers does not depend on the rights.
	}

	/**
	 * This editing, offered only on the rows the given condition accepts as well.
	 *
	 * <p>
	 * The condition only restricts: a row this editing does not {@link #canEdit(Object) offer} the
	 * edit on is not edited, whatever the condition says. Everything else about the edit stays as
	 * this editing describes it.
	 * </p>
	 *
	 * @param rows
	 *        Whether a row offers the edit, asked only for a row this editing offers it on.
	 */
	default CellEditing restrictedTo(Predicate<Object> rows) {
		return new RestrictedCellEditing(this, rows);
	}

	/**
	 * Whether every row this editing {@link #canEdit(Object) edits} requires a value, so that the
	 * heading of the column marks it as mandatory.
	 */
	default boolean required() {
		return false;
	}
}
