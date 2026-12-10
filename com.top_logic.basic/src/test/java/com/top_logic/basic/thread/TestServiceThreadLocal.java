/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.lang.ref.WeakReference;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import junit.framework.TestCase;

/**
 * Tests that a {@link ServiceThreadLocal} keeps one value per thread, and that
 * {@link ServiceThreadLocal#clear()} drops the values of all threads, also of a thread that lives on
 * without asking again.
 */
public class TestServiceThreadLocal extends TestCase {

	private static final long PATIENCE_NANOS = TimeUnit.SECONDS.toNanos(10);

	private static final long POLL_MILLIS = 20;

	/**
	 * A thread gets the same value on every call, another thread gets a value of its own.
	 */
	public void testValuePerThread() throws Exception {
		AtomicInteger created = new AtomicInteger();
		ServiceThreadLocal<Object> local = new ServiceThreadLocal<>(() -> {
			created.incrementAndGet();
			return new Object();
		});

		Object mine = local.get();
		assertSame("A thread gets the same value again.", mine, local.get());
		assertEquals(1, created.get());

		AtomicReference<Object> other = new AtomicReference<>();
		Thread thread = new Thread(() -> other.set(local.get()));
		thread.start();
		thread.join();

		assertNotNull(other.get());
		assertNotSame("Another thread gets a value of its own.", mine, other.get());
		assertEquals(2, created.get());
	}

	/**
	 * After {@link ServiceThreadLocal#clear()}, the value of a thread that asked before and is still
	 * alive is no longer referenced, and a thread asking again gets a new value.
	 */
	public void testClearDropsValuesOfLivingThreads() throws Exception {
		AtomicInteger created = new AtomicInteger();
		ServiceThreadLocal<Object> local = new ServiceThreadLocal<>(() -> {
			created.incrementAndGet();
			return new Object();
		});

		BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
		BlockingQueue<Object> results = new LinkedBlockingQueue<>();
		Thread worker = new Thread(() -> {
			try {
				while (true) {
					Runnable task = tasks.take();
					if (task == STOP) {
						return;
					}
					task.run();
				}
			} catch (InterruptedException ex) {
				// End.
			}
		}, "TestServiceThreadLocal-worker");
		worker.start();
		try {
			tasks.put(() -> results.add(new WeakReference<>(local.get())));
			@SuppressWarnings("unchecked")
			WeakReference<Object> workerValue = (WeakReference<Object>) results.poll(10, TimeUnit.SECONDS);
			assertNotNull("The worker did not answer.", workerValue);
			assertNotNull(workerValue.get());

			WeakReference<Object> ownValue = new WeakReference<>(local.get());
			assertEquals(2, created.get());

			local.clear();

			assertTrue("The value of the living worker thread is still referenced after clear().",
				awaitWithGC(() -> workerValue.get() == null));
			assertTrue("The value of the current thread is still referenced after clear().",
				awaitWithGC(() -> ownValue.get() == null));
			assertTrue(worker.isAlive());

			Object fresh = local.get();
			assertNotNull(fresh);
			assertEquals("A get() after clear() creates a new value.", 3, created.get());
			assertSame(fresh, local.get());

			tasks.put(() -> results.add(local.get()));
			Object workerFresh = results.poll(10, TimeUnit.SECONDS);
			assertNotNull("The worker did not answer.", workerFresh);
			assertNotSame(fresh, workerFresh);
			assertEquals("A get() of another thread after clear() creates a new value.", 4, created.get());

			local.clear();
			assertNotSame("A value is not handed out again after a second clear().", fresh, local.get());
			assertEquals(5, created.get());
		} finally {
			tasks.put(STOP);
			worker.join(TimeUnit.SECONDS.toMillis(10));
		}
	}

	/**
	 * A value created after {@link ServiceThreadLocal#clear()} is held by a holder the next
	 * {@link ServiceThreadLocal#clear()} drops.
	 */
	public void testValueCreatedAfterClearIsDroppedByNextClear() throws Exception {
		ServiceThreadLocal<Object> local = new ServiceThreadLocal<>(Object::new);
		local.get();
		local.clear();

		WeakReference<Object> value = new WeakReference<>(local.get());
		local.clear();

		assertTrue("A value created after clear() is still referenced after the next clear().",
			awaitWithGC(() -> value.get() == null));
	}

	/**
	 * A supplier answering <code>null</code> is refused.
	 */
	public void testNullValueRefused() {
		ServiceThreadLocal<Object> local = new ServiceThreadLocal<>(() -> null);
		try {
			local.get();
			fail("A null value was accepted.");
		} catch (NullPointerException ex) {
			// Expected.
		}
	}

	private static final Runnable STOP = () -> {
		// Marker ending the worker.
	};

	/**
	 * Requests garbage collections until the given condition holds, at most for
	 * {@link #PATIENCE_NANOS}.
	 *
	 * @return Whether the condition holds.
	 */
	private static boolean awaitWithGC(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + PATIENCE_NANOS;
		while (!condition.getAsBoolean()) {
			if (System.nanoTime() - deadline > 0) {
				return false;
			}
			System.gc();
			Thread.sleep(POLL_MILLIS);
		}
		return true;
	}

}
