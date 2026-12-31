/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.error;

import com.top_logic.basic.exception.I18NFailure;

/**
 * {@link I18NFailure} that carries a value for the code handling it.
 *
 * <p>
 * The static methods describe an arbitrary failure to a handler that does not work with Java
 * exceptions, e.g. a script.
 * </p>
 */
public interface FailureWithValue extends I18NFailure {

	/**
	 * The value for the code handling this failure, <code>null</code> if there is none.
	 */
	Object getValue();

	/**
	 * The message describing the given problem.
	 *
	 * @return The {@link I18NFailure#getErrorKey() error key}, if there is one, the
	 *         {@link Throwable#getMessage() technical message} otherwise. May be <code>null</code>.
	 */
	static Object message(Throwable problem) {
		return problem instanceof I18NFailure failure ? failure.getErrorKey() : problem.getMessage();
	}

	/**
	 * The {@link #getValue() value} of the given problem, <code>null</code> if there is none.
	 */
	static Object value(Throwable problem) {
		return problem instanceof FailureWithValue failure ? failure.getValue() : null;
	}

}
