/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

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
import java.util.function.Supplier;

import com.top_logic.basic.TLID;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.error.TopLogicException;

/**
 * The open connections of persons to {@link PersonalService}s, one per person, service and account.
 *
 * <p>
 * A connection opens when the person first needs the service, and carries the sign-in of this person
 * only. It closes after a time without use. When the pool is full, the connection that was not used for
 * the longest time closes, unless it is in use right now.
 * </p>
 *
 * <p>
 * A connection that leaves the pool, e.g. after a new sign-in of the person, serves no further
 * call. A call that uses it right now ends with it: the connection closes when the last such call
 * ends.
 * </p>
 *
 * <p>
 * Several calls may use the same connection at once. A connection that serves only one call at a time
 * orders them itself.
 * </p>
 *
 * @param <C>
 *        The type of the connections.
 */
public class PersonalConnectionPool<C extends PersonalConnectionPool.Connection> {

	/**
	 * A connection of one person to a service.
	 */
	public interface Connection {

		/**
		 * Opens the connection, on the thread of the call that needs it first.
		 *
		 * @throws SignInRequiredException
		 *         If the person has no usable sign-in at the service, or the service rejected it.
		 */
		void connect();

		/**
		 * Whether the connection is open. A connection that got lost is closed and replaced.
		 */
		boolean isConnected();

		/**
		 * Closes the connection, also one that is not open.
		 */
		void close();

	}

	/** The longest time between two looks for connections without use. */
	private static final long MAX_CHECK_SECONDS = 30;

	private final String _threadName;

	private final int _maxConnections;

	private final long _idleSeconds;

	/**
	 * The connections, the one used longest ago first. Guards the use counts and the times of
	 * use of all entries.
	 */
	private final LinkedHashMap<Key, Entry<C>> _entries = new LinkedHashMap<>(16, 0.75f, true);

	/** Whether the pool opens no connection any more. Guarded by {@link #_entries}. */
	private boolean _stopped;

	/** Closes connections, <code>null</code> before {@link #start()} and after {@link #stop()}. */
	private ScheduledThreadPoolExecutor _worker;

	/**
	 * Creates a pool of at most the given number of connections, over all persons and services, each
	 * closing after the given seconds without use.
	 *
	 * @param threadName
	 *        The name of the thread that closes connections.
	 */
	public PersonalConnectionPool(String threadName, int maxConnections, int idleSeconds) {
		_threadName = threadName;
		_maxConnections = maxConnections;
		_idleSeconds = idleSeconds;
	}

	/**
	 * Starts closing connections without use.
	 */
	public synchronized void start() {
		synchronized (_entries) {
			_stopped = false;
		}
		ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, task -> {
			Thread thread = new Thread(task, _threadName);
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
	public void stop() {
		List<Entry<C>> unused = new ArrayList<>();
		synchronized (_entries) {
			_stopped = true;
			for (Entry<C> entry : _entries.values()) {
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
		for (Entry<C> entry : unused) {
			entry.close();
		}
	}

	/**
	 * Runs the given action with the connection of the given person to the given service, and opens the
	 * connection first if needed.
	 *
	 * <p>
	 * When the action or the opening ends with a {@link SignInRequiredException}, the connection closes,
	 * so that the next call after a new sign-in starts with a new one.
	 * </p>
	 *
	 * @param account
	 *        The account at the service, <code>null</code> for a service without
	 *        {@link PersonalService#multipleAccounts() several accounts}.
	 * @param newConnection
	 *        Creates the connection, not yet open.
	 * @throws SignInRequiredException
	 *         If the person has no usable sign-in at the service, or the service rejected it.
	 * @throws TopLogicException
	 *         If the pool is full and all connections are in use.
	 * @throws IllegalStateException
	 *         If the pool is stopped.
	 */
	public <T> T use(Person person, PersonalService service, String account, Supplier<? extends C> newConnection,
			Function<? super C, T> action) {
		while (true) {
			Entry<C> entry = acquire(person, service, account, newConnection);
			try {
				C connection = entry.connected();
				if (connection == null) {
					// Closed meanwhile, e.g. after a new sign-in of the person: take a new one.
					continue;
				}
				return action.apply(connection);
			} catch (RuntimeException ex) {
				RuntimeException failure = failure(service, ex);
				if (failure instanceof SignInRequiredException) {
					discard(entry);
				}
				throw failure;
			} finally {
				release(entry);
			}
		}
	}

	/**
	 * What a failure of the opening or of an action means for the caller.
	 *
	 * <p>
	 * A pool whose connections report a rejected sign-in in another way returns a
	 * {@link SignInRequiredException} for it. It has no cause that holds the credentials of the person.
	 * </p>
	 *
	 * @return The failure to throw in place of the given one, by default the given one.
	 */
	protected RuntimeException failure(PersonalService service, RuntimeException ex) {
		return ex;
	}

	/**
	 * Closes the connection of the given person to the given service, if there is one.
	 *
	 * @param service
	 *        The {@link PersonalService#name() name} of the service.
	 * @param account
	 *        See {@link #use(Person, PersonalService, String, Supplier, Function)}.
	 */
	public void close(Person person, String service, String account) {
		boolean unused;
		Entry<C> entry;
		synchronized (_entries) {
			entry = _entries.remove(new Key(person.tIdLocal(), service, account));
			unused = entry != null && leave(entry);
		}
		if (unused) {
			closeLater(entry);
		}
	}

	private Entry<C> acquire(Person person, PersonalService service, String account,
			Supplier<? extends C> newConnection) {
		Key key = new Key(person.tIdLocal(), service.name(), account);
		Entry<C> evicted = null;
		Entry<C> entry;
		synchronized (_entries) {
			if (_stopped) {
				throw new IllegalStateException("The connections of persons to service '" + service.name()
					+ "' are stopped.");
			}
			entry = _entries.get(key);
			if (entry == null) {
				if (_entries.size() >= _maxConnections) {
					evicted = leastRecentlyUsedUnused();
					if (evicted == null) {
						throw new TopLogicException(I18NConstants.ERROR_CONNECTIONS_EXHAUSTED__SERVICE_MAX
							.fill(service.label(), Integer.valueOf(_maxConnections)));
					}
					_entries.remove(evicted._key);
					leave(evicted);
				}
				entry = new Entry<>(key, service, newConnection);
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

	private void release(Entry<C> entry) {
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

	private void discard(Entry<C> entry) {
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
	private static boolean leave(Entry<?> entry) {
		// Callers that hold the entry already must not open it again.
		entry._closed = true;
		return entry._users == 0;
	}

	/** The entry used longest ago that nobody uses right now, <code>null</code> if there is none. */
	private Entry<C> leastRecentlyUsedUnused() {
		for (Entry<C> entry : _entries.values()) {
			if (entry._users == 0) {
				return entry;
			}
		}
		return null;
	}

	private void closeUnused() {
		long now = System.nanoTime();
		long idle = TimeUnit.SECONDS.toNanos(_idleSeconds);
		List<Entry<C>> unused = new ArrayList<>();
		synchronized (_entries) {
			for (Iterator<Entry<C>> it = _entries.values().iterator(); it.hasNext();) {
				Entry<C> entry = it.next();
				if (entry._users == 0 && now - entry._lastUsed >= idle) {
					it.remove();
					leave(entry);
					unused.add(entry);
				}
			}
		}
		for (Entry<C> entry : unused) {
			entry.close();
		}
	}

	/**
	 * Closes the given entry on the worker: closing may tell the service, which can take a while.
	 */
	private void closeLater(Entry<C> entry) {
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

	/** The key of a connection. */
	private record Key(TLID person, String service, String account) {
		// Pure data.
	}

	/** The connection of one person to one service. */
	private static final class Entry<C extends Connection> {

		private final Key _key;

		private final PersonalService _service;

		private final Supplier<? extends C> _newConnection;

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
		private C _connection;

		/**
		 * The opening of the connection by the first caller, <code>null</code> while none runs.
		 * Guarded by this entry.
		 */
		private CompletableFuture<C> _opening;

		Entry(Key key, PersonalService service, Supplier<? extends C> newConnection) {
			_key = key;
			_service = service;
			_newConnection = newConnection;
		}

		/**
		 * The open connection, opened first if needed.
		 *
		 * <p>
		 * The first caller opens it on its own thread, because the credentials of the person need
		 * the context of the caller. Callers that come meanwhile wait for this opening, and the stop
		 * of the run of a caller ends its wait. No lock is held while the service is asked, so a
		 * service without an answer holds up neither the close of the entry nor a stopped run.
		 * </p>
		 *
		 * @return The connection, <code>null</code> when the entry left the pool.
		 */
		C connected() {
			while (true) {
				CompletableFuture<C> opening;
				boolean opener = false;
				C lost = null;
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
				C connection = awaitOpening(opening);
				if (connection != null || _closed) {
					return connection;
				}
				// The run of the opener was stopped: open it here.
			}
		}

		private C open(CompletableFuture<C> opening) {
			C connection = _newConnection.get();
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
		 * The opener waits for the service at most as long as the timeouts of the requests allow, so
		 * this wait ends too.
		 * </p>
		 *
		 * @return The connection; <code>null</code> when the entry left the pool, or when the run
		 *         of the opener was stopped.
		 */
		private C awaitOpening(CompletableFuture<C> opening) {
			try {
				return _service.await(opening, Long.MAX_VALUE, TimeUnit.NANOSECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new CancellationException(
					"The wait for the connection to service '" + _service.name() + "' was interrupted.");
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
			C connection;
			synchronized (this) {
				_closed = true;
				connection = _connection;
				_connection = null;
			}
			if (connection != null) {
				// May tell the service: outside the lock, which callers need.
				connection.close();
			}
		}
	}

}
