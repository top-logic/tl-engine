/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;

/**
 * Regression test for the "second run's askUser hangs" bug: a completed run's dead processing
 * state (with a {@code null} {@link UserInteractionStore}) must not shadow the live run of a
 * follow-up message in {@link TaskProgressTracker#getProcessingStateForSession(String)}.
 *
 * <p>
 * When run 1 finishes, {@code ChatProcessor} nulls its interaction store but the completed state
 * is not evicted until the window's {@code run_state} frame is built again — and a follow-up
 * message may well come first. During run 2 the {@link ConversationRuntime} of the session
 * therefore holds two states.
 * Before the fix, the lookup returned the first match in map iteration order, which could be the
 * dead state → its {@code null} store made the SSE poll return early → run 2's question was never
 * emitted, so the agent parked until the interaction timeout.
 * </p>
 */
public class TestProcessingStateLookup extends TestCase {

	private static final String SESSION_ID = "session-A";

	/**
	 * The task ids are chosen so that, in the runtime's {@code ConcurrentHashMap}, the completed
	 * state is iterated <em>before</em> the processing state (buckets 3 vs. 8 in the default
	 * 16-bucket table). This makes the pre-fix "return first match" behavior deterministically
	 * pick the dead state, so this test genuinely fails before the fix and passes after.
	 */
	private static final String COMPLETED_TASK_ID = "completed-task";

	private static final String PROCESSING_TASK_ID = "processing-task";

	@Override
	protected void tearDown() throws Exception {
		ConversationRuntimes.deleted(SESSION_ID);
		ConversationRuntimes.deleted("session-B");
		super.tearDown();
	}

	/**
	 * The live/processing state must be preferred over a same-session completed state, and it must
	 * carry the non-null interaction store the SSE poll needs.
	 */
	public void testProcessingStatePreferredOverCompleted() {
		TaskProgressTracker tracker = new TaskProgressTracker();

		AIProcessingState completed = new AIProcessingState();
		completed.setSessionId(SESSION_ID);
		completed.startProcessing();
		completed.completeSuccessfully();
		completed.setUserInteractionStore(null);
		tracker.addProcessingState(COMPLETED_TASK_ID, completed);

		AIProcessingState processing = new AIProcessingState();
		processing.setSessionId(SESSION_ID);
		processing.startProcessing();
		UserInteractionStore store = new UserInteractionStore();
		store.createRequest("Which option?", "Choose", "text", List.of(), false);
		processing.setUserInteractionStore(store);
		tracker.addProcessingState(PROCESSING_TASK_ID, processing);

		AIProcessingState found = tracker.getProcessingStateForSession(SESSION_ID);

		assertSame("Lookup must return the live (processing) state, not the dead one.",
			processing, found);
		assertNotNull("The returned state must carry the interaction store with the pending question.",
			found.getUserInteractionStore());
		assertTrue("The pending ask-user question must be visible to the SSE poll.",
			found.getUserInteractionStore().hasPending());
	}

	/**
	 * When only a completed state exists, it is still returned - the completion-delivery path (a
	 * late {@code run_state} frame that must still find the finished run) must not regress.
	 */
	public void testCompletedStateReturnedWhenNoProcessing() {
		TaskProgressTracker tracker = new TaskProgressTracker();

		AIProcessingState completed = new AIProcessingState();
		completed.setSessionId(SESSION_ID);
		completed.startProcessing();
		completed.completeSuccessfully();
		tracker.addProcessingState(COMPLETED_TASK_ID, completed);

		assertSame("A lone completed state must still be found.",
			completed, tracker.getProcessingStateForSession(SESSION_ID));
	}

	/** Eviction removes a completed same-session state but leaves an in-flight one untouched. */
	public void testEvictCompletedKeepsProcessing() {
		TaskProgressTracker tracker = new TaskProgressTracker();

		AIProcessingState completed = new AIProcessingState();
		completed.setSessionId(SESSION_ID);
		completed.startProcessing();
		completed.completeSuccessfully();
		tracker.addProcessingState(COMPLETED_TASK_ID, completed);

		AIProcessingState processing = new AIProcessingState();
		processing.setSessionId(SESSION_ID);
		processing.startProcessing();
		tracker.addProcessingState(PROCESSING_TASK_ID, processing);

		ConversationRuntimes.of(SESSION_ID).evictEndedRuns();

		assertNull("The completed state must be evicted.",
			tracker.getProcessingState(COMPLETED_TASK_ID));
		assertSame("The in-flight state must survive eviction.",
			processing, tracker.getProcessingState(PROCESSING_TASK_ID));
	}

	/** Eviction must not touch a completed state belonging to a different session. */
	public void testEvictLeavesOtherSessionsAlone() {
		TaskProgressTracker tracker = new TaskProgressTracker();

		AIProcessingState other = new AIProcessingState();
		other.setSessionId("session-B");
		other.startProcessing();
		other.completeSuccessfully();
		tracker.addProcessingState(COMPLETED_TASK_ID, other);

		ConversationRuntimes.of(SESSION_ID).evictEndedRuns();

		assertSame("A completed state of another session must not be evicted.",
			other, tracker.getProcessingState(COMPLETED_TASK_ID));
	}

	/**
	 * The suite with the {@link ConversationRuntimes} the trackers keep their runs in.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestProcessingStateLookup.class),
				ConversationRuntimes.Module.INSTANCE));
	}
}
