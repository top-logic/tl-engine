/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

/**
 * Input a command can fail for, that knows when the user has corrected it, e.g. a {@link ReactControl}
 * whose fields hold the input.
 *
 * <p>
 * The message of a {@link CorrectableFailure} about this input, e.g. of a refusal naming such a
 * control as its scope, see
 * {@link CommandErrors#invalidInput(com.top_logic.basic.util.ResKey, java.util.List, ReactControl)},
 * is taken back as soon as the input is correct, see
 * {@link ErrorSink#showRetractableError(com.top_logic.base.services.simpleajax.HTMLFragment)}: it
 * would otherwise keep reporting errors that are no longer there.
 * </p>
 */
public interface CorrectableInput {

	/**
	 * Runs the given action once this input has no error any more.
	 *
	 * <p>
	 * The action runs at most once. It also runs when the input is discarded, since the errors it
	 * is about are gone with it.
	 * </p>
	 *
	 * @param action
	 *        The action to run, e.g. taking back the message of a refusal.
	 */
	void whenCorrected(Runnable action);

}
