/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.model.TLObject;

/**
 * A field model holding no value of its own: it reads the value from the object it is bound to and
 * writes an edited value back there.
 *
 * <p>
 * Where that value lives is what a subclass says - an attribute of the edited object, a value
 * computed from it. Because the object is where the value lives, it can be changed by something
 * else than this field, which {@link #refreshFromObject()} makes the field show.
 * </p>
 *
 * <p>
 * A value the user has entered is written to the bound object as well. When the bound object stands
 * for another one, which receives a change stored by someone else, {@link #followObject()} makes a
 * field the user has left alone show the stored value, while a field holding the user's entry keeps
 * it.
 * </p>
 *
 * <p>
 * A bound object that is deleted (a {@link TLObject} that is no longer {@link TLObject#tValid()
 * valid}) is not accessed any more: the field keeps showing the value it last showed until it is
 * bound to another object or removed from the display.
 * </p>
 */
public abstract class BoundFieldModel extends AbstractFieldModel {

	private final List<Runnable> _disposeActions = new ArrayList<>();

	private final List<Runnable> _visibilityListeners = new ArrayList<>();

	private final List<Runnable> _droppedEditListeners = new ArrayList<>();

	private boolean _visible = true;

	/** See {@link #isEditDropped()}. */
	private boolean _editDropped;

	/**
	 * Whether the value change currently reported to the listeners makes the field show a stored
	 * value, see {@link #fireStoredValue(Object, Object)}.
	 */
	private boolean _takingOverStoredValue;

	/**
	 * Creates a {@link BoundFieldModel} showing the given value.
	 *
	 * @param initialValue
	 *        The value the bound object holds when the field is created, which is the value the
	 *        field is dirty against.
	 */
	protected BoundFieldModel(Object initialValue) {
		super(initialValue);
	}

	/**
	 * The object this field reads its value from and writes an edited value to.
	 */
	public abstract Object getObject();

	/**
	 * Whether the bound object is deleted.
	 *
	 * <p>
	 * Only a {@link TLObject} can be deleted. A deleted object can neither be read nor written: an
	 * access fails.
	 * </p>
	 */
	protected final boolean isObjectDeleted() {
		return getObject() instanceof TLObject object && !object.tValid();
	}

	/**
	 * The value the bound object currently holds.
	 *
	 * <p>
	 * When the bound object is {@link #isObjectDeleted() deleted}, this is the value the field last
	 * showed: a control redrawing itself between the deletion and the removal of the field from the
	 * display keeps its content instead of failing.
	 * </p>
	 */
	@Override
	public Object getValue() {
		if (isObjectDeleted()) {
			return getCachedValue();
		}
		return readValue();
	}

	/**
	 * Writes the {@link #normalize(Object) canonical form} of the given value to the bound object
	 * and fires a value change.
	 *
	 * <p>
	 * When the bound object is {@link #isObjectDeleted() deleted}, the edit is dropped: there is no
	 * object left to hold it, so neither the object nor the value of the field changes. The
	 * {@link #addDroppedEditListener(Runnable) dropped-edit listeners} learn about it.
	 * </p>
	 */
	@Override
	public void setValue(Object value) {
		if (isObjectDeleted()) {
			dropEdit(value);
			return;
		}
		Object newValue = normalize(value);
		Object oldValue = getValue();
		if (Objects.equals(oldValue, newValue)) {
			fireIfRewritten(value, newValue);
			return;
		}
		writeValue(newValue);
		setValueInternal(newValue);
		fireValueChanged(oldValue, newValue);
	}

	/**
	 * Drops an edit of a field whose bound object is {@link #isObjectDeleted() deleted}, and tells
	 * the {@link #addDroppedEditListener(Runnable) listeners}. A value the field shows already is no
	 * edit.
	 *
	 * @param value
	 *        The value that would have been written.
	 */
	protected final void dropEdit(Object value) {
		if (Objects.equals(getCachedValue(), value)) {
			return;
		}
		_editDropped = true;
		for (Runnable listener : new ArrayList<>(_droppedEditListeners)) {
			listener.run();
		}
	}

	/**
	 * Whether an edit was dropped, because the bound object is deleted.
	 */
	public final boolean isEditDropped() {
		return _editDropped;
	}

	/**
	 * Registers an action to run when an edit is {@link #isEditDropped() dropped}: the user entered
	 * something that no {@link com.top_logic.layout.form.model.FieldModelListener} learns about.
	 */
	public void addDroppedEditListener(Runnable listener) {
		_droppedEditListeners.add(listener);
	}

	/**
	 * Removes an action added by {@link #addDroppedEditListener(Runnable)}.
	 */
	public void removeDroppedEditListener(Runnable listener) {
		_droppedEditListeners.remove(listener);
	}

	/**
	 * Re-reads the value from the bound object and fires a value change when it differs from the
	 * value the field last showed.
	 *
	 * <p>
	 * Call this after something else has changed the object - a detail dialog applying its overlay
	 * onto a row overlay, for instance - so that the field shows what the object now holds.
	 * </p>
	 *
	 * <p>
	 * A {@link #isObjectDeleted() deleted} object holds nothing to be shown: the field keeps its
	 * value and fires no change.
	 * </p>
	 *
	 * <p>
	 * The change counts as part of the edit, unless the object {@link #holdsStoredValue() holds a
	 * stored value}, see {@link #revealUnlessStoredValue()}.
	 * </p>
	 */
	public final void refreshFromObject() {
		if (isObjectDeleted()) {
			return;
		}
		Object cachedValue = getCachedValue();
		Object liveValue = readValue();
		if (!Objects.equals(cachedValue, liveValue)) {
			setValueInternal(liveValue);
			if (holdsStoredValue()) {
				fireStoredValue(cachedValue, liveValue);
			} else {
				fireValueChanged(cachedValue, liveValue);
			}
		}
	}

	/**
	 * Makes the field show what the bound object holds now, unless the user has changed the field.
	 *
	 * <p>
	 * Call this after a change was stored to the object the bound object stands for, e.g. by a
	 * command run while a form edits that object. A field the user has changed, whether to a
	 * value or to an input that was {@link #getInputError() rejected}, keeps what the user entered.
	 * Any other field takes the object's value both as its displayed value and as the value it is
	 * dirty against, so that it stays unchanged and shows the stored value. A field whose bound
	 * object is {@link #isObjectDeleted() deleted} is left as it is.
	 * </p>
	 *
	 * <p>
	 * A field that was changed and changed back holds the value it started with and is therefore
	 * left alone by the user as well: the value it wrote back is dropped by
	 * {@link #discardWrittenValue()}, so that the stored value shows through.
	 * </p>
	 */
	public final void followObject() {
		if (isObjectDeleted() || isDirty()) {
			return;
		}
		Object shownValue = getCachedValue();
		if (Objects.equals(readValue(), shownValue)) {
			discardWrittenValue();
		}
		Object liveValue = readValue();
		setDefaultValue(liveValue);
		if (!Objects.equals(shownValue, liveValue)) {
			setValueInternal(liveValue);
			fireStoredValue(shownValue, liveValue);
		}
	}

	/**
	 * Whether the value the bound object holds is the one stored in the object it stands for, not
	 * one entered or computed while the bound object was edited.
	 *
	 * <p>
	 * Not the case by default, when nothing is known about the origin of the value.
	 * </p>
	 */
	protected boolean holdsStoredValue() {
		return false;
	}

	/**
	 * Tells the listeners about a change that makes the field show a stored value, which does not
	 * {@link #revealUnlessStoredValue() reveal} the errors of the field.
	 *
	 * @see #fireValueChanged(Object, Object)
	 */
	protected final void fireStoredValue(Object oldValue, Object newValue) {
		reportValueChange(true, oldValue, newValue);
	}

	@Override
	protected void fireValueChanged(Object oldValue, Object newValue) {
		reportValueChange(false, oldValue, newValue);
	}

	/**
	 * Tells the listeners about a change. A listener may change the field again, which is a report
	 * of its own.
	 */
	private void reportValueChange(boolean storedValue, Object oldValue, Object newValue) {
		boolean before = _takingOverStoredValue;
		_takingOverStoredValue = storedValue;
		try {
			super.fireValueChanged(oldValue, newValue);
		} finally {
			_takingOverStoredValue = before;
		}
	}

	/**
	 * Makes the validation errors of the field {@link #setRevealed(boolean) visible} in reaction to
	 * a change of its value, unless the field merely takes over a stored value.
	 *
	 * <p>
	 * To be called by a listener of the field from within
	 * {@link com.top_logic.layout.form.model.FieldModelListener#onValueChanged}. Every change made
	 * within the edit reveals the errors: an input of the user, a confirmed dialog, or a value
	 * written in reaction to another input. A stored value says nothing about whether the user has
	 * edited the field, so it neither reveals nor hides the errors.
	 * </p>
	 */
	public final void revealUnlessStoredValue() {
		if (!_takingOverStoredValue) {
			setRevealed(true);
		}
	}

	/**
	 * Drops a value this field wrote to the bound object that does not differ from what the field
	 * started with, so that {@link #readValue()} delivers the value of the object the bound object
	 * stands for.
	 *
	 * <p>
	 * Nothing to do for a field whose bound object holds its values itself, which is the default.
	 * </p>
	 */
	protected void discardWrittenValue() {
		// The bound object holds the value itself.
	}

	/**
	 * Whether the value is shown at all.
	 *
	 * <p>
	 * A field that is not shown keeps its value, but the controls displaying it show nothing.
	 * </p>
	 */
	public boolean isVisible() {
		return _visible;
	}

	/**
	 * Sets whether the value is {@link #isVisible() shown} and tells the
	 * {@link #addVisibilityListener(Runnable) visibility listeners} if that changes.
	 */
	public void setVisible(boolean visible) {
		if (_visible == visible) {
			return;
		}
		_visible = visible;
		for (Runnable listener : new ArrayList<>(_visibilityListeners)) {
			listener.run();
		}
	}

	/**
	 * Registers an action to run when the field is {@link #setVisible(boolean) shown or hidden}.
	 */
	public void addVisibilityListener(Runnable listener) {
		_visibilityListeners.add(listener);
	}

	/**
	 * Removes an action added by {@link #addVisibilityListener(Runnable)}.
	 */
	public void removeVisibilityListener(Runnable listener) {
		_visibilityListeners.remove(listener);
	}

	/**
	 * Runs the given action when the field is {@link #dispose() disposed}.
	 */
	public void addDisposeAction(Runnable action) {
		_disposeActions.add(action);
	}

	/**
	 * Removes an action added by {@link #addDisposeAction(Runnable)}.
	 */
	public void removeDisposeAction(Runnable action) {
		_disposeActions.remove(action);
	}

	/**
	 * Releases what this field holds beyond its display, when the edit it belongs to ends: a
	 * registration with the form, an edit session of its own.
	 *
	 * <p>
	 * Runs the {@link #addDisposeAction(Runnable) dispose actions} of what still depends on the
	 * field, closing an open dialog for instance.
	 * </p>
	 */
	public void dispose() {
		for (Runnable action : new ArrayList<>(_disposeActions)) {
			action.run();
		}
		_disposeActions.clear();
	}

	/**
	 * The value the bound object currently holds.
	 */
	protected abstract Object readValue();

	/**
	 * Writes the given value to the bound object.
	 *
	 * @param value
	 *        The edited value. May be {@code null}.
	 */
	protected abstract void writeValue(Object value);

}
