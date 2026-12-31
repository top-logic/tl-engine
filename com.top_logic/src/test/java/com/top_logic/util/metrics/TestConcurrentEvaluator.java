/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import junit.framework.TestCase;

/**
 * Tests {@link ConcurrentEvaluator}.
 */
@SuppressWarnings("javadoc")
public class TestConcurrentEvaluator extends TestCase {

	private static final long NEVER = 60 * 1000;

	private ConcurrentEvaluator<String, Integer> _evaluator;

	private final CountDownLatch _finish = new CountDownLatch(1);

	@Override
	protected void tearDown() throws Exception {
		_finish.countDown();
		_evaluator.close();
		super.tearDown();
	}

	/** A failing computation and one without a result do not prevent the others. */
	public void testFailure() {
		_evaluator = new ConcurrentEvaluator<>(getName(), NEVER, NEVER);
		Map<String, Supplier<Integer>> computations = new LinkedHashMap<>();
		computations.put("a", () -> {
			throw new IllegalStateException("Expected failure.");
		});
		computations.put("b", () -> 1);
		computations.put("c", () -> {
			throw new NoClassDefFoundError("Expected failure.");
		});
		computations.put("d", () -> null);
		computations.put("e", () -> 2);

		assertEquals(Map.of("b", 1, "e", 2), _evaluator.evaluate(computations));
	}

	/** A hanging computation delays the others only for a short time and is not started again. */
	public void testHanging() {
		_evaluator = new ConcurrentEvaluator<>(getName(), 50, 200);
		AtomicInteger starts = new AtomicInteger();
		Map<String, Supplier<Integer>> computations = new LinkedHashMap<>();
		computations.put("hanging", () -> {
			starts.incrementAndGet();
			awaitFinish();
			return 42;
		});
		computations.put("other", () -> 1);

		assertEquals(Map.of("other", 1), _evaluator.evaluate(computations));
		assertEquals(Map.of("other", 1), _evaluator.evaluate(computations));
		assertEquals(1, starts.get());

		_finish.countDown();
		long timeout = System.currentTimeMillis() + 10000;
		while (!_evaluator.evaluate(computations).containsKey("hanging")) {
			assertTrue("Value not computed again after the computation has ended.",
				System.currentTimeMillis() < timeout);
		}
	}

	/** A slow computation is used, if it ends while the others are computed. */
	public void testSlow() {
		_evaluator = new ConcurrentEvaluator<>(getName(), 50, NEVER);
		Map<String, Supplier<Integer>> computations = new LinkedHashMap<>();
		computations.put("slow", () -> {
			awaitFinish();
			return 42;
		});
		computations.put("other", () -> {
			_finish.countDown();
			return 1;
		});

		assertEquals(Map.of("slow", 42, "other", 1), _evaluator.evaluate(computations));
	}

	/** Closing does not wait for a hanging computation, and releases the thread waiting for it. */
	public void testClose() throws Exception {
		_evaluator = new ConcurrentEvaluator<>(getName(), NEVER, NEVER);
		CountDownLatch started = new CountDownLatch(1);
		Thread waiting = new Thread(() -> _evaluator.evaluate(Map.of("hanging", () -> {
			started.countDown();
			// Does not react to an interrupt.
			while (_finish.getCount() > 0) {
				Thread.onSpinWait();
			}
			return 42;
		})));
		waiting.start();
		assertTrue(started.await(10, TimeUnit.SECONDS));

		_evaluator.close();

		waiting.join(10000);
		assertFalse("Closing must end the evaluation.", waiting.isAlive());
	}

	private void awaitFinish() {
		try {
			_finish.await();
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

}
