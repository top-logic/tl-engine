/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.LinkedHashSet;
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
 *
 * <p>
 * An input for a secret can take its value from the browser only, see
 * {@link #ReactPasswordInputControl(ReactContext, FieldModel, boolean)}.
 * </p>
 */
public class ReactPasswordInputControl extends ReactFormFieldControl {

	/** The commands that enter or complete an input of the field. */
	private static final Set<String> INPUT_COMMANDS =
		Set.of(CMD_VALUE_CHANGED, COMMIT_COMMAND, SUBMIT_COMMAND);

	private final boolean _browserOnly;

	/**
	 * Creates a new {@link ReactPasswordInputControl} whose input is recorded in a script, and can
	 * be entered by a replayed script and by an agent.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model.
	 */
	public ReactPasswordInputControl(ReactContext context, FieldModel model) {
		this(context, model, false);
	}

	/**
	 * Creates a new {@link ReactPasswordInputControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model.
	 * @param browserOnly
	 *        Whether the value is taken from the browser of the user only: the script recorder does
	 *        not record the input, and the field offers no input command to an agent or a replayed
	 *        script and refuses one sent anyway.
	 */
	public ReactPasswordInputControl(ReactContext context, FieldModel model, boolean browserOnly) {
		super(context, model, "TLPasswordInput");
		_browserOnly = browserOnly;
	}

	/**
	 * A field that takes its value from the browser only gives a headless consumer the refusal of a
	 * field that takes no input.
	 */
	@Override
	protected boolean acceptsClientValue() {
		return (!_browserOnly || isClientDispatch()) && super.acceptsClientValue();
	}

	/**
	 * The input commands of a field that takes its value from the browser only are neither offered
	 * to an agent nor recorded.
	 */
	@Override
	protected Set<String> scriptingHiddenCommands() {
		if (!_browserOnly) {
			return super.scriptingHiddenCommands();
		}
		Set<String> result = new LinkedHashSet<>(super.scriptingHiddenCommands());
		result.addAll(INPUT_COMMANDS);
		return result;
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
