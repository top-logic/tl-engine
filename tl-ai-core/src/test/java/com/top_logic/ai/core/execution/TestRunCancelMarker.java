/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentJobStatus;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.agent.subagent.SubagentRegistryBinding;
import com.top_logic.ai.core.agent.subagent.SubagentWorkers;
import com.top_logic.ai.core.tools.interaction.DelegationTool;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.execution.AgentExecutionStore.WaitingMessage;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.model.ModelService;

/**
 * A run that {@link AgentRunner} records stops at the cancel marker of its execution, whichever
 * entry point started it (#30483).
 *
 * <p>
 * The run is a pre-built loop, as a background subagent is. Its tool sets the marker, as
 * {@code aiAgentRunCancel} or the stop command of the agent activity monitor does from another
 * request. The run reads the marker at the start of its next turn, calls no tool any more and ends
 * as {@code CANCELLED}. A run whose session is deleted, on whatever way, stops as well.
 * </p>
 */
public class TestRunCancelMarker extends BasicTestCase {

	private static final String MODEL = "test-model";

	private static final long TIMEOUT_SECONDS = 30;

	/** What the tools of {@link #tool(String, Consumer)} threw. */
	private final List<Throwable> _toolFailures = new CopyOnWriteArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		for (Throwable failure : _toolFailures) {
			throw new AssertionError("A tool of the test failed.", failure);
		}
		super.tearDown();
	}

	/** A run of a pre-built loop, with no observer of its caller, stops at its marker. */
	public void testLoopRunStopsAtItsMarker() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "cancel-marker-loop");
		CancellationToken token = new CancellationToken();
		ToolContext context = new ToolContext(developmentSecurity(), ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, token);

		AtomicInteger calls = new AtomicInteger();
		ToolCatalog tools = new ToolCatalog();
		tools.register(ToolStubs.builder("work").description("").schema(new ToolSchema("work", "work", "{}"))
			.mode(ToolMode.READ).execute((args, tool) -> {
				if (calls.incrementAndGet() == 1) {
					store.requestCancel(context.executionHandle().get());
				}
				return ToolResult.of("Worked.");
			}).build());
		tools.freeze();
		LLMProvider provider = scripted(
			List.of(new ToolCall("call-1", "work", "{}")),
			List.of(new ToolCall("call-2", "work", "{}")),
			List.of(new TextContent("Done.")));
		AgentLoop loop = new AgentLoop(new AgentParams(MODEL, "You are a test assistant.",
			AgentParams.DEFAULT_MAX_TURNS, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), provider, tools);

		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Work."))));
		AgentRunner.RecordedRun run =
			AgentRunner.run(loop, "worker", conversation, context, null, new ConversationLog(), session, null);

		assertTrue("The run did not see its cancel marker.", token.isCancelled());
		assertEquals("A tool was called after the cancel marker was set.", 1, calls.get());
		assertEquals(StopReason.ABORTED, run.result().stopReason());
		HistoryUtils.updateSessionRevision();
		List<AgentExecution> executions = store.executionsOf(session);
		assertEquals(1, executions.size());
		assertEquals(ExecutionStatus.CANCELLED.name(), executions.get(0).getStatus().getName());
	}

	/** An execution that was deleted with its session has nothing to cancel. */
	public void testDeletedExecutionIsNotCancelled() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.BACKGROUND, null, "cancel-marker-deleted");
		AgentExecution execution = store.beginExecution(session, "deleted-run", "worker", MODEL, "test", null);
		HistoryUtils.updateSessionRevision();

		store.deleteSession(session);

		assertFalse(store.requestCancel(execution));
	}

	/**
	 * The session is deleted with TL-Script while its run and a subagent of the run are at work: both
	 * end, no tool is called any more, and nothing of it is a problem for the log.
	 */
	public void testRunOfADeletedSessionStops() throws Exception {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "deleted-while-running");
		CancellationToken token = new CancellationToken();
		ToolContext context = new ToolContext(developmentSecurity(), ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, token);
		SubagentJobRegistry subagents = SubagentRegistries.forKey(
			SubagentRegistries.conversationKey(ExecutionRecorder.conversationIdOf(session)));

		CountDownLatch subagentWorks = new CountDownLatch(1);
		AtomicInteger subagentCalls = new AtomicInteger();
		AgentLoop subagentLoop = loop(tool("dig", tool -> {
			subagentCalls.incrementAndGet();
			subagentWorks.countDown();
			awaitCancelled(tool.cancellationToken());
		}), List.of(new ToolCall("dig-1", "dig", "{}")), List.of(new ToolCall("dig-2", "dig", "{}")),
			List.of(new TextContent("Dug.")));
		DelegationTool delegate =
			new DelegationTool("delegate", "Delegates.", "digger", "worker", (name, security) -> subagentLoop);

		AtomicInteger calls = new AtomicInteger();
		AgentLoop loop = loop(tool("work", tool -> {
			calls.incrementAndGet();
			delegate.execute(Map.of("task", "Dig."), context);
			await(subagentWorks);
			ScriptDeletion.delete(session);
		}), List.of(new ToolCall("call-1", "work", "{}")), List.of(new ToolCall("call-2", "work", "{}")),
			List.of(new TextContent("Done.")));

		CollectingLogListener log = problems();
		try (SubagentRegistryBinding.Binding binding = SubagentRegistryBinding.bind(subagents)) {
			AgentRunner.RecordedRun run = AgentRunner.run(loop, "worker", conversation(), context, null,
				new ConversationLog(), session, null);
			assertTrue("The run did not see that its record is deleted: " + _toolFailures, token.isCancelled());
			assertEquals(StopReason.ABORTED, run.result().stopReason());
			assertEquals("A tool was called after the deletion.", 1, calls.get());

			SubagentJob job = subagents.byStatus(SubagentJobStatus.values()).get(0);
			awaitEnd(job);
			assertEquals(SubagentJobStatus.CANCELLED, job.status());
			assertEquals("A tool of the subagent was called after the deletion.", 1, subagentCalls.get());
		} finally {
			log.deactivate();
		}
		assertNoProblem(log);
		assertNull("The subagents of the deleted conversation are forgotten.", SubagentRegistries.find(
			SubagentRegistries.conversationKey(ExecutionRecorder.conversationIdOf(session))));
	}

	/** A run whose session is deleted before it starts has no record, and calls neither model nor tool. */
	public void testRunStartedAfterTheDeletionStops() {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, null, "deleted-before");
		ScriptDeletion.delete(session);
		CancellationToken token = new CancellationToken();
		ToolContext context = new ToolContext(developmentSecurity(), ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, token);
		AtomicInteger calls = new AtomicInteger();
		AgentLoop loop = loop(tool("work", tool -> calls.incrementAndGet()),
			List.of(new ToolCall("call-1", "work", "{}")), List.of(new TextContent("Done.")));

		CollectingLogListener log = problems();
		AgentRunner.RecordedRun run;
		try {
			run = AgentRunner.run(loop, "worker", conversation(), context, null, new ConversationLog(), session, null);
		} finally {
			log.deactivate();
		}

		assertEquals(StopReason.ABORTED, run.result().stopReason());
		assertNull(run.execution());
		assertEquals(0, calls.get());
		assertNoProblem(log);
	}

	/** The same for a run that has a record already, because it waited for a worker. */
	public void testWaitingRunStartedAfterTheDeletionStops() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "deleted-while-waiting");
		AgentExecution waiting = store.recordWaitingRun(session, "worker", new WaitingMessage(null, List.of(),
			files -> PersistedTurn.create().setId("waiting-turn").setTurnNumber(1), WaitingMessage.KEEP_ALL, Set.of()));
		ScriptDeletion.delete(session);
		CancellationToken token = new CancellationToken();
		ToolContext context = new ToolContext(developmentSecurity(), ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, token);
		context.executionHandle().setWaiting(waiting);
		AtomicInteger calls = new AtomicInteger();
		AgentLoop loop = loop(tool("work", tool -> calls.incrementAndGet()),
			List.of(new ToolCall("call-1", "work", "{}")), List.of(new TextContent("Done.")));

		CollectingLogListener log = problems();
		AgentRunner.RecordedRun run;
		try {
			run = AgentRunner.run(loop, "worker", conversation(), context, null, new ConversationLog(), session, null);
		} finally {
			log.deactivate();
		}

		assertEquals(StopReason.ABORTED, run.result().stopReason());
		assertEquals(0, calls.get());
		assertNoProblem(log);
	}

	/** A deletion that is rolled back changes nothing for the run. */
	public void testRolledBackDeletionLeavesTheRun() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "not-deleted");
		CancellationToken token = new CancellationToken();
		ToolContext context = new ToolContext(developmentSecurity(), ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP, token);
		AgentLoop loop = loop(tool("work", tool -> {
			HistoryUtils.updateSessionRevision();
			Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
			try {
				session.tDelete();
				assertFalse("The run sees a deletion that is not committed.",
					store.isCancelRequested(context.executionHandle().get()));
				assertFalse(context.executionHandle().isStopRequested());
			} finally {
				tx.rollback();
			}
		}), List.of(new ToolCall("call-1", "work", "{}")), List.of(new TextContent("Done.")));

		AgentRunner.RecordedRun run =
			AgentRunner.run(loop, "worker", conversation(), context, null, new ConversationLog(), session, null);

		assertFalse(token.isCancelled());
		assertEquals(StopReason.COMPLETE, run.result().stopReason());
		HistoryUtils.updateSessionRevision();
		assertEquals(ExecutionStatus.COMPLETE.name(),
			store.executionsOf(session).get(0).getStatus().getName());
	}

	/** What a run records after its session was deleted is dropped, without an error. */
	public void testRecordingForADeletedSessionDoesNothing() throws Exception {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, null, "recording-after-deletion");
		AgentExecution execution = store.beginExecution(session, "late-run", "worker", MODEL, "test", null);
		ScriptDeletion.delete(session);

		CollectingLogListener log = problems();
		try {
			assertTrue(store.isCancelRequested(execution));
			store.saveEnvironment(execution, "Environment");
			store.saveModel(execution, MODEL, "test");
			store.saveConversationPrompt(session, "{}");
			assertNull(store.conversationPromptOf(session));
			assertNull(store.sessionOf(execution));
			assertNull(store.beginExecution(session, "later-run", "worker", MODEL, "test", null));
			assertNull(store.createInteraction(execution, AgentExecutionStore.InteractionType.QUESTION, "late",
				"Header", "Prompt", null));
			assertFalse(store.syncTasks(session, List.of(), 1, execution));
			store.writeTurns(execution, List.of());
			assertTrue(store.checkpointTurns(execution, List::of));
			store.finishExecution(execution, ExecutionStatus.CANCELLED, StopReason.ABORTED, null, TokenUsage.EMPTY,
				List.of());

			// What a caller has of a run that began after the deletion.
			store.saveEnvironment(null, "Environment");
			store.finishExecution(null, ExecutionStatus.ERROR, StopReason.ERROR, "Failed", TokenUsage.EMPTY, List.of());
		} finally {
			log.deactivate();
		}
		assertNoProblem(log);
	}

	private static CollectingLogListener problems() {
		return new CollectingLogListener(EnumSet.of(Level.WARN, Level.ERROR, Level.FATAL), true);
	}

	private static void assertNoProblem(CollectingLogListener log) {
		assertEquals(List.of(), log.getLogEntries().stream().map(LogEntry::getMessage).toList());
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	private static void awaitCancelled(CancellationToken token) {
		CountDownLatch cancelled = new CountDownLatch(1);
		token.onCancel(cancelled::countDown);
		await(cancelled);
	}

	private static void awaitEnd(SubagentJob job) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (!job.status().isTerminal()) {
			assertTrue("The subagent did not end: " + job.status() + " " + job.cancellationToken().isCancelled(), System.nanoTime() < deadline);
			Thread.sleep(20);
		}
	}

	private static Conversation conversation() {
		Conversation result = new Conversation();
		result.add(new UserMessage("u1", Instant.now(), List.of(new TextContent("Work."))));
		return result;
	}

	private ToolCatalog tool(String name, Consumer<ToolContext> action) {
		ToolCatalog result = new ToolCatalog();
		result.register(ToolStubs.builder(name).description("").schema(new ToolSchema(name, name, "{}"))
			.mode(ToolMode.READ).execute((args, context) -> {
				try {
					action.accept((ToolContext) context);
				} catch (RuntimeException | Error ex) {
					// The loop tells the model of a failed tool, not the test.
					_toolFailures.add(ex);
					throw ex;
				}
				return ToolResult.of("Worked.");
			}).build());
		result.freeze();
		return result;
	}

	@SafeVarargs
	private static AgentLoop loop(ToolCatalog tools, List<ContentPart>... responses) {
		return new AgentLoop(new AgentParams(MODEL, "You are a test assistant.", AgentParams.DEFAULT_MAX_TURNS,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS), scripted(responses), tools);
	}

	private static SecurityContext developmentSecurity() {
		return new SecurityContext() {
			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}
		};
	}

	/** A model that gives the given answers in order, one per turn. */
	@SafeVarargs
	private static LLMProvider scripted(List<ContentPart>... responses) {
		List<Reply> replies = new ArrayList<>();
		for (List<ContentPart> response : responses) {
			replies.add(Reply.of(response).withUsage(new TokenUsage(100, 50, 0, 0, 0)));
		}
		return new ScriptedModel(Script.of(replies));
	}

	/**
	 * The suite, on a knowledge base with the execution store running.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRunCancelMarker.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				SubagentWorkers.Module.INSTANCE));
	}
}
