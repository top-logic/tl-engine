/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.WaitUntilCancelled;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.scripting.AIScriptFunctions;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * That cancelling the work which waits for {@code aiChat}, {@code aiAgentChat}, {@code aiCallTool} or
 * an eval ends the run or the tool it waits for, and that {@code aiAgentRunCancel} stops a run of
 * {@code aiChat}.
 *
 * <p>
 * The model and the tool wait until they are cancelled, and fail the test if that does not happen. The
 * cancel comes from another thread, once the work is known to wait.
 * </p>
 */
public class TestCancelledCaller extends BasicTestCase {

	private static final String AGENT = "Eval_Scripted";

	private static final String ANSWER = "The scripted answer.";

	private static final String REASON = "Stopped by the test.";

	/** How often a cancel races with the start of a run. */
	private static final int RACES = 40;

	private Set<AgentExecution> _runsBefore;

	/** Runs each test as the root account, for which the runs and the tool act. */
	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(root(), () -> {
			_runsBefore = new HashSet<>(runs());
			super.runTest();
			return null;
		});
	}

	@Override
	protected void tearDown() throws Exception {
		WorkTool.install(null);
		super.tearDown();
	}

	/** {@code aiChat} ends while the model has not answered. */
	public void testAiChat() {
		assertRunEndsWithItsCaller(TestCancelledCaller::aiChat);
	}

	/** {@code aiAgentChat} ends while the model has not answered. */
	public void testAiAgentChat() {
		assertRunEndsWithItsCaller(TestCancelledCaller::aiAgentChat);
	}

	private void assertRunEndsWithItsCaller(Supplier<String> call) {
		WaitUntilCancelled model = new WaitUntilCancelled();
		ScriptedProvider.install(model.asModel());
		CountingScope caller = new CountingScope();

		assertCancelled(caller, call, model);

		assertEquals(1, ScriptedProvider.requests().size());
		assertRecordedCancelled(onlyRun());
		caller.assertNoListenerLeft();
	}

	/** A run ends while one of its tools works, also with an exception of the tool. */
	public void testRunWaitingForItsTool() {
		ScriptedProvider.install((request, turn) -> turn == 0
			? Reply.of(new ToolCall("call-" + UUID.randomUUID(), "work", "{}")) : Reply.text(ANSWER));
		WaitUntilCancelled work = new WaitUntilCancelled();
		WorkTool.install(() -> {
			work.run();
			return ToolResult.of("Worked.");
		});
		CountingScope caller = new CountingScope();

		assertCancelled(caller, () -> AIScriptFunctions.chat(List.of("Hello"), null, null, List.of(WorkTool.NAME), null,
			null, null), work);

		assertEquals("No further turn is started.", 1, ScriptedProvider.requests().size());
		assertRecordedCancelled(onlyRun());
		caller.assertNoListenerLeft();
	}

	/** A tool that throws, and one that reports the cancellation as its failure, both end the call. */
	public void testAiCallTool() {
		for (boolean reported : new boolean[] { false, true }) {
			WaitUntilCancelled work = new WaitUntilCancelled();
			WorkTool.install(() -> {
				try {
					work.run();
				} catch (CancellationException ex) {
					if (reported) {
						return ToolResult.failure("Error: " + ex.getMessage());
					}
					throw ex;
				}
				return ToolResult.of("Worked.");
			});
			CountingScope caller = new CountingScope();

			assertCancelled(caller, TestCancelledCaller::aiCallTool, work);
			caller.assertNoListenerLeft();
		}
	}

	/** A run started by a tool of another run ends with that run. */
	public void testNestedRun() {
		WaitUntilCancelled inner = new WaitUntilCancelled();
		AtomicInteger requests = new AtomicInteger();
		ScriptedProvider.install((request, turn) -> requests.incrementAndGet() == 1
			? Reply.of(new ToolCall("call-" + UUID.randomUUID(), "work", "{}"))
			: inner.asModel().reply(request, turn));
		WorkTool.install(() -> ToolResult.of(aiAgentChat()));

		assertCancelled(new CountingScope(), () -> AIScriptFunctions.chat(List.of("Hello"), null, null,
			List.of(WorkTool.NAME), null, null, null), inner);

		List<AgentExecution> runs = newRuns();
		assertEquals(2, runs.size());
		runs.forEach(TestCancelledCaller::assertRecordedCancelled);
	}

	/** A caller that is cancelled already starts nothing. */
	public void testNothingStartsForACancelledCaller() {
		ScriptedProvider.install((request, turn) -> Reply.text(ANSWER));
		AtomicInteger worked = new AtomicInteger();
		WorkTool.install(() -> {
			worked.incrementAndGet();
			return ToolResult.of("Worked.");
		});
		for (Supplier<String> call : List.<Supplier<String>> of(TestCancelledCaller::aiChat,
			TestCancelledCaller::aiAgentChat, TestCancelledCaller::aiCallTool)) {
			CountingScope caller = new CountingScope();
			caller.cancel(REASON);
			assertAborted(failureOf(caller, call));
			caller.assertNoListenerLeft();
		}
		assertEquals(0, ScriptedProvider.requests().size());
		assertEquals(0, worked.get());
		assertEquals(List.of(), newRuns());
		assertEquals(0, RunLimits.runningFor(root()));
	}

	/**
	 * Without a cancel, a call answers and fails as it does without a scope, and leaves nothing in the
	 * scope of its caller.
	 */
	public void testWithoutCancelNothingChanges() {
		WorkTool.install(() -> ToolResult.of("Worked."));
		CountingScope caller = new CountingScope();

		ScriptedProvider.install((request, turn) -> Reply.text(ANSWER));
		for (CancelScope scope : new CancelScope[] { null, caller }) {
			assertEquals(ANSWER, in(scope, TestCancelledCaller::aiChat));
			assertEquals(ANSWER, in(scope, TestCancelledCaller::aiAgentChat));
			assertEquals("Worked.", in(scope, TestCancelledCaller::aiCallTool));
		}
		caller.assertNoListenerLeft();

		ScriptedProvider.install((request, turn) -> {
			throw new ProviderException(ProviderException.Kind.AUTHENTICATION, 401, "Wrong key.");
		});
		WorkTool.install(() -> {
			throw new IllegalStateException("Broken.");
		});
		for (CancelScope scope : new CancelScope[] { null, caller }) {
			assertTrue(failureOf(scope, TestCancelledCaller::aiChat) instanceof TopLogicException);
			assertTrue(failureOf(scope, TestCancelledCaller::aiAgentChat) instanceof TopLogicException);
			String answer = in(scope, TestCancelledCaller::aiCallTool);
			assertTrue(answer, answer.startsWith("Error"));
			assertTrue("An unknown agent fails before its run starts.",
				failureOf(scope, () -> AIScriptFunctions.agentChat("No_Such_Agent", "Hello", null)) != null);
		}
		caller.assertNoListenerLeft();
	}

	/**
	 * A cancel that meets the start of a run or its end: the call answers or ends as cancelled, and no
	 * record is left as running.
	 */
	public void testCancelRacesWithTheRun() throws Exception {
		ScriptedProvider.install((request, turn) -> Reply.text(ANSWER));
		for (int n = 0; n < RACES; n++) {
			Supplier<String> call = n % 2 == 0 ? TestCancelledCaller::aiChat : TestCancelledCaller::aiAgentChat;
			CountingScope caller = new CountingScope();
			CyclicBarrier start = new CyclicBarrier(2);
			// Each round cancels at a later step of the call: after that many listeners of the scope.
			int steps = n / 2;
			Thread canceller = new Thread(() -> {
				await(start);
				caller.awaitRegistrations(steps);
				caller.cancel(REASON);
			});
			canceller.start();
			await(start);
			try {
				assertEquals(ANSWER, in(caller, call));
			} catch (AbortExecutionException expected) {
				assertEquals(REASON, expected.getMessage());
			} finally {
				caller.callEnded();
				canceller.join();
			}
			caller.assertNoListenerLeft();
		}
		for (AgentExecution run : newRuns()) {
			assertTrue("A run was left as " + run.getStatus().getName(),
				Set.of(ExecutionStatus.CANCELLED.name(), ExecutionStatus.COMPLETE.name())
					.contains(run.getStatus().getName()));
			assertNotNull(run.getEndedAt());
		}
		assertEquals(0, RunLimits.runningFor(root()));
	}

	/** {@code aiAgentRunCancel} stops a run of {@code aiChat}; its caller is not cancelled by that. */
	public void testAiAgentRunCancelStopsAiChat() throws Exception {
		WaitUntilCancelled model = new WaitUntilCancelled();
		ScriptedProvider.install(model.asModel());
		CountingScope caller = new CountingScope();
		AtomicReference<Object> accepted = new AtomicReference<>();
		Person account = root();
		Thread canceller = new Thread(() -> {
			model.awaitEntered();
			TLContextManager.inPersonContext(account, () -> {
				accepted.set(Boolean.valueOf(AIScriptFunctions.agentRunCancel(onlyRun(), false)));
			});
		});
		canceller.start();

		RuntimeException failure = failureOf(caller, TestCancelledCaller::aiChat);
		canceller.join();

		assertEquals(Boolean.TRUE, accepted.get());
		assertTrue("Unexpected: " + failure, failure instanceof TopLogicException);
		assertTrue(List.of(((TopLogicException) failure).getErrorKey().arguments()).contains(StopReason.ABORTED.name()));
		assertFalse(caller.isCancelled());
		assertRecordedCancelled(onlyRun());
		caller.assertNoListenerLeft();
	}

	/** Cancelling what runs an eval stops the matrix at the run it is in, without a verdict on it. */
	public void testEvalMatrix() throws Exception {
		WaitUntilCancelled model = new WaitUntilCancelled();
		ScriptedProvider.install(model.asModel());
		EvalConfig config =
			EvalConfigs.restrictedTo(TestEvalConfig.pmScenarios(), List.of("scripted"));
		assertTrue(config.getScenarios().size() > 1);
		CountingScope caller = new CountingScope();

		assertCancelled(caller, () -> {
			try {
				return EvalMatrix.run(config, root(), new PmFixture()).toString();
			} catch (RuntimeException ex) {
				throw ex;
			} catch (Exception ex) {
				throw new AssertionError(ex);
			}
		}, model);

		assertEquals("No further run is started.", 1, ScriptedProvider.requests().size());
		assertRecordedCancelled(onlyRun());
		caller.assertNoListenerLeft();
	}

	/** The request to a judge model ends with its caller, too, and is no verdict. */
	public void testJudge() {
		WaitUntilCancelled model = new WaitUntilCancelled();
		ScriptedProvider.install(model.asModel());
		JudgeExpectation expectation = TypedConfiguration.newConfigItem(JudgeExpectation.class);
		expectation.update(expectation.descriptor().getProperty(JudgeExpectation.RUBRIC), "Answers the question.");
		Judge judge = new Judge(new ModelRef("scripted", "eval-scripted"));
		CountingScope caller = new CountingScope();

		assertCancelled(caller,
			() -> judge.grade(expectation, new RunAnswer("Question?", ANSWER, ANSWER, List.of())).toString(), model);
		caller.assertNoListenerLeft();
	}

	/** Cancels the caller once the given work waits, and asserts that the call ends as cancelled. */
	private static void assertCancelled(CancelScope caller, Supplier<String> call, WaitUntilCancelled work) {
		Thread canceller = new Thread(() -> {
			work.awaitEntered();
			caller.cancel(REASON);
		});
		canceller.start();
		assertAborted(failureOf(caller, call));
		assertTrue(work.isEntered());
	}

	/** The abort of the caller, with its own exception and reason. */
	private static void assertAborted(RuntimeException failure) {
		if (!(failure instanceof AbortExecutionException)) {
			throw new AssertionError("Not the abort of the caller: " + failure, failure);
		}
		assertEquals(REASON, failure.getMessage());
	}

	private static void assertRecordedCancelled(AgentExecution run) {
		assertEquals(ExecutionStatus.CANCELLED.name(), run.getStatus().getName());
		assertEquals(StopReason.ABORTED.name(), run.getStopReason());
		assertNull(run.getErrorMessage());
		assertNotNull(run.getEndedAt());
	}

	private static RuntimeException failureOf(CancelScope scope, Supplier<String> call) {
		String answer;
		try {
			answer = in(scope, call);
		} catch (RuntimeException ex) {
			return ex;
		}
		throw new AssertionError("Expected a failure, but got: " + answer);
	}

	private static String in(CancelScope scope, Supplier<String> call) {
		try (ThreadLocalBinding<CancelScope>.Handle bound = CancelScope.bind(scope)) {
			return call.get();
		}
	}

	private static String aiChat() {
		return AIScriptFunctions.chat(List.of("Hello"), null, null, null, null, null, null);
	}

	private static String aiAgentChat() {
		return AIScriptFunctions.agentChat(AGENT, "Hello", null);
	}

	private static String aiCallTool() {
		return AIScriptFunctions.callTool(WorkTool.NAME, Map.of(), null);
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	private AgentExecution onlyRun() {
		List<AgentExecution> runs = newRuns();
		assertEquals(1, runs.size());
		return runs.get(0);
	}

	/** The runs recorded since the start of the test. */
	private List<AgentExecution> newRuns() {
		return runs().stream().filter(run -> !_runsBefore.contains(run)).toList();
	}

	/** All recorded runs, those the writer thread of the store committed last included. */
	private static List<AgentExecution> runs() {
		HistoryUtils.updateSessionRevision();
		return MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getAgentExecutionType(), AgentExecution.class);
	}

	private static void await(CyclicBarrier barrier) {
		try {
			barrier.await();
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** A scope that counts the listeners registered on it. */
	private static class CountingScope extends CancelScope {

		private int _registered;

		private int _open;

		private boolean _ended;

		@Override
		public Registration onCancel(Runnable listener) {
			synchronized (this) {
				_registered++;
				_open++;
				notifyAll();
			}
			Registration registration = super.onCancel(listener);
			return new Registration() {
				private boolean _closed;

				@Override
				public void close() {
					registration.close();
					synchronized (CountingScope.this) {
						if (!_closed) {
							_closed = true;
							_open--;
						}
					}
				}
			};
		}

		/** Waits for the given number of registrations, or for the end of the call. */
		synchronized void awaitRegistrations(int count) {
			while (_registered < count && !_ended) {
				try {
					wait();
				} catch (InterruptedException ex) {
					throw new IllegalStateException(ex);
				}
			}
		}

		synchronized void callEnded() {
			_ended = true;
			notifyAll();
		}

		synchronized void assertNoListenerLeft() {
			assertEquals("A listener is left in the scope of the caller.", 0, _open);
		}
	}

	/** The services that the calls pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestCancelledCaller.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE));
	}
}
