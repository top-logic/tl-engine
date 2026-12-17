/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import junit.framework.TestCase;

import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.layout.servlet.RecordingResponse;
import com.top_logic.layout.servlet.TestContentDelivery;

/**
 * Test of {@link ReactServlet#sendData(HttpServletResponse, com.top_logic.basic.io.binary.BinaryData)}:
 * the headers every response of the data endpoint carries, and the way a failure is passed on.
 */
public class TestSendData extends TestCase {

	private final RecordingResponse _recorder = new RecordingResponse();

	/**
	 * A picture is taken as the declared type, and no cache keeps it.
	 */
	public void testImageIsNeitherSniffedNorStored() throws IOException {
		ReactServlet.sendData(_recorder.response(), BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "image/png"));

		assertEquals("image/png", _recorder.header(RecordingResponse.CONTENT_TYPE));
		assertEquals("nosniff", _recorder.header("X-Content-Type-Options"));
		assertEquals("no-store", _recorder.header("Cache-Control"));
		assertNull(_recorder.header("Content-Security-Policy"));
		assertEquals(3, _recorder.body().length);
	}

	/**
	 * A page gets the document policy in addition.
	 */
	public void testPageIsNeitherSniffedNorStored() throws IOException {
		byte[] page = "<p>archived</p>".getBytes(StandardCharsets.UTF_8);
		ReactServlet.sendData(_recorder.response(), BinaryDataFactory.createBinaryData(page, "text/html"));

		assertEquals("nosniff", _recorder.header("X-Content-Type-Options"));
		assertEquals("no-store", _recorder.header("Cache-Control"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, _recorder.header("Content-Security-Policy"));
	}

	/**
	 * A content that fails on the way does not complete the response.
	 */
	public void testFailingContent() throws Exception {
		TestContentDelivery.checkFailingContent(
			(response, data) -> ReactServlet.sendData(response, data.toData()));
	}

}
