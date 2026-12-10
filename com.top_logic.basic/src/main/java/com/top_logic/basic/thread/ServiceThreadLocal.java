/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * A per-thread value whose owner, typically a service, can drop the values of all threads at once.
 *
 * <p>
 * Each thread gets its own value, created by the supplier given at construction when the thread
 * first asks for it with {@link #get()}. {@link #clear()} drops the values of every thread, also of
 * threads that live on and never ask again, e.g. the idle threads of a pool of the servlet
 * container. A service holding per-thread values calls {@link #clear()} when it shuts down, so that
 * no thread keeps an object of the application alive after the application is gone.
 * </p>
 *
 * <p>
 * A thread holds its value only through a holder of the JDK (an {@link AtomicReference}) bound to a
 * plain {@link ThreadLocal}. {@link #clear()} empties every holder handed out so far. After that,
 * the thread-local map of a thread references nothing but the emptied holder, and its key, the
 * {@link ThreadLocal}, only weakly; neither references the supplier.
 * </p>
 *
 * @param <T>
 *        The type of the per-thread value.
 */
public final class ServiceThreadLocal<T> {

	/**
	 * Binds the holder of the current thread. A plain {@link ThreadLocal}, so that the entry of a
	 * thread references no class of the application.
	 */
	private final ThreadLocal<AtomicReference<Object>> _holder = new ThreadLocal<>();

	/**
	 * Creates the value of a thread.
	 */
	private final Supplier<? extends T> _initialValue;

	/**
	 * The holders handed out since the last {@link #clear()}, referenced weakly, so that the holder
	 * of a thread that ended is forgotten. Guarded by itself.
	 */
	private final Map<AtomicReference<Object>, Boolean> _handedOut = new WeakHashMap<>();

	/**
	 * Creates a {@link ServiceThreadLocal}.
	 *
	 * @param initialValue
	 *        Creates the value of a thread when it asks for it the first time, or the first time after
	 *        {@link #clear()}. Must not return <code>null</code>.
	 */
	public ServiceThreadLocal(Supplier<? extends T> initialValue) {
		_initialValue = Objects.requireNonNull(initialValue);
	}

	/**
	 * The value of the current thread.
	 *
	 * <p>
	 * Creates the value if the current thread has none yet, or if its value was dropped by
	 * {@link #clear()}.
	 * </p>
	 */
	@SuppressWarnings("unchecked")
	public T get() {
		AtomicReference<Object> holder = _holder.get();
		if (holder != null) {
			Object value = holder.get();
			if (value != null) {
				return (T) value;
			}
		}

		T value = Objects.requireNonNull(_initialValue.get(), "The initial value must not be null.");
		synchronized (_handedOut) {
			if (holder == null || !_handedOut.containsKey(holder)) {
				// A holder emptied by clear() is not reused: it is no longer known, so a later clear()
				// could not empty it again.
				holder = new AtomicReference<>();
				_handedOut.put(holder, Boolean.TRUE);
				_holder.set(holder);
			}
			holder.set(value);
		}
		return value;
	}

	/**
	 * Drops the values of all threads.
	 *
	 * <p>
	 * A thread that calls {@link #get()} afterwards gets a new value.
	 * </p>
	 */
	public void clear() {
		synchronized (_handedOut) {
			for (AtomicReference<Object> holder : _handedOut.keySet()) {
				holder.set(null);
			}
			_handedOut.clear();
		}
		_holder.remove();
	}

}
