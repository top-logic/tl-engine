/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link com.top_logic.layout.form.model.FieldModel} for a composition reference as a whole.
 *
 * <p>
 * Value is the current list of composed objects (row overlays + transient new objects) stored in
 * the main overlay. Reference-level constraints (min/max count) apply here.
 * </p>
 *
 * <p>
 * Dirty tracking checks both the list membership (added/removed objects) and whether any row
 * overlay is {@link EditLevel#isModified(Object) modified} (attribute changes within composed
 * objects and within their own compositions).
 * </p>
 */
public class CompositionFieldModel extends AbstractFieldModel {

	// Note: AbstractFieldModel tracks _defaultValue and _value internally.
	// We use _value (via getValue/setValue) as the current list and _defaultValue as the
	// original list for dirty tracking. We override isDirty() to also check row overlays.
	// No separate _currentList field to avoid state duplication.

	/**
	 * The original list: the instance set as default value, kept to append rows to it, see
	 * {@link #addOriginalRows(List)}. It is not handed out.
	 */
	private final List<TLObject> _originalList;

	private final List<TLObjectOverlay> _rowOverlays = new ArrayList<>();

	/** The attribute holding the rows, {@code null} if they are not the value of an attribute. */
	private final TLStructuredTypePart _part;

	/**
	 * Creates a new {@link CompositionFieldModel} with the given initial list.
	 *
	 * @param initialList
	 *        The initial list of composed objects; used as default value for dirty tracking.
	 * @param part
	 *        The attribute holding the objects, which decides whether their order matters.
	 *        {@code null} if they are not the value of an attribute.
	 */
	public CompositionFieldModel(List<TLObject> initialList, TLStructuredTypePart part) {
		super(new ArrayList<>(initialList));
		_part = part;
		// Decouple the dirty-tracking snapshot from the current list: the inherited constructor
		// stores one and the same instance for both, which would make membership changes
		// undetectable if the current list ever got mutated in place.
		_originalList = new ArrayList<>(initialList);
		setDefaultValue(_originalList);
	}

	@Override
	public Object getValue() {
		return getCachedValue(); // Returns the internally stored list
	}

	@Override
	public void setValue(Object value) {
		Object oldValue = getCachedValue();
		setValueInternal(value);
		fireValueChanged(oldValue, value);
	}

	/**
	 * Compares the lists as values of the attribute holding them, see
	 * {@link TLObjectOverlay#isChange(TLStructuredTypePart, Object, Object)}.
	 */
	@Override
	protected boolean isSameValue(Object value, Object defaultValue) {
		return !TLObjectOverlay.isChange(_part, value, defaultValue);
	}

	/**
	 * Registers a row overlay for dirty tracking.
	 */
	public void addRowOverlay(TLObjectOverlay overlay) {
		_rowOverlays.add(overlay);
	}

	/**
	 * Adds rows the list held from the start: appends them to the original list and to the current
	 * list.
	 *
	 * <p>
	 * The rows are no change of the membership of the list: the {@link #isDirty() dirty state}
	 * stays as it is, and no value change is announced. The rows are registered for dirty tracking
	 * by {@link #addRowOverlay(TLObjectOverlay)}.
	 * </p>
	 *
	 * @param rows
	 *        The buffers of the rows.
	 */
	public void addOriginalRows(List<? extends TLObject> rows) {
		if (rows.isEmpty()) {
			return;
		}
		_originalList.addAll(rows);
		// A new list instance: a list handed out by getCurrentList() keeps its content.
		List<TLObject> current = new ArrayList<>(getCurrentList());
		current.addAll(rows);
		setValueInternal(current);
	}

	/**
	 * Takes rows whose objects do not exist any more out of the original list and of the current
	 * list, the counterpart of {@link #addOriginalRows(List)}.
	 *
	 * <p>
	 * The user did not remove the rows, so this is no change of the membership of the list and is
	 * not announced.
	 * </p>
	 *
	 * @param rows
	 *        The buffers of the rows.
	 */
	void dropRows(Collection<? extends TLObject> rows) {
		_originalList.removeIf(row -> containsRow(rows, row));
		// A new list instance: a list handed out by getCurrentList() keeps its content.
		List<TLObject> current = new ArrayList<>(getCurrentList());
		current.removeIf(row -> containsRow(rows, row));
		setValueInternal(current);
	}

	/** Whether the given buffer is one of the given rows, which are equal to the objects they edit. */
	private static boolean containsRow(Collection<? extends TLObject> rows, TLObject buffer) {
		return rows.stream().anyMatch(row -> row == buffer);
	}

	/**
	 * Replaces the rows the list held from the start, and the current list, with the given rows.
	 *
	 * <p>
	 * The rows are no change of the membership of the list: afterwards the list is not
	 * {@link #isDirty() dirty} by its membership, and no value change is announced. Rows new in
	 * the list are registered for dirty tracking by {@link #addRowOverlay(TLObjectOverlay)}.
	 * </p>
	 *
	 * @param rows
	 *        The buffers of the rows.
	 */
	public void resetOriginalRows(List<? extends TLObject> rows) {
		_originalList.clear();
		_originalList.addAll(rows);
		setValueInternal(new ArrayList<>(rows));
	}

	/**
	 * The rows the list is compared with to find out whether it {@link #isDirty() changed}.
	 */
	List<TLObject> getOriginalList() {
		return new ArrayList<>(_originalList);
	}

	/**
	 * Removes a row overlay from dirty tracking.
	 */
	public void removeRowOverlay(TLObjectOverlay overlay) {
		_rowOverlays.remove(overlay);
	}

	@Override
	public boolean isDirty() {
		// Check list membership changes (compared as values of the attribute).
		if (super.isDirty()) {
			return true;
		}
		// Check row overlay changes, including the changes within the compositions of the rows.
		for (TLObjectOverlay overlay : _rowOverlays) {
			if (EditLevel.isModified(overlay)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The current transient list (typed accessor).
	 */
	@SuppressWarnings("unchecked")
	public List<TLObject> getCurrentList() {
		return (List<TLObject>) getCachedValue();
	}

}
