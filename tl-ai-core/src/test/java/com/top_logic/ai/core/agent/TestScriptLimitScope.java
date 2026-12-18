/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Duration;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.EvalCancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;

/**
 * Tests for {@link ScriptLimitScope}.
 */
public class TestScriptLimitScope extends TestCase {

	private static final long WAIT_MILLIS = 2000;

	/**
	 * The scope is bound as scope of TL-Script while open, and unbound after closing; the general
	 * scope of the thread stays.
	 */
	public void testBindsAndRestores() {
		CancelScope outer = new CancelScope();
		try (ThreadLocalBinding<CancelScope>.Handle handle = CancelScope.bind(outer)) {
			try (ScriptLimitScope limits = ScriptLimitScope.open(outer, ScriptLimitScope.Limits.NONE)) {
				assertSame(limits.scope(), EvalCancelScope.current());
				assertSame(outer, CancelScope.current());
			}
			assertNull(EvalCancelScope.current());
			assertSame(outer, CancelScope.current());
		}
	}

	/** Cancelling the parent cancels the scope. */
	public void testParentCancelCancelsScope() {
		CancelScope parent = new CancelScope();
		try (ScriptLimitScope limits = ScriptLimitScope.open(parent, ScriptLimitScope.Limits.NONE)) {
			assertFalse(limits.scope().isCancelled());
			parent.cancel();
			assertTrue(limits.scope().isCancelled());
		}
	}

	/** A parent cancelled before opens a cancelled scope. */
	public void testCancelledParentCancelsAtOnce() {
		CancelScope parent = new CancelScope();
		parent.cancel();
		try (ScriptLimitScope limits = ScriptLimitScope.open(parent, ScriptLimitScope.Limits.NONE)) {
			assertTrue(limits.scope().isCancelled());
		}
	}

	/** The time limit cancels the scope and names the limit. */
	public void testTimeLimit() throws InterruptedException {
		try (ScriptLimitScope limits = ScriptLimitScope.open(null, new ScriptLimitScope.Limits(Duration.ofMillis(200), 0, 0, 0))) {
			CancelScope scope = limits.scope();
			long deadline = System.currentTimeMillis() + WAIT_MILLIS;
			while (!scope.isCancelled() && System.currentTimeMillis() < deadline) {
				Thread.sleep(20);
			}
			try {
				scope.checkCancelled();
				fail("The time limit must cancel the scope.");
			} catch (AbortExecutionException ex) {
				assertTrue(ex.getMessage(), ex.getMessage().contains("ran longer than the limit"));
			}
		}
	}

	/** The time limit is the deadline of the scope; without a time limit there is none. */
	public void testDeadline() {
		long before = System.currentTimeMillis();
		try (ScriptLimitScope limits =
			ScriptLimitScope.open(null, new ScriptLimitScope.Limits(Duration.ofSeconds(60), 0, 0, 0))) {
			long deadline = limits.scope().getDeadline();
			assertTrue(deadline >= before + 60000);
			assertTrue(deadline <= System.currentTimeMillis() + 60000);
		}
		try (ScriptLimitScope limits = ScriptLimitScope.open(null, ScriptLimitScope.Limits.NONE)) {
			assertEquals(Long.MAX_VALUE, limits.scope().getDeadline());
		}
	}

	/** Closing the scope stops its timer. */
	public void testCloseStopsTimer() throws InterruptedException {
		CancelScope scope;
		try (ScriptLimitScope limits = ScriptLimitScope.open(null, new ScriptLimitScope.Limits(Duration.ofMillis(200), 0, 0, 0))) {
			scope = limits.scope();
		}
		Thread.sleep(500);
		assertFalse(scope.isCancelled());
	}

	/** Closing the scope ends its link to the parent. */
	public void testCloseUnlinksParent() {
		CancelScope parent = new CancelScope();
		CancelScope scope;
		try (ScriptLimitScope limits = ScriptLimitScope.open(parent, ScriptLimitScope.Limits.NONE)) {
			scope = limits.scope();
		}
		parent.cancel();
		assertFalse(scope.isCancelled());
	}

	/** The limit for collections is set on the scope; zero sets none. */
	public void testMaxElements() {
		try (ScriptLimitScope limits = ScriptLimitScope.open(null, new ScriptLimitScope.Limits(null, 10, 20, 30))) {
			assertEquals(10, limits.scope().getMaxElements());
			assertEquals(20, limits.scope().getMaxTotalElements());
			assertEquals(30, limits.scope().getMaxDepth());
		}
		try (ScriptLimitScope limits = ScriptLimitScope.open(null, ScriptLimitScope.Limits.NONE)) {
			assertEquals(Integer.MAX_VALUE, limits.scope().getMaxElements());
			assertEquals(Long.MAX_VALUE, limits.scope().getMaxTotalElements());
			assertEquals(Integer.MAX_VALUE, limits.scope().getMaxDepth());
		}
	}

	/**
	 * Boots the scheduler the time limit runs on.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestScriptLimitScope.class), SchedulerService.Module.INSTANCE));
	}

}
