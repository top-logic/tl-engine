/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import junit.framework.TestCase;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSourceProxy;

/**
 * Test of {@link ReactServlet#sendData(HttpServletResponse, com.top_logic.basic.io.binary.BinaryData)}:
 * the headers every response of the data endpoint carries, and the way a failure is passed on.
 */
public class TestSendData extends TestCase {

	/** The headers a response was given, by name. */
	private final Map<String, String> _headers = new HashMap<>();

	/** What was written to the body of the response. */
	private final ByteArrayOutputStream _body = new ByteArrayOutputStream();

	/** Whether the body was closed, which completes the response. */
	private boolean _closed;

	/** What writing to the body fails with, {@code null} to accept all output. */
	private IOException _clientGone;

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

	/**
	 * A content sent completely completes the response.
	 */
	public void testCompleteContent() throws IOException {
		ReactServlet.sendData(response(), BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "image/png"));

		assertTrue(_closed);
	}

	/**
	 * A content that fails on the way does not complete the response - not even if the source closes
	 * its stream before it fails - and the failure reaches the servlet container.
	 */
	public void testFailingContent() throws IOException {
		checkFailure(new IOException("Connection reset by peer"), false);
		checkFailure(new IOException("Connection reset by peer"), true);
		checkFailure(new IllegalStateException("Broken export."), false);
		checkFailure(new IllegalStateException("Broken export."), true);
	}

	private void checkFailure(Exception failure, boolean closing) throws IOException {
		_body.reset();
		BinaryData data = new BinaryDataSourceProxy(BinaryDataFactory.createBinaryData(new byte[0], "text/plain")) {
			@Override
			public void deliverTo(OutputStream out) throws IOException {
				out.write(new byte[] { 1, 2, 3 });
				if (closing) {
					out.close();
				}
				if (failure instanceof IOException) {
					throw (IOException) failure;
				}
				throw (RuntimeException) failure;
			}
		};

		try {
			ReactServlet.sendData(response(), data);
		} catch (RuntimeException ex) {
			assertSame(failure, failure instanceof IOException ? ex.getCause() : ex);
			assertEquals(3, _body.size());
			assertFalse("A truncated response must not be completed.", _closed);
			return;
		}
		fail("The failure must reach the servlet container.");
	}

	/**
	 * A client that has gone is reported as it is, so that it is not logged as an error.
	 */
	public void testClientGone() throws IOException {
		_clientGone = new IOException("Connection reset by peer");
		try {
			ReactServlet.sendData(response(), BinaryDataFactory.createBinaryData(new byte[] { 1 }, "image/png"));
		} catch (IOException ex) {
			assertSame(_clientGone, ex);
			return;
		}
		fail("Failure expected.");
	}

	private HttpServletResponse response() {
		ServletOutputStream out = new ServletOutputStream() {
			@Override
			public void write(int b) throws IOException {
				if (_clientGone != null) {
					throw _clientGone;
				}
				_body.write(b);
			}

			@Override
			public void close() {
				_closed = true;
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
