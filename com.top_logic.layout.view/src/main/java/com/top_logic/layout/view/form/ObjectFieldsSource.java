/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.security.ModelAccessRights;

/**
 * Where an {@link ObjectFieldsControl} takes the object from whose fields it displays.
 *
 * <p>
 * The source tells the object, how it is displayed, and which type is to be observed for changes of
 * it. It calls {@link ObjectFieldsControl#onSourceChanged()} when one of them may have changed for a
 * reason the control does not know. A source belongs to a single control.
 * </p>
 *
 * @see ReferencedObjectSource
 * @see ComputedObjectSource
 */
public abstract class ObjectFieldsSource {

	/**
	 * The object whose fields are displayed.
	 *
	 * @param object
	 *        The object, {@code null} for none.
	 * @param mode
	 *        {@link FormVisibility#HIDDEN} to display nothing, {@link FormVisibility#READ_ONLY} to
	 *        display the object without editing it, or {@link FormVisibility#EDITABLE}.
	 * @param observedType
	 *        The type whose objects are observed to notice changes of the displayed object,
	 *        {@code null} to observe nothing.
	 */
	record Target(TLObject object, FormVisibility mode, TLStructuredType observedType) {

		/** Nothing to display. */
		static final Target NONE = new Target(null, FormVisibility.HIDDEN, null);
	}

	private ObjectFieldsControl _control;

	/** Ends the {@link #recheckRights()} after each commit. */
	private Runnable _unfollowRights;

	/** The object {@link #_visible} was decided for, {@code null} for none. */
	private TLObject _checked;

	/** Whether the user may see {@link #_checked}. */
	private boolean _visible;

	/**
	 * Connects this source to the control it belongs to, before anything else is asked.
	 */
	void connect(ObjectFieldsControl control) {
		_control = control;
		_unfollowRights = control.getFormControl().rights().follow(this::recheckRights);
	}

	/** The control this source belongs to. */
	final ObjectFieldsControl control() {
		return _control;
	}

	/**
	 * Whether the current user {@link #isVisible(TLObject) may see} the given object. The answer is
	 * checked again after each commit, until another object is asked for.
	 *
	 * @param object
	 *        The object to display, {@code null} for none.
	 */
	final boolean checkVisible(TLObject object) {
		_checked = object;
		_visible = object == null || isVisible(object);
		return _visible;
	}

	/**
	 * Whether the rights of the current user on the given object allow to display it. The fields check
	 * the rights on the attributes themselves.
	 */
	boolean isVisible(TLObject object) {
		return ModelAccessRights.getInstance().isDiscoverAllowed(TLFormObjectBase.editedObject(object));
	}

	/**
	 * Follows a change of the rights of the user after a commit.
	 *
	 * @return Whether another object is displayed, or the object is not displayed any longer.
	 */
	private boolean recheckRights() {
		boolean changed = _checked == null ? recheckMissing()
			: _checked.tValid() && isVisible(_checked) != _visible;
		if (changed) {
			_control.onSourceChanged();
		}
		return changed;
	}

	/**
	 * Whether there is an object now, after the rights of the user may have changed while there was
	 * none.
	 */
	boolean recheckMissing() {
		return false;
	}

	/**
	 * Whether the form locks the object while it is edited.
	 */
	abstract boolean isLocked();

	/**
	 * Determines the object to display and its mode.
	 *
	 * @param owner
	 *        The current object of the form model containing the control, {@code null} for none.
	 * @param editMode
	 *        Whether the owner is edited.
	 */
	abstract Target resolve(TLObject owner, boolean editMode);

	/**
	 * The object to display according to what was {@link #resolve(TLObject, boolean) resolved} last,
	 * whether it is hidden or not.
	 *
	 * <p>
	 * An edited object whose {@link ObjectFieldsControl#objectWithInput() fields hold input} stays,
	 * whatever the source yields meanwhile.
	 * </p>
	 *
	 * @param owner
	 *        The current object of the form model containing the control, {@code null} for none.
	 */
	final TLObject object(TLObject owner) {
		if (existing(owner) == null) {
			return null;
		}
		TLObject edited = _control.objectWithInput();
		return edited != null ? edited : existing(currentObject(owner));
	}

	/**
	 * The object this source yields, no matter whether it exists.
	 *
	 * @param owner
	 *        The current object of the form model containing the control.
	 */
	abstract TLObject currentObject(TLObject owner);

	/**
	 * Ends all observations.
	 */
	void disconnect() {
		_unfollowRights.run();
	}

	/**
	 * The given object, {@code null} for one that does not exist any longer.
	 */
	static TLObject existing(TLObject object) {
		return object != null && object.tValid() ? object : null;
	}

}
