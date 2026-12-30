/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import com.top_logic.ai.chat.api.AccountRuns;
import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.run.NoteTool;
import com.top_logic.ai.chat.view.AbstractChatFilesTest;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentJobStatus;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.agent.subagent.SubagentWorkers;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.ScriptDeletion;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * A chat that is deleted past {@link AgentExecutionStore#deleteSession}, with TL-Script, while its run
 * is at work or waits for a person: the run and its subagents end, what they asked is taken back in
 * every window, nothing is executed afterwards, and the application lets go of the chat.
 */
public class TestDeletedChatOfRun extends AbstractChatFilesTest {

	private static final String LEAD = "TestHeadlessLead";

	private static final String WORKER = "TestHeadlessWorker";

	/** Longer than a run needs to notice that its record is deleted. */
	private static final long NOTICE_MILLIS = 3500;

	private static final long TIMEOUT_SECONDS = 30;

	private Window _first;

	private Window _second;

	private ConversationRuntime _runtime;

	private CollectingLogListener _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_runtime = runtime();
		_first = new Window();
		_second = new Window();
		Observers.register(_runtime, _first);
		Observers.register(_runtime, _second);
		_log = new CollectingLogListener(EnumSet.of(Level.WARN, Level.ERROR, Level.FATAL), true);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		if (_runtime.run() != null) {
			_runtime.run().getCancellationToken().cancel();
		}
		Observers.unregister(_first);
		Observers.unregister(_second);
		super.tearDown();
	}

	/** The run waits for an approval. */
	public void testWaitingForAnApproval() throws Exception {
		script(List.of(writeNote()));
		sendToLead();
		String card = _first.nextApproval();

		ScriptDeletion.delete(_chat);
		awaitIdle(_runtime);

		assertTakenBack(card);
		assertNothingExecuted();
		assertLetGo();
	}

	/** The person approves after the deletion, before the run has noticed it. */
	public void testApprovedAfterTheDeletion() throws Exception {
		script(List.of(writeNote()));
		sendToLead();
		String card = _first.nextApproval();

		ScriptDeletion.delete(_chat);
		assertTrue(AccountRuns.respond(_anna, card, AccountRuns.APPROVED, null, null, AccountRuns.ANSWERED_IN_CHAT));
		awaitIdle(_runtime);

		assertNothingExecuted();
		assertLetGo();
	}

	/** The run waits for the answer to a question. */
	public void testWaitingForAnAnswer() throws Exception {
		script(List.of(askUser()));
		sendToLead();
		String card = awaitQuestion();

		ScriptDeletion.delete(_chat);
		awaitIdle(_runtime);

		assertTakenBack(card);
		assertEquals("The model is not asked again.", 1, _requests.size());
		assertLetGo();
	}

	/**
	 * The person answers a question after the deletion, before the run has noticed it: the next call of
	 * the same turn is not made.
	 */
	public void testAnsweredAfterTheDeletion() throws Exception {
		script(List.of(askUser(), writeNote()));
		sendToLead();
		String card = awaitQuestion();

		ScriptDeletion.delete(_chat);
		assertTrue(AccountRuns.respond(_anna, card, "Blue", null, null, AccountRuns.ANSWERED_IN_CHAT));
		awaitIdle(_runtime);

		assertNull("The next call asks nothing.", _first._approvals.poll());
		assertNothingExecuted();
		assertLetGo();
	}

	/** The deletion is rolled back: the run goes on waiting, and works on with the approval. */
	public void testDeletionRolledBack() throws Exception {
		script(List.of(writeNote()));
		sendToLead();
		String card = _first.nextApproval();

		HistoryUtils.updateSessionRevision();
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		try {
			_chat.tDelete();
			// The run looks for its record while the deletion is pending.
			Thread.sleep(NOTICE_MILLIS);
		} finally {
			tx.rollback();
		}
		Thread.sleep(NOTICE_MILLIS);

		assertTrue(_runtime.isBusy());
		assertSame(_runtime, ConversationRuntimes.find(id(_chat)));
		assertEquals(List.of(), _first._resolved);
		assertTrue(AccountRuns.respond(_anna, card, AccountRuns.APPROVED, null, null, AccountRuns.ANSWERED_IN_CHAT));
		awaitIdle(_runtime);

		assertEquals(List.of(NoteTool.WRITE_NOTE), _first._executed);
		assertEquals(2, _requests.size());
		HistoryUtils.updateSessionRevision();
		assertEquals(ExecutionStatus.COMPLETE.name(), _chat.getExecutions().iterator().next().getStatus().getName());
		assertNoProblemLogged();
	}

	/**
	 * A background subagent of a chat without a run waits for an answer: it ends, and no turn of the
	 * lead is started for it.
	 */
	public void testBackgroundSubagentOfAnIdleChat() throws Exception {
		CountDownLatch leadEnded = new CountDownLatch(1);
		installLeadWithWorker(leadEnded, List.of(askUser()));
		sendToLead();
		awaitIdle(_runtime);
		leadEnded.countDown();
		SubagentJob job = onlyJob();
		String card = awaitQuestion();
		int requests = _requests.size();

		ScriptDeletion.delete(_chat);
		awaitEnd(job);
		Thread.sleep(SubagentWaker.DEBOUNCE_MS + 500);

		assertEquals(SubagentJobStatus.CANCELLED, job.status());
		assertTakenBack(card);
		assertEquals("Neither the subagent nor its lead goes on.", requests, _requests.size());
		assertLetGo();
	}

	/** A subagent ends without having noticed the deletion: no turn of the lead is started for its news. */
	public void testNoLeadTurnForADeletedChat() throws Exception {
		CountDownLatch leadEnded = new CountDownLatch(1);
		installLeadWithWorker(leadEnded, List.of(new TextContent("Done.")));
		sendToLead();
		awaitIdle(_runtime);
		SubagentJob job = onlyJob();
		leadEnded.countDown();
		awaitEnd(job);
		assertEquals(SubagentJobStatus.DONE, job.status());

		// The news is on its way to the lead, see SubagentWaker.DEBOUNCE_MS.
		ScriptDeletion.delete(_chat);
		Thread.sleep(SubagentWaker.DEBOUNCE_MS + 500);
		awaitIdle(_runtime);

		assertEquals("The lead, twice, and the subagent.", 3, _requests.size());
		assertLetGo();
	}

	/** A message into a chat that is deleted meanwhile is not sent, and no other chat is created for it. */
	public void testSendIntoADeletedChat() throws Exception {
		script(List.of(new TextContent("Never.")));
		int sessions = sessions();
		ScriptDeletion.delete(_chat);

		ChatProcessor.SendResult result = ChatProcessor.sendMessage(_runtime,
			RunOrigin.window(null, _anna), "Anna", "Hello", List.of());

		assertNull(result.getTaskId());
		awaitIdle(_runtime);
		assertEquals(0, _requests.size());
		assertEquals(sessions - 1, sessions());
		assertNull(ConversationRuntimes.find(id(_chat)));
	}

	/** Deleted through the store: the same, and at once. */
	public void testDeletedThroughTheStore() throws Exception {
		CountDownLatch leadEnded = new CountDownLatch(1);
		installLeadWithWorker(leadEnded, List.of(askUser()));
		sendToLead();
		awaitIdle(_runtime);
		leadEnded.countDown();
		SubagentJob job = onlyJob();
		String card = awaitQuestion();

		AgentExecutionStore.getInstance().deleteSession(_chat);
		assertLetGo();
		awaitEnd(job);

		assertEquals(SubagentJobStatus.CANCELLED, job.status());
		assertTakenBack(card);
	}

	private int sessions() {
		HistoryUtils.updateSessionRevision();
		return AgentExecutionStore.getInstance().sessionsForOwner(_anna, null).size();
	}

	/** Lets the model give the given content first, and a text for every later request. */
	private void script(List<? extends ContentPart> first) {
		ScriptedModel.install((request, turn) -> {
			_requests.add(request.messages());
			return turn == 0 ? new ArrayList<ContentPart>(first) : List.<ContentPart> of(new TextContent("Done."));
		});
	}

	/** The lead starts a subagent and ends; the subagent begins once the given latch is released. */
	private void installLeadWithWorker(CountDownLatch leadEnded, List<? extends ContentPart> worker) {
		ScriptedModel.install((request, turn) -> {
			_requests.add(request.messages());
			if (turn > 0) {
				return List.<ContentPart> of(new TextContent("Done."));
			}
			if (!isWorker(request)) {
				return List.<ContentPart> of(new ToolCall("call-spawn", "spawn_subagent",
					"{\"agent\": \"" + WORKER + "\", \"task\": \"Ask the person.\"}"));
			}
			try {
				leadEnded.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			return new ArrayList<ContentPart>(worker);
		});
	}

	private static boolean isWorker(ProviderRequest request) {
		return request.systemPrompt() != null && request.systemPrompt().contains("headless worker");
	}

	private static ToolCall writeNote() {
		return new ToolCall("call-note", NoteTool.WRITE_NOTE, "{\"text\": \"Remember the milk.\"}");
	}

	private static ToolCall askUser() {
		return new ToolCall("call-ask", "askUser",
			"{\"question\": \"Which colour?\", \"header\": \"Colour\", \"type\": \"text\"}");
	}

	private void sendToLead() {
		assertStatus(ChatControl.STATUS_PROCESSING, _driver.command(_conversation, ChatControl.CMD_SEND, Map.of(
			ChatControl.ARG_TEXT, "Work on it.",
			ChatControl.ARG_SESSION_ID, id(_chat),
			ChatControl.ARG_AGENT, LEAD)));
	}

	/** The question of the run or of a subagent of it, once it waits for the answer. */
	private String awaitQuestion() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (System.nanoTime() < deadline) {
			List<UserInteractionStore> stores =
				new ArrayList<>(PendingInteractionRegistry.subagentStores(_anna, id(_chat)));
			ChatProcessor.AIProcessingState run = _runtime.run();
			if (run != null && run.getUserInteractionStore() != null) {
				stores.add(run.getUserInteractionStore());
			}
			for (UserInteractionStore store : stores) {
				if (!store.getPendingRequests().isEmpty()) {
					return store.getPendingRequests().get(0).getId();
				}
			}
			Thread.sleep(20);
		}
		fail("Nothing was asked.");
		return null;
	}

	private SubagentJob onlyJob() {
		List<SubagentJob> jobs = new ArrayList<>();
		for (SubagentJobRegistry registry : SubagentRegistries.ofConversation(id(_chat))) {
			jobs.addAll(registry.byStatus(SubagentJobStatus.values()));
		}
		assertEquals(1, jobs.size());
		return jobs.get(0);
	}

	private static void awaitEnd(SubagentJob job) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (!job.status().isTerminal()) {
			assertTrue("The subagent did not end.", System.nanoTime() < deadline);
			Thread.sleep(20);
		}
	}

	/** Checks that both windows were told once that the given request ended without an answer. */
	private void assertTakenBack(String requestId) {
		List<String> expected = List.of(requestId + " " + InteractionState.CANCELLED.name());
		assertEquals(expected, _first._resolved);
		assertEquals(expected, _second._resolved);
	}

	private void assertNothingExecuted() {
		assertEquals(List.of(), _first._executed.stream().filter(NoteTool.WRITE_NOTE::equals).toList());
		assertEquals("The model is not asked again.", 1, _requests.size());
	}

	/** Checks that nothing of the chat is held any more, and that its end was no problem for anybody. */
	private void assertLetGo() {
		assertNull("The chat is still in memory.", ConversationRuntimes.find(id(_chat)));
		assertNull("The chat still starts turns for its subagents.", _runtime.subagentWaker());
		assertEquals(List.of(), SubagentRegistries.ofConversation(id(_chat)));
		assertNoProblemLogged();
	}

	private void assertNoProblemLogged() {
		assertEquals(List.of(), _log.getLogEntries().stream().map(LogEntry::getMessage).toList());
	}

	/** A window that shows the chat. */
	private class Window implements ChatEventHandler {

		final BlockingQueue<String> _approvals = new LinkedBlockingQueue<>();

		final List<String> _resolved = new CopyOnWriteArrayList<>();

		final List<String> _executed = new CopyOnWriteArrayList<>();

		String nextApproval() throws InterruptedException {
			String result = _approvals.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			assertNotNull("No approval was asked.", result);
			return result;
		}

		@Override
		public boolean isActive() {
			return true;
		}

		@Override
		public Person getAccount() {
			return _anna;
		}

		@Override
		public void onEvent(AgentEvent event) {
			if (event instanceof AgentEvent.ApprovalRequired required) {
				_approvals.add(required.approvalRequestId());
			} else if (event instanceof AgentEvent.ToolCallStarted started) {
				_executed.add(started.toolName());
			}
		}

		@Override
		public void sendInteractionResolved(InteractionResolvedEvent event) {
			_resolved.add(event.getRequestId() + " " + event.getOutcome());
		}

		@Override
		public void sendMessageComplete(MessageCompleteEvent event) {
			// Not of interest here.
		}

		@Override
		public void sendProviderError(ProviderErrorEvent event) {
			// Not of interest here.
		}
	}

	/** The suite, with the service that runs the subagents. */
	public static Test suite() {
		return suite(TestDeletedChatOfRun.class, SubagentWorkers.Module.INSTANCE);
	}
}
