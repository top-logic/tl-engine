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
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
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
	 * The files of a message are stored together: when one of them cannot be stored, none is, and the
	 * conversation is unchanged.
	 */
	public void testAddFiles() {
		AgentSession session = session();
		HistoryUtils.updateSessionRevision();
		BinaryData valid = BinaryDataFactory.createBinaryData(PDF, "application/pdf", "1.pdf");

		List<Part.FilePart> parts = _store.addFiles(session, _owner,
			List.of(valid, BinaryDataFactory.createBinaryData(new byte[] { 1, 2 }, "text/csv", "2.csv")));
		HistoryUtils.updateSessionRevision();

		assertEquals(List.of("1.pdf", "2.csv"), parts.stream().map(Part.FilePart::name).toList());
		assertEquals(List.of("application/pdf", "text/csv"), parts.stream().map(Part.FilePart::mediaType).toList());
		assertEquals(parts.stream().map(Part.FilePart::fileId).toList(),
			session.getFiles().stream().map(TestSessionFiles::id).toList());
		assertEquals(_owner, session.getFiles().get(0).getOwner());
		assertNull(session.getFiles().get(0).getExpiresAt());

		try {
			_store.addFiles(session, _owner,
				List.of(valid, BinaryDataFactory.createBinaryData(PDF, "application/pdf", "x".repeat(5000))));
			fail("The name is too long.");
		} catch (RuntimeException ex) {
			// Expected.
		}
		HistoryUtils.updateSessionRevision();
		assertEquals(2, session.getFiles().size());
	}

	/** The message of a run that did not start is recorded once, and its files belong to it. */
	public void testRecordUnstartedRun() {
		AgentSession session = session();
		AgentFile file = file(session, "1.pdf");
		PersistedTurn turn = turn(1, file);

		assertTrue(_store.recordUnstartedRun(session, "agent", turn, StopReason.BUDGET_EXHAUSTED, "Spent."));
		assertFalse(_store.recordUnstartedRun(session, "agent", turn, StopReason.BUDGET_EXHAUSTED, "Spent."));
		HistoryUtils.updateSessionRevision();

		assertEquals(1, _store.conversationTurns(session).size());
		AgentExecution run = _store.executionsOf(session).get(0);
		assertEquals("Spent.", run.getErrorMessage());
		assertNotNull(run.getEndedAt());
		assertEquals(1, _store.truncateConversation(session, 0));
		HistoryUtils.updateSessionRevision();
		assertEquals(List.of(), session.getFiles());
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
