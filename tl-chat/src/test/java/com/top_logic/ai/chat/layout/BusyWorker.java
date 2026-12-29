/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Assert;

import com.top_logic.ai.core.limits.CapacityConfig;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.limits.RunLimitsConfig;

/**
 * Keeps the only worker of the {@link ChatRunExecutor} busy until {@link #release()}, so that the run of a
 * message waits.
 */
public class BusyWorker implements AutoCloseable {

	private final CountDownLatch _release = new CountDownLatch(1);

	private final RunLimitSettings.Overridden _limits;

	private volatile boolean _ended;

	/** Creates a {@link BusyWorker} with a queue of no fixed length behind it. */
	public BusyWorker() throws Exception {
		this(limits(0));
	}

	/**
	 * Creates a {@link BusyWorker} under the given limits.
	 *
	 * @param limits
	 *        See {@link #limits(int)}.
	 */
	BusyWorker(RunLimitsConfig limits) throws Exception {
		_limits = RunLimitSettings.override(limits);
		ChatRunExecutor.resetForTest();
		ChatRunExecutor.submit(this::await);
	}

	/** Limits with one worker and the given number of concurrent runs per account, <code>0</code> for no limit. */
	static RunLimitsConfig limits(int runsPerAccount) {
		RunLimitsConfig config = RunLimitSettings.newConfig();
		config.update(config.descriptor().getProperty(CapacityConfig.CHAT_WORKERS), Integer.valueOf(1));
		config.update(config.descriptor().getProperty(CapacityConfig.CONCURRENT_RUNS_PER_ACCOUNT),
			Integer.valueOf(runsPerAccount));
		return config;
	}

	/** Lets the waiting run start. */
	public void release() {
		_release.countDown();
	}

	/** Checks that the worker is still occupied, so that no waiting run can have got it. */
	void assertBusy() {
		Assert.assertFalse("The worker got free.", _ended);
	}

	private void await() {
		try {
			Assert.assertTrue(_release.await(60, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		} finally {
			_ended = true;
		}
	}

	@Override
	public void close() throws Exception {
		release();
		ChatRunExecutor.resetForTest();
		_limits.close();
	}
}
