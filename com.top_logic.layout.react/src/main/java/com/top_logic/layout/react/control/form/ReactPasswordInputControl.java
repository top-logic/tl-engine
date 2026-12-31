/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.Set;

import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.state.FieldState;

/**
 * A {@link ReactFormFieldControl} for password input fields.
 *
 * <p>
 * Behaves like {@link ReactTextInputControl} but renders an {@code <input type="password">} on the
 * client so the entered value is masked.
 * </p>
 */
public class ReactPasswordInputControl extends ReactFormFieldControl {

	/**
	 * Creates a new {@link ReactPasswordInputControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model.
	 */
	public ReactPasswordInputControl(ReactContext context, FieldModel model) {
		super(context, model, "TLPasswordInput");
	}

	@Override
	protected Object parseClientValue(Object rawValue) {
		return rawValue != null ? rawValue.toString() : null;
	}

	/**
	 * A typed password is complete when the user presses Enter.
	 */
	@Override
	public boolean hasSubmitGesture() {
		return true;
	}

	/**
	 * A typed password is committed when the field is left or Enter is pressed.
	 */
	@Override
	public boolean commitsEdits() {
		return true;
	}

	/**
	 * The password is left out of what an agent reads of the page and a script checks of it: like
	 * the user looking at the masked input, they learn nothing of it.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), FieldState.VALUE__PROP);
	}

}
