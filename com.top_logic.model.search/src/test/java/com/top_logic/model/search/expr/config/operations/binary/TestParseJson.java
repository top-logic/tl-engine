/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test case for the reason a user reads when the TL-Script function {@link DataFormatFunctions#parseJson} fails.
 */
@SuppressWarnings("javadoc")
public class TestParseJson extends AbstractSearchExpressionTest {

	public void testParseErrorNamesReason() throws Exception {
		TopLogicException failure = failure("parseJson('{invalid')");

		assertEquals(I18NConstants.ERROR_CONVERSION_FAILED__MSG_EXPR, failure.getErrorKey().plain());
		String message = english(failure.getErrorKey());
		assertFalse("Message without a reason: " + message, message.trim().endsWith(":"));
		assertFalse("Reason without a message: " + message, message.contains("null"));
		assertFalse("Message names an exception class: " + message, message.contains("Exception"));
	}

	public void testI18NFailureInCauseChainNamesItsText() throws Exception {
		BinaryData data = new FailingData(
			new IOException(new I18NRuntimeException(I18NConstants.ERROR_INVALID_STYLE_ATTRIBUTE)));

		TopLogicException failure = failure("data -> parseJson($data)", data);

		assertEquals(I18NConstants.ERROR_CONVERSION_FAILED__MSG_EXPR, failure.getErrorKey().plain());
		String message = english(failure.getErrorKey());
		assertTrue("Message does not name the reason: " + message,
			message.contains(english(I18NConstants.ERROR_INVALID_STYLE_ATTRIBUTE)));
		assertFalse("Message names an exception class: " + message, message.contains("Exception"));
		assertEquals(I18NConstants.ERROR_INVALID_STYLE_ATTRIBUTE, failure.getErrorKey().arguments()[0]);
	}

	private TopLogicException failure(String script, Object... args) throws Exception {
		try {
			Object result = eval(script, args);
			fail("Parsing must fail, got: " + result);
			throw new AssertionError();
		} catch (TopLogicException ex) {
			return ex;
		}
	}

	private static String english(ResKey key) {
		return Resources.getInstance(Locale.ENGLISH).getString(key);
	}

	/**
	 * JSON content that cannot be read.
	 */
	private static final class FailingData extends AbstractBinaryData {

		private final IOException _problem;

		FailingData(IOException problem) {
			_problem = problem;
		}

		@Override
		public InputStream getStream() throws IOException {
			throw _problem;
		}

		@Override
		public long getSize() {
			return 0;
		}

		@Override
		public String getContentType() {
			return "application/json";
		}

		@Override
		public String getName() {
			return "data.json";
		}
	}

	public static Test suite() {
		return suite(TestParseJson.class);
	}

}
