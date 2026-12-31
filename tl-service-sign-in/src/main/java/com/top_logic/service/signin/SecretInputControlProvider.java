/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactPasswordInputControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.view.form.PasswordInputControlProvider;

/**
 * {@link PasswordInputControlProvider} for the credentials of a sign-in at a service, see
 * {@link ServiceSignInWithCredentialsAction}.
 *
 * <p>
 * A page is also operated without the browser: by an agent through the headless interface, and by
 * the replay of a recorded script. Such an agent may act on a prompt it was given by somebody else.
 * Through a plain password field it could enter the credentials of an account of its choice for the
 * person, and the script recorder would keep what the person typed. This field therefore takes a
 * value only from the browser of the person: it offers no input command to an agent and refuses
 * one sent anyway, the recorder does not record its input, and the projection an agent reads of
 * the page leaves out its value.
 * </p>
 */
@Label("Secret input of the person")
public class SecretInputControlProvider extends PasswordInputControlProvider {

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		return new SecretInputControl(context, model);
	}

	/**
	 * {@link ReactPasswordInputControl} that takes its value from the browser only.
	 *
	 * @see SecretInputControlProvider
	 */
	static class SecretInputControl extends ReactPasswordInputControl {

		/** The commands that enter or complete an input of the field. */
		private static final Set<String> INPUT_COMMANDS = Set.of(ReactFormFieldControl.CMD_VALUE_CHANGED,
			ReactFormFieldControl.COMMIT_COMMAND, ReactFormFieldControl.SUBMIT_COMMAND);

		/**
		 * Creates a {@link SecretInputControl}.
		 */
		SecretInputControl(ReactContext context, FieldModel model) {
			super(context, model);
		}

		/**
		 * A value is taken only from the browser that renders the field. A headless consumer gets
		 * the refusal of a field that takes no input.
		 */
		@Override
		protected boolean acceptsClientValue() {
			return isClientDispatch() && super.acceptsClientValue();
		}

		/**
		 * The input commands are neither offered to an agent nor recorded.
		 */
		@Override
		protected Set<String> scriptingHiddenCommands() {
			Set<String> result = new LinkedHashSet<>(super.scriptingHiddenCommands());
			result.addAll(INPUT_COMMANDS);
			return result;
		}

		/**
		 * The value is left out of what an agent reads of the page.
		 */
		@Override
		protected Set<String> scriptingPresentationKeys() {
			return presentationKeys(super.scriptingPresentationKeys(), FieldState.VALUE__PROP);
		}
	}
}
