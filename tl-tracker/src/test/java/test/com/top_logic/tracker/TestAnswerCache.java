/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import junit.framework.TestCase;

import com.top_logic.tracker.AnswerCache;

/**
 * Test of {@link AnswerCache} on a clock of the test.
 */
@SuppressWarnings("javadoc")
public class TestAnswerCache extends TestCase {

	private static final Duration TIME = Duration.ofSeconds(30);

	private static final Duration FAILURE_TIME = Duration.ofSeconds(5);

	private static final String FAILED = "";

	private final AtomicLong _now = new AtomicLong(1_000_000L);

	private final AnswerCache<Integer, String> _cache =
		new AnswerCache<>(TIME, FAILURE_TIME, 2, String::isEmpty, _now::get);

	public void testAnswerKept() {
		assertEquals("first", ask(1, "first"));
		_now.addAndGet(TIME.toNanos() - 1);
		assertEquals("first", ask(1, "second"));
		_now.addAndGet(1);
		assertEquals("Asked again after the time.", "second", ask(1, "second"));
	}

	public void testFailureKeptShortly() {
		assertEquals(FAILED, ask(1, FAILED));
		_now.addAndGet(FAILURE_TIME.toNanos() - 1);
		assertEquals(FAILED, ask(1, "repaired"));
		_now.addAndGet(1);
		assertEquals("repaired", ask(1, "repaired"));
	}

	public void testKeys() {
		ask(1, "one");
		assertEquals("two", ask(2, "two"));
		_cache.forget(key -> key.intValue() == 1);
		assertEquals("Forgotten.", "new", ask(1, "new"));
		assertEquals("Another key is kept.", "two", ask(2, "new"));
		_cache.clear();
		assertEquals("new", ask(2, "new"));
	}

	public void testSize() {
		ask(1, "one");
		ask(2, "two");
		ask(3, "three");
		assertEquals("Full: dropped.", "again", ask(1, "again"));
	}

	public void testExceptionNotKept() {
		try {
			_cache.get(1, () -> {
				throw new IllegalStateException("failed");
			});
			fail("No answer.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
		assertEquals("one", ask(1, "one"));
	}

	/**
	 * Concurrent questions for the same key ask once.
	 */
	public void testAskedOnce() throws Exception {
		AtomicInteger asked = new AtomicInteger();
		CountDownLatch asking = new CountDownLatch(1);
		CountDownLatch proceed = new CountDownLatch(1);
		CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> _cache.get(1, () -> {
			asked.incrementAndGet();
			asking.countDown();
			await(proceed);
			return "answer";
		}));
		await(asking);
		CompletableFuture<String> second = CompletableFuture.supplyAsync(() -> _cache.get(1, () -> {
			asked.incrementAndGet();
			return "other";
		}));
		assertEquals("Another key does not wait.", "two", ask(2, "two"));
		proceed.countDown();
		assertEquals("answer", first.get(10, TimeUnit.SECONDS));
		assertEquals("answer", second.get(10, TimeUnit.SECONDS));
		assertEquals(1, asked.get());
	}

	/**
	 * An answer being awaited while its question is forgotten reaches who asked, but is not kept.
	 */
	public void testForgetWhileAsking() throws Exception {
		CountDownLatch asking = new CountDownLatch(1);
		CountDownLatch proceed = new CountDownLatch(1);
		CompletableFuture<String> before = CompletableFuture.supplyAsync(() -> _cache.get(1, () -> {
			asking.countDown();
			await(proceed);
			return "before";
		}));
		await(asking);
		_cache.forget(key -> true);
		assertEquals("Does not wait for the old answer.", "after", ask(1, "after"));
		proceed.countDown();
		assertEquals("before", before.get(10, TimeUnit.SECONDS));
		assertEquals("The old answer arrived last and is not kept.", "after", ask(1, "again"));
	}

	private String ask(int key, String answer) {
		return _cache.get(Integer.valueOf(key), () -> answer);
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue(latch.await(10, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
