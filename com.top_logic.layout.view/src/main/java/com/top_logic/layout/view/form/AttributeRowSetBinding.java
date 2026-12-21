/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.security.HiddenElements;

/**
 * {@link RowSetBinding} anchored at a reference attribute of the form object.
 *
 * <p>
 * The row set is the reference value; adding a row creates a new object of a concrete type of the
 * reference's target type; committing writes the persisted row list back to the reference on the
 * editing buffer of the owner. The remove semantics follow the model: rows removed from a
 * {@link TLReference#isComposite() composition} reference are deleted (they cannot exist outside
 * their container), rows removed from a plain reference are only unlinked and keep existing. The
 * rows of a single-valued reference are its value, if any: such a row set takes a new row only
 * while it holds none.
 * </p>
 */
public class AttributeRowSetBinding implements RowSetBinding {

	private final String _attributeName;

	private TLStructuredTypePart _part;

	/**
	 * Creates an {@link AttributeRowSetBinding}.
	 *
	 * @param attributeName
	 *        The name of the reference attribute on the form object holding the rows.
	 */
	public AttributeRowSetBinding(String attributeName) {
		_attributeName = attributeName;
	}

	/**
	 * The name of the bound reference attribute.
	 */
	public String getAttributeName() {
		return _attributeName;
	}

	@Override
	public boolean resolve(TLObject formObject) {
		if (formObject == null) {
			_part = null;
			return false;
		}
		TLObject base = baseObject(formObject);
		TLStructuredType type = base.tType();
		_part = type.getPart(_attributeName);
		return _part != null;
	}

	/**
	 * The class the bound reference points to, {@code null} for an attribute that is no reference
	 * and for a reference to the values of an enumeration, which are no objects of a class.
	 */
	@Override
	public TLClass getRowType() {
		if (_part instanceof TLReference reference && reference.getType() instanceof TLClass rowType) {
			return rowType;
		}
		return null;
	}

	@Override
	public TLStructuredTypePart getBoundPart() {
		return _part;
	}

	/**
	 * The rows of the given object the current user may discover.
	 *
	 * <p>
	 * The rows are displayed in a table, which shows no object the user may not discover. Writing
	 * the rows back keeps the ones left out here, see {@link #updateMembership(TLObject, List)}.
	 * </p>
	 *
	 * <p>
	 * The rows of an {@link TLStructuredTypePart#isOrdered() ordered} reference stand in their stored
	 * order, those of any other reference in the
	 * {@link AttributeOptions#valueOrderFor(TLStructuredTypePart) order its values are displayed in}.
	 * So a table shows the rows in the same order whether they are edited or not.
	 * </p>
	 */
	@Override
	public List<TLObject> readRows(TLObject object) {
		if (_part == null || object == null) {
			return new ArrayList<>();
		}
		List<?> values = CompositionEditing.displayedParts(_part, object.tValue(_part));
		List<TLObject> result = new ArrayList<>(values.size());
		for (Object entry : values) {
			if (entry instanceof TLObject row) {
				result.add(row);
			}
		}
		return result;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The {@link ModelAccessPolicy#concreteTypes(TLClass) concrete types} of the reference's target
	 * type: the target type itself when it is concrete, its concrete specializations when it is
	 * abstract.
	 * </p>
	 */
	@Override
	public List<TLClass> getCreateTypes() {
		TLClass rowType = getRowType();
		return rowType == null ? List.of() : List.copyOf(ModelAccessPolicy.concreteTypes(rowType));
	}

	@Override
	public RemoveMode getRemoveMode() {
		return isComposite() ? RemoveMode.DELETE : RemoveMode.UNLINK;
	}

	/**
	 * Writes the given rows to the given owner, together with the stored rows the current user may
	 * not discover.
	 *
	 * <p>
	 * The rows the user may not discover are not {@link #readRows(TLObject) displayed}, so the user
	 * cannot have removed them: they stay at their stored positions.
	 * </p>
	 *
	 * <p>
	 * A single-valued reference gets the first of the rows, {@code null} for none.
	 * </p>
	 */
	@Override
	public void updateMembership(TLObject owner, List<TLObject> currentRows) {
		List<Object> rows = withHiddenRows(owner, currentRows);
		owner.tUpdate(_part, _part.isMultiple() ? rows : (rows.isEmpty() ? null : rows.get(0)));
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A single-valued reference takes a row only while it holds none, counting a stored row the
	 * current user may not discover.
	 * </p>
	 */
	@Override
	public boolean acceptsNewRow(TLObject owner, List<TLObject> currentRows) {
		if (_part == null || _part.isMultiple()) {
			return true;
		}
		return owner == null ? currentRows.isEmpty() : withHiddenRows(owner, currentRows).isEmpty();
	}

	@Override
	public void commit(TLObject owner, List<TLObject> persistedRows, List<TLObject> originalRows) {
		if (getRemoveMode() == RemoveMode.DELETE) {
			// Delete objects taken out of a composition (present originally, absent now).
			Set<TLObject> current = new HashSet<>(persistedRows);
			for (TLObject original : originalRows) {
				// An original may already be deleted as part of another deleted original.
				if (!current.contains(original) && original.tValid()) {
					original.tDelete();
				}
			}
		}
	}

	/**
	 * The given rows, with the rows the given owner stores but the current user may not discover
	 * inserted at their stored positions.
	 */
	private List<Object> withHiddenRows(TLObject owner, List<TLObject> rows) {
		List<?> stored = SearchExpression.asList(baseObject(owner).tValue(_part));
		Set<?> discoverable = new HashSet<>(SearchExpression.asList(SearchExpression.filterSecurity(stored)));
		return HiddenElements.keep(stored, rows, discoverable::contains);
	}

	private boolean isComposite() {
		return _part instanceof TLReference reference && reference.isComposite();
	}

	private static TLObject baseObject(TLObject object) {
		if (object instanceof TLObjectOverlay overlay) {
			return overlay.getBase();
		}
		return object;
	}

}
