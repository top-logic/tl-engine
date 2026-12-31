/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;

/**
 * The edit a dialog is opened from: a form in edit mode, or a table editing its rows without a
 * form.
 *
 * <p>
 * A dialog receives it as {@link ViewContext#getScope(Class) scope} of its context. A form in the
 * dialog that displays a buffer of this edit - the row of a table, the object of the form - edits
 * it on top of the {@link #level() level} of the buffer: its changes go to the buffer, and are
 * stored with the outer edit, see {@link FormControl#setOuterEdit(OuterEdit)}.
 * </p>
 */
public interface OuterEdit {

	/**
	 * The level holding the buffers of the edit, {@code null} while nothing is edited.
	 */
	EditLevel level();

	/**
	 * The locks of the edit, {@code null} for an edit that locks nothing.
	 */
	EditLocks locks();

	/**
	 * The edit going on where a command is executed.
	 *
	 * @param context
	 *        The context the command is executed in.
	 * @return The edit of the form around the command while it is in edit mode, unless the one the
	 *         context provides as scope is a part of that. Outside a form in edit mode, the one of the
	 *         scope, {@code null} if there is none.
	 */
	static OuterEdit of(ReactContext context) {
		if (!(context instanceof ViewContext viewContext)) {
			return null;
		}
		OuterEdit scope = viewContext.getScope(OuterEdit.class);
		FormModel model = viewContext.getFormModel();
		FormControl form = model == null ? null : model.getFormControl();
		if (form == null || !form.isEditMode()) {
			return scope;
		}
		EditLevel level = scope == null ? null : scope.level();
		// The scope is either a table within the form, or what the form itself is displayed in.
		return level != null && level.isWithin(form.rowLevel()) ? scope : ofForm(form);
	}

	/**
	 * The edit of the given form.
	 */
	static OuterEdit ofForm(FormControl form) {
		return new OuterEdit() {
			@Override
			public EditLevel level() {
				return form.rowLevel();
			}

			@Override
			public EditLocks locks() {
				return form.locks();
			}
		};
	}

}
