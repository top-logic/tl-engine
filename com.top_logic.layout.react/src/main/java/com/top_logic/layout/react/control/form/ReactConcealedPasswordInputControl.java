/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.PasswordInputState;

/**
 * A {@link ReactPasswordInputControl} for a password the client never learns.
 *
 * <p>
 * The value of the field model is not sent to the client: the client is only told whether a
 * password is set, see {@link PasswordInputState#CONCEALED__PROP}. It shows a mask for a password
 * that is set. A password is entered as a whole and is sent only when the field is left; a field
 * left without typing sends nothing and keeps the password.
 * </p>
 *
 * <p>
 * The client sends the typed text, or the empty text when the password is removed. The field
 * model converts it into its value: it holds e.g. an encrypted password, and answers any non-null
 * value for a password that is set, see {@link MappedFieldModel}.
 * </p>
 *
 * <p>
 * Neither the typed text nor the value of the field is kept in the state of the control: after
 * the user has entered a password, the state just tells that one is set, without sending this to
 * the client, which goes on showing what the user has typed. A client that renders the field anew -
 * after reloading the page, for instance - shows the mask. A password the user has removed is
 * reported to the client, which then shows no mask any longer.
 * </p>
 */
public class ReactConcealedPasswordInputControl extends ReactPasswordInputControl {

	/**
	 * Whether the value of the field is being set from an input of the client.
	 */
	private boolean _clientInput;

	/**
	 * Creates a {@link ReactConcealedPasswordInputControl} whose input is recorded in a script, and
	 * can be entered by a replayed script and by an agent.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model. It accepts the typed text, the empty text for no password, and holds
	 *        {@code null} while no password is set.
	 */
	public ReactConcealedPasswordInputControl(ReactContext context, FieldModel model) {
		this(context, model, false);
	}

	/**
	 * Creates a {@link ReactConcealedPasswordInputControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model. It accepts the typed text, the empty text for no password, and holds
	 *        {@code null} while no password is set.
	 * @param browserOnly
	 *        Whether the value is taken from the browser of the user only, see
	 *        {@link ReactPasswordInputControl#ReactPasswordInputControl(ReactContext, FieldModel, boolean)}.
	 */
	public ReactConcealedPasswordInputControl(ReactContext context, FieldModel model, boolean browserOnly) {
		super(context, model, browserOnly);
		showConcealed(model.getValue(), true);
		super.setSendValueOnBlur(true);
	}

	/**
	 * A typed password is always held back until the field is left, so that the client can tell
	 * a field left without typing, which keeps the password.
	 */
	@Override
	public void setSendValueOnBlur(boolean sendOnBlur) {
		// Always held back, see constructor.
	}

	/**
	 * Entering or leaving the edit mode always tells the client whether a password is set: the
	 * client then drops what the user has typed, which it must not show any longer.
	 *
	 * <p>
	 * A field reporting the editability it keeps - a table row becoming changed by the first input,
	 * for instance - tells the client nothing.
	 * </p>
	 */
	@Override
	protected void setEditable(boolean editable) {
		boolean changed = !Boolean.valueOf(editable).equals(getState(FieldState.EDITABLE__PROP));
		super.setEditable(editable);
		FieldModel model = getFieldModel();
		if (changed && !_clientInput && model != null) {
			showConcealed(model.getValue(), true);
		}
	}

	/**
	 * Tells the client whether a password is set only where this changes: a password the user has
	 * typed is reported back when it is stored - by a table storing an edited cell at once, for
	 * instance -, and the client goes on showing what the user has typed.
	 */
	@Override
	protected void handleModelValueChanged(FieldModel source, Object oldValue, Object newValue) {
		if (_clientInput) {
			// The client shows what the user has typed, which must not be replaced.
			updateStateSilently(() -> showConcealed(newValue, true));
		} else {
			showConcealed(newValue, false);
		}
	}

	@Override
	protected void applyClientValue(Object value) {
		boolean before = _clientInput;
		_clientInput = true;
		try {
			super.applyClientValue(value);
		} finally {
			_clientInput = before;
		}
		if (!before && getFieldModel().getValue() == null) {
			// A removed password is reported, so that the client does not show the mask any longer.
			// Reported in any case: the field may take the input for the echo of what the client
			// holds and report nothing.
			showConcealed(null, true);
		}
	}

	/**
	 * Tells the client whether a password is set.
	 *
	 * @param value
	 *        The value of the field, {@code null} for no password.
	 * @param always
	 *        Whether to tell it also where the state tells it already.
	 */
	private void showConcealed(Object value, boolean always) {
		Boolean concealed = Boolean.valueOf(value != null);
		if (!always && getState(FieldState.VALUE__PROP) == null
			&& concealed.equals(getState(PasswordInputState.CONCEALED__PROP))) {
			return;
		}
		putState(FieldState.VALUE__PROP, null);
		putState(PasswordInputState.CONCEALED__PROP, concealed);
	}

}
