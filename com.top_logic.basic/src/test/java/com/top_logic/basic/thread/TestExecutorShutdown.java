/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import junit.framework.TestCase;

/**
 * Test for {@link ExecutorShutdown}.
 */
public class TestExecutorShutdown extends TestCase {

	/** Limit for events that are expected to happen, in seconds. */
	private static final long PATIENCE = 30;

	/**
	 * The running and the queued task finish without being interrupted, and the stop returns only
	 * afterwards.
	 */
	public void testWaitsForTasks() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService executor = Executors.newSingleThreadExecutor();
		ExecutorService stopper = Executors.newSingleThreadExecutor();
		try {
			Future<Boolean> running = executor.submit(() -> {
				started.countDown();
				// Fails with an InterruptedException, if the task is interrupted.
				return release.await(PATIENCE, TimeUnit.SECONDS);
			});
			Future<Boolean> queued = executor.submit(() -> !Thread.currentThread().isInterrupted());
			assertTrue("The task does not start.", started.await(PATIENCE, TimeUnit.SECONDS));

			Future<Boolean> stop = stopper.submit(() -> {
				ExecutorShutdown.stop(executor, "test");
				return running.isDone() && queued.isDone();
			});
			try {
				stop.get(1, TimeUnit.SECONDS);
				fail("The stop does not wait for the running task.");
			} catch (TimeoutException ex) {
				// Expected.
			}
			assertTrue("The executor accepts tasks while it is stopped.", executor.isShutdown());

			release.countDown();
			assertTrue("The stop returns before the tasks are done.", stop.get(PATIENCE, TimeUnit.SECONDS));
			assertTrue("The running task did not finish.", running.get());
			assertTrue("The queued task was interrupted.", queued.get());
		} finally {
			release.countDown();
			executor.shutdown();
			stopper.shutdown();
		}
	}

}
