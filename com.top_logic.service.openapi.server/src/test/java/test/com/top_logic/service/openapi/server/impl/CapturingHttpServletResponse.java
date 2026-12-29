/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.server.impl;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponseWrapper;

/**
 * Minimal {@link jakarta.servlet.http.HttpServletResponse} test double used to verify
 * {@code ServiceMethodByExpression#writeResponse}.
 */
public class CapturingHttpServletResponse extends HttpServletResponseWrapper {

	private static final String CONTENT_TYPE = "Content-Type";

	private int _status = 200;

	private String _contentType;

	private String _characterEncoding = "utf-8";

	private final ByteArrayOutputStream _bytes = new ByteArrayOutputStream();

	private ServletOutputStream _out;

	private PrintWriter _writer;

	private boolean _errorSent;

	private int _errorStatus;

	private String _errorMessage;

	private final Map<String, List<String>> _headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	/**
	 * Creates a {@link CapturingHttpServletResponse} with status 200, encoding UTF-8 and empty body.
	 */
	public CapturingHttpServletResponse() {
		super(new NoopResponse());
	}

	@Override
	public void setStatus(int sc) {
		_status = sc;
	}

	@Override
	public int getStatus() {
		return _status;
	}

	@Override
	public void setContentType(String type) {
		_contentType = type;
	}

	@Override
	public String getContentType() {
		return _contentType;
	}

	@Override
	public void setCharacterEncoding(String charset) {
		_characterEncoding = charset;
	}

	@Override
	public String getCharacterEncoding() {
		return _characterEncoding;
	}

	/**
	 * Replaces all values of the given header. The header {@code Content-Type} sets the
	 * {@link #getContentType() content type}, as a servlet container does.
	 */
	@Override
	public void setHeader(String name, String value) {
		if (CONTENT_TYPE.equalsIgnoreCase(name)) {
			setContentType(value);
			return;
		}
		List<String> values = new ArrayList<>();
		values.add(value);
		_headers.put(name, values);
	}

	@Override
	public void addHeader(String name, String value) {
		if (CONTENT_TYPE.equalsIgnoreCase(name)) {
			setContentType(value);
			return;
		}
		_headers.computeIfAbsent(name, key -> new ArrayList<>()).add(value);
	}

	@Override
	public boolean containsHeader(String name) {
		return _headers.containsKey(name);
	}

	@Override
	public String getHeader(String name) {
		List<String> values = _headers.get(name);
		return values == null || values.isEmpty() ? null : values.get(0);
	}

	@Override
	public Collection<String> getHeaders(String name) {
		List<String> values = _headers.get(name);
		return values == null ? List.of() : List.copyOf(values);
	}

	@Override
	public Collection<String> getHeaderNames() {
		return List.copyOf(_headers.keySet());
	}

	@Override
	public void sendError(int sc) {
		_errorSent = true;
		_errorStatus = sc;
	}

	@Override
	public void sendError(int sc, String msg) {
		sendError(sc);
		_errorMessage = msg;
	}

	@Override
	public ServletOutputStream getOutputStream() {
		if (_writer != null) {
			throw new IllegalStateException("getWriter() already called");
		}
		if (_out == null) {
			_out = new ServletOutputStream() {
				@Override
				public void write(int b) {
					_bytes.write(b);
				}

				@Override
				public boolean isReady() {
					return true;
				}

				@Override
				public void setWriteListener(WriteListener writeListener) {
					// no-op
				}
			};
		}
		return _out;
	}

	@Override
	public PrintWriter getWriter() {
		if (_out != null) {
			throw new IllegalStateException("getOutputStream() already called");
		}
		if (_writer == null) {
			_writer = new PrintWriter(new OutputStreamWriter(_bytes,
				_characterEncoding == null ? java.nio.charset.StandardCharsets.UTF_8
					: java.nio.charset.Charset.forName(_characterEncoding)));
		}
		return _writer;
	}

	/** The captured response body as raw bytes. */
	public byte[] bodyBytes() {
		if (_writer != null) {
			_writer.flush();
		}
		return _bytes.toByteArray();
	}

	/** The captured response body decoded with the currently set character encoding. */
	public String bodyString() {
		try {
			if (_writer != null) {
				_writer.flush();
			}
			return _bytes.toString(_characterEncoding == null ? "utf-8" : _characterEncoding);
		} catch (IOException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * Whether {@link #sendError(int)} was called.
	 */
	public boolean errorSent() {
		return _errorSent;
	}

	/**
	 * The status code passed to {@link #sendError(int)}, or 0 if no error was sent.
	 *
	 * @see #errorSent()
	 */
	public int errorStatus() {
		return _errorStatus;
	}

	/**
	 * The message passed to {@link #sendError(int, String)}, or <code>null</code> if none was sent.
	 */
	public String errorMessage() {
		return _errorMessage;
	}
}
