/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.messages.MessageFeedbackDto;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.history.RecordedChatRuns;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentTaskMirror;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.ai.core.tools.task.TaskStore.AgentTask;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.model.ModelService;

/**
 * What a chat holds besides its messages is the same after it is loaded anew: its approval mode,
 * the tools approved in it, its skills, its effort, the ratings of its answers, the tokens its runs
 * spent, and the agent's plan.
 *
 * <p>
 * A reload is a window that never held the chat - another window, or any window after a restart:
 * it reads the chat from the database alone.
 * </p>
 */
public class TestChatStateSurvivesReload extends BasicTestCase {

	private static final String SKILL_FIRST = "skill-first";

	private static final String SKILL_SECOND = "skill-second";

	private static final String TOOL = "object-edit.updateObject";

	/** Made once: no test here changes the account. */
	private static Person owner;

	private AgentSession _chat;

	private String _chatId;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("reload-owner");
		}
		_chat = (AgentSession) ChatHistoryService.createSession("Neu geladen", owner);
		HistoryUtils.updateSessionRevision();
		_chatId = _chat.tHandle().getObjectName().toExternalForm();
	}

	/**
	 * A new chat stores the approval mode it runs with from its creation on: {@link ApprovalMode#MANUAL}
	 * without a choice, the chosen mode otherwise, in the transaction that creates it.
	 */
	public void testANewChatStoresItsApprovalMode() {
		TLClassifier stored = _chat.getApprovalMode();
		assertNotNull("A new chat stores its approval mode.", stored);
		assertEquals(ApprovalMode.MANUAL.name(), stored.getName());

		long revision = lastRevision();
		ChatHistoryService.setApprovalMode(_chat, ApprovalMode.MANUAL);
		assertEquals("Setting the stored mode again writes nothing.", revision, lastRevision());

		revision = lastRevision();
		AgentSession chosen =
			(AgentSession) ChatHistoryService.createSession("Ohne Rückfrage", owner, ApprovalMode.AUTO_APPROVE);
		HistoryUtils.updateSessionRevision();
		assertEquals("The chosen mode is written with the chat.", revision + 1, lastRevision());
		assertEquals(ApprovalMode.AUTO_APPROVE.name(), chosen.getApprovalMode().getName());
	}

	/**
	 * Mode, approvals, skills, effort, ratings and the token total are what they were before the
	 * reload; the token total counts the chat's own runs, not those of its subagents.
	 */
	public void testTheSettingsSurviveAReload() throws Exception {
		AgentExecution first = recordRun(null, "Wie viele?", "Drei.", new TokenUsage(100, 10, 0, 0, 0));
		recordRun(null, "Und jetzt?", "Vier.", new TokenUsage(200, 20, 5, 50, 7));
		recordRun(first, "Zähle.", "Gezählt.", new TokenUsage(1000, 1000, 0, 0, 0));

		ChatSessionManager window = new ChatSessionManager();
		assertTrue(window.switchSession(_chatId, owner));
		ChatState chat = window.getActiveChatState();
		chat.addApprovedTool(TOOL);
		chat.addLoadedSkill(SKILL_FIRST);
		chat.addLoadedSkill(SKILL_SECOND);
		chat.setEffort("high");
		window.persistActiveSession();
		// What the switch does: the mode is written on its own.
		ChatHistoryService.setApprovalMode(_chat, ApprovalMode.AUTO_APPROVE);
		assertTrue(ChatHistoryService.rate(_chat, 1, ChatHistoryService.RATING_DOWN, "Falsch gezählt."));
		HistoryUtils.updateSessionRevision();

		long revision = lastRevision();
		window.persistActiveSession();
		assertEquals("Saving unchanged settings writes nothing.", revision, lastRevision());

		// Another life of the process: nothing of the chat is in memory.
		ConversationRuntimes.deleted(_chatId);
		ChatSessionManager reloaded = new ChatSessionManager();
		assertTrue(reloaded.switchSession(_chatId, owner));
		ChatState restored = reloaded.getActiveChatState();
		assertEquals(ApprovalMode.AUTO_APPROVE, restored.approvalMode());
		assertEquals(Set.of(TOOL), restored.approvedTools());
		assertEquals(List.of(SKILL_FIRST, SKILL_SECOND), new ArrayList<>(restored.loadedSkills()));
		assertEquals("high", restored.effort());
		assertEquals(new TokenUsage(300, 30, 5, 50, 7), restored.cumulativeUsage());

		List<MessageFeedbackDto> feedback = ChatHistoryService.feedback(_chat);
		assertEquals(1, feedback.size());
		assertEquals(1, feedback.get(0).getTurnIndex());
		assertEquals(ChatHistoryService.RATING_DOWN, feedback.get(0).getRating());
		assertEquals("Falsch gezählt.", feedback.get(0).getNote());
		assertFalse(feedback.get(0).getRecordedAt().isEmpty());

		// "Neu beantworten" of the second answer: its turn goes, with its rating and its tokens.
		ChatHistoryService.truncateConversation(_chat, 1);
		HistoryUtils.updateSessionRevision();
		assertEquals(new TokenUsage(100, 10, 0, 0, 0), ChatHistoryService.tokenUsage(_chat));
		assertTrue(ChatHistoryService.feedback(_chat).isEmpty());
	}

	/**
	 * Showing a chat writes nothing unless a subagent has finished since the owner last saw the
	 * chat; then only the time the news was seen is written.
	 */
	public void testOnlyNewsIsMarkedSeen() throws Exception {
		AgentExecution lead = recordRun(null, "Zähle im Hintergrund.", "Mache ich.", TokenUsage.EMPTY);
		ChatHistoryService.setApprovalMode(_chat, ApprovalMode.AUTO_APPROVE);
		HistoryUtils.updateSessionRevision();

		long revision = lastRevision();
		ChatHistoryService.markSeen(_chat);
		assertEquals("Nothing to see: nothing is written.", revision, lastRevision());

		recordRun(lead, "Zähle.", "Drei.", TokenUsage.EMPTY);
		Map<String, Object> before = valuesOf(_chat);
		revision = lastRevision();
		ChatHistoryService.markSeen(_chat);
		HistoryUtils.updateSessionRevision();
		assertEquals("The news is marked seen in one write.", revision + 1, lastRevision());
		Map<String, Object> after = valuesOf(_chat);
		assertNull(before.remove(AgentSession.NEWS_SEEN_ATTR));
		assertNotNull(after.remove(AgentSession.NEWS_SEEN_ATTR));
		assertEquals("Only the time the news was seen changed.", before, after);

		revision = lastRevision();
		ChatHistoryService.markSeen(_chat);
		ChatSessionManager window = new ChatSessionManager();
		assertTrue(window.switchSession(_chatId, owner));
		assertEquals("Seen news is no news: showing the chat again writes nothing.", revision, lastRevision());
	}

	/**
	 * The agent's plan is restored from its tasks: their active form, their owner, the completed
	 * ones, and which task waits for which. A task deleted before the reload leaves no dependency
	 * behind, and its ID is not handed out again.
	 */
	public void testThePlanSurvivesAReload() throws Exception {
		ChatSessionManager window = new ChatSessionManager();
		assertTrue(window.switchSession(_chatId, owner));
		TaskStore plan = window.getActiveTaskStore();
		try (AgentTaskMirror mirror = AgentTaskMirror.attach(plan, _chat, null)) {
			plan.createTask("Anmeldungen lesen", "Alle Anmeldungen lesen.", "Lese Anmeldungen");
			plan.createTask("Anmeldungen zählen", "Je Veranstaltung zählen.", "Zähle Anmeldungen");
			plan.createTask("Bericht schreiben", "Die Zahlen berichten.", "Schreibe den Bericht");
			plan.createTask("Daten holen", "Die Daten holen.", "Hole Daten");
			plan.createTask("Daten prüfen", "Die Daten prüfen.", "Prüfe Daten");
			plan.createTask("Verworfen", "Wird gelöscht.", "Verwerfe");
			plan.updateTask("1", TaskStore.STATUS_COMPLETED, null, null, null, null, null, null);
			plan.updateTask("2", TaskStore.STATUS_IN_PROGRESS, null, null, null, "Counter", List.of("3"), null);
			plan.updateTask("3", null, null, null, null, null, null, List.of("2"));
			plan.updateTask("5", null, null, null, null, null, null, List.of("4"));
			plan.updateTask("4", TaskStore.STATUS_DELETED, null, null, null, null, null, null);
			// The newest task goes: the next one must still not get its ID.
			plan.updateTask("6", TaskStore.STATUS_DELETED, null, null, null, null, null, null);
		}
		HistoryUtils.updateSessionRevision();

		// Another life of the process: nothing of the chat is in memory.
		ConversationRuntimes.deleted(_chatId);
		ChatSessionManager reloaded = new ChatSessionManager();
		assertTrue(reloaded.switchSession(_chatId, owner));
		TaskStore restored = reloaded.getActiveTaskStore();
		assertEquals(List.of("1", "2", "3", "5"), idsOf(restored.getAllTasks()));

		AgentTask read = restored.getTask("1");
		assertEquals("Anmeldungen lesen", read.getSubject());
		assertEquals("Alle Anmeldungen lesen.", read.getDescription());
		assertEquals("Lese Anmeldungen", read.getActiveForm());
		assertEquals(TaskStore.STATUS_COMPLETED, read.getStatus());
		assertNull(read.getOwner());

		AgentTask count = restored.getTask("2");
		assertEquals(TaskStore.STATUS_IN_PROGRESS, count.getStatus());
		assertEquals("Counter", count.getOwner());
		assertEquals("Zähle Anmeldungen", count.getActiveForm());
		assertEquals(Set.of("3"), count.getBlocks());
		assertEquals(Set.of("2"), restored.getTask("3").getBlockedBy());
		assertEquals(TaskStore.STATUS_PENDING, restored.getTask("3").getStatus());

		AgentTask check = restored.getTask("5");
		assertTrue("The deleted task 4 blocks nothing any more.", check.getBlockedBy().isEmpty());

		assertEquals("No ID of a task the plan ever had is handed out again.", "7",
			restored.createTask("Neu", "Neue Aufgabe.", "Arbeite").getId());
	}

	private AgentExecution recordRun(AgentExecution parent, String question, String answer, TokenUsage usage) {
		return RecordedChatRuns.recordAnswer(_chat, parent, question, answer, usage);
	}

	/** Every stored attribute value of the given session, by attribute name. */
	private static Map<String, Object> valuesOf(AgentSession session) {
		Map<String, Object> values = new HashMap<>();
		for (TLStructuredTypePart part : session.tType().getAllParts()) {
			if (part.isDerived()) {
				continue;
			}
			values.put(part.getName(), session.tValue(part));
		}
		return values;
	}

	private static List<String> idsOf(List<AgentTask> tasks) {
		List<String> ids = new ArrayList<>();
		for (AgentTask task : tasks) {
			ids.add(task.getId());
		}
		return ids;
	}

	private static long lastRevision() {
		return PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
	}

	/** Creates the test suite: KB + PersonManager (for a real owner) around the store. */
	public static Test suite() {
		Test test = new TestSuite(TestChatStateSurvivesReload.class);
		test = ServiceTestSetup.createSetup(test,
			ModelService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE,
			ConversationRuntimes.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}
}
