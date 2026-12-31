/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ScriptedModel.Script;

/**
 * Work of an agent run that lasts until the run is cancelled: a model that does not answer, or a tool
 * that waits.
 *
 * <p>
 * A test waits with {@link #awaitEntered()} until the run is inside this work, and cancels it then.
 * </p>
 */
public class WaitUntilCancelled {

	/** After this many seconds, a wait counts as hanging and fails the test. */
	public static final long LIMIT_SECONDS = 30;

	private final CountDownLatch _entered = new CountDownLatch(1);

	/** Waits until the run is inside this work. */
	public void awaitEntered() {
		try {
			if (!_entered.await(LIMIT_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("The run did not get to the work that waits.");
			}
		} catch (InterruptedException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Whether the run got to this work. */
	public boolean isEntered() {
		return _entered.getCount() == 0;
	}

	/**
	 * Waits until the run of the current thread is cancelled.
	 *
	 * @throws CancellationException
	 *         When the run is cancelled.
	 * @throws IllegalStateException
	 *         If the run is not cancelled within {@link #LIMIT_SECONDS}.
	 */
	public void run() {
		_entered.countDown();
		try {
			CountDownLatch never = new CountDownLatch(1);
			RunCancellationBinding.whileBlocked(() -> never.await(LIMIT_SECONDS, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			throw new IllegalStateException("The thread of the run was interrupted.", ex);
		}
		throw new IllegalStateException("The run was not cancelled.");
	}

	/** A model that does not answer, and reports the cancellation of its request as a real one does. */
	public Script asModel() {
		return (request, turn) -> {
			try {
				run();
			} catch (CancellationException ex) {
				throw new ProviderException(ProviderException.Kind.UNKNOWN, -1, "Stream cancelled.", ex);
			}
			return null;
		};
	}
}
