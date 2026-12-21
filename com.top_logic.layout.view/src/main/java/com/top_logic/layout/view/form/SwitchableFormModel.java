/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

/**
 * {@link ViewOnlyFormModel} for a part of a form that may be changed at some times and only be
 * displayed at others, while the form is edited.
 *
 * <p>
 * The content built on it stays when the model is {@link #setViewOnly(boolean) switched}: it takes up
 * the edit again where it was, with the changes made before.
 * </p>
 */
public class SwitchableFormModel extends ViewOnlyFormModel {

	private boolean _viewOnly;

	/**
	 * Creates a {@link SwitchableFormModel}.
	 *
	 * @param form
	 *        The form model whose object is displayed or edited.
	 * @param viewOnly
	 *        See {@link #setViewOnly(boolean)}.
	 */
	public SwitchableFormModel(FormModel form, boolean viewOnly) {
		super(form);
		_viewOnly = viewOnly;
	}

	/**
	 * Sets whether the object is displayed only, also while the form is edited.
	 *
	 * <p>
	 * The listeners are not notified, see {@link #fireFormStateChanged()}.
	 * </p>
	 */
	public void setViewOnly(boolean viewOnly) {
		_viewOnly = viewOnly;
	}

	/**
	 * Whether the form is edited and the object is not displayed only.
	 */
	@Override
	public boolean isEditMode() {
		return !_viewOnly && getForm().isEditMode();
	}

	/**
	 * The form commands act on, also while the object is displayed only: what they do is not limited
	 * to the part of the form this model stands for.
	 */
	@Override
	public FormControl getCommandForm() {
		return getForm().getCommandForm();
	}

	/**
	 * Notifies the listeners after the model was {@link #setViewOnly(boolean) switched} for another
	 * reason than a change of the form.
	 */
	@Override
	public void fireFormStateChanged() {
		super.fireFormStateChanged();
	}

}
