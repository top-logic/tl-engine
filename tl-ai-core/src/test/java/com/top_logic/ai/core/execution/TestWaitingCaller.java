/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CyclicBarrier;

import junit.framework.TestCase;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;

/**
 * Tests for {@link WaitingCaller}: the scope of the calling thread cancels the run it waits for, for
 * the time of the call and no longer.
 */
public class TestWaitingCaller extends TestCase {

	private static final String REASON = "Stopped by the test.";

	/** Cancelling the caller cancels the run, and the call ends with the caller's own cancellation. */
	public void testCancelReachesTheRun() {
		CancelScope scope = new CancelScope();
		CancellationToken run = new CancellationToken();
		try (ThreadLocalBinding<CancelScope>.Handle bound = CancelScope.bind(scope);
				WaitingCaller caller = WaitingCaller.connect(run)) {
			caller.checkCancelled();
			assertFalse(run.isCancelled());

			scope.cancel(REASON);

			assertTrue(run.isCancelled());
			CancellationException failure = new CancellationException("The run ended.");
			try {
				caller.checkCancelled(failure);
				fail("The caller is cancelled.");
			} catch (AbortExecutionException expected) {
				assertEquals(REASON, expected.getMessage());
				assertSame(failure, expected.getCause());
			}
		}
	}

	/** After the call, the caller has no effect on the token any more. */
	public void testCloseDisconnects() {
		CancelScope scope = new CancelScope();
		CancellationToken run = new CancellationToken();
		try (ThreadLocalBinding<CancelScope>.Handle bound = CancelScope.bind(scope)) {
			WaitingCaller caller = WaitingCaller.connect(run);
			caller.close();
			caller.close();
		}
		scope.cancel();
		assertFalse(run.isCancelled());
	}

	/** Cancelling the run leaves its caller alone. */
	public void testTheRunDoesNotCancelItsCaller() {
		CancelScope scope = new CancelScope();
		CancellationToken run = new CancellationToken();
		try (ThreadLocalBinding<CancelScope>.Handle bound = CancelScope.bind(scope);
				WaitingCaller caller = WaitingCaller.connect(run)) {
			run.cancel();
			assertFalse(scope.isCancelled());
			caller.checkCancelled(new CancellationException());
		}
	}

	/** A cancelled caller starts nothing. */
	public void testCancelledCallerIsRefused() {
		CancelScope scope = new CancelScope();
		scope.cancel(REASON);
		CancellationToken run = new CancellationToken();
		try (ThreadLocalBinding<CancelScope>.Handle bound = CancelScope.bind(scope)) {
			WaitingCaller.connect(run);
			fail("The caller is cancelled.");
		} catch (AbortExecutionException expected) {
			assertEquals(REASON, expected.getMessage());
		}
	}

	/** On a thread without a scope there is nothing to connect. */
	public void testWithoutScope() {
		assertNull(CancelScope.current());
		CancellationToken run = new CancellationToken();
		try (WaitingCaller caller = WaitingCaller.connect(run)) {
			caller.checkCancelled();
			caller.checkCancelled(new IllegalStateException());
		}
		assertFalse(run.isCancelled());
	}

	/** A cancel at the very moment of the connection is never lost: refused, or the run is cancelled. */
	public void testCancelWhileConnecting() throws Exception {
		for (int n = 0; n < 2000; n++) {
			CancelScope scope = new CancelScope();
			CancellationToken run = new CancellationToken();
			CyclicBarrier start = new CyclicBarrier(2);
			Thread canceller = new Thread(() -> {
				try {
					start.await();
				} catch (Exception ex) {
					throw new IllegalStateException(ex);
				}
				scope.cancel();
			});
			canceller.start();
			try (ThreadLocalBinding<CancelScope>.Handle bound = CancelScope.bind(scope)) {
				start.await();
				try (WaitingCaller caller = WaitingCaller.connect(run)) {
					canceller.join();
					assertTrue("The cancel of the caller got lost.", run.isCancelled());
				} catch (AbortExecutionException refused) {
					assertFalse("A refused run has nothing to cancel.", run.isCancelled());
				}
			}
			canceller.join();
		}
	}
}
