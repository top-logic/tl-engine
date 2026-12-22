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
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.TLModelUtil;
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
		Collection<TLClass> candidates = candidates(session, selectedRows);
		return candidates.isEmpty() ? List.of()
			: creatableIn(parent(selectedRows), session.createTypes(candidates));
	}

	/**
	 * The concrete types computed for the parent of a new row, whether the user may create them or
	 * not; empty where the parent takes no new row.
	 */
	private Collection<TLClass> candidates(RowSetEditSession session, List<TLObject> selectedRows) {
		TLObject parent = parent(selectedRows);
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
		for (TLClass type : candidates(session, selectedRows)) {
			ResKey refusal = session.createRefusal(type);
			if (refusal != null) {
				return refusal;
			}
			TLObject container = TLFormObjectBase.editedObject(parent(selectedRows));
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
		try (TracingScope scope = TracingScope.open(null, session.overlays())) {
			_insert.insert(_inputs, parentBuffer, row);
		}
		_arrangement.childrenChanged(parentBuffer);
		return row;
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
