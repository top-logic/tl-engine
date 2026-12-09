/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import junit.framework.TestCase;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.io.binary.BinaryDataFactory;

/**
 * Test of {@link ReactServlet#sendData(HttpServletResponse, com.top_logic.basic.io.binary.BinaryData)}:
 * the headers every response of the data endpoint carries.
 */
public class TestSendData extends TestCase {

	/** The headers a response was given, by name. */
	private final Map<String, String> _headers = new HashMap<>();

	/** What was written to the body of the response. */
	private final ByteArrayOutputStream _body = new ByteArrayOutputStream();

	/**
	 * A picture is taken as the declared type, and no cache keeps it.
	 */
	public void testImageIsNeitherSniffedNorStored() throws IOException {
		ReactServlet.sendData(response(), BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "image/png"));

		assertEquals("image/png", _headers.get("Content-Type"));
		assertEquals("nosniff", _headers.get("X-Content-Type-Options"));
		assertEquals("no-store", _headers.get("Cache-Control"));
		assertNull(_headers.get("Content-Security-Policy"));
		assertEquals(3, _body.size());
	}

	/**
	 * A page gets the document policy in addition.
	 */
	public void testPageIsNeitherSniffedNorStored() throws IOException {
		byte[] page = "<p>archived</p>".getBytes(StandardCharsets.UTF_8);
		ReactServlet.sendData(response(), BinaryDataFactory.createBinaryData(page, "text/html"));

		assertEquals("nosniff", _headers.get("X-Content-Type-Options"));
		assertEquals("no-store", _headers.get("Cache-Control"));
		assertEquals(ReactServlet.DOCUMENT_POLICY, _headers.get("Content-Security-Policy"));
	}

	private HttpServletResponse response() {
		ServletOutputStream out = new ServletOutputStream() {
			@Override
			public void write(int b) {
				_body.write(b);
			}

			@Override
			public boolean isReady() {
				return true;
			}

			@Override
			public void setWriteListener(WriteListener writeListener) {
				throw new UnsupportedOperationException();
			}
		};
		return (HttpServletResponse) Proxy.newProxyInstance(TestSendData.class.getClassLoader(),
			new Class<?>[] { HttpServletResponse.class }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "setContentType":
						_headers.put("Content-Type", (String) args[0]);
						return null;
					case "setHeader":
						_headers.put((String) args[0], (String) args[1]);
						return null;
					case "setContentLengthLong":
						return null;
					case "getOutputStream":
						return out;
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

}
