/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.error;

import junit.framework.TestCase;

import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.util.I18NConstants;

/**
 * Test for {@link ErrorReporting}, which works without any service of a user interface.
 */
public class TestErrorReporting extends TestCase {

	/**
	 * A problem for the user is reported as it is.
	 */
	public void testUserError() {
		TopLogicException problem = new TopLogicException(I18NConstants.INTERNAL_ERROR);
		problem.initSeverity(ErrorSeverity.WARNING);

		assertFalse(ErrorReporting.isInternalError(problem));
		assertSame(problem, ErrorReporting.toReportable(problem));
	}

	/**
	 * A checked problem with a message for the user keeps this message.
	 */
	public void testCheckedUserError() {
		I18NException problem = new I18NException(I18NConstants.INTERNAL_ERROR) {
			// No additional behavior.
		};

		I18NRuntimeException reported = ErrorReporting.toReportable(problem);

		assertEquals(problem.getErrorKey(), reported.getErrorKey());
		assertEquals(ErrorSeverity.ERROR, reported.getSeverity());
		assertSame(problem, reported.getCause());
	}

	/**
	 * The summary of a problem for the user is a problem for the user, too, the one of an internal
	 * problem is not.
	 */
	public void testSummary() {
		TopLogicException refusal = new TopLogicException(I18NConstants.INTERNAL_ERROR);
		assertEquals(ErrorSeverity.ERROR, new TopLogicException(I18NConstants.INTERNAL_ERROR, refusal).getSeverity());

		TopLogicException internal =
			new TopLogicException(I18NConstants.INTERNAL_ERROR, new IllegalStateException("internal"));
		assertEquals(ErrorSeverity.SYSTEM_FAILURE, internal.getSeverity());
		assertEquals(ErrorSeverity.SYSTEM_FAILURE,
			new TopLogicException(I18NConstants.INTERNAL_ERROR, internal).getSeverity());
	}

	/**
	 * The message of an internal problem is not reported to the user.
	 */
	public void testInternalError() {
		RuntimeException problem = new IllegalStateException("secret");

		assertTrue(ErrorReporting.isInternalError(problem));
		I18NRuntimeException reported = ErrorReporting.toReportable(problem);

		assertEquals(I18NConstants.INTERNAL_ERROR, reported.getErrorKey());
		assertEquals(ErrorSeverity.SYSTEM_FAILURE, reported.getSeverity());
	}

}
