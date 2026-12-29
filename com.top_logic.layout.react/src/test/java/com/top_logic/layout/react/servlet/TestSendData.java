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

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.layout.react.DataProvider;
import com.top_logic.layout.servlet.ContentDisposition;
import com.top_logic.layout.servlet.RecordingResponse;
import com.top_logic.layout.servlet.TestContentDelivery;

/**
 * Test of {@link ReactServlet#sendData(HttpServletResponse, com.top_logic.basic.io.binary.BinaryData)}:
 * the headers every response of the data endpoint carries, and the way a failure is passed on.
 */
public class TestSendData extends TestCase {

	private static final String KEY = "item";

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
	 * An item the control wants saved is announced as an attachment, its name encoded so that it
	 * cannot add a header or a parameter.
	 */
	public void testAttachment() throws IOException {
		byte[] page = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
		String name = "Übersicht\"; filename=x.exe\r\nX-Evil: 1.html";
		ReactServlet.sendItem(_recorder.response(),
			provider(BinaryDataFactory.createBinaryData(page, "text/html", name), true), KEY);

		String disposition = _recorder.header(ContentDisposition.HEADER);
		assertEquals(ContentDisposition.attachment(name), disposition);
		assertTrue(disposition, disposition.startsWith("attachment; "));
		assertFalse(disposition, disposition.contains("\r") || disposition.contains("\n"));
		assertEquals("nosniff", _recorder.header("X-Content-Type-Options"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, _recorder.header("Content-Security-Policy"));
		assertEquals(page.length, _recorder.body().length);
	}

	/**
	 * Any other item is sent without a disposition: the browser displays it.
	 */
	public void testInline() throws IOException {
		ReactServlet.sendItem(_recorder.response(),
			provider(BinaryDataFactory.createBinaryData(new byte[] { 1 }, "image/png", "a.png"), false), KEY);

		assertNull(_recorder.header(ContentDisposition.HEADER));
		assertEquals("image/png", _recorder.header(RecordingResponse.CONTENT_TYPE));
		assertEquals("nosniff", _recorder.header("X-Content-Type-Options"));
	}

	/**
	 * A missing item is answered with an error code of its own, which tells it from any other
	 * {@code 404}.
	 */
	public void testNoData() throws IOException {
		ReactServlet.sendItem(_recorder.response(), key -> null, KEY);

		assertEquals(HttpServletResponse.SC_NOT_FOUND, _recorder.status());
		String body = new String(_recorder.body(), StandardCharsets.UTF_8);
		assertTrue(body, body.contains('"' + ReactServlet.ERROR_CODE_NO_DATA + '"'));
	}

	private static DataProvider provider(BinaryData data, boolean attachment) {
		return new DataProvider() {
			@Override
			public BinaryData getDownloadData(String key) {
				assertEquals(KEY, key);
				return data;
			}

			@Override
			public boolean isAttachment(String key, BinaryData item) {
				assertEquals(KEY, key);
				assertSame(data, item);
				return attachment;
			}
		};
	}

	/**
	 * A content that fails on the way does not complete the response.
	 */
	public void testFailingContent() throws Exception {
		TestContentDelivery.checkFailingContent(
			(response, data) -> ReactServlet.sendData(response, data.toData()));
	}

}
