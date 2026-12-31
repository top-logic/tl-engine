/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import com.top_logic.basic.Logger;
import com.top_logic.basic.sched.DaemonThreadFactory;

/**
 * Computes a number of independent values without letting a slow or failing one hold up the others.
 *
 * <p>
 * The values are normally computed one after the other. A computation taking too long continues in its
 * thread, while the next ones are started in another one. Its result is used, if it is there in time. It
 * is not started again, before it has ended.
 * </p>
 *
 * @param <K>
 *        Identifies a value.
 * @param <V>
 *        The type of the values.
 */
class ConcurrentEvaluator<K, V> implements AutoCloseable {

	/** Milliseconds, after which the next computation is started, although the current one is still running. */
	private final long _patience;

	/** Milliseconds, for which all computations together may delay the others. */
	private final long _timeout;

	private final ExecutorService _executor;

	/** All computations somebody waits for. */
	private final Set<Future<V>> _pending = ConcurrentHashMap.newKeySet();

	/** Computations of former calls that have not ended, by the identifier of their value. */
	private final Map<K, Future<V>> _overdue = new HashMap<>();

	/**
	 * Creates a {@link ConcurrentEvaluator}.
	 *
	 * @param threadName
	 *        Name of the threads computing the values.
	 * @param patience
	 *        Milliseconds, after which the next computation is started, although the current one is still
	 *        running.
	 * @param timeout
	 *        Milliseconds to wait for all computations together.
	 */
	ConcurrentEvaluator(String threadName, long patience, long timeout) {
		_patience = patience;
		_timeout = timeout;
		_executor = Executors.newCachedThreadPool(
			DaemonThreadFactory.daemonThreadFactory(action -> new Thread(action, threadName)));
	}

	/**
	 * Computes the given values.
	 *
	 * <p>
	 * Must be called by one thread at a time.
	 * </p>
	 *
	 * @param computations
	 *        The computations by the identifier of their value.
	 * @return The values that were computed in time and are not <code>null</code>.
	 */
	Map<K, V> evaluate(Map<K, ? extends Supplier<? extends V>> computations) {
		Map<K, V> result = new LinkedHashMap<>();
		_overdue.values().removeIf(Future::isDone);

		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(_timeout);
		List<Entry<K, Future<V>>> late = new ArrayList<>();
		for (Entry<K, ? extends Supplier<? extends V>> computation : computations.entrySet()) {
			K key = computation.getKey();
			if (_overdue.containsKey(key)) {
				continue;
			}
			Future<V> future;
			try {
				future = _executor.submit(() -> computation.getValue().get());
			} catch (RejectedExecutionException ex) {
				// Closed meanwhile.
				break;
			}
			_pending.add(future);
			if (_executor.isShutdown()) {
				future.cancel(true);
			}
			if (!fetch(result, key, future, Math.min(_patience, remaining(deadline)))) {
				late.add(Map.entry(key, future));
			}
		}

		// A value started after the deadline gets a chance, too.
		deadline = Math.max(deadline, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(_patience));
		for (Entry<K, Future<V>> entry : late) {
			if (!fetch(result, entry.getKey(), entry.getValue(), remaining(deadline))) {
				Logger.warn("The computation of '" + entry.getKey() + "' takes too long. It has no value until the "
					+ "computation has ended.", ConcurrentEvaluator.class);
				_overdue.put(entry.getKey(), entry.getValue());
			}
		}
		_pending.clear();
		return result;
	}

	private static long remaining(long deadline) {
		return Math.max(0, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
	}

	/**
	 * Waits for a value.
	 *
	 * @return Whether the computation has ended, normally or with a failure.
	 */
	private boolean fetch(Map<K, V> result, K key, Future<V> future, long millis) {
		try {
			V value = future.get(millis, TimeUnit.MILLISECONDS);
			if (value != null) {
				result.put(key, value);
			}
			return true;
		} catch (TimeoutException ex) {
			return false;
		} catch (ExecutionException ex) {
			Logger.warn("Failed to compute '" + key + "'.", ex.getCause(), ConcurrentEvaluator.class);
			return true;
		} catch (CancellationException ex) {
			return true;
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return true;
		}
	}

	/**
	 * Gives up all computations without waiting for them.
	 */
	@Override
	public void close() {
		_executor.shutdownNow();
		_pending.forEach(future -> future.cancel(true));
	}

}
