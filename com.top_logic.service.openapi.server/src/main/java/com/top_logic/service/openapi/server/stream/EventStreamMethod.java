/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.servlet.AsyncRequestListener;
import com.top_logic.layout.servlet.EventStreamWriter;
import com.top_logic.service.openapi.server.impl.ComputationFailure;
import com.top_logic.service.openapi.server.impl.ServiceMethod;
import com.top_logic.service.openapi.server.impl.ServiceRequest;
import com.top_logic.service.openapi.server.stream.EventStreams.Slot;

/**
 * {@link ServiceMethod} that answers a request with an {@link EventStream}.
 */
public class EventStreamMethod implements ServiceMethod {

	/**
	 * Name of the event that tells the client to load its data again, because it has missed events that
	 * cannot be delivered any more.
	 */
	public static final String RESET_EVENT = "reset";

	/** The content of the {@link #RESET_EVENT}. */
	public static final String RESET_DATA = "{}";

	private final String _path;

	private final List<ChangeEventSource> _changes;

	private final List<DueDateEventSource> _dates;

	private final boolean _withoutSecurity;

	private final long _replayDuration;

	private final Supplier<EventStreams> _streams;

	/**
	 * Creates an {@link EventStreamMethod}.
	 *
	 * @param path
	 *        The path of the operation, for messages.
	 * @param sources
	 *        The events.
	 * @param withoutSecurity
	 *        Whether to send events regardless of the rights of the account.
	 * @param replayDuration
	 *        How old a position may be to be continued, in milliseconds.
	 * @param streams
	 *        The active streams of the server.
	 */
	EventStreamMethod(String path, List<EventSource<?>> sources, boolean withoutSecurity, long replayDuration,
			Supplier<EventStreams> streams) {
		_path = path;
		_changes = select(ChangeEventSource.class, sources);
		_dates = select(DueDateEventSource.class, sources);
		_withoutSecurity = withoutSecurity;
		_replayDuration = replayDuration;
		_streams = streams;
	}

	private static <T> List<T> select(Class<T> type, List<EventSource<?>> sources) {
		return sources.stream().filter(type::isInstance).map(type::cast).toList();
	}

	/** The path of the operation. */
	String getPath() {
		return _path;
	}

	/** The sources of changes. */
	List<ChangeEventSource> getChanges() {
		return _changes;
	}

	/** The sources of dates. */
	List<DueDateEventSource> getDates() {
		return _dates;
	}

	/** Whether events are sent regardless of the rights of the account. */
	boolean isWithoutSecurity() {
		return _withoutSecurity;
	}

	/** How old a position may be to be continued, in milliseconds. */
	long getReplayDuration() {
		return _replayDuration;
	}

	@Override
	public void handle(ServiceRequest request, Map<String, Object> arguments, HttpServletResponse resp)
			throws ComputationFailure {
		EventStreams streams = _streams.get();
		Slot slot = streams.acquire(request.getAccount(), resp);
		AsyncContext context = null;
		boolean started = false;
		try {
			HttpServletRequest httpRequest = request.getRequest();
			String lastEventId = httpRequest.getHeader(EventStreamWriter.LAST_EVENT_ID_HEADER);
			context = httpRequest.startAsync();
			context.setTimeout(0);
			EventStreamWriter.prepare(resp);
			new EventStream(this, streams, slot, request, arguments, context, lastEventId).start();
			started = true;
		} finally {
			if (!started) {
				slot.release();
				if (context != null) {
					AsyncRequestListener.complete(context);
				}
			}
		}
	}

	/**
	 * Not supported, since a stream needs the {@link ServiceRequest request}.
	 */
	@Override
	public void handleRequest(Person account, Map<String, Object> arguments, HttpServletResponse resp) {
		throw new UnsupportedOperationException("An event stream can only answer a request.");
	}

}
