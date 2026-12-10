/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import static org.junit.Assert.*;

import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.basic.thread.ThreadContext;

/**
 * An {@link InteractionListener} of an application in a test: keeps every call in its order, and
 * the threads and contexts the calls came in.
 */
class Recorder implements InteractionListener {

	/** How long {@link #next(Class)} waits for a call. */
	private static final long TIMEOUT_SECONDS = 30;

	/**
	 * A call of {@link InteractionListener#ended(String, InteractionAnswer)}.
	 */
	record Ended(String requestId, InteractionAnswer answer) {
		// Plain data.
	}

	private final BlockingQueue<Object> _calls = new LinkedBlockingQueue<>();

	private final Set<Thread> _threads = ConcurrentHashMap.newKeySet();

	private final AtomicBoolean _outsideSystemContext = new AtomicBoolean();

	@Override
	public void approvalAsked(PendingApproval approval) {
		note(approval);
	}

	@Override
	public void questionAsked(UserInteractionRequest question) {
		note(question);
	}

	@Override
	public void ended(String requestId, InteractionAnswer answer) {
		note(new Ended(requestId, answer));
	}

	private void note(Object call) {
		_threads.add(Thread.currentThread());
		if (!ThreadContext.isSystemContext()) {
			_outsideSystemContext.set(true);
		}
		_calls.add(call);
	}

	/**
	 * The next call, which must be of the given kind.
	 *
	 * @param kind
	 *        {@link PendingApproval}, {@link UserInteractionRequest} or {@link Ended}.
	 */
	<T> T next(Class<T> kind) throws InterruptedException {
		Object call = _calls.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertNotNull("No call of " + kind.getSimpleName() + " arrived.", call);
		assertTrue("Expected a call of " + kind.getSimpleName() + ", got: " + call, kind.isInstance(call));
		return kind.cast(call);
	}

	/**
	 * Checks that no call came on the given thread, and every call in a system context.
	 */
	void assertCalledOffAndInSystemContext(Thread forbidden) {
		assertFalse("No call was recorded.", _threads.isEmpty());
		assertFalse("The listener was called on " + forbidden.getName() + ".", _threads.contains(forbidden));
		assertFalse("The listener was called outside a system context.", _outsideSystemContext.get());
	}
}
