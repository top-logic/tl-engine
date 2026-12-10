/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * Tests for {@link UserInteractionStore}: a pending approval or question is discoverable without
 * the event that announced it, only the first {@link UserInteractionStore#end(String,
 * InteractionAnswer, Runnable) end} of a request counts, {@link UserInteractionStore#await(String,
 * Duration)} ends a request on timeout, stop and interrupt, and the {@link InteractionListener}s
 * are told of every request and its end.
 */
public class TestUserInteractionStore extends TestCase {

	private static final long TIMEOUT_MS = 5000;

	private static final Duration LONG_WAIT = Duration.ofMillis(TIMEOUT_MS);

	private UserInteractionStore _store;

	@Override
	protected void setUp() {
		_store = new UserInteractionStore();
	}

	/**
	 * A registered approval is discoverable by a UI that only has the store, and ending it releases
	 * the wait with the answer.
	 */
	public void testApprovalIsDiscoverableAndAnswerable() {
		ApprovalRequest request = approvalRequest("approval-1", "deleteObject");

		assertFalse(_store.hasPendingApprovals());
		PendingApproval registered = _store.registerApproval(request);
		assertTrue(_store.hasPendingApprovals());

		List<PendingApproval> pending = _store.getPendingApprovals();
		assertEquals(List.of(registered), pending);
		PendingApproval approval = pending.get(0);
		assertEquals("approval-1", approval.id());
		assertSame("the full request must be handed out, not just its ID",
			request, approval.request());
		assertEquals(Map.of("id", "42"), approval.request().arguments());
		assertEquals(ToolMode.STRUCTURAL, approval.request().mode());
		assertNull("The run the user started asks.", approval.askedBy());
		assertTrue(approval.createdAt() > 0);

		assertTrue(_store.end(approval.id(), answer("APPROVED"), null));

		assertEquals(answer("APPROVED"), _store.await(approval.id(), LONG_WAIT));
		assertFalse(_store.hasPendingApprovals());
	}

	/** A store of a subagent names it on every approval, as it does on every question. */
	public void testApprovalNamesTheAsker() {
		InteractionAsker asker = new InteractionAsker("sa-1", "helper");
		UserInteractionStore store = new UserInteractionStore(asker);

		assertEquals(asker, store.registerApproval(approvalRequest("a-1", "one")).askedBy());
		assertEquals(asker, store.createRequest("Which?", "Choose", "text", List.of(), false).getAskedBy());
	}

	/** Ending one approval leaves the others pending. */
	public void testApprovalsAreIndependent() {
		_store.registerApproval(approvalRequest("a-1", "one"));
		_store.registerApproval(approvalRequest("a-2", "two"));

		InteractionAnswer rejected = InteractionAnswer.resolved("REJECTED", "not now", null, "test");
		assertTrue(_store.end("a-2", rejected, null));

		assertEquals(rejected, _store.await("a-2", LONG_WAIT));
		assertEquals(List.of("a-1"), _store.getPendingApprovals().stream().map(PendingApproval::id).toList());
	}

	/** A question is listed apart from the approvals, and ending it touches no approval. */
	public void testQuestionIsUnaffectedByApprovals() {
		UserInteractionRequest question =
			_store.createRequest("Which one?", "Choose", "text", List.of(), false);

		assertTrue(_store.hasPending());
		assertEquals(List.of(question), _store.getPendingRequests());

		_store.registerApproval(approvalRequest("a-1", "one"));
		assertEquals("an approval must not leak into getPendingRequests()",
			List.of(question), _store.getPendingRequests());

		assertTrue(_store.end(question.getId(), answer("the answer"), null));

		assertEquals(answer("the answer"), _store.await(question.getId(), LONG_WAIT));
		assertFalse(_store.hasPending());
		assertEquals("ending a question must not touch the approvals",
			1, _store.getPendingApprovals().size());
	}

	/** A question holds the options it was created with. */
	public void testQuestionHoldsItsOptions() {
		List<InteractionOption> options =
			List.of(new InteractionOption("A", null), new InteractionOption("B", "the second"));
		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "choice", options, true);

		assertEquals(options, _store.pendingRequest(question.getId()).getOptions());
		assertTrue(question.isMultiSelect());
	}

	/** {@code hasPending()} answers for questions only. */
	public void testHasPendingCoversQuestionsOnly() {
		_store.registerApproval(approvalRequest("a-1", "one"));

		assertFalse("hasPending() must keep reporting on interaction requests only",
			_store.hasPending());
		assertTrue(_store.hasPendingApprovals());
	}

	/** Ending a request that does not exist changes nothing and runs nothing. */
	public void testEndUnknownId() {
		AtomicBoolean ran = new AtomicBoolean();

		assertFalse(_store.end("nothing-registered-under-this-id", answer("APPROVED"), () -> ran.set(true)));
		assertFalse(_store.end(null, answer("APPROVED"), () -> ran.set(true)));

		assertFalse("The action of an end that ends nothing must not run.", ran.get());
	}

	/** Only the first end counts; a later one is refused and its action does not run. */
	public void testEndWinsOnlyOnce() {
		_store.registerApproval(approvalRequest("a-1", "one"));
		AtomicInteger firstRuns = new AtomicInteger();
		AtomicInteger secondRuns = new AtomicInteger();

		assertTrue(_store.end("a-1", answer("APPROVED"), firstRuns::incrementAndGet));
		assertFalse("A second answer must not end the request again.",
			_store.end("a-1", InteractionAnswer.resolved("REJECTED", "no", null, "other"), secondRuns::incrementAndGet));

		assertEquals(1, firstRuns.get());
		assertEquals("The action of the losing answer must not run.", 0, secondRuns.get());
		assertEquals("The first answer is what the run gets.", answer("APPROVED"), _store.await("a-1", LONG_WAIT));
	}

	/**
	 * The action of the winning end runs after the request was taken and before the waiting run is
	 * let go.
	 */
	public void testBeforeReleaseRunsBeforeTheRunIsReleased() throws Exception {
		_store.registerApproval(approvalRequest("a-1", "one"));
		Waiter waiter = new Waiter(_store, "a-1", LONG_WAIT, null).start();
		waiter.awaitWaiting();

		AtomicBoolean stillOpen = new AtomicBoolean(true);
		AtomicBoolean releasedEarly = new AtomicBoolean(true);
		assertTrue(_store.end("a-1", answer("APPROVED_FOR_SESSION"), () -> {
			stillOpen.set(_store.isPending("a-1"));
			releasedEarly.set(waiter._result.isDone());
		}));

		assertFalse("The request must be taken before the action runs.", stillOpen.get());
		assertFalse("The run must not go on before the action ran.", releasedEarly.get());
		assertEquals(answer("APPROVED_FOR_SESSION"), waiter.result());
	}

	/** A failing action still lets the run go, and the listeners still hear of the end. */
	public void testRunIsReleasedWhenBeforeReleaseFails() throws Exception {
		Recorder recorder = new Recorder(_store);
		_store.addListener(recorder);
		_store.registerApproval(approvalRequest("a-1", "one"));
		Waiter waiter = new Waiter(_store, "a-1", LONG_WAIT, null).start();
		waiter.awaitWaiting();

		try {
			_store.end("a-1", answer("APPROVED"), () -> {
				throw new IllegalStateException("Expected failure.");
			});
			fail("The failure of the action must reach the caller of end.");
		} catch (IllegalStateException ex) {
			assertEquals("Expected failure.", ex.getMessage());
		}

		assertEquals(answer("APPROVED"), waiter.result());
		assertFalse(_store.isPending("a-1"));
		assertEquals(List.of("asked a-1 open", "ended a-1 RESOLVED"), recorder.events());
	}

	/** A request nobody answers in time ends as timed out and is no longer pending. */
	public void testAwaitTimesOut() {
		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "text", List.of(), false);

		InteractionAnswer result = _store.await(question.getId(), Duration.ofMillis(50));

		assertEquals(InteractionState.TIMED_OUT, result.state());
		assertFalse("A timed-out question must not stay pending.", _store.isPending(question.getId()));
		assertFalse("Nobody can answer a timed-out question.", _store.end(question.getId(), answer("late"), null));
	}

	/** Stopping the asking run ends its wait as cancelled; until then it waits. */
	public void testStopEndsTheWaitAsCancelled() throws Exception {
		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "text", List.of(), false);
		CancellationToken token = new CancellationToken();
		Waiter waiter = new Waiter(_store, question.getId(), LONG_WAIT, token).start();
		waiter.awaitWaiting();

		assertFalse("The wait must not end before the stop.", waiter._result.isDone());
		token.cancel();

		assertEquals(InteractionState.CANCELLED, waiter.result().state());
		assertFalse(_store.isPending(question.getId()));
	}

	/** A run stopped before it waits ends its request at once as cancelled. */
	public void testStoppedRunDoesNotWait() {
		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "text", List.of(), false);
		CancellationToken token = new CancellationToken();
		token.cancel();

		InteractionAnswer result;
		try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(token)) {
			result = _store.await(question.getId(), LONG_WAIT);
		}

		assertEquals(InteractionState.CANCELLED, result.state());
		assertFalse(_store.isPending(question.getId()));
	}

	/**
	 * An answer that took the request when the wait timed out is what the run gets, not the
	 * timeout.
	 */
	public void testAnswerAtTheMomentOfTheTimeoutWins() throws Exception {
		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "text", List.of(), false);
		CountDownLatch answerTaken = new CountDownLatch(1);
		CountDownLatch timedOut = new CountDownLatch(1);
		Thread answering = new Thread(() -> _store.end(question.getId(), answer("in time"), () -> {
			answerTaken.countDown();
			awaitLatch(timedOut);
		}), "answering");
		answering.setDaemon(true);
		answering.start();
		assertTrue(answerTaken.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));

		Waiter waiter = new Waiter(_store, question.getId(), Duration.ZERO, null).start();
		// The wait has timed out and waits for the answer that took the request.
		waiter.awaitState(Thread.State.WAITING);
		assertFalse(waiter._result.isDone());
		timedOut.countDown();

		assertEquals(answer("in time"), waiter.result());
		answering.join(TIMEOUT_MS);
	}

	/** An interrupt ends the wait as cancelled, removes the question and keeps the interrupt flag. */
	public void testInterruptRemovesTheQuestion() throws Exception {
		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "text", List.of(), false);
		Waiter waiter = new Waiter(_store, question.getId(), LONG_WAIT, null).start();
		waiter.awaitWaiting();

		waiter._thread.interrupt();

		assertEquals(InteractionState.CANCELLED, waiter.result().state());
		assertTrue("The interrupt flag must be kept.", waiter._interrupted.get());
		assertFalse("An interrupted question must not stay pending.", _store.hasPending());
	}

	/** The store forgets an ended request once its asker took the answer. */
	public void testStoreKeepsNoEndedRequest() {
		_store.registerApproval(approvalRequest("a-1", "one"));
		_store.end("a-1", answer("APPROVED"), null);
		_store.await("a-1", LONG_WAIT);

		try {
			_store.await("a-1", LONG_WAIT);
			fail("An answer must be taken only once.");
		} catch (IllegalArgumentException expected) {
			// Expected.
		}
		try {
			_store.await("unknown", LONG_WAIT);
			fail("Nothing waits under an unknown id.");
		} catch (IllegalArgumentException expected) {
			// Expected.
		}
	}

	/** A listener hears of every request before its end, and of each end exactly once. */
	public void testListenerHearsAskedBeforeEndedOnce() {
		Recorder recorder = new Recorder(_store);
		_store.addListener(recorder);

		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "text", List.of(), false);
		assertEquals("The question must be answerable when the listener hears of it.",
			List.of("asked " + question.getId() + " open"), recorder.events());
		_store.registerApproval(approvalRequest("a-1", "one"));

		_store.end(question.getId(), answer("x"), null);
		_store.end(question.getId(), answer("y"), null);
		_store.await(question.getId(), LONG_WAIT);
		_store.await("a-1", Duration.ZERO);

		assertEquals(List.of(
			"asked " + question.getId() + " open",
			"asked a-1 open",
			"ended " + question.getId() + " RESOLVED",
			"ended a-1 TIMED_OUT"), recorder.events());
	}

	/** A failing listener disturbs neither the run nor the other listeners. */
	public void testThrowingListenerDisturbsNothing() {
		InteractionListener failing = new InteractionListener() {
			@Override
			public void questionAsked(UserInteractionRequest q) {
				throw new IllegalStateException("Expected listener failure.");
			}

			@Override
			public void ended(String requestId, InteractionAnswer answer) {
				throw new IllegalStateException("Expected listener failure.");
			}
		};
		Recorder recorder = new Recorder(_store);
		_store.addListener(failing);
		_store.addListener(recorder);

		UserInteractionRequest question = _store.createRequest("Which?", "Choose", "text", List.of(), false);
		assertTrue(_store.end(question.getId(), answer("x"), null));

		assertEquals(answer("x"), _store.await(question.getId(), LONG_WAIT));
		assertEquals(List.of("asked " + question.getId() + " open", "ended " + question.getId() + " RESOLVED"),
			recorder.events());
	}

	/** A removed listener hears nothing more. */
	public void testRemovedListenerHearsNothing() {
		Recorder recorder = new Recorder(_store);
		_store.addListener(recorder);
		_store.removeListener(recorder);

		_store.registerApproval(approvalRequest("a-1", "one"));
		_store.end("a-1", answer("APPROVED"), null);

		assertEquals(List.of(), recorder.events());
	}

	/** A pending state ends nothing. */
	public void testPendingIsNoAnswer() {
		try {
			new InteractionAnswer(InteractionState.PENDING, null, null, null, null);
			fail("A pending state must be refused.");
		} catch (IllegalArgumentException expected) {
			// Expected.
		}
	}

	/**
	 * End to end: an agent thread waiting in an {@link ApprovalCallback} is released by a UI that
	 * knows nothing but the store - it discovers the approval through
	 * {@link UserInteractionStore#getPendingApprovals()} and answers it there.
	 */
	public void testBlockedAgentThreadIsReleasedByStoreOnlyUi() throws Exception {
		ApprovalRequest request = approvalRequest("a-1", "deleteObject");
		ApprovalCallback callback = req -> {
			_store.registerApproval(req);
			InteractionAnswer answer = _store.await(req.approvalRequestId(), LONG_WAIT);
			return "APPROVED".equals(answer.response())
				? new ApprovalResult.Approved(null)
				: new ApprovalResult.Rejected("rejected", null);
		};

		CompletableFuture<ApprovalResult> result = new CompletableFuture<>();
		Thread agentThread = new Thread(() -> result.complete(callback.requestApproval(request)), "agent");
		agentThread.setDaemon(true);
		agentThread.start();

		PendingApproval approval = awaitApproval();
		assertEquals("deleteObject", approval.request().toolName());
		_store.end(approval.id(), answer("APPROVED"), null);

		assertTrue("the approval must have been granted, not timed out",
			result.get(TIMEOUT_MS, TimeUnit.MILLISECONDS) instanceof ApprovalResult.Approved);
		assertTrue(_store.getPendingApprovals().isEmpty());
	}

	private PendingApproval awaitApproval() throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MS;
		while (System.currentTimeMillis() < deadline) {
			List<PendingApproval> pending = _store.getPendingApprovals();
			if (!pending.isEmpty()) {
				return pending.get(0);
			}
			Thread.sleep(10);
		}
		throw new AssertionError("the approval never became visible in getPendingApprovals()");
	}

	private static InteractionAnswer answer(String response) {
		return InteractionAnswer.resolved(response, null, null, "test");
	}

	private static void awaitLatch(CountDownLatch latch) {
		try {
			assertTrue(latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	private static ApprovalRequest approvalRequest(String approvalRequestId, String toolName) {
		return new ApprovalRequest(approvalRequestId, toolName, "call-" + approvalRequestId,
			Map.of("id", "42"), ToolMode.STRUCTURAL, "Tool '" + toolName + "' changes the model structure",
			Duration.ofSeconds(120));
	}

	/** A thread that waits for a request, as the asking run does. */
	private static final class Waiter {

		final CompletableFuture<InteractionAnswer> _result = new CompletableFuture<>();

		final AtomicBoolean _interrupted = new AtomicBoolean();

		final Thread _thread;

		Waiter(UserInteractionStore store, String requestId, Duration timeout, CancellationToken token) {
			_thread = new Thread(() -> {
				try (RunCancellationBinding.Binding binding =
					RunCancellationBinding.bind(token == null ? CancellationToken.UNCANCELLABLE : token)) {
					InteractionAnswer answer = store.await(requestId, timeout);
					_interrupted.set(Thread.currentThread().isInterrupted());
					_result.complete(answer);
				} catch (RuntimeException ex) {
					_result.completeExceptionally(ex);
				}
			}, "waiter");
			_thread.setDaemon(true);
		}

		Waiter start() {
			_thread.start();
			return this;
		}

		/** Waits until the thread waits for its answer, bounded by a timeout. */
		void awaitWaiting() throws InterruptedException {
			awaitState(Thread.State.TIMED_WAITING);
		}

		void awaitState(Thread.State state) throws InterruptedException {
			long deadline = System.currentTimeMillis() + TIMEOUT_MS;
			while (_thread.getState() != state && System.currentTimeMillis() < deadline) {
				Thread.sleep(5);
			}
			assertEquals(state, _thread.getState());
		}

		InteractionAnswer result() throws Exception {
			return _result.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
		}
	}

	/** Writes down what a listener hears, in order, and whether an announced request is open. */
	private static final class Recorder implements InteractionListener {

		private final UserInteractionStore _observed;

		private final List<String> _events = Collections.synchronizedList(new ArrayList<>());

		Recorder(UserInteractionStore observed) {
			_observed = observed;
		}

		@Override
		public void approvalAsked(PendingApproval approval) {
			asked(approval.id());
		}

		@Override
		public void questionAsked(UserInteractionRequest question) {
			asked(question.getId());
		}

		private void asked(String requestId) {
			_events.add("asked " + requestId + (_observed.isPending(requestId) ? " open" : " not open"));
		}

		@Override
		public void ended(String requestId, InteractionAnswer answer) {
			_events.add("ended " + requestId + " " + answer.state());
		}

		List<String> events() {
			return List.copyOf(_events);
		}
	}
}
