/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.DtoMapper;
import com.top_logic.ai.chat.api.RunStateFrame;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.NewInteraction;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.model.ModelService;

/**
 * That a question the agent asked keeps its shape when a reloaded page rebuilds its card (issue
 * #466).
 *
 * <p>
 * A reload leaves the run parked on the question but the window that drew the card gone, and the
 * stream re-emits a pending question only into the window whose run it is. What the new window has
 * is the {@code run_state} frame ({@link RunStateFrame}). A card rebuilt without the shape would turn
 * a multi-select question into a radio group - the user would answer a different question from the
 * one the agent asked.
 * </p>
 *
 * <p>
 * The stored {@code InteractionRequest} holds the whole shape - the options and whether the choice
 * takes several answers - so the card is drawn from the row alone, also when the run waits on
 * another node (#30609). A question whose run ended is no longer pending and is not offered.
 * </p>
 *
 * <p>
 * The frame is built directly, as the chat's stream builds it when it is attached, and the run is
 * set up the way {@code ChatProcessor} sets one up: starting a real agent would need a provider, a
 * model and a tool catalog to ask about something the frame decides on its own.
 * </p>
 */
public class TestChatQuestionRecovery extends BasicTestCase {

	private static Person mia;

	private static TLObject miasChat;

	private static AgentExecution execution;

	/** The window the page was reloaded into, showing Mia's chat, with no run of its own. */
	private TaskProgressTracker _reloaded;

	/** The run's interaction store, holding the question the agent thread is parked on. */
	private UserInteractionStore _store;

	/** The run of the window that asked, as {@code ChatProcessor} would have left it. */
	private AIProcessingState _run;

	/** The run's task id, the key it is registered under. */
	private String _taskId;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (mia == null) {
			mia = TestPerson.createPerson("mia-who-is-asked");
			miasChat = ChatHistoryService.createSession("Mias Chat", mia);
			execution = AgentExecutionStore.getInstance().beginExecution((AgentSession) miasChat,
				"run-" + UUID.randomUUID(), "orchestrator", "test-model", null, null);
			// Created on the store's writer thread: this thread would otherwise not see the chat
			// until something else moved its revision on.
			HistoryUtils.updateSessionRevision();
		}

		_store = new UserInteractionStore();
		_run = new AIProcessingState();
		_taskId = UUID.randomUUID().toString();
		_run.setCurrentTaskId(_taskId);
		_run.setSessionId(chatId());
		_run.setUserInteractionStore(_store);

		TaskProgressTracker windowThatAsked = new TaskProgressTracker();
		windowThatAsked.addProcessingState(_taskId, _run);
		PendingInteractionRegistry.register(_taskId, mia, windowThatAsked, _run);

		// The page has been reloaded: the frame is built for a new window with no run of its own,
		// which has opened the chat.
		_reloaded = new TaskProgressTracker();
		assertTrue(_reloaded.getSessionManager().switchSession(chatId(), mia));
	}

	@Override
	protected void tearDown() throws Exception {
		PendingInteractionRegistry.unregister(_taskId);
		super.tearDown();
	}

	/**
	 * A multi-select question is offered as multi-select.
	 *
	 * <p>
	 * The bug of #466: {@code multiSelect} reached no persisted field, so the feed said nothing
	 * about it and the rebuilt card fell back to a single choice.
	 * </p>
	 */
	public void testAMultiSelectQuestionKeepsItsShape() throws Exception {
		ask("choice", "[\"Rechnung 1\", \"Rechnung 2\"]", true);

		String body = interactions();

		assertTrue("The question must be offered at all: " + body, body.contains("\"type\":\"choice\""));
		assertTrue("The card must offer the several answers the agent asked for: " + body,
			body.contains("\"multiSelect\":true"));
	}

	/** A single-select question stays single-select; the shape is read, not assumed. */
	public void testASingleSelectQuestionStaysSingle() throws Exception {
		ask("choice", "[\"Ja\", \"Nein\"]", false);

		String body = interactions();

		assertTrue("A question that takes one answer must not become a checkbox group: " + body,
			body.contains("\"multiSelect\":false"));
	}

	/**
	 * The options are handed over parsed, so that the card offers the same choices however it was
	 * drawn.
	 *
	 * <p>
	 * The model may write them as bare strings or as objects; which of the two it chose is not
	 * something a client should have to know, so the same parser the live frame uses runs here.
	 * </p>
	 */
	public void testTheOptionsAreOfferedAsTheAgentWroteThem() throws Exception {
		ask("choice", "[{\"label\":\"Sofort\",\"description\":\"Heute noch\"},\"Morgen\"]", false);

		String body = interactions();

		assertTrue("The first option must keep its label and its description: " + body,
			body.contains("\"label\":\"Sofort\"") && body.contains("\"description\":\"Heute noch\""));
		assertTrue("A bare string is an option too: " + body, body.contains("\"label\":\"Morgen\""));
	}

	/** A free-text question needs no options, and is offered without any. */
	public void testAFreeTextQuestionIsOfferedWithoutOptions() throws Exception {
		ask("text", null, false);

		String body = interactions();

		assertTrue("The question must be offered: " + body, body.contains("\"type\":\"question\""));
		assertTrue("Nothing to choose from: " + body, body.contains("\"options\":[]"));
	}

	/**
	 * A question whose run ended is not offered: the end of the run cancelled its stored request, and
	 * an answer would reach nothing.
	 */
	public void testAQuestionWhoseRunEndedIsNotOffered() throws Exception {
		String requestId = ask("choice", "[\"Ja\", \"Nein\"]", true);
		runEnded();
		AgentExecutionStore.getInstance().resolveInteraction(requestId, InteractionState.CANCELLED, null);

		String body = interactions();

		assertFalse("A card that leads nowhere must not be rebuilt: " + body,
			body.contains(requestId));
	}

	/**
	 * A question whose run waits on another node is offered with its shape: no run of this node holds
	 * it, so the card is drawn from the stored request alone.
	 */
	public void testAQuestionOfARunOnAnotherNodeKeepsItsShape() throws Exception {
		String requestId = UUID.randomUUID().toString();
		AgentExecutionStore.getInstance().createInteraction(execution, new NewInteraction(InteractionType.CHOICE,
			requestId, "Auswahl", "Was soll ich verschicken?", "[\"Rechnung 1\", \"Rechnung 2\"]", null, false, null,
			null));
		HistoryUtils.updateSessionRevision();
		ThreadContext.inSystemContext(TestChatQuestionRecovery.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				storedRow(requestId).tUpdateByName("multiSelect", Boolean.TRUE);
				tx.commit();
			}
		});

		String body = interactions();

		assertTrue("The question must be offered: " + body, body.contains(requestId));
		assertTrue("The card must offer the several answers the agent asked for: " + body,
			body.contains("\"multiSelect\":true"));
		assertTrue("The card must offer the options: " + body, body.contains("\"label\":\"Rechnung 2\""));
	}

	/** The stored request with the given id, read at the current state of the database. */
	private static InteractionRequest storedRow(String requestId) {
		HistoryUtils.updateSessionRevision();
		for (TLObject obj : MetaElementUtil.getAllInstancesOf(
				TlAiExecutionFactory.getInteractionRequestType(), TLObject.class)) {
			InteractionRequest row = (InteractionRequest) obj;
			if (requestId.equals(row.getRequestId())) {
				return row;
			}
		}
		throw new AssertionError("No stored request " + requestId + ".");
	}

	/**
	 * Asks the question: the live request the run parks on, and the row the reloaded page reads.
	 *
	 * @param type
	 *        {@code "text"} or {@code "choice"}, as {@code askUser} takes it.
	 * @param options
	 *        The options JSON the model wrote, or <code>null</code> for a free-text question.
	 * @param multiSelect
	 *        Whether the choice takes more than one answer.
	 * @return The correlation id both halves are keyed by.
	 */
	private String ask(String type, String options, boolean multiSelect) {
		String requestId = UUID.randomUUID().toString();
		AgentExecutionStore.getInstance().createInteraction(execution, new NewInteraction(
			"choice".equals(type) ? InteractionType.CHOICE : InteractionType.QUESTION,
			requestId, "Auswahl", "Was soll ich verschicken?", options, null, multiSelect, null, null));
		_store.createRequest(requestId, "Was soll ich verschicken?", "Auswahl", type, options, multiSelect);
		return requestId;
	}

	/** Tears the run down the way {@code ChatProcessor} tears a finished one down. */
	private void runEnded() {
		PendingInteractionRegistry.unregister(_taskId);
		_run.setUserInteractionStore(null);
	}

	/**
	 * The {@code run_state} frame the reloaded window sends Mia, as JSON.
	 *
	 * <p>
	 * The rows were written on the store's writer thread; a command that builds the frame sees them,
	 * since it runs on the current state of the knowledge base, and so does this thread once it has
	 * caught up.
	 * </p>
	 */
	private String interactions() {
		HistoryUtils.updateSessionRevision();
		return DtoMapper.toJson(RunStateFrame.of(_reloaded, mia));
	}

	private static String chatId() {
		return miasChat.tHandle().getObjectName().toExternalForm();
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatQuestionRecovery.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE));
	}
}
