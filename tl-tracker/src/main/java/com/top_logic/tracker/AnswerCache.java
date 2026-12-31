/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Answers of a remote service kept for a short time, so that the many evaluations of an
 * interactive view - options, constraints, visibility, derived values of a form - ask the service
 * once.
 *
 * <p>
 * An answer is kept for the {@link #getTime() time} of the cache, a {@link #isFailure(Object)
 * failed or refused} one for the shorter {@link #getFailureTime() failure time}: an unreachable
 * service costs one attempt instead of one per evaluation, and a repaired one is seen soon. The time
 * of an answer counts from when it arrived. Concurrent questions for the same key wait for one
 * answer; questions for other keys do not wait.
 * </p>
 *
 * <p>
 * The cache holds at most {@link #getSize() size} keys: when it is full, the outdated answers are
 * dropped, and all of them if none is outdated.
 * </p>
 *
 * <p>
 * The key decides who shares an answer. It must name everything the answer depends on, e.g. the
 * connection and the version of its credentials, and must not hold a credential itself.
 * </p>
 *
 * @param <K>
 *        The question.
 * @param <V>
 *        The answer.
 */
public final class AnswerCache<K, V> {

	private final Duration _time;

	private final Duration _failureTime;

	private final int _size;

	private final Predicate<? super V> _failure;

	private final LongSupplier _clock;

	private final Map<K, Slot<V>> _slots = new ConcurrentHashMap<>();

	/**
	 * Creates an {@link AnswerCache} on the clock of the system.
	 *
	 * @see #AnswerCache(Duration, Duration, int, Predicate, LongSupplier)
	 */
	public AnswerCache(Duration time, Duration failureTime, int size, Predicate<? super V> failure) {
		this(time, failureTime, size, failure, System::nanoTime);
	}

	/**
	 * Creates an {@link AnswerCache}.
	 *
	 * @param time
	 *        How long an answer is kept.
	 * @param failureTime
	 *        How long a failed or refused answer is kept.
	 * @param size
	 *        How many keys are kept at most.
	 * @param failure
	 *        Whether an answer is failed or refused.
	 * @param clock
	 *        The clock in nanoseconds, see {@link System#nanoTime()}.
	 */
	public AnswerCache(Duration time, Duration failureTime, int size, Predicate<? super V> failure,
			LongSupplier clock) {
		_time = time;
		_failureTime = failureTime;
		_size = size;
		_failure = failure;
		_clock = clock;
	}

	/**
	 * How long an answer is kept.
	 */
	public Duration getTime() {
		return _time;
	}

	/**
	 * How long a {@link #isFailure(Object) failed or refused} answer is kept.
	 */
	public Duration getFailureTime() {
		return _failureTime;
	}

	/**
	 * How many keys are kept at most.
	 */
	public int getSize() {
		return _size;
	}

	/**
	 * Whether the given answer is failed or refused, and kept for the {@link #getFailureTime()
	 * failure time} only.
	 */
	public boolean isFailure(V answer) {
		return _failure.test(answer);
	}

	/**
	 * The answer to the given question: the kept one, or the one the service gives now.
	 *
	 * @param key
	 *        The question.
	 * @param ask
	 *        Asks the service. A failure the caller wants kept must be an answer; an exception
	 *        reaches the caller, and nothing is kept.
	 */
	public V get(K key, Supplier<? extends V> ask) {
		Slot<V> slot = _slots.get(key);
		if (slot == null) {
			makeRoom();
			slot = _slots.computeIfAbsent(key, k -> new Slot<>());
		}
		synchronized (slot) {
			if (slot.isValid(_clock.getAsLong())) {
				return slot._answer;
			}
			V answer = ask.get();
			Duration time = isFailure(answer) ? _failureTime : _time;
			slot.set(answer, _clock.getAsLong() + time.toNanos());
			return answer;
		}
	}

	/**
	 * Drops the answers of the questions the given test accepts. A question being asked right now is
	 * dropped as well: its answer reaches who waits for it, but is not kept, so that a later question
	 * is asked anew.
	 */
	public void forget(Predicate<? super K> keys) {
		_slots.keySet().removeIf(keys);
	}

	/**
	 * Drops all answers.
	 */
	public void clear() {
		_slots.clear();
	}

	private void makeRoom() {
		if (_slots.size() < _size) {
			return;
		}
		long now = _clock.getAsLong();
		_slots.values().removeIf(slot -> !slot.isValid(now));
		if (_slots.size() >= _size) {
			_slots.clear();
		}
	}

	/**
	 * The answer to one question; asking is guarded by the slot itself, reading whether it is
	 * valid is not, so that dropping outdated answers does not wait for a question being asked.
	 */
	private static final class Slot<V> {

		private volatile boolean _answered;

		private volatile V _answer;

		private volatile long _validUntil;

		boolean isValid(long now) {
			return _answered && now - _validUntil < 0;
		}

		void set(V answer, long validUntil) {
			_answer = answer;
			_validUntil = validUntil;
			_answered = true;
		}
	}

}
