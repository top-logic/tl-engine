/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.basic.TLID;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.error.TopLogicException;

/**
 * The open connections of persons to MCP servers in the context of the person, one per person and
 * server.
 *
 * <p>
 * A connection opens when the person first needs the server, and has an MCP session of its own.
 * It closes after a time without use. When the pool is full, the connection that was not used for
 * the longest time closes, unless it is in use right now.
 * </p>
 *
 * <p>
 * A connection that leaves the pool, e.g. after a new sign-in of the person, serves no further
 * call. A call that uses it right now ends with it: the connection closes when the last such call
 * ends.
 * </p>
 */
final class McpUserConnectionPool {

	/** The longest time between two looks for connections without use. */
	private static final long MAX_CHECK_SECONDS = 30;

	private final int _maxConnections;

	private final long _idleSeconds;

	/**
	 * The connections, the one used longest ago first. Guards the use counts and the times of
	 * use of all entries.
	 */
	private final LinkedHashMap<Key, Entry> _entries = new LinkedHashMap<>(16, 0.75f, true);

	/** Whether the pool opens no connection any more. Guarded by {@link #_entries}. */
	private boolean _stopped;

	/** Closes connections, <code>null</code> before {@link #start()} and after {@link #stop()}. */
	private ScheduledThreadPoolExecutor _worker;

	/**
	 * Creates a {@link McpUserConnectionPool}.
	 *
	 * @param maxConnections
	 *        The highest number of open connections, over all persons and servers.
	 * @param idleSeconds
	 *        The time without use after which a connection closes.
	 */
	McpUserConnectionPool(int maxConnections, int idleSeconds) {
		_maxConnections = maxConnections;
		_idleSeconds = idleSeconds;
	}

	/**
	 * Starts closing connections without use.
	 */
	synchronized void start() {
		synchronized (_entries) {
			_stopped = false;
		}
		ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, task -> {
			Thread thread = new Thread(task, "tl-ai-mcp-user-connections");
			thread.setDaemon(true);
			return thread;
		});
		worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
		long period = Math.max(1, Math.min(MAX_CHECK_SECONDS, _idleSeconds / 2));
		worker.scheduleWithFixedDelay(this::closeUnused, period, period, TimeUnit.SECONDS);
		_worker = worker;
	}

	/**
	 * Closes all connections, each as soon as no call uses it, and opens none any more.
	 */
	void stop() {
		List<Entry> unused = new ArrayList<>();
		synchronized (_entries) {
			_stopped = true;
			for (Entry entry : _entries.values()) {
				if (leave(entry)) {
					unused.add(entry);
				}
			}
			_entries.clear();
		}
		ScheduledThreadPoolExecutor worker;
		synchronized (this) {
			worker = _worker;
			_worker = null;
		}
		if (worker != null) {
			// No interrupt: a close may read the sign-in of the person from the database.
			worker.shutdown();
		}
		for (Entry entry : unused) {
			entry.close();
		}
	}

	/**
	 * Runs the given action with the connection of the given person to the given server, and
	 * opens the connection first if needed.
	 *
	 * <p>
	 * When the person has no usable sign-in, or the server rejects it (HTTP 401), the connection
	 * closes, so that the next call after a new sign-in starts a new session.
	 * </p>
	 *
	 * @throws McpSignInRequiredException
	 *         If the person has no usable sign-in at the server, or the server rejected it.
	 * @throws TopLogicException
	 *         If the pool is full and all connections are in use.
	 * @throws IllegalStateException
	 *         If the pool is stopped.
	 */
	<T> T use(Person person, McpUserContextServer server, Function<McpClientConnection, T> action) {
		while (true) {
			Entry entry = acquire(person, server);
			try {
				McpClientConnection connection = entry.connected();
				if (connection == null) {
					// Closed meanwhile, e.g. after a new sign-in of the person: take a new one.
					continue;
				}
				return action.apply(connection);
			} catch (McpSignInRequiredException ex) {
				discard(entry);
				throw ex;
			} catch (CancellationException ex) {
				throw ex;
			} catch (RuntimeException ex) {
				int status = McpClientConnection.refusalStatus(ex);
				if (status == HttpURLConnection.HTTP_UNAUTHORIZED) {
					discard(entry);
					// Without the failure of the library as cause: it holds the token.
					throw new McpSignInRequiredException(server.name(), true);
				}
				if (status == HttpURLConnection.HTTP_FORBIDDEN) {
					// The sign-in is valid and the connection stays: the account lacks a permission.
					// Without the failure of the library as cause, as above.
					throw new McpPermissionDeniedException(server.name(), McpClientConnection.missingScope(ex));
				}
				throw ex;
			} finally {
				release(entry);
			}
		}
	}

	/**
	 * Closes the connection of the given person to the given server, if there is one.
	 */
	void close(Person person, String server) {
		boolean unused;
		Entry entry;
		synchronized (_entries) {
			entry = _entries.remove(new Key(person.tIdLocal(), server));
			unused = entry != null && leave(entry);
		}
		if (unused) {
			closeLater(entry);
		}
	}

	private Entry acquire(Person person, McpUserContextServer server) {
		Key key = new Key(person.tIdLocal(), server.name());
		Entry evicted = null;
		Entry entry;
		synchronized (_entries) {
			if (_stopped) {
				throw new IllegalStateException("The connections to MCP server '" + server.name()
					+ "' in the context of the person are stopped.");
			}
			entry = _entries.get(key);
			if (entry == null) {
				if (_entries.size() >= _maxConnections) {
					evicted = leastRecentlyUsedUnused();
					if (evicted == null) {
						throw new TopLogicException(
							I18NConstants.ERROR_USER_CONNECTIONS_EXHAUSTED__MAX.fill(_maxConnections));
					}
					_entries.remove(evicted._key);
					leave(evicted);
				}
				entry = new Entry(key, person, server);
				_entries.put(key, entry);
			}
			entry._users++;
			entry._lastUsed = System.nanoTime();
		}
		if (evicted != null) {
			closeLater(evicted);
		}
		return entry;
	}

	private void release(Entry entry) {
		boolean last;
		synchronized (_entries) {
			entry._users--;
			entry._lastUsed = System.nanoTime();
			last = entry._closed && entry._users == 0;
		}
		if (last) {
			closeLater(entry);
		}
	}

	private void discard(Entry entry) {
		boolean unused;
		synchronized (_entries) {
			unused = _entries.remove(entry._key, entry) && leave(entry);
		}
		if (unused) {
			closeLater(entry);
		}
	}

	/**
	 * Marks an entry that was taken out of the pool: it serves no further call, and closes when the
	 * last call that uses it ends. Called with the lock on {@link #_entries}.
	 *
	 * @return Whether no call uses the entry, so that the caller closes it now.
	 */
	private static boolean leave(Entry entry) {
		// Callers that hold the entry already must not open it again.
		entry._closed = true;
		return entry._users == 0;
	}

	/** The entry used longest ago that nobody uses right now, <code>null</code> if there is none. */
	private Entry leastRecentlyUsedUnused() {
		for (Entry entry : _entries.values()) {
			if (entry._users == 0) {
				return entry;
			}
		}
		return null;
	}

	private void closeUnused() {
		long now = System.nanoTime();
		long idle = TimeUnit.SECONDS.toNanos(_idleSeconds);
		List<Entry> unused = new ArrayList<>();
		synchronized (_entries) {
			for (Iterator<Entry> it = _entries.values().iterator(); it.hasNext();) {
				Entry entry = it.next();
				if (entry._users == 0 && now - entry._lastUsed >= idle) {
					it.remove();
					leave(entry);
					unused.add(entry);
				}
			}
		}
		for (Entry entry : unused) {
			entry.close();
		}
	}

	/**
	 * Closes the given entry on the worker: closing ends the MCP session at the server, which may
	 * take a while.
	 */
	private void closeLater(Entry entry) {
		ScheduledThreadPoolExecutor worker;
		synchronized (this) {
			worker = _worker;
		}
		if (worker != null) {
			try {
				worker.execute(entry::close);
				return;
			} catch (RejectedExecutionException ex) {
				// Stopping: close here.
			}
		}
		entry.close();
	}

	/**
	 * The key of a connection: the person and the server.
	 */
	private record Key(TLID person, String server) {
		// Pure data.
	}

	/**
	 * The connection of one person to one server.
	 */
	private static final class Entry {

		private final Key _key;

		private final Person _person;

		private final McpUserContextServer _server;

		/** How many calls use the connection right now, guarded by the entries of the pool. */
		private int _users;

		/** When the connection was used last, guarded by the entries of the pool. */
		private long _lastUsed;

		/**
		 * Whether the entry left the pool: it serves no further call and does not open a connection
		 * again. Its connection closes once no call uses it.
		 */
		private volatile boolean _closed;

		/** The connection, <code>null</code> before it opened. Guarded by this entry. */
		private McpClientConnection _connection;

		/**
		 * The opening of the connection by the first caller, <code>null</code> while none runs.
		 * Guarded by this entry.
		 */
		private CompletableFuture<McpClientConnection> _opening;

		Entry(Key key, Person person, McpUserContextServer server) {
			_key = key;
			_person = person;
			_server = server;
		}

		/**
		 * The open connection, opened first if needed.
		 *
		 * <p>
		 * The first caller opens it on its own thread, because the credentials of the person need
		 * the context of the caller. Callers that come meanwhile wait for this opening, and the stop
		 * of the run of a caller ends its wait. No lock is held while the server is asked, so a
		 * server without an answer holds up neither the close of the entry nor a stopped run.
		 * </p>
		 *
		 * @return The connection, <code>null</code> when the entry left the pool.
		 */
		McpClientConnection connected() {
			while (true) {
				CompletableFuture<McpClientConnection> opening;
				boolean opener = false;
				McpClientConnection lost = null;
				synchronized (this) {
					if (_closed) {
						return null;
					}
					if (_connection != null) {
						if (_connection.isConnected()) {
							return _connection;
						}
						// The session got lost and could not be started again.
						lost = _connection;
						_connection = null;
					}
					if (_opening == null) {
						_opening = new CompletableFuture<>();
						opener = true;
					}
					opening = _opening;
				}
				if (lost != null) {
					lost.close();
				}
				if (opener) {
					return open(opening);
				}
				McpClientConnection connection = awaitOpening(opening);
				if (connection != null || _closed) {
					return connection;
				}
				// The run of the opener was stopped: open it here.
			}
		}

		private McpClientConnection open(CompletableFuture<McpClientConnection> opening) {
			McpClientConnection connection = _server.newConnection(_person);
			try {
				connection.connect();
			} catch (RuntimeException | Error ex) {
				connection.close();
				synchronized (this) {
					_opening = null;
				}
				if (ex instanceof CancellationException) {
					// The run of the opener was stopped, not those of the waiting callers.
					opening.complete(null);
				} else {
					opening.completeExceptionally(ex);
				}
				throw ex;
			}
			boolean closed;
			synchronized (this) {
				_opening = null;
				closed = _closed;
				if (!closed) {
					_connection = connection;
				}
			}
			if (closed) {
				connection.close();
				opening.complete(null);
				return null;
			}
			opening.complete(connection);
			return connection;
		}

		/**
		 * Waits for the opening of the connection by another caller.
		 *
		 * <p>
		 * The opener waits for the server at most as long as the timeouts of the requests allow, so
		 * this wait ends too.
		 * </p>
		 *
		 * @return The connection; <code>null</code> when the entry left the pool, or when the run
		 *         of the opener was stopped.
		 */
		private McpClientConnection awaitOpening(CompletableFuture<McpClientConnection> opening) {
			try {
				return RunCancellationBinding.await(opening, Long.MAX_VALUE, TimeUnit.NANOSECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new CancellationException(
					"The wait for the connection to MCP server '" + _server.name() + "' was interrupted.");
			} catch (TimeoutException ex) {
				throw new IllegalStateException("No timeout set.", ex);
			} catch (ExecutionException ex) {
				// The failure of the opener, which the caller handles as if it had opened itself.
				Throwable failure = ex.getCause();
				if (failure instanceof Error error) {
					throw error;
				}
				throw (RuntimeException) failure;
			}
		}

		void close() {
			McpClientConnection connection;
			synchronized (this) {
				_closed = true;
				connection = _connection;
				_connection = null;
			}
			if (connection != null) {
				// Ends the MCP session at the server: outside the lock, which callers need.
				connection.close();
			}
		}
	}

}
