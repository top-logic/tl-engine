/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import com.top_logic.basic.Logger;

/**
 * Stops an executor whose tasks access the database, without interrupting the task it runs.
 *
 * <p>
 * {@link ExecutorService#shutdownNow()} interrupts the running task, and an interrupt that reaches a
 * thread while it reads the database file closes H2's file channel - for every thread of the
 * application, for good. A service that is stopped while one of its tasks reads or commits would
 * take the database with it. This lets the running and the queued tasks finish instead, waiting a
 * bounded time for them, so that they end before the services they use are stopped.
 * </p>
 *
 * <p>
 * The caller must not hold a lock a task needs to finish.
 * </p>
 */
public final class ExecutorShutdown {

	/** How long {@link #stop(ExecutorService, String)} waits for the tasks to finish. */
	private static final long WAIT_SECONDS = 10;

	private ExecutorShutdown() {
		// Static helper.
	}

	/**
	 * Accepts no more tasks, and waits up to {@value #WAIT_SECONDS} seconds for those submitted to
	 * finish. A task that takes longer is left to finish on its own; nothing is interrupted.
	 *
	 * @param executor
	 *        The executor to stop.
	 * @param name
	 *        Name of the executor for the log.
	 */
	public static void stop(ExecutorService executor, String name) {
		executor.shutdown();
		try {
			if (!executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS)) {
				Logger.warn("The tasks of the executor '" + name + "' did not finish within " + WAIT_SECONDS
					+ " seconds; they are left to finish on their own.", ExecutorShutdown.class);
			}
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}
}
