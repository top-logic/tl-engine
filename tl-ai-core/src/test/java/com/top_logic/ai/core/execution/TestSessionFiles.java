/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.WaitingMessage;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.message.AttachmentNames;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.session.AttachedFiles;
import com.top_logic.ai.core.session.ConversationFiles;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogReplay;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.persistency.attribute.macro.MacroEvaluation;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@link AgentSession#getFiles() files} of a session: who reads them, and that they are
 * deleted with their message and with the session.
 */
public class TestSessionFiles extends BasicTestCase {

	private static final byte[] PDF = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);

	private AgentExecutionStore _store;

	private Person _owner;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
		_owner = TestPerson.createPerson("session-files-owner");
	}

	@Override
	protected void tearDown() throws Exception {
		HistoryUtils.updateSessionRevision();
		TestPerson.deletePersonAndUser(_owner);
		super.tearDown();
	}

	/**
	 * Cutting the conversation back deletes the files of the removed messages, in a run that keeps a
	 * turn as well as in one that is removed, and no others.
	 */
	public void testTruncateDeletesFilesOfRemovedMessages() {
		AgentSession session = session();
		AgentFile first = file(session, "1.pdf");
		AgentFile second = file(session, "2.pdf");
		AgentFile third = file(session, "3.pdf");
		AgentFile unsent = file(session, "4.pdf");
		run(session, "truncate-1", turn(1, first), turn(2, second));
		run(session, "truncate-2", turn(3, third));

		assertEquals(2, _store.truncateConversation(session, 1));
		HistoryUtils.updateSessionRevision();

		assertFalse(second.tValid());
		assertFalse(third.tValid());
		assertEquals(List.of(first, unsent), session.getFiles());
	}

	/** A file the caller takes over into another message stays, the others of its message go. */
	public void testTruncateKeepsTakenOverFiles() {
		AgentSession session = session();
		AgentFile kept = file(session, "kept.pdf");
		AgentFile removed = file(session, "removed.pdf");
		run(session, "keep-1", turn(1, kept, removed));

		assertEquals(1, _store.truncateConversation(session, 0, Set.of(id(kept))));
		HistoryUtils.updateSessionRevision();

		assertTrue(kept.tValid());
		assertFalse(removed.tValid());
		assertEquals(List.of(kept), session.getFiles());
		assertTrue(_store.conversationTurns(session).isEmpty());
	}

	/** A file that a remaining message has as well is not deleted with a later one. */
	public void testTruncateKeepsFilesStillInUse() {
		AgentSession session = session();
		AgentFile shared = file(session, "shared.pdf");
		run(session, "shared-1", turn(1, shared), turn(2, shared));

		_store.truncateConversation(session, 1);
		HistoryUtils.updateSessionRevision();

		assertTrue(shared.tValid());
	}

	/** An identifier of another session's file in a removed message deletes nothing there. */
	public void testTruncateLeavesFilesOfOtherSessions() {
		AgentSession other = session();
		AgentFile foreign = file(other, "foreign.pdf");
		AgentSession session = session();
		run(session, "foreign-1", turn(1, foreign));

		_store.truncateConversation(session, 0);
		HistoryUtils.updateSessionRevision();

		assertTrue(foreign.tValid());
		assertEquals(List.of(foreign), other.getFiles());
	}

	/** A turn that a run no longer has when it writes its turns takes its files with it. */
	public void testRewrittenRunDeletesFilesOfDroppedTurns() {
		AgentSession session = session();
		AgentFile first = file(session, "1.pdf");
		AgentFile second = file(session, "2.pdf");
		PersistedTurn kept = turn(1, first);
		AgentExecution run = run(session, "rewrite-1", kept, turn(2, second));

		_store.writeTurns(run, List.of(kept));
		HistoryUtils.updateSessionRevision();

		assertTrue(first.tValid());
		assertFalse(second.tValid());
	}

	/** Deleting the session deletes all its files, also one no message has, and none of another session. */
	public void testDeleteSessionDeletesFiles() {
		AgentSession other = session();
		AgentFile foreign = file(other, "foreign.pdf");
		AgentSession session = session();
		AgentFile sent = file(session, "sent.pdf");
		AgentFile unsent = file(session, "unsent.pdf");
		run(session, "delete-1", turn(1, sent));

		_store.deleteSession(session);
		HistoryUtils.updateSessionRevision();

		assertFalse(session.tValid());
		assertFalse(sent.tValid());
		assertFalse(unsent.tValid());
		assertTrue(foreign.tValid());
	}

	/**
	 * The files are parts of the session: deleting the session object alone, as a tool that edits
	 * objects does, deletes them, too.
	 */
	public void testFilesAreParts() {
		AgentSession session = session();
		AgentFile file = file(session, "part.pdf");

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			session.tDelete();
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();

		assertFalse(file.tValid());
	}

	/** The files of a session deliver exactly the files of that session, as long as they exist. */
	public void testOnlyFilesOfTheSessionAreRead() throws IOException {
		AgentSession session = session();
		AgentFile file = file(session, "own.pdf");
		AgentFile expired = file(session, "expired.pdf");
		AgentFile foreign = file(session(), "foreign.pdf");
		AgentFile free = file(null, "free.pdf");
		commit(() -> expired.setExpiresAt(new Date(System.currentTimeMillis() - 1000)));
		ConversationFiles files = AgentExecutionStore.filesOf(session);

		assertTrue(Arrays.equals(PDF, StreamUtilities.readStreamContents(files.file(id(file)))));
		assertNull("An expired file counts as deleted.", files.file(id(expired)));
		assertNull("A file of another session.", files.file(id(foreign)));
		assertNull("A file of no session.", files.file(id(free)));
		assertNull("Another object.", files.file("AgentSession:1"));
		assertNull("No identifier.", files.file(""));

		String deletedId = id(file);
		commit(file::tDelete);
		assertNull(files.file(deletedId));
	}

	/**
	 * The conversation read back from the database gives the model the file; that of another session
	 * named in the log stays unread.
	 */
	public void testReplayFromTheDatabase() {
		AgentSession session = session();
		AgentFile own = file(session, "own.pdf");
		AgentFile foreign = file(session(), "foreign.pdf");
		AgentExecution run = run(session, "replay-1", turn(1, own, foreign));

		ConversationLog log = ConversationLogSerializer.fromDtos(_store.readTurns(run));
		log.setFiles(AgentExecutionStore.filesOf(session));
		Conversation conversation = new Conversation();
		ConversationLogReplay.appendHistory(log, conversation);

		List<ContentPart> content = ((UserMessage) conversation.messages().get(0)).content();
		assertEquals(3, content.size());
		PdfContent pdf = (PdfContent) content.get(1);
		assertEquals("own.pdf", pdf.name());
		assertEquals(id(own), pdf.fileId());
		assertEquals(new TextContent(AttachmentNames.unavailable("foreign.pdf", id(foreign))), content.get(2));
	}

	/** The run that records a conversation gives its log the files of the session. */
	public void testRecordedRunKnowsTheFiles() {
		AgentSession session = session();
		AgentFile file = file(session, "own.pdf");
		ConversationLog log = new ConversationLog();
		assertNull(log.files().file(id(file)));

		RunRecording.open("agent", session, null, null, log, null);

		assertNotNull(log.files().file(id(file)));
	}

	/** The transcript shows name, type, size and identifier of a file, the name as text. */
	public void testTranscriptShowsFiles() {
		AgentSession session = session();
		AgentFile file = file(session, "<img src=x onerror=alert(1)>.pdf");
		AgentExecution run = run(session, "transcript-1", turn(1, file));

		SearchExpression macro = (SearchExpression) run.tValueByName(AgentExecution.TRANSCRIPT_HTML_ATTR);
		String html = MacroEvaluation.toHtml(run, macro);

		assertFalse(html, html.contains("errorFragmentContainer"));
		assertFalse(html, html.contains("<img"));
		assertTrue(html, html.contains("&lt;img src=x onerror=alert(1)"));
		assertTrue(html, html.contains("application/pdf") && html.contains(id(file)));
	}

	/**
	 * A message is recorded in one piece with its files and its waiting run: when a file cannot be
	 * stored, nothing is recorded, and what the message replaces stays.
	 */
	public void testRecordWaitingRun() {
		AgentSession session = session();
		AgentFile replaced = file(session, "replaced.pdf");
		AgentFile kept = file(session, "kept.pdf");
		run(session, "waiting-1", turn(1), turn(2, replaced, kept));
		BinaryData valid = BinaryDataFactory.createBinaryData(PDF, "application/pdf", "1.pdf");

		try {
			record(session, 1, Set.of(id(kept)), valid,
				BinaryDataFactory.createBinaryData(PDF, "application/pdf", "x".repeat(5000)));
			fail("The name is too long.");
		} catch (RuntimeException ex) {
			// Expected.
		}
		HistoryUtils.updateSessionRevision();
		assertEquals(List.of(replaced, kept), session.getFiles());
		assertEquals(2, _store.conversationTurns(session).size());
		assertEquals(1, _store.executionsOf(session).size());

		AgentExecution run = record(session, 1, Set.of(id(kept)), valid,
			BinaryDataFactory.createBinaryData(new byte[] { 1, 2 }, "text/csv", "2.csv"));
		HistoryUtils.updateSessionRevision();

		assertEquals(List.of("kept.pdf", "1.pdf", "2.csv"),
			session.getFiles().stream().map(AgentFile::getName).toList());
		AgentFile stored = session.getFiles().get(1);
		assertEquals(_owner, stored.getOwner());
		assertNull(stored.getExpiresAt());
		assertEquals(2, _store.conversationTurns(session).size());
		assertEquals(session.getFiles().subList(1, 3).stream().map(TestSessionFiles::id).toList(),
			ConversationLogSerializer.fileIds(_store.readTurns(run).get(0)).stream().toList());

		assertEquals(ExecutionStatus.waitingClassifier(), run.getStatus());
		assertNotNull("The time of the send.", run.getStartedAt());
		assertNull(run.getEndedAt());
		assertNull("Waiting is no duration.", run.tValueByName(AgentExecution.DURATION_SECONDS_ATTR));
		assertTrue(_store.isWaiting(run));
	}

	/** The run that starts continues the record of its message: one run and one turn. */
	public void testStartWaitingRun() throws Exception {
		AgentSession session = session();
		AgentExecution run = record(session, WaitingMessage.KEEP_ALL, Set.of());
		HistoryUtils.updateSessionRevision();
		Date sent = run.getStartedAt();
		Thread.sleep(5);

		_store.startWaitingRun(run, "started", "other-agent", "model", "provider");
		HistoryUtils.updateSessionRevision();

		assertEquals(List.of(run), _store.executionsOf(session));
		assertEquals(1, _store.conversationTurns(session).size());
		assertEquals("started", run.getRunId());
		assertEquals("other-agent", run.getAgentName());
		assertEquals("model", run.getModel());
		assertEquals("provider", run.getProvider());
		assertEquals(ExecutionStatus.runningClassifier(), run.getStatus());
		assertTrue("The start, not the send.", run.getStartedAt().after(sent));
		assertNotNull(run.tValueByName(AgentExecution.DURATION_SECONDS_ATTR));

		assertFalse(_store.isWaiting(run));
		assertFalse("A run at work is ended by its recording.", _store.endWaitingRun(run,
			AgentExecutionStore.ExecutionStatus.ERROR, StopReason.ERROR, "Failed.", turn(1)));
		try {
			_store.startWaitingRun(run, "again", "agent", null, null);
			fail("It has started.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
	}

	/** A run that does not start ends the record of its message, once, and its files belong to it. */
	public void testEndWaitingRun() throws Exception {
		AgentSession session = session();
		AgentExecution run = record(session, WaitingMessage.KEEP_ALL, Set.of(),
			BinaryDataFactory.createBinaryData(PDF, "application/pdf", "1.pdf"));
		HistoryUtils.updateSessionRevision();
		PersistedTurn turn = _store.readTurns(run).get(0);
		Thread.sleep(5);

		assertTrue(_store.endWaitingRun(run, AgentExecutionStore.ExecutionStatus.REJECTED,
			StopReason.BUDGET_EXHAUSTED, "Spent.", turn));
		assertFalse(_store.endWaitingRun(run, AgentExecutionStore.ExecutionStatus.ERROR, StopReason.ERROR,
			"Failed.", turn));
		HistoryUtils.updateSessionRevision();

		assertEquals(1, _store.conversationTurns(session).size());
		assertEquals(List.of(run), _store.executionsOf(session));
		assertEquals(ExecutionStatus.rejectedClassifier(), run.getStatus());
		assertEquals("Spent.", run.getErrorMessage());
		assertNotNull(run.getEndedAt());
		assertEquals("The time it waited is no duration.", run.getEndedAt(), run.getStartedAt());
		assertEquals(1, _store.truncateConversation(session, 0));
		HistoryUtils.updateSessionRevision();
		assertEquals(List.of(), session.getFiles());
	}

	/** The process ended while the message waited: the next startup closes the record as interrupted. */
	public void testWaitingRunIsClosedAtStartup() throws Exception {
		AgentSession session = session();
		AgentExecution run = record(session, WaitingMessage.KEEP_ALL, Set.of(),
			BinaryDataFactory.createBinaryData(PDF, "application/pdf", "1.pdf"));
		HistoryUtils.updateSessionRevision();
		_store.failOrphanedRunningExecutions(run.getStartedAt());
		assertTrue("A message of this process waits on.", _store.isWaiting(run));

		_store.failOrphanedRunningExecutions(new Date(run.getStartedAt().getTime() + 1));
		HistoryUtils.updateSessionRevision();

		assertEquals(ExecutionStatus.errorClassifier(), run.getStatus());
		assertEquals(AgentExecutionStore.ORPHANED_RUN_ERROR, run.getErrorMessage());
		assertEquals(run.getEndedAt(), run.getStartedAt());
		assertEquals(1, session.getFiles().size());
		Turn turn = ConversationLogSerializer.fromDtos(_store.readTurns(run)).turns().get(0);
		assertEquals(2, turn.userParts().size());
		assertEquals(Part.SystemEventType.INTERRUPTED,
			((Part.SystemPart) turn.assistantParts().get(0)).eventType());
	}

	/** A waiting run is stopped by the cancel marker, and by the deletion of its session. */
	public void testWaitingRunIsStopped() {
		AgentSession session = session();
		AgentExecution run = record(session, WaitingMessage.KEEP_ALL, Set.of());
		HistoryUtils.updateSessionRevision();
		assertFalse(_store.isCancelRequested(run));

		assertEquals(1, _store.cancelRunningExecutions(session));
		assertTrue(_store.isCancelRequested(run));

		AgentSession deleted = session();
		AgentExecution lost = record(deleted, WaitingMessage.KEEP_ALL, Set.of());
		HistoryUtils.updateSessionRevision();
		_store.deleteSession(deleted);
		assertFalse(_store.isWaiting(lost));
		assertTrue("Nobody is left to answer.", _store.isCancelRequested(lost));
	}

	/** Records a message with a text and the given files. */
	private AgentExecution record(AgentSession session, int keepTurns, Set<String> keepFiles, BinaryData... files) {
		HistoryUtils.updateSessionRevision();
		return _store.recordWaitingRun(session, "agent", new WaitingMessage(_owner, List.of(files), parts -> {
			ConversationLog log = new ConversationLog();
			List<Part> message = new ArrayList<>();
			message.add(new Part.TextPart("text", Instant.now(), "Question"));
			message.addAll(parts);
			log.startTurn().setUserParts(message);
			return ConversationLogSerializer.toDtos(log.turns()).get(0).setTurnNumber(Math.max(keepTurns, 0) + 1);
		}, keepTurns, keepFiles));
	}

	private AgentSession session() {
		return _store.createSession(SessionKind.CHAT, _owner, "session-files");
	}

	private AgentExecution run(AgentSession session, String runId, PersistedTurn... turns) {
		AgentExecution run = _store.beginExecution(session, runId, "agent", "model", "provider", null);
		_store.writeTurns(run, List.of(turns));
		HistoryUtils.updateSessionRevision();
		return run;
	}

	/** A file of the given session, or of none if it is <code>null</code>. */
	private AgentFile file(AgentSession session, String name) {
		HistoryUtils.updateSessionRevision();
		AgentFile[] result = new AgentFile[1];
		commit(() -> {
			result[0] = AgentFile.create(_owner, name,
				BinaryDataFactory.createBinaryData(PDF, "application/pdf", name), null);
			if (session != null) {
				session.addFile(result[0]);
			}
		});
		return result[0];
	}

	private static void commit(Runnable change) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			change.run();
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
	}

	private static String id(AgentFile file) {
		return AttachedFiles.part(file).fileId();
	}

	/** A turn whose message has a text and the given files. */
	private static PersistedTurn turn(int number, AgentFile... files) {
		ConversationLog log = new ConversationLog();
		List<Part> parts = new ArrayList<>();
		parts.add(new Part.TextPart("u" + number, Instant.now(), "Question " + number));
		for (AgentFile file : files) {
			parts.add(AttachedFiles.part(file));
		}
		log.startTurn().setUserParts(parts);
		log.completeTurn();
		return ConversationLogSerializer.toDtos(log.turns()).get(0).setTurnNumber(number);
	}

	/**
	 * The suite, against a knowledge base with the model, the accounts and the store.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSessionFiles.class),
				ModelService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
