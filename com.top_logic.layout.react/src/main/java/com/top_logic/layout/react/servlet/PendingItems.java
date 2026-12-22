/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Items the server keeps for a client until the client comes back for them with the key it was given,
 * e.g. a file to download.
 *
 * <p>
 * An item is taken at most once. An item nobody takes is given up: once it waited longer than the
 * timeout, or when more items than the limit are waiting, the oldest first.
 * </p>
 *
 * @param <T>
 *        The type of the items.
 */
final class PendingItems<T> {

	/** An item with the time it was added at, in milliseconds. */
	private record Entry<T>(T item, long addedAt) {
		// Pure data.
	}

	private final int _limit;

	private final long _timeout;

	private final Consumer<? super T> _onGivenUp;

	/** The waiting items by their key, oldest first. Guarded by itself. */
	private final Map<String, Entry<T>> _entries = new LinkedHashMap<>();

	/**
	 * Creates a {@link PendingItems}.
	 *
	 * @param limit
	 *        How many items wait at most.
	 * @param timeout
	 *        How long an item waits at most, in milliseconds.
	 * @param onGivenUp
	 *        Receives each item that is given up, without a lock being held.
	 */
	PendingItems(int limit, long timeout, Consumer<? super T> onGivenUp) {
		_limit = limit;
		_timeout = timeout;
		_onGivenUp = onGivenUp;
	}

	/**
	 * Keeps the given item.
	 *
	 * @return The key to {@link #take(String) take} the item with.
	 */
	String add(T item) {
		String key = UUID.randomUUID().toString();
		List<T> givenUp = new ArrayList<>();
		synchronized (_entries) {
			long now = System.currentTimeMillis();
			collectExpired(now, givenUp);
			_entries.put(key, new Entry<>(item, now));
			while (_entries.size() > _limit) {
				Iterator<Entry<T>> oldest = _entries.values().iterator();
				givenUp.add(oldest.next().item());
				oldest.remove();
			}
		}
		givenUp.forEach(_onGivenUp);
		return key;
	}

	/**
	 * Removes and returns the item of the given key, {@code null} if there is none - never added,
	 * already taken, or given up.
	 */
	T take(String key) {
		if (key == null) {
			return null;
		}
		List<T> givenUp = new ArrayList<>();
		Entry<T> result;
		synchronized (_entries) {
			collectExpired(System.currentTimeMillis(), givenUp);
			result = _entries.remove(key);
		}
		givenUp.forEach(_onGivenUp);
		return result == null ? null : result.item();
	}

	/**
	 * Gives up every item that has waited longer than the timeout at the given time.
	 *
	 * @param now
	 *        The current time in milliseconds.
	 */
	void expire(long now) {
		List<T> givenUp = new ArrayList<>();
		synchronized (_entries) {
			collectExpired(now, givenUp);
		}
		givenUp.forEach(_onGivenUp);
	}

	/**
	 * Gives up all items.
	 */
	void clear() {
		List<T> givenUp = new ArrayList<>();
		synchronized (_entries) {
			_entries.values().forEach(entry -> givenUp.add(entry.item()));
			_entries.clear();
		}
		givenUp.forEach(_onGivenUp);
	}

	/** Called while holding the {@link #_entries} lock. */
	private void collectExpired(long now, List<T> out) {
		for (Iterator<Entry<T>> it = _entries.values().iterator(); it.hasNext();) {
			Entry<T> entry = it.next();
			if (now - entry.addedAt() > _timeout) {
				out.add(entry.item());
				it.remove();
			}
		}
	}

}
