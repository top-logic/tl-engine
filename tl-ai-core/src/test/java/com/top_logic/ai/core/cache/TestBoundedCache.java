/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.cache;

import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.TestCase;

/**
 * Tests for {@link BoundedCache}: both bounds drop the least recently used entries.
 */
public class TestBoundedCache extends TestCase {

	/** More entries than the bound drop the least recently used one. */
	public void testTheEntryBoundDropsTheLeastRecentlyUsed() {
		BoundedCache<String, String> cache = new BoundedCache<>(2, Long.MAX_VALUE, String::length);
		cache.put("a", "1");
		cache.put("b", "2");
		cache.get("a");
		cache.put("c", "3");

		assertEquals(2, cache.size());
		assertEquals("1", cache.get("a"));
		assertNull("b was used least recently", cache.get("b"));
		assertEquals("3", cache.get("c"));
	}

	/** More weight than the bound drops the eldest entries until the weight fits. */
	public void testTheWeightBoundDropsEntriesUntilItHolds() {
		BoundedCache<String, String> cache = new BoundedCache<>(10, 10, String::length);
		cache.put("a", "xxxx");
		cache.put("b", "xxxx");
		cache.put("c", "xxxx");

		assertEquals(8, cache.weight());
		assertNull(cache.get("a"));
		assertEquals(2, cache.size());
	}

	/** A value heavier than the whole cache is not kept, and replaces nothing but its own key. */
	public void testAValueHeavierThanTheCacheIsNotKept() {
		BoundedCache<String, String> cache = new BoundedCache<>(10, 5, String::length);
		cache.put("a", "xx");
		cache.put("b", "xxxxxx");

		assertNull(cache.get("b"));
		assertEquals("xx", cache.get("a"));
		assertEquals(2, cache.weight());
	}

	/** Replacing a value updates the weight. */
	public void testReplacingAValueUpdatesTheWeight() {
		BoundedCache<String, String> cache = new BoundedCache<>(10, 100, String::length);
		cache.put("a", "xxx");
		cache.put("a", "x");

		assertEquals(1, cache.size());
		assertEquals(1, cache.weight());
	}

	/** A missing value is computed once and then answered from the cache. */
	public void testComputeIfAbsentComputesOnce() {
		BoundedCache<String, String> cache = new BoundedCache<>(10, 100, String::length);
		AtomicInteger computed = new AtomicInteger();

		String first = cache.computeIfAbsent("a", key -> key + computed.incrementAndGet());
		String second = cache.computeIfAbsent("a", key -> key + computed.incrementAndGet());

		assertEquals("a1", first);
		assertSame(first, second);
		assertEquals(1, computed.get());
	}
}
