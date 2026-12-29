/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.mail;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.base.mail.MailHelper.SendMailResult;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for {@link SendMailResult}.
 */
public class TestSendMailResult extends TestCase {

	/**
	 * A result without a mail is no success, even if no error has been reported.
	 */
	public void testNoMail() {
		SendMailResult result = new SendMailResult();

		assertFalse(result.isSuccess());
		assertEquals(List.of(), result.getEncodedErrors());
		assertNull(result.getException());
	}

	/**
	 * An error message makes the result fail and is described in its text.
	 */
	public void testErrorMessage() {
		SendMailResult result = SendMailResult.createErrorResult(I18NConstants.ERROR_NO_RECEIVER);

		assertFalse(result.isSuccess());
		assertEquals(List.of(I18NConstants.ERROR_NO_RECEIVER), result.getEncodedErrors());
		assertTrue(result.toString(), result.toString().contains("success: false"));
		assertTrue(result.toString(), result.toString().contains(I18NConstants.ERROR_NO_RECEIVER.toString()));
	}

	/**
	 * The text of a result describes the cause of the problem.
	 */
	public void testException() {
		SendMailResult result = new SendMailResult();
		result.setException(new TopLogicException(I18NConstants.ERROR_MESSAGE_EXCEPTION,
			new IllegalStateException("Connection refused.")));

		assertFalse(result.isSuccess());
		assertTrue(result.toString(), result.toString().contains("Connection refused."));
	}

}
