/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.Visibility;
import com.top_logic.model.form.definition.FormVisibility;

/**
 * {@link ObjectFieldsSource} taking the object a single-valued reference of the form's object points
 * to.
 *
 * <p>
 * The reference may be a forward or a backward reference. Its display mode on the form's object is
 * the one of the referenced object: a reference that is hidden (statically, on creation, by a
 * dynamic visibility, or because the user may not read it) displays nothing, a reference that is
 * read-only by its visibility displays the referenced object without editing it. That the reference
 * itself cannot be changed (a backward reference, or one the user may not write) does not make the
 * referenced object read-only.
 * </p>
 *
 * <p>
 * While the form is edited, the reference has the value entered in the form. An object the user has
 * selected is displayed if the user may discover and read it.
 * </p>
 */
public class ReferencedObjectSource extends ObjectFieldsSource {

	private final String _attribute;

	/** Computes the dynamic mode of the reference. */
	private AttributeModeTracker _modeTracker;

	/** The reference on the type of the form's current object, {@code null} if it has none. */
	private TLStructuredTypePart _reference;

	/**
	 * Creates a {@link ReferencedObjectSource}.
	 *
	 * @param attribute
	 *        The name of the single-valued reference on the object of the form.
	 */
	public ReferencedObjectSource(String attribute) {
		_attribute = attribute;
	}

	@Override
	void connect(ObjectFieldsControl control) {
		super.connect(control);
		FormControl form = control.getFormControl();
		_modeTracker = new AttributeModeTracker(form, control::onSourceChanged);
		_modeTracker.followCommits(control, form);
	}

	@Override
	Target resolve(TLObject owner, boolean editMode) {
		_reference = existing(owner) == null ? null : owner.tType().getPart(_attribute);
		if (_reference == null) {
			_modeTracker.detach();
			_modeTracker.forgetRights();
			checkVisible(null);
			return Target.NONE;
		}
		TLObject object = object(owner);
		FormVisibility mode = mode(owner, editMode);
		boolean visible = checkVisible(isSelected(owner, object) ? object : null);
		return new Target(object, visible ? mode : FormVisibility.HIDDEN, targetType());
	}

	/**
	 * Whether the reference points to the given object only in the form.
	 */
	private boolean isSelected(TLObject owner, TLObject object) {
		TLObject stored = TLFormObjectBase.editedObject(owner);
		return object != null && stored != owner && object == currentObject(owner)
			&& TLFormObjectBase.editedObject(object) != stored.tValue(_reference);
	}

	@Override
	TLObject currentObject(TLObject owner) {
		return _reference != null && owner.tValue(_reference) instanceof TLObject target ? target : null;
	}

	/**
	 * The display mode of the reference on the given object.
	 */
	private FormVisibility mode(TLObject owner, boolean editMode) {
		if (!_modeTracker.checkDisplayable(owner, _reference)) {
			_modeTracker.detach();
			return FormVisibility.HIDDEN;
		}

		_modeTracker.attach(_reference);
		switch (_modeTracker.computeDynamicMode(owner, editMode)) {
			case HIDDEN:
				return FormVisibility.HIDDEN;
			case READ_ONLY:
			case DISABLED:
				return FormVisibility.READ_ONLY;
			case EDITABLE:
			case MANDATORY:
				return FormVisibility.EDITABLE;
			case DEFAULT:
			default:
				Visibility visibility = AttributeModeTracker.isNewObject(owner)
					? DisplayAnnotations.getCreateVisibility(_reference)
					: DisplayAnnotations.getVisibility(_reference);
				switch (visibility) {
					case HIDDEN:
						return FormVisibility.HIDDEN;
					case READ_ONLY:
						return FormVisibility.READ_ONLY;
					default:
						return FormVisibility.EDITABLE;
				}
		}
	}

	/**
	 * The type the reference points to: observing its objects also notices one that is created and
	 * referenced outside the form.
	 */
	private TLStructuredType targetType() {
		return _reference instanceof TLReference && _reference.getType() instanceof TLStructuredType type
			? type
			: null;
	}

	@Override
	void disconnect() {
		super.disconnect();
		_modeTracker.detach();
	}

}
