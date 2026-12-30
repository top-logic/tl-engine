/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;
import java.util.function.BiConsumer;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.table.Row;

/**
 * How the {@link RowSetTableControl#getAddRowCommand() add command} of a row-editing table creates
 * a row: which types it offers, and where the new row goes; and how a copy of a row is created,
 * which goes where a new row of its type goes.
 *
 * <p>
 * The rows of a flat table are created as the {@link RowSetBinding} says, see {@link #BINDING}. A
 * table whose new row depends on the selected rows - the child of the selected row in a tree -
 * creates them otherwise.
 * </p>
 */
public interface RowCreation {

	/**
	 * Offers the {@link RowSetEditSession#createTypes() create types} of the session and adds a
	 * row of the chosen type to the row set, independent of the selection.
	 */
	RowCreation BINDING = initializing((session, row) -> {
		// The new row starts with the defaults of its type.
	});

	/**
	 * Creates rows as {@link #BINDING} does and sets initial values of an added row.
	 *
	 * <p>
	 * A copied row keeps the values of the row it is copied from, the initializer is not called for
	 * it.
	 * </p>
	 *
	 * @param initializer
	 *        Called with the session and the new object of the row, before the row is part of the
	 *        session: what it writes are values of the new object, no input of the user. When it fails,
	 *        no row is added.
	 */
	static RowCreation initializing(BiConsumer<RowSetEditSession, TLObject> initializer) {
		return new RowCreation() {
			@Override
			public boolean offersCreation(RowSetEditSession session) {
				return !session.createTypes().isEmpty();
			}

			@Override
			public List<TLClass> createTypes(RowSetEditSession session, List<TLObject> selectedRows) {
				return session.createTypes();
			}

			@Override
			public TLObject addRow(RowSetEditSession session, TLClass type, List<TLObject> selectedRows) {
				return session.addRow(type, row -> initializer.accept(session, row));
			}

			@Override
			public boolean offersCopy(RowSetEditSession session) {
				return session.offersCopy();
			}

			@Override
			public boolean offersCopy(RowSetEditSession session, TLObject row, Object rowKey) {
				return session.offersCopy(row);
			}

			@Override
			public TLObject copyRow(RowSetEditSession session, TLObject row, Object rowKey) {
				return session.copyRow(row);
			}
		};
	}

	/**
	 * Whether the table offers to create rows at all while the given session runs: whether the add
	 * command is displayed.
	 *
	 * @param session
	 *        The running edit session.
	 */
	boolean offersCreation(RowSetEditSession session);

	/**
	 * The types the user may choose from for a new row, for the given selection.
	 *
	 * @param session
	 *        The running edit session.
	 * @param selectedRows
	 *        The selected rows, the row objects the session edits.
	 * @return The concrete types offered, sorted for display; empty where no row can be created for
	 *         the selection, so that the add command is not executable.
	 */
	List<TLClass> createTypes(RowSetEditSession session, List<TLObject> selectedRows);

	/**
	 * Why {@link #createTypes(RowSetEditSession, List) no type} is offered for the given selection: the
	 * refusal of the access rights or of an approval rule, or what the selection lacks.
	 *
	 * @return The reason the disabled add command gives; {@code null} if there is no particular one, the
	 *         command then says that no row can be added.
	 */
	default ResKey createRefusal(RowSetEditSession session, List<TLObject> selectedRows) {
		return null;
	}

	/**
	 * Adds a new row of the given type for the given selection.
	 *
	 * @param session
	 *        The running edit session.
	 * @param type
	 *        One of the {@link #createTypes(RowSetEditSession, List) types offered} for the
	 *        selection.
	 * @param selectedRows
	 *        The selected rows, the row objects the session edits.
	 * @return The new row, the buffer the session edits it through; {@code null} if none was
	 *         created.
	 */
	TLObject addRow(RowSetEditSession session, TLClass type, List<TLObject> selectedRows);

	/**
	 * Whether the table offers to copy rows at all while the given session runs: whether the copy
	 * command of the rows is displayed.
	 *
	 * @param session
	 *        The running edit session.
	 */
	boolean offersCopy(RowSetEditSession session);

	/**
	 * Whether the given row can be copied now: a new row of its type may be added where its copy
	 * goes, by the rule the {@link #createTypes(RowSetEditSession, List) types offered} for a new
	 * row there follow.
	 *
	 * @param session
	 *        The running edit session.
	 * @param row
	 *        The row object to copy, a row the session edits.
	 * @param rowKey
	 *        The {@link Row#key() key} of the row the user copies: one of several rows displaying the
	 *        same row object.
	 */
	boolean offersCopy(RowSetEditSession session, TLObject row, Object rowKey);

	/**
	 * Adds a copy of the given row, created and placed as a new row of its type goes where the row
	 * stands, see {@link RowSetEditSession#copyRow(TLObject)}.
	 *
	 * @param session
	 *        The running edit session.
	 * @param row
	 *        The row object to copy, a row the session edits.
	 * @param rowKey
	 *        The {@link Row#key() key} of the row the user copies: one of several rows displaying the
	 *        same row object.
	 * @return The copy, the buffer the session edits it through; {@code null} if the row is not
	 *         {@link #offersCopy(RowSetEditSession, TLObject, Object) copied}.
	 */
	TLObject copyRow(RowSetEditSession session, TLObject row, Object rowKey);

}
