/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import junit.framework.TestCase;

import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.servlet.RecordingResponse;
import com.top_logic.layout.servlet.TestContentDelivery;
import com.top_logic.layout.servlet.TestContentDelivery.TestingSource;

/**
 * Test of {@link DeliverContentHandler} sending its content with
 * {@link com.top_logic.layout.servlet.ContentDelivery}.
 */
public class TestDeliverContentHandler extends TestCase {

	/**
	 * {@link DeliverContentHandler} announces the size of the content only if it is known.
	 */
	public void testHandlerContentLength() throws Exception {
		assertEquals("3", contentLength(3));
		assertEquals("0", contentLength(0));
		assertEquals("5000000000", contentLength(5000000000L));
		assertNull(contentLength(-1));
	}

	private static String contentLength(long size) throws IOException {
		RecordingResponse recorder = new RecordingResponse();
		DeliverContentHandler.deliverContent(context(recorder.response()), new TestingSource(size, null, false));
		assertTrue(recorder.isCompleted());
		return recorder.header(RecordingResponse.CONTENT_LENGTH);
	}

	/**
	 * {@link DeliverContentHandler} does not complete the response of a failing content.
	 */
	public void testHandlerFailingContent() throws Exception {
		TestContentDelivery.checkFailingContent((response, data) -> DeliverContentHandler.deliverContent(context(response), data));
	}

	/**
	 * Context of a request answered with the given response.
	 */
	public static DisplayContext context(HttpServletResponse response) {
		return new DummyDisplayContext() {
			@Override
			public HttpServletResponse asResponse() {
				return response;
			}
		};
	}

}
