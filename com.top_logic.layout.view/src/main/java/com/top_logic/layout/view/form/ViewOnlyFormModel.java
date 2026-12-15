/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.model.TLObject;

/**
 * {@link FormModel} displaying the object of another form model without ever editing it.
 *
 * <p>
 * The model shows the {@link #getCurrentObject() current object} of the form model it is created
 * over - while that form is edited, the buffer holding the values entered - and follows its
 * changes, but is never in {@link #isEditMode() edit mode}. What is built on it displays the values
 * only: the content of a part of a form that may not be changed while the rest of the form is
 * edited, such as the view of an attribute that is read-only.
 * </p>
 *
 * <p>
 * The model observes the form model it is created over only while something observes the model
 * itself, so it needs no disposal of its own.
 * </p>
 */
public class ViewOnlyFormModel implements FormModel {

	private final FormModel _form;

	private final List<FormModelListener> _listeners = new ArrayList<>();

	private final FormModelListener _forward = new FormModelListener() {
		@Override
		public void onFormStateChanged(FormModel source) {
			fireFormStateChanged();
		}

		@Override
		public void onValidityChanged(FormModel source) {
			for (FormModelListener listener : new ArrayList<>(_listeners)) {
				listener.onValidityChanged(ViewOnlyFormModel.this);
			}
		}
	};

	/**
	 * Creates a {@link ViewOnlyFormModel}.
	 *
	 * @param form
	 *        The form model whose object is displayed.
	 */
	public ViewOnlyFormModel(FormModel form) {
		_form = form;
	}

	/**
	 * The form model whose object is displayed.
	 */
	public FormModel getForm() {
		return _form;
	}

	@Override
	public TLObject getCurrentObject() {
		return _form.getCurrentObject();
	}

	/**
	 * Never: the object is displayed only.
	 */
	@Override
	public boolean isEditMode() {
		return false;
	}

	/**
	 * Notifies the listeners of this model that its state changed.
	 */
	protected void fireFormStateChanged() {
		for (FormModelListener listener : new ArrayList<>(_listeners)) {
			listener.onFormStateChanged(this);
		}
	}

	@Override
	public FormControl getFormControl() {
		return _form.getFormControl();
	}

	@Override
	public void addFormModelListener(FormModelListener listener) {
		if (_listeners.isEmpty()) {
			_form.addFormModelListener(_forward);
		}
		_listeners.add(listener);
	}

	@Override
	public void removeFormModelListener(FormModelListener listener) {
		if (_listeners.remove(listener) && _listeners.isEmpty()) {
			_form.removeFormModelListener(_forward);
		}
	}

}
