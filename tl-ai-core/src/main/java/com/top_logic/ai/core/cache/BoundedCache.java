/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.cache;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * A thread-safe cache bounded by the number of its entries and by the total weight of its values.
 *
 * <p>
 * When either bound is exceeded, the least recently used entries are dropped until both hold again.
 * The weight of a value is whatever the weigher says, typically its size in bytes. A value heavier
 * than the whole cache may hold is returned but not kept.
 * </p>
 *
 * @param <K>
 *        The type of the keys.
 * @param <V>
 *        The type of the values.
 */
public final class BoundedCache<K, V> {

	private final int _maxEntries;

	private final long _maxWeight;

	private final ToLongFunction<? super V> _weigher;

	private final Map<K, Entry<V>> _entries = new LinkedHashMap<>(16, 0.75f, true);

	private long _weight;

	/**
	 * Creates a {@link BoundedCache}.
	 *
	 * @param maxEntries
	 *        The most entries the cache keeps.
	 * @param maxWeight
	 *        The most weight all kept values have together.
	 * @param weigher
	 *        The weight of a value, at least 0.
	 */
	public BoundedCache(int maxEntries, long maxWeight, ToLongFunction<? super V> weigher) {
		if (maxEntries < 1) {
			throw new IllegalArgumentException("A cache must keep at least one entry: " + maxEntries);
		}
		if (maxWeight < 0) {
			throw new IllegalArgumentException("The weight of a cache must not be negative: " + maxWeight);
		}
		_maxEntries = maxEntries;
		_maxWeight = maxWeight;
		_weigher = weigher;
	}

	/**
	 * The value kept for the given key, or {@code null}.
	 */
	public synchronized V get(K key) {
		Entry<V> entry = _entries.get(key);
		return entry == null ? null : entry.value();
	}

	/**
	 * The value kept for the given key; computes and keeps it when there is none.
	 *
	 * <p>
	 * The value is computed outside the lock of the cache, so that a slow computation does not block
	 * other keys. Two threads asking for the same missing key at once may both compute it; the value
	 * kept last wins.
	 * </p>
	 *
	 * @param key
	 *        The key to look up.
	 * @param compute
	 *        Computes the value of a missing key; must not return {@code null}.
	 * @return The kept or computed value.
	 */
	public V computeIfAbsent(K key, Function<? super K, ? extends V> compute) {
		V kept = get(key);
		if (kept != null) {
			return kept;
		}
		V value = compute.apply(key);
		put(key, value);
		return value;
	}

	/**
	 * Keeps a value for the given key, replacing a value kept before, and drops the least recently
	 * used entries until the bounds hold.
	 */
	public synchronized void put(K key, V value) {
		long weight = _weigher.applyAsLong(value);
		Entry<V> previous = _entries.remove(key);
		if (previous != null) {
			_weight -= previous.weight();
		}
		if (weight > _maxWeight) {
			return;
		}
		_entries.put(key, new Entry<>(value, weight));
		_weight += weight;
		Iterator<Entry<V>> eldestFirst = _entries.values().iterator();
		while ((_entries.size() > _maxEntries || _weight > _maxWeight) && eldestFirst.hasNext()) {
			_weight -= eldestFirst.next().weight();
			eldestFirst.remove();
		}
	}

	/** The number of entries kept. */
	public synchronized int size() {
		return _entries.size();
	}

	/** The total weight of the values kept. */
	public synchronized long weight() {
		return _weight;
	}

	/** Drops all entries. */
	public synchronized void clear() {
		_entries.clear();
		_weight = 0;
	}

	private record Entry<V>(V value, long weight) {
		// Value type only.
	}
}
