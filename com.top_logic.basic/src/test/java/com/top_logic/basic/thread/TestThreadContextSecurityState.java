/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.util.concurrent.atomic.AtomicReference;

import junit.framework.TestCase;

/**
 * Tests the per-thread state behind {@link ThreadContext#isSecurityBypassed()}: nesting of
 * {@link ThreadContext#withoutSecurityChecks(InContext)} and
 * {@link ThreadContext#withSecurityChecks(boolean, InContext)}, and that a thread keeps no state
 * once no bypass is active.
 */
public class TestThreadContextSecurityState extends TestCase {

	/**
	 * Without a bypass, the security is checked and the thread has no state.
	 */
	public void testNoStateWithoutBypass() {
		assertFalse(ThreadContext.isSecurityBypassed());
		assertNull(ThreadContext.securityBypassDepth());
	}

	/**
	 * Each level of nested jobs sees the state it requested, and the state of the surrounding
	 * level is restored when a job returns.
	 */
	public void testNesting() {
		assertFalse(ThreadContext.isSecurityBypassed());

		ThreadContext.withoutSecurityChecks(() -> {
			assertTrue(ThreadContext.isSecurityBypassed());
			assertEquals(Integer.valueOf(1), ThreadContext.securityBypassDepth());

			ThreadContext.withoutSecurityChecks(() -> {
				assertTrue(ThreadContext.isSecurityBypassed());
				assertEquals(Integer.valueOf(2), ThreadContext.securityBypassDepth());

				ThreadContext.withSecurityChecks(false, () -> {
					assertTrue(ThreadContext.isSecurityBypassed());
					assertEquals(Integer.valueOf(3), ThreadContext.securityBypassDepth());
				});
				assertEquals(Integer.valueOf(2), ThreadContext.securityBypassDepth());
			});

			assertTrue("A nested job does not reset the outer state.", ThreadContext.isSecurityBypassed());
			assertEquals(Integer.valueOf(1), ThreadContext.securityBypassDepth());
		});

		assertFalse(ThreadContext.isSecurityBypassed());
		assertNull(ThreadContext.securityBypassDepth());
	}

	/**
	 * Switching the checks on within a bypass takes effect for the job only, also for a bypass
	 * nested in that job.
	 */
	public void testChecksEnabledWithinBypass() {
		ThreadContext.withoutSecurityChecks(() -> {
			ThreadContext.withoutSecurityChecks(() -> {
				ThreadContext.withSecurityChecks(true, () -> {
					assertFalse(ThreadContext.isSecurityBypassed());
					assertNull("The thread has no state while the checks are on.",
						ThreadContext.securityBypassDepth());

					ThreadContext.withoutSecurityChecks(() -> {
						assertTrue(ThreadContext.isSecurityBypassed());
						assertEquals(Integer.valueOf(1), ThreadContext.securityBypassDepth());
					});

					assertFalse(ThreadContext.isSecurityBypassed());
				});

				assertTrue("The bypass is restored after the checked job.", ThreadContext.isSecurityBypassed());
				assertEquals(Integer.valueOf(2), ThreadContext.securityBypassDepth());
			});
			assertEquals(Integer.valueOf(1), ThreadContext.securityBypassDepth());
		});
		assertFalse(ThreadContext.isSecurityBypassed());
	}

	/**
	 * Switching the checks on without a bypass changes nothing.
	 */
	public void testChecksEnabledWithoutBypass() {
		ThreadContext.withSecurityChecks(true, () -> {
			assertFalse(ThreadContext.isSecurityBypassed());
			assertNull(ThreadContext.securityBypassDepth());
		});
		assertFalse(ThreadContext.isSecurityBypassed());
		assertNull(ThreadContext.securityBypassDepth());
	}

	/**
	 * The variants computing a result behave like the ones executing a job.
	 */
	public void testComputation() {
		Boolean bypassed = ThreadContext.withoutSecurityChecks(() -> {
			Boolean checked =
				ThreadContext.withSecurityChecks(true, () -> Boolean.valueOf(ThreadContext.isSecurityBypassed()));
			assertFalse(checked.booleanValue());
			Boolean nested =
				ThreadContext.withSecurityChecks(false, () -> Boolean.valueOf(ThreadContext.isSecurityBypassed()));
			assertTrue(nested.booleanValue());
			assertEquals(Integer.valueOf(1), ThreadContext.securityBypassDepth());
			return Boolean.valueOf(ThreadContext.isSecurityBypassed());
		});
		assertTrue(bypassed.booleanValue());
		assertFalse(ThreadContext.isSecurityBypassed());
		assertNull(ThreadContext.securityBypassDepth());
	}

	/**
	 * A failing job restores the state of the surrounding level.
	 */
	public void testFailure() {
		RuntimeException failure = new RuntimeException("Failure with security checks bypassed.");

		try {
			ThreadContext.withoutSecurityChecks((InContext) () -> {
				throw failure;
			});
			fail("Expected failure.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}
		assertFalse(ThreadContext.isSecurityBypassed());
		assertNull(ThreadContext.securityBypassDepth());

		try {
			ThreadContext.withoutSecurityChecks(() -> {
				throw failure;
			});
			fail("Expected failure.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}
		assertFalse(ThreadContext.isSecurityBypassed());
		assertNull(ThreadContext.securityBypassDepth());

		ThreadContext.withoutSecurityChecks(() -> {
			try {
				ThreadContext.withSecurityChecks(true, (InContext) () -> {
					throw failure;
				});
				fail("Expected failure.");
			} catch (RuntimeException ex) {
				assertSame(failure, ex);
			}
			assertTrue("The bypass is restored after the failed job.", ThreadContext.isSecurityBypassed());
			assertEquals(Integer.valueOf(1), ThreadContext.securityBypassDepth());
		});
		assertFalse(ThreadContext.isSecurityBypassed());
	}

	/**
	 * A fresh thread that has run and finished a bypass keeps no state, neither after asking for
	 * the state.
	 */
	public void testNoStateLeftInThread() throws InterruptedException {
		AtomicReference<Object> beforeBypass = new AtomicReference<>("not run");
		AtomicReference<Object> afterBypass = new AtomicReference<>("not run");
		AtomicReference<Object> afterFailure = new AtomicReference<>("not run");
		AtomicReference<Throwable> problem = new AtomicReference<>();

		Thread thread = new Thread(() -> {
			try {
				assertFalse(ThreadContext.isSecurityBypassed());
				beforeBypass.set(ThreadContext.securityBypassDepth());

				ThreadContext.withoutSecurityChecks(() -> {
					ThreadContext.withSecurityChecks(true, () -> assertFalse(ThreadContext.isSecurityBypassed()));
					assertTrue(ThreadContext.isSecurityBypassed());
				});
				assertFalse(ThreadContext.isSecurityBypassed());
				afterBypass.set(ThreadContext.securityBypassDepth());

				try {
					ThreadContext.withoutSecurityChecks((InContext) () -> {
						throw new IllegalStateException("Failure with security checks bypassed.");
					});
				} catch (IllegalStateException ex) {
					// Expected.
				}
				afterFailure.set(ThreadContext.securityBypassDepth());
			} catch (Throwable ex) {
				problem.set(ex);
			}
		}, getName());
		thread.start();
		thread.join();

		assertNull(problem.get());
		assertNull(beforeBypass.get());
		assertNull("A finished bypass leaves a value in the thread.", afterBypass.get());
		assertNull("A failed bypass leaves a value in the thread.", afterFailure.get());
	}

}
