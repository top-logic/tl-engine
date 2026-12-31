/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Writes a stream of server-sent events ({@value #CONTENT_TYPE}) to a response.
 *
 * <p>
 * The headers set by {@link #prepare(HttpServletResponse)} and the padded comment written by
 * {@link #open()} let the stream pass proxies that otherwise hold back a response.
 * </p>
 *
 * <p>
 * Each method writes a complete message and flushes it. A client that is gone is reported as a
 * {@link ConnectionLostException}. Not thread-safe: the caller has to ensure that messages written by different
 * threads do not interleave.
 * </p>
 */
public final class EventStreamWriter {

	/** The content type of an event stream. */
	public static final String CONTENT_TYPE = "text/event-stream";

	/** The request header, in which a client that connects again names the last event it received. */
	public static final String LAST_EVENT_ID_HEADER = "Last-Event-ID";

	/** The field with the name of the event. */
	public static final String EVENT_FIELD = "event";

	/** The field with the identifier the client sends in the {@link #LAST_EVENT_ID_HEADER}. */
	public static final String ID_FIELD = "id";

	/** The field with the content of the event. */
	public static final String DATA_FIELD = "data";

	/**
	 * The client of an event stream has closed its connection, or the network has lost it. This is the
	 * usual end of a stream, not an error.
	 */
	public static final class ConnectionLostException extends IOException {

		/** Creates a {@link ConnectionLostException}. */
		ConnectionLostException() {
			super("The client of the event stream is gone.");
		}
	}

	private static final String FIELD_SEPARATOR = ": ";

	/**
	 * The comment that opens a stream, padded to 2 KB: a proxy that forwards a response only once it
	 * holds a few kilobytes releases the start of the stream at once.
	 */
	private static final String CONNECTED_COMMENT = ": connected" + " ".repeat(2048) + "\n\n";

	private static final String KEEP_ALIVE_COMMENT = ": keepalive\n\n";

	private final ServletResponse _response;

	/**
	 * Creates an {@link EventStreamWriter}.
	 *
	 * @param response
	 *        The {@link #prepare(HttpServletResponse) prepared} response to write to. In an
	 *        asynchronous request, use {@link AsyncContext#getResponse()} for each message: it fails,
	 *        when the request has ended, while the response itself may already serve another request.
	 */
	public EventStreamWriter(ServletResponse response) {
		_response = response;
	}

	/**
	 * Sets the headers of an event stream.
	 */
	public static void prepare(HttpServletResponse response) {
		response.setContentType(CONTENT_TYPE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setHeader("Cache-Control", "no-cache");
		response.setHeader("X-Accel-Buffering", "no");
	}

	/**
	 * Writes the comment that opens the stream.
	 */
	public void open() throws IOException {
		write(CONNECTED_COMMENT);
	}

	/**
	 * Writes a comment, which the client ignores, to keep the connection alive.
	 */
	public void keepAlive() throws IOException {
		write(KEEP_ALIVE_COMMENT);
	}

	/**
	 * Writes an event.
	 *
	 * @param event
	 *        The name of the event, <code>null</code> for an event without a name.
	 * @param id
	 *        The identifier of the event, <code>null</code> to keep the last one.
	 * @param data
	 *        The content, may have several lines.
	 * @throws IllegalArgumentException
	 *         If the name or the identifier contains a line break or a NUL character.
	 */
	public void event(String event, String id, String data) throws IOException {
		StringBuilder message = new StringBuilder(data.length() + 64);
		appendField(message, EVENT_FIELD, event);
		appendField(message, ID_FIELD, id);
		appendData(message, data);
		message.append('\n');
		write(message.toString());
	}

	/**
	 * Writes an identifier without an event: the client remembers it, but notices nothing else.
	 *
	 * @throws IllegalArgumentException
	 *         If the identifier contains a line break or a NUL character.
	 */
	public void id(String id) throws IOException {
		StringBuilder message = new StringBuilder();
		appendField(message, ID_FIELD, id);
		message.append('\n');
		write(message.toString());
	}

	private static void appendField(StringBuilder message, String field, String value) {
		if (value == null) {
			return;
		}
		for (int n = 0, length = value.length(); n < length; n++) {
			char ch = value.charAt(n);
			if (ch == '\n' || ch == '\r' || ch == '\0') {
				throw new IllegalArgumentException(
					"Invalid character with code " + (int) ch + " in the field '" + field + "' of an event.");
			}
		}
		message.append(field).append(FIELD_SEPARATOR).append(value).append('\n');
	}

	/** Each line of the content needs a field of its own. */
	private static void appendData(StringBuilder message, String data) {
		int length = data.length();
		int start = 0;
		while (true) {
			int end = start;
			while (end < length && data.charAt(end) != '\n' && data.charAt(end) != '\r') {
				end++;
			}
			message.append(DATA_FIELD).append(FIELD_SEPARATOR).append(data, start, end).append('\n');
			if (end == length) {
				return;
			}
			boolean crLf = data.charAt(end) == '\r' && end + 1 < length && data.charAt(end + 1) == '\n';
			start = end + (crLf ? 2 : 1);
		}
	}

	private void write(String message) throws IOException {
		PrintWriter writer = _response.getWriter();
		writer.write(message);
		writer.flush();
		if (writer.checkError()) {
			throw new ConnectionLostException();
		}
	}

}
