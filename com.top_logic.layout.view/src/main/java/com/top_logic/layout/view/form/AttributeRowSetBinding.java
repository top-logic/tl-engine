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

import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.TLRowObject;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.security.HiddenElements;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link RowSetBinding} anchored at a reference attribute of the form object.
 *
 * <p>
 * The row set is the reference value; committing writes the persisted row list back to the
 * reference on the editing buffer of the owner. How rows are added and removed follows the model:
 * </p>
 *
 * <ul>
 * <li>A {@link TLReference#isComposite() composition} owns its parts: adding a row creates a new
 * object of a concrete type of the reference's target type, the rows are edited with the form, and a
 * removed row is deleted (it cannot exist outside its container).</li>
 * <li>A plain reference refers to objects that exist on their own: adding a row chooses an object
 * among the options of the attribute, the rows are not edited with the form, and a removed row is
 * only unlinked and keeps existing.</li>
 * </ul>
 *
 * <p>
 * The rows of a single-valued reference are its value, if any: such a row set takes a new row only
 * while it holds none.
 * </p>
 *
 * <p>
 * The {@link TLRowObject} annotation of the reference switches off the commands of a table of the
 * rows: adding, removing, reordering and copying a row.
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

	/**
	 * {@inheritDoc}
	 *
	 * @throws TopLogicException
	 *         If the attribute of the given object is no reference: its values are no objects that
	 *         could be rows.
	 */
	@Override
	public boolean resolve(TLObject formObject) {
		if (formObject == null) {
			_part = null;
			return false;
		}
		TLObject base = baseObject(formObject);
		TLStructuredType type = base.tType();
		TLStructuredTypePart part = type.getPart(_attributeName);
		if (part != null && !(part instanceof TLReference)) {
			_part = null;
			throw new TopLogicException(I18NConstants.ERROR_ROW_ATTRIBUTE_NO_REFERENCE__ATTRIBUTE_TYPE
				.fill(_attributeName, type));
		}
		_part = part;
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
	 * A composition creates its rows, a plain reference chooses them.
	 * </p>
	 */
	@Override
	public AddMode getAddMode() {
		return isComposite() ? AddMode.CREATE : AddMode.CHOOSE;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The options of the bound reference, as the select field of the attribute offers them, see
	 * {@link AttributeOptions#optionsFor(TLObject, TLStructuredTypePart, OverlayLookup, com.top_logic.basic.col.Sink)}.
	 * </p>
	 */
	@Override
	public List<?> getChoiceOptions(TLObject owner, OverlayLookup overlays) {
		if (_part == null || owner == null || getAddMode() != AddMode.CHOOSE) {
			return List.of();
		}
		return AttributeOptions.optionsFor(owner, _part, overlays, dependency -> {
			// The options are computed anew each time they are asked for.
		});
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * For a composition, the {@link ModelAccessPolicy#concreteTypes(TLClass) concrete types} of the
	 * reference's target type: the target type itself when it is concrete, its concrete
	 * specializations when it is abstract. A plain reference creates no rows.
	 * </p>
	 */
	@Override
	public List<TLClass> getCreateTypes() {
		TLClass rowType = getRowType();
		if (rowType == null || getAddMode() != AddMode.CREATE) {
			return List.of();
		}
		return List.copyOf(ModelAccessPolicy.concreteTypes(rowType));
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The bound reference of the owner.
	 * </p>
	 */
	@Override
	public RowPlace getRowPlace(TLObject owner) {
		return owner != null && _part instanceof TLReference reference ? new RowPlace(owner, reference) : RowPlace.NONE;
	}

	@Override
	public RemoveMode getRemoveMode() {
		return isComposite() ? RemoveMode.DELETE : RemoveMode.UNLINK;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Unless the {@link TLRowObject} annotation of the bound reference switches it off with
	 * {@link TLRowObject#isCreatable()}.
	 * </p>
	 */
	@Override
	public boolean offersCreation() {
		TLRowObject annotation = rowObjectAnnotation();
		return annotation == null || annotation.isCreatable();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Unless the {@link TLRowObject} annotation of the bound reference switches it off with
	 * {@link TLRowObject#isDeletable()}.
	 * </p>
	 */
	@Override
	public boolean offersRemoval() {
		TLRowObject annotation = rowObjectAnnotation();
		return (annotation == null || annotation.isDeletable()) && RowSetBinding.super.offersRemoval();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Unless the {@link TLRowObject} annotation of the bound reference switches it off with
	 * {@link TLRowObject#isSortable()}.
	 * </p>
	 */
	@Override
	public boolean offersReorder() {
		TLRowObject annotation = rowObjectAnnotation();
		return annotation == null || annotation.isSortable();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Unless the {@link TLRowObject} annotation of the bound reference switches it off with
	 * {@link TLRowObject#isCopyable()}.
	 * </p>
	 */
	@Override
	public boolean offersCopy() {
		TLRowObject annotation = rowObjectAnnotation();
		return annotation == null || annotation.isCopyable();
	}

	/**
	 * The {@link TLRowObject} annotation of the bound reference, {@code null} for none.
	 */
	private TLRowObject rowObjectAnnotation() {
		return _part == null ? null : _part.getAnnotation(TLRowObject.class);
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
