/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.servlet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;
import junit.framework.TestCase;

import com.top_logic.layout.servlet.EventStreamWriter.ConnectionLostException;

/**
 * Test for {@link EventStreamWriter}.
 */
public class TestEventStreamWriter extends TestCase {

	private final ByteArrayOutputStream _body = new ByteArrayOutputStream();

	private final Map<String, Object> _headers = new LinkedHashMap<>();

	private final EventStreamWriter _stream = new EventStreamWriter(response(_body));

	/** Each kind of line break in the content starts a new field, no line is lost. */
	public void testLineBreaks() throws IOException {
		_stream.event("e", "1", "a\nb\r\nc\rd");
		assertWritten("event: e\nid: 1\ndata: a\ndata: b\ndata: c\ndata: d\n\n");

		_stream.event(null, null, "\n\r\n\r");
		assertWritten("data: \ndata: \ndata: \ndata: \n\n");
	}

	/** The content cannot forge another field or another event. */
	public void testNoInjectionByData() throws IOException {
		_stream.event("e", null, "x\n\nevent: reset\rid: 7");
		assertWritten("event: e\ndata: x\ndata: \ndata: event: reset\ndata: id: 7\n\n");
	}

	/** A name or an identifier must not contain anything that ends the field. */
	public void testInvalidField() throws IOException {
		for (String value : new String[] { "a\nb", "a\rb", "a\r\nb", "a\0b", "\n" }) {
			assertInvalid(() -> _stream.event(value, "1", ""));
			assertInvalid(() -> _stream.event("e", value, ""));
			assertInvalid(() -> _stream.id(value));
		}
		assertWritten("");
	}

	/** An event without content is an event nevertheless: without the field, a client ignores it. */
	public void testEmptyData() throws IOException {
		_stream.event("e", "1", "");
		assertWritten("event: e\nid: 1\ndata: \n\n");
	}

	/** An identifier without content. */
	public void testId() throws IOException {
		_stream.id("17");
		assertWritten("id: 17\n\n");
	}

	/** The content is sent in UTF-8. */
	public void testEncoding() throws IOException {
		_stream.event("geändert", null, "Größe \uD83D\uDE00");
		assertWritten("event: geändert\ndata: Größe \uD83D\uDE00\n\n");
	}

	/** The comments, of which the first fills the buffer of a proxy. */
	public void testComments() throws IOException {
		_stream.open();
		String opening = _body.toString(StandardCharsets.UTF_8);
		assertTrue(opening.startsWith(": connected"));
		assertTrue(opening.endsWith("\n\n"));
		assertEquals("A single line.", opening.length() - 2, opening.indexOf('\n'));
		assertTrue(opening.length() > 2048);
		_body.reset();

		_stream.keepAlive();
		assertWritten(": keepalive\n\n");
	}

	/** The headers of the response. */
	public void testHeaders() {
		EventStreamWriter.prepare(response(_body));
		assertEquals(Map.of(
			"setContentType", "text/event-stream",
			"setCharacterEncoding", "UTF-8",
			"Cache-Control", "no-cache",
			"X-Accel-Buffering", "no"), _headers);
	}

	/** The loss of the client is reported by the write that notices it. */
	public void testConnectionLost() throws IOException {
		EventStreamWriter stream = new EventStreamWriter(response(new OutputStream() {
			@Override
			public void write(int b) throws IOException {
				throw new IOException("Broken pipe");
			}
		}));
		try {
			stream.keepAlive();
			fail("The client is gone.");
		} catch (ConnectionLostException ex) {
			// Expected.
		}
	}

	private interface Write {
		void run() throws IOException;
	}

	private static void assertInvalid(Write write) throws IOException {
		try {
			write.run();
		} catch (IllegalArgumentException ex) {
			return;
		}
		fail("Invalid value accepted.");
	}

	private void assertWritten(String expected) {
		assertEquals(expected, _body.toString(StandardCharsets.UTF_8));
		_body.reset();
	}

	private HttpServletResponse response(OutputStream body) {
		PrintWriter writer = new PrintWriter(new OutputStreamWriter(body, StandardCharsets.UTF_8));
		return (HttpServletResponse) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { HttpServletResponse.class }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "getWriter":
						return writer;
					case "setHeader":
						_headers.put((String) args[0], args[1]);
						return null;
					default:
						_headers.put(method.getName(), args[0]);
						return null;
				}
			});
	}

}
