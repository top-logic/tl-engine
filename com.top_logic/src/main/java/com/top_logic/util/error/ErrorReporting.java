/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.error;

import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.exception.I18NRuntimeException;

/**
 * Decides how a problem that terminated an operation is reported to the user, independent of the
 * way the report is displayed.
 */
public class ErrorReporting {

	/**
	 * Determines whether the given {@link Throwable} bases on an internal problem (cannot be
	 * explained to the user in full detail).
	 * 
	 * @param problem
	 *        The {@link Throwable} to inspect
	 * @return whether the given {@link Throwable} has (hereditarily) a cause which is not a
	 *         {@link Throwable}.
	 */
	public static boolean isInternalError(Throwable problem) {
		if (!(problem instanceof I18NFailure)) {
			return true;
		}

		if (problem instanceof I18NRuntimeException ex) {
			return ex.getSeverity().ordinal() >= ErrorSeverity.SYSTEM_FAILURE.ordinal();
		}

		Throwable cause = problem.getCause();
		if (cause == null || cause == problem) {
			return false;
		}
		return isInternalError(cause);
	}

	/**
	 * The given problem, which nobody handled, as {@link I18NRuntimeException} to report to the
	 * user.
	 *
	 * <p>
	 * Every {@link I18NFailure} that is no {@link #isInternalError(Throwable) internal error} and no
	 * {@link I18NRuntimeException} - e.g. the signal of a script that reads a value the user must
	 * not read, or a tool argument that cannot be converted - is reported with its own
	 * {@link I18NFailure#getErrorKey() message} at severity {@link ErrorSeverity#ERROR}, as the
	 * React UI reports it. Any other problem is reported as internal error.
	 * </p>
	 *
	 * @param problem
	 *        The problem that terminated an operation.
	 * @return The given problem, if it is an {@link I18NRuntimeException}, otherwise a new
	 *         {@link TopLogicException} wrapping it.
	 */
	public static I18NRuntimeException toReportable(Throwable problem) {
		if (problem instanceof I18NRuntimeException i18nProblem) {
			return i18nProblem;
		}
		if (problem instanceof I18NFailure failure && !isInternalError(problem)) {
			TopLogicException userError = new TopLogicException(failure.getErrorKey(), problem);
			// The cause is no I18NException, which would make the default severity a system failure.
			userError.initSeverity(ErrorSeverity.ERROR);
			return userError;
		}
		TopLogicException internal = new TopLogicException(com.top_logic.util.I18NConstants.INTERNAL_ERROR, problem);
		internal.initSeverity(ErrorSeverity.SYSTEM_FAILURE);
		return internal;
	}

}
