/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.form.RowCreation;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;

/**
 * {@link RowCreation} of a row-editing tree table: a new row is a child of the selected row, or a
 * top-level row while no row is selected.
 *
 * <p>
 * The parent of the new row is the selected row - the buffer the session edits it through - or the
 * {@link TreeRowArrangement#rootObject() object the tree is built from} while no row is selected.
 * With more than one selected row, no row is created. A function of the parent computes the type of
 * the new row: a concrete class is created directly, an abstract one stands for its concrete
 * specializations, which the user chooses from, and nothing offers no creation for the parent.
 * </p>
 *
 * <p>
 * The new row is created within the buffer of its parent, and a function of the parent and the new
 * row inserts the row where the children function of the tree finds it - typically into a
 * composition of the parent. It writes into the buffers of the session, so the insertion is an edit
 * like any other: stored with the form, discarded when the form is cancelled. The parent of a
 * top-level row is edited through {@link RowSetEditSession#editObject(TLObject)}. The tree then
 * computes the children of the parent again, so the new row is displayed under it.
 * </p>
 *
 * <p>
 * A copy of a row is created the same way, as a new child of the parent of the row: where the type
 * function offers the type of the row for that parent, see
 * {@link #copyRow(RowSetEditSession, TLObject, Object)}.
 * </p>
 *
 * <p>
 * Both functions see the values of the input channels in front of their own arguments, and run in
 * a {@link TracingScope} over the {@link RowSetEditSession#overlays() overlays} of the form, so an
 * object they navigate to is read as it is edited.
 * </p>
 */
public class ChildRowCreation implements RowCreation {

	private final ItemFunction _createType;

	private final TreeTableElement.AddChildConfig.Insert _insert;

	private final InputValues _inputs;

	private final TreeRowArrangement _arrangement;

	/**
	 * Creates a {@link ChildRowCreation}.
	 *
	 * @param createType
	 *        Computes the type of a new row from the values of the input channels and the parent: a
	 *        model class, or nothing.
	 * @param insert
	 *        Inserts the new row, taking the values of the input channels, the parent and the new
	 *        row.
	 * @param inputs
	 *        The values of the input channels the functions see, read on each call.
	 * @param arrangement
	 *        The tree the rows are arranged in.
	 */
	public ChildRowCreation(ItemFunction createType, TreeTableElement.AddChildConfig.Insert insert, InputValues inputs,
			TreeRowArrangement arrangement) {
		_createType = createType;
		_insert = insert;
		_inputs = inputs;
		_arrangement = arrangement;
	}

	/**
	 * Rows are created while the rows of the session may be changed; which ones depends on the
	 * selection.
	 */
	@Override
	public boolean offersCreation(RowSetEditSession session) {
		return session.isEditable();
	}

	@Override
	public List<TLClass> createTypes(RowSetEditSession session, List<TLObject> selectedRows) {
		TLObject parent = parent(selectedRows);
		Collection<TLClass> candidates = candidates(session, parent);
		return candidates.isEmpty() ? List.of() : creatableIn(parent, session.createTypes(candidates));
	}

	/**
	 * The concrete types computed for the given parent of a new row, whether the user may create
	 * them or not; empty where the parent takes no new row: for no parent, a parent that was
	 * deleted or is removed in the session, or while the rows of the session may not be changed.
	 */
	private Collection<TLClass> candidates(RowSetEditSession session, TLObject parent) {
		if (parent == null || !parent.tValid() || !session.isEditable() || session.isRemoved(parent)) {
			return List.of();
		}
		Object result;
		try (TracingScope scope = TracingScope.open(null, session.overlays())) {
			// A denied read offers no types to create, see InputScript.valueOrNone(...).
			result = InputScript.valueOrNone(() -> _createType.apply(_inputs, parent));
		}
		if (result == null) {
			return List.of();
		}
		if (!(result instanceof TLClass type)) {
			throw new IllegalStateException("The '" + TreeTableElement.AddChildConfig.CREATE_TYPE
				+ "' of an <" + TreeTableElement.Config.ADD_CHILD + "> must compute a model class, got: " + result);
		}
		return ModelAccessPolicy.concreteTypes(type);
	}

	/**
	 * The ones of the given types that may be created in the given parent.
	 *
	 * <p>
	 * Only the insertion decides which composition holds the new row. The save checks the creation in
	 * that composition, so a type is left out when no composition of the parent that could hold it
	 * takes a new object of it. A type that no composition of the parent holds is inserted
	 * elsewhere, and a parent that is not stored yet refuses nothing.
	 * </p>
	 */
	private static List<TLClass> creatableIn(TLObject parent, List<TLClass> types) {
		TLObject container = TLFormObjectBase.editedObject(parent);
		if (types.isEmpty() || container.tTransient()) {
			return types;
		}
		Set<TLClass> held = new HashSet<>();
		Set<TLClass> creatable = new HashSet<>();
		for (TLReference composition : compositions(container)) {
			List<TLClass> holdable = types.stream().filter(type -> holds(composition, type)).toList();
			held.addAll(holdable);
			creatable.addAll(ModelAccessPolicy.creatableTypes(container, composition, holdable, null));
		}
		return types.stream().filter(type -> creatable.contains(type) || !held.contains(type)).toList();
	}

	/**
	 * The first refusal of a type computed for the parent: of creating the type at all, or in a
	 * composition of the parent that could hold it.
	 */
	@Override
	public ResKey createRefusal(RowSetEditSession session, List<TLObject> selectedRows) {
		TLObject parent = parent(selectedRows);
		for (TLClass type : candidates(session, parent)) {
			ResKey refusal = session.createRefusal(type);
			if (refusal != null) {
				return refusal;
			}
			TLObject container = TLFormObjectBase.editedObject(parent);
			if (container.tTransient()) {
				continue;
			}
			for (TLReference composition : compositions(container)) {
				if (!holds(composition, type)) {
					continue;
				}
				ExecutableState state = ModelAccessPolicy.createIn(container, composition, type, null);
				if (!state.isExecutable()) {
					return state.isHidden() ? ModelAccessPolicy.deniedReason(SimpleBoundCommandGroup.CREATE)
						: state.getI18NReasonKey();
				}
			}
		}
		return null;
	}

	private static List<TLReference> compositions(TLObject container) {
		List<TLReference> result = new ArrayList<>();
		for (TLStructuredTypePart part : container.tType().getAllParts()) {
			if (part instanceof TLReference reference && reference.isComposite() && !reference.isDerived()) {
				result.add(reference);
			}
		}
		return result;
	}

	private static boolean holds(TLReference composition, TLClass type) {
		return TLModelUtil.isCompatibleType(composition.getType(), type);
	}

	@Override
	public TLObject addRow(RowSetEditSession session, TLClass type, List<TLObject> selectedRows) {
		TLObject parent = parent(selectedRows);
		if (parent == null) {
			return null;
		}
		TLObject parentBuffer = selectedRows.isEmpty() ? session.editObject(parent) : parent;
		if (parentBuffer == null) {
			return null;
		}
		TLObject row = session.addRow(type, parentBuffer, null);
		if (row == null) {
			return null;
		}
		insert(session, parentBuffer, row);
		_arrangement.childrenChanged(parentBuffer);
		return row;
	}

	/**
	 * Inserts the given new row below the given parent with the configured insert function. A row that
	 * could not be saved there is taken out of the session again.
	 *
	 * @throws TopLogicException
	 *         If the row cannot be saved there, see {@link RowSetEditSession#checkInsertion(TLObject)}.
	 */
	private void insert(RowSetEditSession session, TLObject parentBuffer, TLObject row) {
		try (TracingScope scope = TracingScope.open(null, session.overlays())) {
			_insert.insert(_inputs, parentBuffer, row);
		}
		try {
			session.checkInsertion(row);
		} catch (TopLogicException ex) {
			session.removeRow(row);
			session.releaseNewRow(row);
			throw ex;
		}
	}

	/**
	 * Rows are copied while the rows of the session may be copied; which ones depends on their
	 * parents, see {@link #offersCopy(RowSetEditSession, TLObject, Object)}.
	 */
	@Override
	public boolean offersCopy(RowSetEditSession session) {
		return session.copiesRows();
	}

	/**
	 * A row is copied where its parent may get a new child of the type of the row, by the rule
	 * {@link #createTypes(RowSetEditSession, List)} offers the types of a new child of a selected
	 * parent: the access rights and the approval rules of the parent must allow the creation.
	 */
	@Override
	public boolean offersCopy(RowSetEditSession session, TLObject row, Object rowKey) {
		return session.offersCopy(row, copyTypes(session, row, copyParent(session, rowKey)));
	}

	/**
	 * The copy is a sibling of the given row: it is created within the parent of the row and
	 * inserted below it by the insert function, as a new child of the parent is.
	 *
	 * <p>
	 * Where the insert function puts the copy into an {@link TLStructuredTypePart#isOrdered()
	 * ordered} composition of the parent that holds the row as well, the copy is moved to directly
	 * after the row. The parts of the row are copied with it (see
	 * {@link RowSetEditSession#copyRow(TLObject)}): a child whose node the children function finds
	 * in a composition of the row is copied as a part, and the copy shows the copied child; a child
	 * found through another reference is not copied, and the copy refers to the same child.
	 * </p>
	 */
	@Override
	public TLObject copyRow(RowSetEditSession session, TLObject row, Object rowKey) {
		Object parent = copyParent(session, rowKey);
		Collection<TLClass> candidates = copyTypes(session, row, parent);
		if (candidates.isEmpty()) {
			return null;
		}
		TLObject parentBuffer = parent == _arrangement.rootObject() && parent instanceof TLObject root
			? session.editObject(root) : parent instanceof TLObject parentRow ? parentRow : null;
		if (parentBuffer == null) {
			return null;
		}
		TLObject copy = session.copyRow(row, parentBuffer, candidates);
		if (copy == null) {
			return null;
		}
		insert(session, parentBuffer, copy);
		placeAfter(parentBuffer, row, copy);
		_arrangement.childrenChanged(parentBuffer);
		return copy;
	}

	/**
	 * The type of the given row, if the given parent may get a new child of it; empty otherwise,
	 * and for a row whose object is deleted.
	 */
	private List<TLClass> copyTypes(RowSetEditSession session, TLObject row, Object parent) {
		if (!(parent instanceof TLObject container) || !row.tValid() || !(row.tType() instanceof TLClass type)
			|| !candidates(session, container).contains(type)) {
			return List.of();
		}
		return creatableIn(container, List.of(type));
	}

	/**
	 * The parent a new child gets in place of the given row: the row of the parent node, the object
	 * the tree is built from for a top-level row - the same parent the add command creates a new
	 * child in, with the parent selected or, for a top-level row, without a selection;
	 * {@code null} if the row has no node or its parent is no row of the session.
	 */
	private Object copyParent(RowSetEditSession session, Object rowKey) {
		Object parent = _arrangement.parentObject(rowKey);
		if (parent == null || parent == _arrangement.rootObject() || !(parent instanceof TLObject parentObject)) {
			return parent;
		}
		// The row the session edits the parent through; none, if the parent node is no row.
		return session.findRow(parentObject);
	}

	/**
	 * Moves the given copy to directly after the given row in an ordered composition of the
	 * parent that holds both.
	 */
	private static void placeAfter(TLObject parentBuffer, TLObject row, TLObject copy) {
		TLObject rowObject = baseOf(row);
		TLObject copyObject = baseOf(copy);
		for (TLStructuredTypePart part : parentBuffer.tType().getAllParts()) {
			if (!(part instanceof TLReference reference) || !reference.isComposite() || !reference.isMultiple()
				|| !reference.isOrdered()) {
				continue;
			}
			if (!(parentBuffer.tValue(part) instanceof List<?> value)) {
				continue;
			}
			int copyIndex = indexOf(value, copy, copyObject);
			int rowIndex = indexOf(value, row, rowObject);
			if (copyIndex < 0 || rowIndex < 0) {
				continue;
			}
			List<Object> reordered = new ArrayList<>(value);
			Object moved = reordered.remove(copyIndex);
			reordered.add(reordered.indexOf(value.get(rowIndex)) + 1, moved);
			parentBuffer.tUpdate(part, reordered);
			return;
		}
	}

	private static TLObject baseOf(TLObject row) {
		return row instanceof TLObjectOverlay overlay ? overlay.getBase() : row;
	}

	/**
	 * The position of the first element of the given list that is one of the given objects, the
	 * buffer of a row or the object it edits; {@code -1} if there is none.
	 */
	private static int indexOf(List<?> list, Object object, Object other) {
		for (int n = 0, cnt = list.size(); n < cnt; n++) {
			Object element = list.get(n);
			if (element == object || element == other) {
				return n;
			}
		}
		return -1;
	}

	/**
	 * The parent of a new row for the given selection: the selected row, the object the tree is
	 * built from without a selection, {@code null} for several selected rows or a tree built from
	 * no model object.
	 */
	private TLObject parent(List<TLObject> selectedRows) {
		switch (selectedRows.size()) {
			case 0:
				return _arrangement.rootObject() instanceof TLObject root ? root : null;
			case 1:
				return selectedRows.get(0);
			default:
				return null;
		}
	}

}
