/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.base.security.util.Password;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.MappedFieldModel;
import com.top_logic.layout.react.control.form.ReactConcealedPasswordInputControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;

/**
 * Edits a password in a masked input.
 *
 * <p>
 * A password that is set is never shown, neither its plain text nor its encrypted form: the input
 * shows a mask instead. A new password is entered as a whole: focusing the input empties it, and
 * the typed password is taken when the input is left. Leaving the input without typing keeps the
 * password, the clear button of the input removes it. A table cell shows a mask for a password
 * that is set.
 * </p>
 *
 * @see PasswordInputControlProvider Editing a password held as plain text.
 */
@Label("Encrypted password input")
@InApp
@TargetType(value = TLTypeKind.STRING, name = TypeSpec.PASSWORD_TYPE)
public class PasswordValueControlProvider implements ReactFieldControlProvider {

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		return new ReactConcealedPasswordInputControl(context, passwordInput(model));
	}

	/**
	 * Adapts the given model holding a {@link Password} to the
	 * {@link ReactConcealedPasswordInputControl}: the client learns only whether a password is set,
	 * and the text it sends is the plain text of the new password, empty for none.
	 *
	 * @param model
	 *        The model holding a {@link Password}.
	 * @return A model accepting the text of the password input.
	 */
	private static FieldModel passwordInput(FieldModel model) {
		return new MappedFieldModel(model,
			password -> password == null ? null : Boolean.TRUE,
			text -> toPassword((String) text));
	}

	/**
	 * The password a text entered in the input stands for.
	 */
	private static Object toPassword(String text) {
		if (text == null || text.isEmpty()) {
			return null;
		}
		return Password.fromPlainText(text);
	}

	@Override
	public String previewText(FieldSpec field, Object value) {
		return value == null ? "" : PasswordInputControlProvider.MASK;
	}
}
