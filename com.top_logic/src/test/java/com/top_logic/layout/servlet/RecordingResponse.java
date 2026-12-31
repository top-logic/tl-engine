/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.servlet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Records what a test sends to a {@link HttpServletResponse}.
 */
public class RecordingResponse implements InvocationHandler {

	/** Name of the header with the type of the content. */
	public static final String CONTENT_TYPE = "Content-Type";

	/** Name of the header with the size of the content. */
	public static final String CONTENT_LENGTH = "Content-Length";

	private final Map<String, String> _headers = new HashMap<>();

	private final ByteArrayOutputStream _body = new ByteArrayOutputStream();

	private int _status = HttpServletResponse.SC_OK;

	private boolean _completed;

	private IOException _clientFailure;

	private final ServletOutputStream _out = new ServletOutputStream() {
		@Override
		public void write(int b) throws IOException {
			if (_clientFailure != null) {
				throw _clientFailure;
			}
			_body.write(b);
		}

		@Override
		public void close() {
			_completed = true;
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

	private final PrintWriter _writer = new PrintWriter(_out, true, StandardCharsets.UTF_8);

	/**
	 * The response to send to.
	 */
	public HttpServletResponse response() {
		return (HttpServletResponse) Proxy.newProxyInstance(RecordingResponse.class.getClassLoader(),
			new Class<?>[] { HttpServletResponse.class }, this);
	}

	/**
	 * Lets all output fail, as if the client had closed the connection.
	 */
	public void failWith(IOException failure) {
		_clientFailure = failure;
	}

	/**
	 * The value of the header with the given name, {@code null} if it was not set.
	 */
	public String header(String name) {
		return _headers.get(name);
	}

	/**
	 * The status of the response, {@link HttpServletResponse#SC_OK} if none was set.
	 */
	public int status() {
		return _status;
	}

	/**
	 * The bytes written to the body.
	 */
	public byte[] body() {
		_writer.flush();
		return _body.toByteArray();
	}

	/**
	 * Whether the body was closed, which completes the response.
	 */
	public boolean isCompleted() {
		return _completed;
	}

	@Override
	public Object invoke(Object proxy, Method method, Object[] args) {
		switch (method.getName()) {
			case "setStatus":
			case "sendError":
				_status = (Integer) args[0];
				return null;
			case "setCharacterEncoding":
				// The writer uses UTF-8 in any case.
				return null;
			case "setContentType":
				_headers.put(CONTENT_TYPE, (String) args[0]);
				return null;
			case "setContentLength":
			case "setContentLengthLong":
				_headers.put(CONTENT_LENGTH, args[0].toString());
				return null;
			case "setHeader":
			case "addHeader":
				_headers.put((String) args[0], (String) args[1]);
				return null;
			case "setDateHeader":
			case "addDateHeader":
				_headers.put((String) args[0], args[1].toString());
				return null;
			case "getOutputStream":
				return _out;
			case "getWriter":
				return _writer;
			default:
				throw new UnsupportedOperationException(method.getName());
		}
	}

}
