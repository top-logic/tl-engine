/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.sched.SchedulerService;

/**
 * Tests for {@link BoundCancelScope}, {@link CancelTrigger} and {@link TimeLimitTrigger}.
 */
@SuppressWarnings("javadoc")
public class TestBoundCancelScope extends TestCase {

	private static final long WAIT_MILLIS = 2000;

	public void testBindsAndRestores() {
		CancelScope outer = new CancelScope();
		try (ThreadLocalBinding<CancelScope>.Handle handle = CancelScope.bind(outer)) {
			try (BoundCancelScope bound = BoundCancelScope.withTimeLimit(Duration.ofSeconds(60))) {
				assertSame(bound.scope(), CancelScope.current());
				assertNotSame(outer, bound.scope());
			}
			assertSame(outer, CancelScope.current());
		}
	}

	public void testBindAsEvalScope() {
		CancelScope scope = new CancelScope();
		try (BoundCancelScope bound = BoundCancelScope.open(scope, EvalCancelScope::bind, List.of())) {
			assertSame(scope, EvalCancelScope.current());
			assertNull(CancelScope.current());
		}
		assertNull(EvalCancelScope.current());
	}

	public void testTimeLimitCancels() throws InterruptedException {
		try (BoundCancelScope bound = BoundCancelScope.withTimeLimit(Duration.ofMillis(200))) {
			CancelScope scope = bound.scope();
			awaitCancelled(scope);
			try {
				scope.checkCancelled();
				fail("The time limit must cancel the scope.");
			} catch (AbortExecutionException ex) {
				assertEquals("Aborted: it ran longer than the limit of 0.2 s.", ex.getMessage());
			}
		}
	}

	public void testTimeLimitSetsDeadline() {
		long before = System.currentTimeMillis();
		try (BoundCancelScope bound = BoundCancelScope.withTimeLimit(Duration.ofSeconds(60))) {
			long deadline = bound.scope().getDeadline();
			assertTrue(deadline >= before + 60000);
			assertTrue(deadline <= System.currentTimeMillis() + 60000);
		}
	}

	public void testEarlierDeadlineStays() {
		CancelScope scope = new CancelScope();
		long early = System.currentTimeMillis() + 1000;
		scope.setDeadline(early);
		try (BoundCancelScope bound =
			BoundCancelScope.open(scope, CancelScope::bind, List.of(CancelTrigger.timeLimit(Duration.ofSeconds(60))))) {
			assertEquals(early, scope.getDeadline());
		}
	}

	public void testCloseStopsTimer() throws InterruptedException {
		CancelScope scope;
		try (BoundCancelScope bound = BoundCancelScope.withTimeLimit(Duration.ofMillis(200))) {
			scope = bound.scope();
		}
		Thread.sleep(500);
		assertFalse(scope.isCancelled());
	}

	public void testEnclosingScopeCancels() {
		CancelScope outer = new CancelScope();
		CancelScope scope;
		try (ThreadLocalBinding<CancelScope>.Handle handle = CancelScope.bind(outer)) {
			try (BoundCancelScope bound = BoundCancelScope.withTimeLimit(Duration.ofSeconds(60))) {
				scope = bound.scope();
				outer.cancel();
				assertTrue(scope.isCancelled());
			}
		}
	}

	public void testCloseUnlinksParent() {
		CancelScope parent = new CancelScope();
		CancelScope scope = new CancelScope();
		try (BoundCancelScope bound = BoundCancelScope.open(scope, CancelScope::bind,
			List.of(CancelTrigger.parent(parent, "Parent cancelled.")))) {
			// Nothing to do.
		}
		parent.cancel();
		assertFalse(scope.isCancelled());
	}

	public void testCustomTrigger() {
		AtomicBoolean stopped = new AtomicBoolean();
		CancelScope scope = new CancelScope();
		CancelTrigger immediately = s -> {
			s.cancel("Condition met.");
			return () -> stopped.set(true);
		};
		try (BoundCancelScope bound = BoundCancelScope.open(scope, CancelScope::bind, List.of(immediately))) {
			assertTrue(scope.isCancelled());
			assertFalse(stopped.get());
		}
		assertTrue("Closing must stop the trigger.", stopped.get());
	}

	public void testFailingTriggerStopsStarted() {
		AtomicBoolean stopped = new AtomicBoolean();
		CancelTrigger started = s -> () -> stopped.set(true);
		CancelTrigger failing = s -> {
			throw new IllegalStateException("Cannot watch.");
		};
		try {
			BoundCancelScope.open(new CancelScope(), CancelScope::bind, List.of(started, failing)).close();
			fail("A failing trigger must fail the opening.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
		assertTrue("A trigger started before the failure must be stopped.", stopped.get());
		assertNull(CancelScope.current());
	}

	public void testSeconds() {
		assertEquals("120", TimeLimitTrigger.seconds(Duration.ofSeconds(120)));
		assertEquals("1.5", TimeLimitTrigger.seconds(Duration.ofMillis(1500)));
	}

	private static void awaitCancelled(CancelScope scope) throws InterruptedException {
		long deadline = System.currentTimeMillis() + WAIT_MILLIS;
		while (!scope.isCancelled() && System.currentTimeMillis() < deadline) {
			Thread.sleep(20);
		}
	}

	/**
	 * Boots the scheduler the time limit runs on.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestBoundCancelScope.class), SchedulerService.Module.INSTANCE));
	}

}
