/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;

import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.OverlayLookup;

/**
 * Strategy defining the row-set semantics of a table edited within a form.
 *
 * <p>
 * A binding answers the four questions that distinguish editable tables from each other: which
 * objects are the rows, how a new row comes into existence (created as one of the offered types, or
 * chosen among existing objects, see {@link #getAddMode()}), what removing a row means at commit
 * time, and what is written back when the form is saved. The
 * cell-editing mechanics (row overlays, per-cell field models, validation) are independent of the
 * binding and implemented by {@link RowSetEditSession}.
 * </p>
 *
 * <p>
 * Implementations: {@link AttributeRowSetBinding} derives everything from a reference attribute of
 * the object holding the rows (a composition creates its rows and deletes removed ones, a plain
 * reference chooses its rows among existing objects and only unlinks removed ones);
 * {@link QueryRowSetBinding} computes rows from an arbitrary query and takes its membership
 * semantics from explicit configuration.
 * </p>
 */
public interface RowSetBinding {

	/**
	 * How removing a row from the table affects the removed object when the form is saved.
	 */
	enum RemoveMode {

		/** Rows cannot be removed. */
		NONE,

		/** The removed object is only taken out of the row set; the object itself is kept. */
		UNLINK,

		/** The removed object is deleted. */
		DELETE;
	}

	/**
	 * How a new row comes into the row set.
	 */
	enum AddMode {

		/**
		 * A new row is a new object, created as one of the {@link RowSetBinding#getCreateTypes()
		 * create types}; the rows belong to the row set and are edited with it.
		 */
		CREATE,

		/**
		 * A new row is an existing object, chosen among the
		 * {@link RowSetBinding#getChoiceOptions(TLObject, OverlayLookup) choice options}; the rows
		 * are only referred to and are not edited with the row set.
		 */
		CHOOSE;
	}

	/**
	 * Re-resolves this binding against the given owner object.
	 *
	 * @param formObject
	 *        The object holding the rows (the form's current object or a row of an edited row set),
	 *        or {@code null} if there is none. Bindings that are not anchored at an object
	 *        (queries) may still resolve successfully.
	 * @return Whether the binding is available, i.e. {@link #readRows(TLObject)} can produce rows.
	 */
	boolean resolve(TLObject formObject);

	/**
	 * The type of the row objects, or {@code null} if it cannot be determined.
	 *
	 * <p>
	 * Used to resolve column labels and as the default create type.
	 * </p>
	 */
	TLClass getRowType();

	/**
	 * The attribute of the form object this binding is anchored at, or {@code null} for bindings
	 * without a bound attribute.
	 *
	 * <p>
	 * When non-{@code null}, the {@link RowSetEditSession} re-evaluates constraints on this attribute
	 * whenever the row set changes.
	 * </p>
	 */
	TLStructuredTypePart getBoundPart();

	/**
	 * The current row objects, read from the given object, in the order they are displayed in.
	 *
	 * <p>
	 * A table showing the rows may sort them by its columns. The rows of a {@link RowSetEditSession}
	 * keep this order while they are edited, an added row follows at the end.
	 * </p>
	 *
	 * @param object
	 *        The object to read from (the owner of the row set or its editing buffer), or {@code null} for
	 *        bindings without a bound attribute.
	 */
	List<TLObject> readRows(TLObject object);

	/**
	 * How a new row comes into the row set: created as a new object, or chosen among existing ones.
	 *
	 * <p>
	 * The rows of a binding that {@link AddMode#CHOOSE chooses} its rows are not edited with the
	 * row set: their cells are displayed read-only, whatever the {@link RowEditPolicy} of the table
	 * says, and removing such a row never deletes its object.
	 * </p>
	 */
	default AddMode getAddMode() {
		return AddMode.CREATE;
	}

	/**
	 * The existing objects the user may choose a new row from, for a binding that
	 * {@link AddMode#CHOOSE chooses} its rows; empty for one that creates them.
	 *
	 * <p>
	 * The options include the objects that are rows already; the caller leaves them out.
	 * </p>
	 *
	 * @param owner
	 *        The editing buffer of the object holding the rows.
	 * @param overlays
	 *        The editing buffers of the other objects of the form, by which an options expression
	 *        sees their edited values.
	 */
	default List<?> getChoiceOptions(TLObject owner, OverlayLookup overlays) {
		return List.of();
	}

	/**
	 * The concrete types a new row may be created as; empty if row creation is not offered.
	 *
	 * <p>
	 * The user chooses among them when there are several, see
	 * {@link RowSetEditSession#createTypes()}, which also leaves out the types the user may not
	 * create.
	 * </p>
	 */
	List<TLClass> getCreateTypes();

	/**
	 * Where a row added now is created.
	 *
	 * <p>
	 * A row keeps the place it was added at until it is saved, whatever the binding answers later.
	 * </p>
	 *
	 * <p>
	 * The rows of a binding with a {@link #getBoundPart() bound attribute} become part of the owner
	 * through {@link #updateMembership(TLObject, List)}. A row of any other binding is inserted into
	 * the reference of its place when it is saved.
	 * </p>
	 *
	 * @param owner
	 *        The object holding the rows (no editing buffer), {@code null} if there is none.
	 * @return {@link RowPlace#NONE} for a row created without a container, {@code null} while no row
	 *         can be created, because the object to create it in is missing.
	 */
	default RowPlace getRowPlace(TLObject owner) {
		return RowPlace.NONE;
	}

	/**
	 * The remove semantics of this binding.
	 */
	RemoveMode getRemoveMode();

	/**
	 * Whether a table of the rows offers to add a row: to create one, or to choose one where the
	 * binding {@link AddMode#CHOOSE chooses} its rows.
	 *
	 * <p>
	 * The rows are offered by default. The decision is about the commands of the table only; how
	 * a row is added where it is added is the {@link #getAddMode() add mode}.
	 * </p>
	 */
	default boolean offersCreation() {
		return true;
	}

	/**
	 * Whether a table of the rows offers to remove a row.
	 *
	 * <p>
	 * Removal is offered by default where the {@link #getRemoveMode() remove semantics} allow it at
	 * all. The decision is about the commands of the table only; what the save does with a removed
	 * row is the remove mode.
	 * </p>
	 */
	default boolean offersRemoval() {
		return getRemoveMode() != RemoveMode.NONE;
	}

	/**
	 * Whether a table of the rows offers to change their order, where the rows have an order that
	 * is stored, see {@link RowSetEditSession#offersReorder()}.
	 */
	default boolean offersReorder() {
		return true;
	}

	/**
	 * Whether a table of the rows offers to copy a row, where a row of its type may be created,
	 * see {@link RowSetEditSession#copiesRows()}.
	 */
	default boolean offersCopy() {
		return true;
	}

	/**
	 * Whether a new row may be added to the given rows.
	 *
	 * <p>
	 * A row set holds any number of rows by default. A binding whose rows are the value of a
	 * single-valued attribute takes a row only while it holds none.
	 * </p>
	 *
	 * @param owner
	 *        The editing buffer of the object holding the rows, {@code null} for bindings without a
	 *        bound attribute.
	 * @param currentRows
	 *        The current row objects of the edit session.
	 */
	default boolean acceptsNewRow(TLObject owner, List<TLObject> currentRows) {
		return true;
	}

	/**
	 * Publishes a membership change (row added or removed) of the running edit session to the
	 * editing buffer of the owner, so that constraints on the {@link #getBoundPart() bound
	 * attribute} observe the current row set.
	 *
	 * <p>
	 * Bindings without a bound attribute do nothing here; membership changes are buffered in the
	 * edit session only.
	 * </p>
	 *
	 * @param owner
	 *        The editing buffer of the object holding the rows.
	 * @param currentRows
	 *        The current row objects (row overlays and transient new objects).
	 */
	void updateMembership(TLObject owner, List<TLObject> currentRows);

	/**
	 * Commits the row set, within the transaction storing the edit session: applies the remove
	 * semantics of this binding to the objects taken out of the row set during the edit session.
	 *
	 * <p>
	 * Called when all buffers of the save are stored: an object taken out of the row set no longer
	 * holds a part that the save moves elsewhere, so deleting it keeps that part.
	 * </p>
	 *
	 * <p>
	 * The editing buffer of the owner is left as it is. It holds the rows of the edit session (see
	 * {@link #updateMembership(TLObject, List)}), which the save of the owner writes to the
	 * {@link #getBoundPart() bound attribute} as their persistent objects.
	 * </p>
	 *
	 * @param owner
	 *        The editing buffer of the object holding the rows.
	 * @param persistedRows
	 *        The current rows with overlays and transient creations replaced by their persistent
	 *        objects.
	 * @param originalRows
	 *        The persistent rows at edit-session start, without those that the save moves to another
	 *        composition.
	 */
	void commit(TLObject owner, List<TLObject> persistedRows, List<TLObject> originalRows);

}
