/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.http.HttpServletRequest;

import junit.framework.AssertionFailedError;

import test.com.top_logic.service.openapi.server.impl.CapturingHttpServletResponse;

import com.top_logic.layout.servlet.EventStreamWriter;

/**
 * The client of an event stream, together with the request as the web server presents it.
 */
final class StreamClient {

	/** A received event. The name of an event without data is <code>null</code>. */
	record Received(String id, String name, String data) {
		// Pure data.
	}

	/** Upper limit of the time for a condition that is expected to be fulfilled. */
	static final long TIMEOUT = 60_000;

	private final Map<String, String> _headers = new HashMap<>();

	private final Map<String, Object> _attributes = new HashMap<>();

	private final List<AsyncListener> _listeners = new CopyOnWriteArrayList<>();

	private final HttpServletRequest _request;

	private final CapturingHttpServletResponse _response;

	private final AsyncContext _context;

	/** Guards all fields below. */
	private final Object _lock = new Object();

	private final StringBuilder _body = new StringBuilder();

	private boolean _completed;

	private boolean _started;

	private boolean _blocked;

	private boolean _writing;

	private boolean _gone;

	private boolean _startFails;

	StreamClient() {
		PrintWriter writer = new PrintWriter(new Connection());
		_response = new CapturingHttpServletResponse() {
			@Override
			public PrintWriter getWriter() {
				return writer;
			}
		};
		_context = proxy(AsyncContext.class, (method, args) -> {
			switch (method) {
				case "getResponse":
					checkActive();
					return _response;
				case "complete":
					synchronized (_lock) {
						checkActive();
						_completed = true;
						_lock.notifyAll();
					}
					for (AsyncListener listener : _listeners) {
						listener.onComplete(new AsyncEvent(context()));
					}
					return null;
				case "addListener":
					_listeners.add((AsyncListener) args[0]);
					return null;
				case "setTimeout":
					return null;
				default:
					throw new UnsupportedOperationException(method);
			}
		});
		_request = proxy(HttpServletRequest.class, (method, args) -> {
			checkActive();
			switch (method) {
				case "getHeader":
					return _headers.get(((String) args[0]).toLowerCase());
				case "getAttribute":
					return _attributes.get(args[0]);
				case "setAttribute":
					return _attributes.put((String) args[0], args[1]);
				case "removeAttribute":
					return _attributes.remove(args[0]);
				case "startAsync":
					if (_startFails) {
						throw new IllegalStateException("Not supported.");
					}
					_started = true;
					return context();
				default:
					throw new UnsupportedOperationException(method);
			}
		});
	}

	private interface Handler {
		Object call(String method, Object[] args) throws Throwable;
	}

	private static <T> T proxy(Class<T> type, Handler handler) {
		return type.cast(Proxy.newProxyInstance(StreamClient.class.getClassLoader(), new Class<?>[] { type },
			(proxy, method, args) -> switch (method.getName()) {
				case "hashCode" -> System.identityHashCode(proxy);
				case "equals" -> proxy == args[0];
				case "toString" -> type.getSimpleName();
				default -> handler.call(method.getName(), args);
			}));
	}

	private AsyncContext context() {
		return _context;
	}

	/** A web server uses the objects of an ended request for the next one. */
	private void checkActive() {
		synchronized (_lock) {
			if (_completed) {
				throw new IllegalStateException("The request has ended.");
			}
		}
	}

	HttpServletRequest request() {
		return _request;
	}

	CapturingHttpServletResponse response() {
		return _response;
	}

	StreamClient header(String name, String value) {
		_headers.put(name.toLowerCase(), value);
		return this;
	}

	StreamClient lastEventId(String id) {
		return header(EventStreamWriter.LAST_EVENT_ID_HEADER, id);
	}

	/** Lets the web server refuse an asynchronous request. */
	void failStart() {
		_startFails = true;
	}

	/** Whether the request was started asynchronously. */
	boolean isStarted() {
		return _started;
	}

	/** Whether to stop reading, so that the server cannot write. */
	void setBlocked(boolean value) {
		synchronized (_lock) {
			_blocked = value;
			_lock.notifyAll();
		}
	}

	/** Closes the connection. The server notices this with the next write. */
	void disconnect() {
		synchronized (_lock) {
			_gone = true;
			_blocked = false;
			_lock.notifyAll();
		}
	}

	/** Lets the web server report a failure of the connection. */
	void failRequest(Throwable failure) throws IOException {
		for (AsyncListener listener : _listeners) {
			listener.onError(new AsyncEvent(_context, _request, _response, failure));
		}
	}

	boolean isCompleted() {
		synchronized (_lock) {
			return _completed;
		}
	}

	void awaitCompleted() {
		await("end of the request", () -> _completed);
	}

	/** Waits until the server is stuck in writing to this client. */
	void awaitWriteBlocked() {
		await("blocked write", () -> _writing);
	}

	/** Waits until the stream is open. */
	StreamClient awaitOpen() {
		await("open stream", () -> !received().isEmpty());
		return this;
	}

	/** Waits until at least the given number of events has been received. */
	List<Received> awaitEvents(int count) {
		await(count + " events", () -> events().size() >= count);
		return events();
	}

	/** Waits until at least the given number of events and signs of life has been received. */
	List<Received> awaitReceived(int count) {
		await(count + " signs of life", () -> received().size() >= count);
		return received();
	}

	/** Waits until the last thing received fulfills the given condition. */
	void awaitPosition(Predicate<Received> condition) {
		await("position", () -> condition.test(received().getLast()));
	}

	/** The events with data. */
	List<Received> events() {
		return received().stream().filter(event -> event.name() != null).toList();
	}

	/** The data of the events. */
	List<String> data() {
		return events().stream().map(Received::data).toList();
	}

	/** The position after everything received. */
	String position() {
		return received().getLast().id();
	}

	/** Everything received. */
	List<Received> received() {
		String body;
		synchronized (_lock) {
			body = _body.toString();
		}
		List<Received> result = new ArrayList<>();
		int start = 0;
		for (int end; (end = body.indexOf("\n\n", start)) >= 0; start = end + 2) {
			String id = null;
			String name = null;
			String data = null;
			for (String line : body.substring(start, end).split("\n")) {
				if (line.startsWith(":")) {
					continue;
				}
				String value = line.substring(line.indexOf(':') + 1).stripLeading();
				switch (line.substring(0, line.indexOf(':'))) {
					case EventStreamWriter.ID_FIELD -> id = value;
					case EventStreamWriter.EVENT_FIELD -> name = value;
					case EventStreamWriter.DATA_FIELD -> data = data == null ? value : data + "\n" + value;
					default -> throw new AssertionFailedError("Unexpected line: " + line);
				}
			}
			if (id != null) {
				result.add(new Received(id, name, data));
			}
		}
		return result;
	}

	private interface Condition {
		boolean isFulfilled();
	}

	private void await(String description, Condition condition) {
		long stop = System.currentTimeMillis() + TIMEOUT;
		synchronized (_lock) {
			while (!condition.isFulfilled()) {
				long rest = stop - System.currentTimeMillis();
				if (rest <= 0) {
					throw new AssertionFailedError("Timeout waiting for " + description + ", received: " + _body);
				}
				try {
					_lock.wait(rest);
				} catch (InterruptedException ex) {
					throw new AssertionError(ex);
				}
			}
		}
	}

	private final class Connection extends Writer {

		@Override
		public void write(char[] buffer, int offset, int length) throws IOException {
			synchronized (_lock) {
				_writing = true;
				_lock.notifyAll();
				while (_blocked) {
					try {
						_lock.wait();
					} catch (InterruptedException ex) {
						throw new IOException(ex);
					}
				}
				_writing = false;
				if (_gone) {
					throw new IOException("Broken pipe");
				}
				_body.append(buffer, offset, length);
				_lock.notifyAll();
			}
		}

		@Override
		public void flush() throws IOException {
			synchronized (_lock) {
				if (_gone) {
					throw new IOException("Broken pipe");
				}
			}
		}

		@Override
		public void close() {
			// Nothing to do.
		}
	}

}
