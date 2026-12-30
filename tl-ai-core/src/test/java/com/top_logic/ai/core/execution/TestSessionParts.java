/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.document.GeneratedDocuments;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.MemoryKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.TaskState;
import com.top_logic.ai.core.execution.AgentExecutionStore.WaitingMessage;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.ai.core.screenshots.model.TlAiScreenshotsFactory;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Tests the parts of a session and of a run: they are deleted with it, on whatever way it is deleted,
 * and what outlives a conversation stays.
 */
public class TestSessionParts extends BasicTestCase {

	/** The object of the test model a session is a part of. */
	private static final String CASE_TYPE = "test.objectedit:Case";

	private static final String CONVERSATION = "conversation";

	private static final String DELETE = "x -> $x.delete()";

	/** The types whose objects are parts of a session or of a run. */
	private static List<TLClass> partTypes() {
		return List.of(TlAiExecutionFactory.getAgentExecutionType(), TlAiExecutionFactory.getAgentTaskType(),
			TlAiExecutionFactory.getInteractionRequestType(), TlAiExecutionFactory.getTurnType(),
			TlAiExecutionFactory.getAgentFileType(), TlAiExecutionFactory.getGeneratedDocumentType(),
			TlAiScreenshotsFactory.getScreenshotType());
	}

	private static int _accounts;

	/** The parts of conversations other tests left behind. */
	private List<TLObject> _foreignParts;

	private AgentExecutionStore _store;

	private Person _owner;

	private AgentSession _session;

	private AgentExecution _run;

	private AgentExecution _subagentRun;

	private AgentExecution _waiting;

	private UserMemory _memory;

	private UsageRecord _usage;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
		HistoryUtils.updateSessionRevision();
		_foreignParts = storedParts();
		_owner = TestPerson.createPerson("session-parts-owner-" + (++_accounts));

		_session = _store.createSession(SessionKind.CHAT, _owner, "Parts");
		_run = _store.beginExecution(_session, "parts-run", "agent", "model", "provider", null);
		_subagentRun = _store.beginExecution(_session, "parts-subagent", "agent", "model", "provider", _run);
		// The store writes on its own thread: this thread sees the runs only after catching up.
		HistoryUtils.updateSessionRevision();
		for (AgentExecution run : List.of(_run, _subagentRun)) {
			String id = run.getRunId();
			_store.writeTurns(run, List.of(turn(id, 2), turn(id, 1)));
			_store.createInteraction(run, InteractionType.QUESTION, id + "-question", "A question", "Which one?", null);
		}
		_store.syncTasks(_session, List.of(task("1", 2), task("2", 1)), 2, _run);
		_waiting = _store.recordWaitingRun(_session, "agent",
			new WaitingMessage(_owner,
				List.of(BinaryDataFactory.createBinaryData("Hi".getBytes(StandardCharsets.UTF_8), "text/plain", "1.txt")),
				files -> turn("waiting", 3), WaitingMessage.KEEP_ALL, Set.of()));
		_memory = _store.createMemory(_owner, MemoryKind.FACT, "A fact", _run);
		HistoryUtils.updateSessionRevision();
		inTransaction(() -> {
			_session.addDocument(document());
			_session.addScreenshot(screenshot());
			return null;
		});
		HistoryUtils.updateSessionRevision();
		_usage = inTransaction(() -> {
			UsageRecord result = TlAiExecutionFactory.getInstance().createUsageRecord();
			result.setStartOfHour(_run.getStartedAt());
			result.setAccount(_owner);
			result.setSession(_session);
			result.setPurpose(UsagePurpose.answerClassifier());
			result.setInputTokens(1);
			result.setOutputTokens(1);
			result.setThinkingTokens(0);
			result.setCacheReadTokens(0);
			result.setCacheWriteTokens(0);
			result.setCost(0);
			return result;
		});
	}

	@Override
	protected void tearDown() throws Exception {
		HistoryUtils.updateSessionRevision();
		inTransaction(() -> {
			for (TLObject object : List.of(_session, _memory, _usage)) {
				if (object.tValid()) {
					object.tDelete();
				}
			}
			return null;
		});
		TestPerson.deletePersonAndUser(_owner);
		super.tearDown();
	}

	/** The parts are found from their whole, and each part knows it. */
	public void testNavigation() {
		assertEquals(Set.of(_run, _subagentRun, _waiting), Set.copyOf(_session.getExecutions()));
		assertEquals(List.of(_run, _subagentRun, _waiting), _store.executionsOf(_session));
		assertEquals(List.of("2", "1"), _store.tasksOf(_session).stream().map(AgentTask::getTaskId).toList());
		assertEquals(List.of(1, 2), _store.turnsOf(_run).stream().map(Turn::getTurnNumber).toList());
		assertEquals(1, _run.getInteractions().size());
		for (AgentExecution run : _session.getExecutions()) {
			assertEquals(_session, run.getSession());
			for (Turn turn : run.getTurns()) {
				assertEquals(run, turn.getExecution());
			}
			for (InteractionRequest request : run.getInteractions()) {
				assertEquals(run, request.getExecution());
				assertEquals(_session, request.getSession());
			}
		}
		for (AgentTask task : _session.getTasks()) {
			assertEquals(_session, task.getSession());
		}
	}

	/** The store finds what it looks up by an identifier, a state or an account, and nothing else. */
	public void testLookup() {
		AgentSession other = _store.createSession(SessionKind.BACKGROUND, null, "Other");
		AgentExecution otherRun = _store.beginExecution(other, "parts-other", "agent", null, null, null);
		InteractionRequest open =
			_store.createInteraction(otherRun, InteractionType.QUESTION, "parts-other-question", null, "Open?", null);
		HistoryUtils.updateSessionRevision();

		assertEquals(_subagentRun, _store.findExecutionByRunId("parts-subagent"));
		assertNull(_store.findExecutionByRunId("parts-unknown"));
		assertEquals(List.of(_session), _store.sessionsForOwner(_owner, SessionKind.CHAT));
		assertEquals(List.of(_session), _store.sessionsForOwner(_owner, null));
		assertEquals(List.of(), _store.sessionsForOwner(_owner, SessionKind.SCRIPT));
		assertEquals(List.of(_memory), _store.memoriesOf(_owner, 0));

		List<InteractionRequest> pending = _store.pendingInteractionsFor(_owner);
		assertTrue(pending.containsAll(_run.getInteractions()));
		assertTrue("Any account may answer a request without a responder.", pending.contains(open));

		_store.resolveInteraction("parts-run-question", InteractionState.RESOLVED, "This one");
		HistoryUtils.updateSessionRevision();
		assertEquals(pending.size() - 1, _store.pendingInteractionsFor(_owner).size());

		_store.deleteSession(other);
	}

	/** Deleted through the store. */
	public void testDeleteThroughTheStore() {
		assertDeletedWithSession(_store::deleteSession);
	}

	/** Deleted with TL-Script, as an application does it. */
	public void testDeleteWithScript() {
		assertDeletedWithSession(TestSessionParts::deleteWithScript);
	}

	/** Deleted with the application object the session is a part of. */
	public void testDeleteWithParentObject() {
		TLObject parent = inTransaction(() -> {
			TLClass type = (TLClass) TLModelUtil.findType(CASE_TYPE);
			TLObject result = ModelService.getInstance().getFactory().createObject(type);
			result.tUpdateByName(CONVERSATION, _session);
			return result;
		});
		assertDeletedWithSession(session -> deleteWithScript(parent));
	}

	/**
	 * Deleting a run deletes its questions and turns and the runs of its sub-agents, and leaves the rest
	 * of the conversation.
	 */
	public void testDeleteRun() {
		List<TLObject> parts = new ArrayList<>(List.of(_subagentRun));
		for (AgentExecution run : List.of(_run, _subagentRun)) {
			parts.addAll(run.getTurns());
			parts.addAll(run.getInteractions());
		}
		assertEquals(7, parts.size());

		deleteWithScript(_run);

		for (TLObject part : parts) {
			assertFalse(part.tValid());
		}
		assertTrue(_session.tValid());
		assertEquals(Set.of(_waiting), Set.copyOf(_session.getExecutions()));
		assertEquals(2, _session.getTasks().size());
		for (AgentTask task : _session.getTasks()) {
			assertNull(task.getLastTouchedByExecution());
		}
	}

	/** Deleting the run of a sub-agent leaves the run that started it. */
	public void testDeleteSubagentRun() {
		deleteWithScript(_subagentRun);

		assertTrue(_run.tValid());
		assertEquals(2, _run.getTurns().size());
		assertEquals(Set.of(_run, _waiting), Set.copyOf(_session.getExecutions()));
	}

	/** A part cannot be stored without its whole. */
	public void testPartWithoutWhole() {
		TlAiExecutionFactory factory = TlAiExecutionFactory.getInstance();
		assertNotStored("session", () -> {
			AgentExecution run = factory.createAgentExecution();
			run.setRunId("parts-without-session");
			run.setAgentName("agent");
			run.setStatus(ExecutionStatus.completeClassifier());
			run.setStartedAt(new Date());
			return run;
		}, run -> _session.addExecution((AgentExecution) run));
		assertNotStored("session", () -> {
			AgentTask task = factory.createAgentTask();
			task.setTaskId("7");
			return task;
		}, task -> _session.addTask((AgentTask) task));
		assertNotStored("execution", () -> {
			InteractionRequest request = factory.createInteractionRequest();
			request.setRequestId("parts-without-run");
			InteractionRequest template = _run.getInteractions().iterator().next();
			request.setType(template.getType());
			request.setState(template.getState());
			request.setCreatedAt(new Date());
			return request;
		}, request -> _run.addInteraction((InteractionRequest) request));
		assertNotStored("execution", () -> {
			Turn turn = factory.createTurn();
			turn.setTurnId("parts-without-run");
			return turn;
		}, turn -> _run.addTurn((Turn) turn));
	}

	/**
	 * Without its whole, storing the part fails because of the given column; with it, the part is stored.
	 */
	private static void assertNotStored(String column, Supplier<TLObject> part, Consumer<TLObject> addToWhole) {
		try {
			TLObject stored = inTransaction(part);
			fail("Stored without its whole: " + stored);
		} catch (KnowledgeBaseException ex) {
			Throwable cause = ex;
			while (cause.getCause() != null) {
				cause = cause.getCause();
			}
			String message = cause.getMessage();
			assertTrue(message, message.contains(SQLH.mangleDBName(column)));
		}
		HistoryUtils.updateSessionRevision();
		assertTrue(inTransaction(() -> {
			TLObject result = part.get();
			addToWhole.accept(result);
			return result;
		}).tValid());
		HistoryUtils.updateSessionRevision();
	}

	/** Cutting the conversation back removes a run together with the runs of its sub-agents. */
	public void testTruncate() {
		List<TLObject> parts = new ArrayList<>();
		for (AgentExecution run : _session.getExecutions()) {
			parts.add(run);
			parts.addAll(run.getTurns());
			parts.addAll(run.getInteractions());
		}

		assertEquals(3, _store.truncateConversation(_session, 0));
		HistoryUtils.updateSessionRevision();

		for (TLObject part : parts) {
			assertFalse(part.tValid());
		}
		assertEquals(Set.of(), Set.copyOf(_session.getExecutions()));
		assertEquals(2, _session.getTasks().size());
	}

	private void assertDeletedWithSession(Consumer<AgentSession> delete) {
		List<TLObject> parts = new ArrayList<>(_session.getExecutions());
		parts.addAll(_session.getTasks());
		parts.addAll(_session.getFiles());
		parts.addAll(_session.getDocuments());
		parts.addAll(_session.getScreenshots());
		for (AgentExecution run : _session.getExecutions()) {
			parts.addAll(run.getTurns());
			parts.addAll(run.getInteractions());
		}
		assertEquals("3 runs, 2 tasks, 1 file, 1 document, 1 screenshot, 5 turns, 2 questions.", 15, parts.size());
		assertEquals(Set.copyOf(parts), Set.copyOf(remaining()));
		assertTrue(_store.isWaiting(_waiting));

		delete.accept(_session);
		HistoryUtils.updateSessionRevision();

		assertFalse(_session.tValid());
		for (TLObject part : parts) {
			assertFalse(part.tValid());
		}
		assertEquals("Nothing of the conversation is left.", List.of(), remaining());

		assertTrue("A memory outlives the conversation.", _memory.tValid());
		assertNull(_memory.getSession());
		assertTrue("What was consumed stays recorded.", _usage.tValid());
		assertNull(_usage.getSession());
		assertEquals(_owner, _usage.getAccount());

		assertTrue("A run in progress is to stop.", _store.isCancelRequested(_run));
		assertFalse(_store.isWaiting(_waiting));
		assertTrue(_store.isCancelRequested(_waiting));
		_store.startWaitingRun(_waiting, "parts-late", "agent", null, null);
		assertNull("A waiting run of a deleted session is not recorded as started.",
			_store.findExecutionByRunId("parts-late"));
		assertEquals(List.of(), remaining());
	}

	/** The stored parts of the conversation of this test, whether they still belong to it or not. */
	private List<TLObject> remaining() {
		List<TLObject> result = new ArrayList<>(storedParts());
		result.removeAll(_foreignParts);
		return result;
	}

	/**
	 * A table of sessions, runs, tasks, requests or turns offers each of its columns with a label of its
	 * own: the parts and their number are two columns.
	 */
	public void testLabelsAreUnique() {
		List<TLClass> types = new ArrayList<>(partTypes());
		types.add(TlAiExecutionFactory.getAgentSessionType());
		for (Locale language : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			Resources resources = Resources.getInstance(language);
			for (TLClass type : types) {
				Map<String, String> partByLabel = new HashMap<>();
				for (TLStructuredTypePart part : type.getAllParts()) {
					if (DisplayAnnotations.isHidden(part)) {
						continue;
					}
					String label = resources.getString(TLModelI18N.getI18NKey(part));
					String other = partByLabel.put(label, part.getName());
					assertNull(type + ", " + language + ": '" + label + "' is the label of '" + other + "' and '"
						+ part.getName() + "'.", other);
				}
			}
		}
		assertEquals("Precondition: the labels are read.", "Runs", Resources.getInstance(Locale.ENGLISH)
			.getString(TLModelI18N.getI18NKey(TlAiExecutionFactory.getExecutionsAgentSessionAttr())));
	}

	/** All stored parts of any session or run. */
	private static List<TLObject> storedParts() {
		return partTypes().stream()
			.flatMap(type -> MetaElementUtil.getAllInstancesOf(type, TLObject.class).stream())
			.toList();
	}

	/** A text an agent wrote for the user. */
	private GeneratedDocument document() {
		GeneratedDocument result = TlAiExecutionFactory.getInstance().createGeneratedDocument();
		result.setTitle("Report");
		result.setKind(GeneratedDocuments.kind("markdown"));
		result.setSource("# Report");
		result.setCreatedAt(new Date());
		result.setOwner(_owner);
		return result;
	}

	/** A picture an agent took of a page. */
	private Screenshot screenshot() {
		Screenshot result = TlAiScreenshotsFactory.getInstance().createScreenshot();
		result.setId("parts-screenshot");
		result.setName("page.png");
		result.setImage(BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "image/png", "page.png"));
		result.setOwner(_owner);
		return result;
	}

	private static void deleteWithScript(TLObject object) {
		inTransaction(() -> TLScriptExecutor.compile(DELETE).execute(object));
		HistoryUtils.updateSessionRevision();
	}

	private static <T> T inTransaction(Supplier<T> change) {
		T result;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			result = change.get();
			tx.commit();
		}
		return result;
	}

	private static PersistedTurn turn(String prefix, int number) {
		return PersistedTurn.create().setId(prefix + "-turn-" + number).setTurnNumber(number);
	}

	private static TaskState task(String id, int ordinal) {
		return new TaskState(id, "Step " + id, null, null, TaskStore.STATUS_PENDING, null, List.of(), ordinal);
	}

	/** The suite, against a knowledge base with the model, the accounts and the store. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSessionParts.class),
				ModelService.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
