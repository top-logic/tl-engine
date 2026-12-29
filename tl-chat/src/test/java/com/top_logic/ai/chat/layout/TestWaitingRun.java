/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.history.ChatScriptFunctions;
import com.top_logic.ai.chat.view.AbstractChatFilesTest;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.RunCosts;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClassifier;

/**
 * A message is on record with its files from the moment it is sent, also while its run waits for a
 * worker, and the run that starts, is stopped or is lost with the process continues that record.
 */
public class TestWaitingRun extends AbstractChatFilesTest {

	private static final String BACKEND = "test-backend";

	/** The messages the backend received. */
	private final List<String> _backendMessages = new ArrayList<>();

	/** The message is recorded while it waits; its run makes one turn and one execution of it. */
	public void testRunContinuesTheRecord() throws Exception {
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			String turn = recordedTurn();
			Date sent = waiting.getStartedAt();
			assertEquals(ChatScriptFunctions.QUEUED, ChatScriptFunctions.activity(_chat));

			worker.release();
			awaitIdle();

			assertEquals(waiting, onlyRun(ExecutionStatus.completeClassifier()));
			assertEquals(turn, recordedTurn());
			assertEquals(AGENT, waiting.getAgentName());
			assertNotNull(waiting.getModel());
			assertTrue(waiting.getStartedAt().after(sent));
			assertNull(ChatScriptFunctions.activity(_chat));
		}
		assertEquals(1, _requests.size());
		assertEquals(List.of("1.csv"), stored());
	}

	/** The process ends while the message waits: message and file are there, and can be answered again. */
	public void testRestart() throws Exception {
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			List<String> files = storedIds();
			ConversationRuntime lost = runtime();

			// Whatever the previous process left is closed when the store starts.
			ModuleUtil.INSTANCE.restart(AgentExecutionStore.Module.INSTANCE);
			HistoryUtils.updateSessionRevision();

			assertEquals(waiting, onlyRun(ExecutionStatus.errorClassifier()));
			assertEquals(1, turns().size());
			assertEquals(files, filesOf(0).stream().map(Part.FilePart::fileId).toList());
			assertEquals(files, storedIds());
			assertEquals(Part.SystemEventType.INTERRUPTED, systemEvent(turns().get(0)));

			// The run of the previous process, which is still there in a test, finds its record closed.
			worker.release();
			awaitIdle(lost);
		}
		assertEquals(0, _requests.size());

		run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(1, _requests.size());
		onlyRun(ExecutionStatus.completeClassifier());
		assertEquals(1, turns().size());
		assertEquals(List.of("1.csv"), stored());
	}

	/** An edited message takes the place of the original on record before its run starts. */
	public void testRestartAfterEdit() throws Exception {
		send("Original");
		try (BusyWorker worker = new BusyWorker()) {
			assertStatus(ChatControl.STATUS_PROCESSING, command(ChatControl.CMD_EDIT_SEND, Map.of(
				ChatControl.ARG_TEXT, "Edited", ChatControl.ARG_FROM_TURN, Integer.valueOf(0),
				ChatControl.ARG_KEEP_FILES, List.of())));
			ConversationRuntime lost = runtime();
			ModuleUtil.INSTANCE.restart(AgentExecutionStore.Module.INSTANCE);
			HistoryUtils.updateSessionRevision();

			assertEquals(1, turns().size());
			assertEquals("Edited", ((Part.TextPart) turns().get(0).userParts().get(0)).text());
			assertTrue(turns().get(0).edited());
			onlyRun(ExecutionStatus.errorClassifier());
			worker.release();
			awaitIdle(lost);
		}
	}

	/**
	 * The windows of the chat are told the message with its files while it waits, also if its run never
	 * starts, and a window that opens the chat now reads both.
	 */
	public void testOtherWindowsGetTheWaitingMessage() throws Exception {
		List<ChatEventHandler.AnsweredTurn> sent = new CopyOnWriteArrayList<>();
		ChatEventHandler window = new ChatEventHandler() {
			@Override
			public boolean isActive() {
				return true;
			}

			@Override
			public void onEvent(AgentEvent event) {
				// Not of interest here.
			}

			@Override
			public void sendMessageSent(AnsweredTurn message) {
				sent.add(message);
			}

			@Override
			public void sendMessageComplete(MessageCompleteEvent event) {
				// Not of interest here.
			}

			@Override
			public void sendProviderError(ProviderErrorEvent event) {
				// Not of interest here.
			}
		};
		Observers.register(runtime(), window);
		try (BusyWorker worker = new BusyWorker()) {
			sendWaiting();

			assertEquals(List.of(new ChatEventHandler.AnsweredTurn(recordedTurn(), "Look", 1, false, true, filesOf(0))),
				sent);
			assertEquals(storedIds(), sent.get(0).files().stream().map(Part.FilePart::fileId).toList());
			assertNotNull(_driver.data(_conversation,
				ChatControl.DATA_FILE + ChatControl.DATA_KEY_SEPARATOR + storedIds().get(0)));

			command(ChatControl.CMD_CANCEL, Map.of());
			worker.release();
			awaitIdle();
		} finally {
			Observers.unregister(window);
		}
		assertEquals(1, sent.size());
	}

	/**
	 * Stopped with the stop button while it waits: one cancelled run at once, while the other run goes
	 * on, and the model is not asked.
	 */
	public void testStop() throws Exception {
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			command(ChatControl.CMD_CANCEL, Map.of());
			awaitIdle();
			worker.assertBusy();
			assertStopped(waiting);
		}
		assertEquals(0, _requests.size());

		send("Next");
		assertEquals("The model knows the stopped message, too.", 2, lastRequest().size());
	}

	/** The same for a stop from elsewhere, which sets the cancel marker. */
	public void testStopByTheMarker() throws Exception {
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			assertTrue(AgentExecutionStore.getInstance().requestCancel(waiting));
			awaitIdle();
			worker.assertBusy();
			assertStopped(waiting);
		}
		assertEquals(0, _requests.size());
	}

	/** A backend continues the record of the message like the application's own agent. */
	public void testBackend() throws Exception {
		installBackend();
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			assertEquals(BACKEND, waiting.getAgentName());
			worker.release();
			awaitIdle();
			assertEquals(waiting, onlyRun(ExecutionStatus.completeClassifier()));
			recordedTurn();
		}
		assertEquals(List.of("Look"), _backendMessages);
	}

	/** A message stopped while it waits does not reach the backend. */
	public void testStopBeforeTheBackend() throws Exception {
		installBackend();
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			command(ChatControl.CMD_CANCEL, Map.of());
			awaitIdle();
			worker.assertBusy();
			assertStopped(waiting);
		}
		assertEquals(List.of(), _backendMessages);
	}

	/** Deleting the chat stops its waiting run, and nothing of the message is left. */
	public void testDelete() throws Exception {
		int files = allFiles();
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			Turn turn = turns().get(0);
			AgentFile file = _chat.getFiles().get(0);
			ConversationRuntime runtime = runtime();

			ChatHistoryService.deleteSession(_chat);
			awaitIdle(runtime);
			worker.assertBusy();
			HistoryUtils.updateSessionRevision();

			assertFalse(_chat.tValid());
			assertFalse(waiting.tValid());
			assertFalse(file.tValid());
			assertTrue("Nothing was answered.",
				turn.assistantParts().stream().allMatch(part -> part instanceof Part.SystemPart));
		}
		assertEquals(files, allFiles());
		assertEquals(0, _requests.size());
	}

	/** The same for a chat deleted past the store, e.g. with TL-Script: the run finds its record gone. */
	public void testDeletePastTheStore() throws Exception {
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			AgentFile file = _chat.getFiles().get(0);
			ConversationRuntime runtime = runtime();

			HistoryUtils.updateSessionRevision();
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				_chat.tDelete();
				tx.commit();
			}
			awaitIdle(runtime);
			worker.assertBusy();
			HistoryUtils.updateSessionRevision();

			assertFalse(waiting.tValid());
			assertFalse(file.tValid());
		}
		assertEquals("Nothing starts once the worker is free.", 0, _requests.size());
	}

	/**
	 * The chat threads are shut down while the message waits: its run does not start any more, and is
	 * closed as interrupted at once.
	 */
	public void testShutdownOfTheThreads() throws Exception {
		try (BusyWorker worker = new BusyWorker()) {
			AgentExecution waiting = sendWaiting();
			// The other run ends only after the waiting one.
			runtime().run().onEnded(worker::release);
			ModuleUtil.INSTANCE.restart(ChatThreads.Module.INSTANCE);

			assertFalse(runtime().isBusy());
			assertEquals(waiting, onlyRun(ExecutionStatus.errorClassifier()));
			assertEquals(Part.SystemEventType.INTERRUPTED, systemEvent(turns().get(0)));
			reload();
			assertEquals(Part.SystemEventType.INTERRUPTED, systemEvent(turns().get(0)));
			assertEquals(List.of("1.csv"), stored());
		}
		assertEquals(0, _requests.size());

		send("Next");
		assertEquals(1, _requests.size());
	}

	/** Sends a message with a file whose run waits, and checks what is on record. */
	private AgentExecution sendWaiting() {
		attachCsv("1.csv");
		assertStatus(ChatControl.STATUS_PROCESSING,
			command(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, "Look")));

		assertEquals(List.of("1.csv"), stored());
		AgentExecution result = onlyRun(ExecutionStatus.waitingClassifier());
		assertNull(result.getEndedAt());
		recordedTurn();
		assertTrue(runtime().isBusy());
		return result;
	}

	/** The identifier of the only recorded turn, which is the one the chat shows. */
	private String recordedTurn() {
		List<String> recorded = AgentExecutionStore.getInstance().conversationTurns(_chat).stream()
			.map(com.top_logic.ai.core.execution.model.Turn::getTurnId).toList();
		assertEquals(turns().stream().map(Turn::id).toList(), recorded);
		assertEquals(1, recorded.size());
		return recorded.get(0);
	}

	/** The only run of the chat, which has the given status. */
	private AgentExecution onlyRun(TLClassifier status) {
		HistoryUtils.updateSessionRevision();
		List<AgentExecution> runs = AgentExecutionStore.getInstance().executionsOf(_chat);
		assertEquals(1, runs.size());
		assertEquals(status, runs.get(0).getStatus());
		return runs.get(0);
	}

	private void assertStopped(AgentExecution waiting) {
		assertEquals(waiting, onlyRun(ExecutionStatus.cancelledClassifier()));
		assertEquals(StopReason.ABORTED.name(), waiting.getStopReason());
		recordedTurn();
		assertEquals(Part.SystemEventType.CANCELLED, systemEvent(turns().get(0)));
		reload();
		assertEquals(Part.SystemEventType.CANCELLED, systemEvent(turns().get(0)));
		assertEquals(List.of("1.csv"), stored());
	}

	/** What the only part of the answer of the given turn says. */
	private static Part.SystemEventType systemEvent(Turn turn) {
		assertEquals(1, turn.assistantParts().size());
		return ((Part.SystemPart) turn.assistantParts().get(0)).eventType();
	}

	private void installBackend() {
		ConversationBackend backend = new ConversationBackend() {
			@Override
			public String agentName() {
				return BACKEND;
			}

			@Override
			public BackendFeatures features() {
				return BackendFeatures.INTERNAL;
			}

			@Override
			public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
				_backendMessages.add(turn.text());
				sink.onEvent(new AgentEvent.RunStarted("backend-run", 0, Instant.now(), null));
				sink.onEvent(new AgentEvent.RunCompleted("backend-run", 1, Instant.now(), StopReason.COMPLETE,
					TokenUsage.EMPTY, RunCosts.zero()));
				return "Done";
			}
		};
		ScriptedBackend.install(subject -> backend);
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return suite(TestWaitingRun.class);
	}
}
