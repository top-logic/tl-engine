/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;

/**
 * Failure of a command because of an input the user can correct.
 *
 * <p>
 * Its message is taken back as soon as the {@link #getInput() input} is
 * {@link CorrectableInput#whenCorrected(Runnable) correct}, see
 * {@link CommandErrors#show(ErrorSink, Throwable)}.
 * </p>
 *
 * @see CommandErrors#correctable(RuntimeException, CorrectableInput)
 */
public class CorrectableFailure extends TopLogicException {

	private final transient CorrectableInput _input;

	/**
	 * Creates a {@link CorrectableFailure} with a message of its own.
	 *
	 * @param message
	 *        The summary of the failure.
	 * @param input
	 *        See {@link #getInput()}.
	 */
	protected CorrectableFailure(ResKey message, CorrectableInput input) {
		super(message);
		_input = input;
	}

	/**
	 * Creates a {@link CorrectableFailure} with a cause.
	 *
	 * @param message
	 *        The summary of the failure.
	 * @param cause
	 *        What led to the failure, its messages are the details of this one.
	 * @param input
	 *        See {@link #getInput()}.
	 */
	protected CorrectableFailure(ResKey message, Throwable cause, CorrectableInput input) {
		super(message, cause);
		_input = input;
	}

	/**
	 * The input the command failed for, {@code null} if nobody knows when it is corrected. The message
	 * then stays until its display time is over.
	 */
	public CorrectableInput getInput() {
		return _input;
	}

}
