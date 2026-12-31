/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.Logger;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.server.impl.ComputationFailure;
import com.top_logic.util.Resources;

/**
 * The open {@link EventStream}s of a server: limits their number and provides the threads in which
 * they work.
 *
 * <p>
 * There are as many threads as allowed streams. A stream occupies at most one of them, also if its
 * client does not read, so that no stream waits for another one.
 * </p>
 */
public class EventStreams {

	/**
	 * The intervals in milliseconds, at which each stream becomes active without an event.
	 *
	 * @param heartbeat
	 *        Interval of the signs of life that keep the connection open.
	 * @param login
	 *        Interval at which the login of the account is checked again.
	 * @param refresh
	 *        Interval at which a stream looks for events, although it has not been notified about any
	 *        change. This finds dates that depend on objects of other types.
	 * @param retry
	 *        The time to wait after an unexpected failure.
	 */
	public record Intervals(long heartbeat, long login, long refresh, long retry) {

		/** The intervals of a server. */
		public static final Intervals DEFAULT = new Intervals(15_000, 60_000, 600_000, 60_000);

	}

	/**
	 * The permission for one open stream.
	 */
	class Slot {

		private final ObjectKey _account;

		private boolean _released;

		Slot(ObjectKey account) {
			_account = account;
		}

		/**
		 * Allows another stream. Has no effect, if it is called again.
		 */
		void release() {
			synchronized (_lock) {
				if (_released) {
					return;
				}
				_released = true;
				_total--;
				if (_account != null) {
					_byAccount.computeIfPresent(_account, (key, count) -> count == 1 ? null : count - 1);
				}
			}
		}

	}

	private static final int TOO_MANY_REQUESTS = 429;

	private static final String RETRY_AFTER_HEADER = "Retry-After";

	private static final String RETRY_AFTER_SECONDS = "60";

	private static final int THREAD_KEEP_ALIVE_SECONDS = 60;

	private static final int SHUTDOWN_TIMEOUT_SECONDS = 5;

	private final int _maxStreams;

	private final int _maxStreamsPerAccount;

	private final Clock _clock;

	private final Intervals _intervals;

	private final ThreadPoolExecutor _executor;

	/** Guards all fields below. */
	private final Object _lock = new Object();

	private int _total;

	private final Map<ObjectKey, Integer> _byAccount = new HashMap<>();

	private final Set<EventStream> _streams = new LinkedHashSet<>();

	private boolean _shutDown;

	/**
	 * Creates {@link EventStreams}.
	 *
	 * @param maxStreams
	 *        The maximum number of open streams. No stream is allowed, if it is not positive.
	 * @param maxStreamsPerAccount
	 *        The maximum number of open streams of an account. Requests without account are not limited
	 *        by this number.
	 */
	public EventStreams(int maxStreams, int maxStreamsPerAccount) {
		this(maxStreams, maxStreamsPerAccount, Clock.systemUTC(), Intervals.DEFAULT);
	}

	/**
	 * Creates {@link EventStreams} with another time source and other intervals.
	 */
	EventStreams(int maxStreams, int maxStreamsPerAccount, Clock clock, Intervals intervals) {
		_maxStreams = maxStreams;
		_maxStreamsPerAccount = maxStreamsPerAccount;
		_clock = clock;
		_intervals = intervals;

		int threads = Math.max(1, maxStreams);
		AtomicInteger number = new AtomicInteger();
		_executor = new ThreadPoolExecutor(threads, threads, THREAD_KEEP_ALIVE_SECONDS, TimeUnit.SECONDS,
			new LinkedBlockingQueue<>(), job -> {
				Thread thread = new Thread(job, "openapi-event-stream-" + number.incrementAndGet());
				thread.setDaemon(true);
				return thread;
			});
		_executor.allowCoreThreadTimeOut(true);
	}

	Clock clock() {
		return _clock;
	}

	Intervals intervals() {
		return _intervals;
	}

	/** The threads for timers. They must not be blocked. */
	ScheduledExecutorService timers() {
		return SchedulerService.getInstance();
	}

	/**
	 * Executes the given job of a stream in a thread of this server.
	 *
	 * @throws java.util.concurrent.RejectedExecutionException
	 *         If the server has been shut down.
	 */
	void execute(Runnable job) {
		_executor.execute(job);
	}

	/**
	 * Requests the permission for a stream of the given account.
	 *
	 * @param account
	 *        The account, <code>null</code> for a request without account.
	 * @param response
	 *        Receives the time after which the client may try again, if there is no permission.
	 * @throws ComputationFailure
	 *         If the number of streams is exhausted.
	 */
	Slot acquire(Person account, HttpServletResponse response) throws ComputationFailure {
		ObjectKey key = account == null ? null : account.tId();
		synchronized (_lock) {
			if (_shutDown || _total >= _maxStreams) {
				response.setHeader(RETRY_AFTER_HEADER, RETRY_AFTER_SECONDS);
				throw new ComputationFailure(Resources.getInstance().getString(I18NConstants.ERROR_TOO_MANY_STREAMS),
					null, HttpServletResponse.SC_SERVICE_UNAVAILABLE);
			}
			if (key != null) {
				if (_byAccount.getOrDefault(key, 0) >= _maxStreamsPerAccount) {
					response.setHeader(RETRY_AFTER_HEADER, RETRY_AFTER_SECONDS);
					throw new ComputationFailure(
						Resources.getInstance().getString(I18NConstants.ERROR_TOO_MANY_STREAMS_OF_ACCOUNT), null,
						TOO_MANY_REQUESTS);
				}
				_byAccount.merge(key, 1, Integer::sum);
			}
			_total++;
			return new Slot(key);
		}
	}

	/**
	 * Adds a stream that must end, when the server is shut down.
	 *
	 * @return Whether the server is still active.
	 */
	boolean add(EventStream stream) {
		synchronized (_lock) {
			return !_shutDown && _streams.add(stream);
		}
	}

	void remove(EventStream stream) {
		synchronized (_lock) {
			_streams.remove(stream);
		}
	}

	/** The streams that have not ended. */
	List<EventStream> getStreams() {
		synchronized (_lock) {
			return List.copyOf(_streams);
		}
	}

	/**
	 * The number of streams that are allowed and have not ended.
	 */
	int size() {
		synchronized (_lock) {
			return _total;
		}
	}

	/**
	 * Ends all streams.
	 *
	 * <p>
	 * Waits a short time, until the streams no longer access data. A thread that writes to a client
	 * that does not read is not waited for any longer. It ends, when the web server gives up writing.
	 * </p>
	 */
	public void shutDown() {
		List<EventStream> streams;
		synchronized (_lock) {
			_shutDown = true;
			streams = List.copyOf(_streams);
		}
		streams.forEach(EventStream::end);
		_executor.shutdown();
		try {
			if (!_executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				Logger.warn("Event streams still active after shutdown: " + _executor.getActiveCount(),
					EventStreams.class);
			}
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

}
