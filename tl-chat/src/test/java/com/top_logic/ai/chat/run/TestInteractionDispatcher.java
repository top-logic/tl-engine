/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.basic.thread.ThreadContextManager;

/**
 * The {@link InteractionDispatcher} calls the listener of an application one call after the other,
 * in the order of the store, off the asking thread and in a system context.
 */
public class TestInteractionDispatcher extends BasicTestCase {

	private static final long TIMEOUT_SECONDS = 10;

	/** A listener that blocks does not hold the store, and its calls come in the order of the store. */
	public void testCallsComeInTheOrderOfTheStoreOneAfterTheOther() throws Exception {
		CountDownLatch release = new CountDownLatch(1);
		AtomicInteger inCall = new AtomicInteger();
		AtomicInteger overlaps = new AtomicInteger();
		List<String> calls = Collections.synchronizedList(new ArrayList<>());
		CountDownLatch all = new CountDownLatch(6);
		InteractionListener slow = new InteractionListener() {
			@Override
			public void questionAsked(UserInteractionRequest question) {
				enter();
				calls.add("asked " + question.getQuestion());
				// The first call waits, so that the store asks and ends the rest meanwhile.
				awaitQuietly(release);
				leave();
			}

			@Override
			public void ended(String requestId, InteractionAnswer answer) {
				enter();
				calls.add("ended " + answer.response());
				leave();
			}

			private void enter() {
				if (inCall.incrementAndGet() > 1) {
					overlaps.incrementAndGet();
				}
			}

			private void leave() {
				inCall.decrementAndGet();
				all.countDown();
			}
		};
		UserInteractionStore store = new UserInteractionStore();
		store.addListener(new InteractionDispatcher(slow));

		UserInteractionRequest first = question(store, "1");
		UserInteractionRequest second = question(store, "2");
		store.end(second.getId(), answer("b"), null);
		store.end(first.getId(), answer("a"), null);
		UserInteractionRequest third = question(store, "3");
		store.end(third.getId(), answer("c"), null);
		release.countDown();

		assertTrue("Not every call arrived: " + calls, all.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		assertEquals(List.of("asked 1", "asked 2", "ended b", "ended a", "asked 3", "ended c"), calls);
		assertEquals("Two calls ran at the same time.", 0, overlaps.get());
	}

	/** A call that fails does not stop the calls after it. */
	public void testAFailingCallDoesNotStopTheLaterOnes() throws Exception {
		List<String> calls = Collections.synchronizedList(new ArrayList<>());
		CountDownLatch ended = new CountDownLatch(1);
		InteractionListener failing = new InteractionListener() {
			@Override
			public void questionAsked(UserInteractionRequest question) {
				calls.add("asked");
				throw new IllegalStateException("The way to the person is down.");
			}

			@Override
			public void ended(String requestId, InteractionAnswer answer) {
				calls.add("ended");
				ended.countDown();
			}
		};
		UserInteractionStore store = new UserInteractionStore();
		store.addListener(new InteractionDispatcher(failing));

		UserInteractionRequest question = question(store, "1");
		assertTrue("The request did not end.", store.end(question.getId(), answer("a"), null));

		assertTrue("The call after the failure did not arrive.", ended.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		assertEquals(List.of("asked", "ended"), calls);
	}

	/** A request nobody answers in time ends at the listener as timed out. */
	public void testATimeoutArrivesAsTimedOut() throws Exception {
		Recorder recorder = new Recorder();
		UserInteractionStore store = new UserInteractionStore();
		store.addListener(new InteractionDispatcher(recorder));

		UserInteractionRequest question = question(store, "1");
		InteractionAnswer answer = store.await(question.getId(), Duration.ofMillis(10));

		assertEquals(InteractionState.TIMED_OUT, answer.state());
		assertEquals(question.getId(), recorder.next(UserInteractionRequest.class).getId());
		Recorder.Ended end = recorder.next(Recorder.Ended.class);
		assertEquals(question.getId(), end.requestId());
		assertEquals(InteractionState.TIMED_OUT, end.answer().state());
	}

	/** The listener runs in a system context, not on the thread that asks or ends. */
	public void testCalledInASystemContextOffTheAskingThread() throws Exception {
		Recorder recorder = new Recorder();
		UserInteractionStore store = new UserInteractionStore();
		store.addListener(new InteractionDispatcher(recorder));

		UserInteractionRequest question = question(store, "1");
		store.end(question.getId(), answer("a"), null);
		recorder.next(UserInteractionRequest.class);
		recorder.next(Recorder.Ended.class);

		recorder.assertCalledOffAndInSystemContext(Thread.currentThread());
	}

	private static UserInteractionRequest question(UserInteractionStore store, String text) {
		return store.createRequest(text, "Header", "text", List.of(), false);
	}

	private static InteractionAnswer answer(String response) {
		return InteractionAnswer.resolved(response, null, null, "test");
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/** The thread contexts of the calls. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestInteractionDispatcher.class, ThreadContextManager.Module.INSTANCE));
	}
}
