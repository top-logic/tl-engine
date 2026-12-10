/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import static com.top_logic.ai.a2a.server.ServedRuns.*;

import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.a2a.A2ASubjectResolver;
import com.top_logic.ai.a2a.model.ServedContext;
import com.top_logic.ai.a2a.model.ServedTask;
import com.top_logic.ai.a2a.model.TlAiA2aFactory;
import com.top_logic.ai.a2a.protocol.A2AJson;
import com.top_logic.ai.a2a.protocol.Json;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * The subject an {@link A2ASubjectResolver} finds for an incoming A2A conversation reaches the
 * answer to the calling application only when the calling account may read it, and it never
 * reaches the session.
 *
 * <p>
 * The subject here is a conversation of another account. Under the access policy that
 * {@code tl-ai-core} ships for conversations, only its owner may read it, so the caller of the
 * second test has no Read on it. Everything the engine names about the subject is named before the
 * run is refused, in the answer (see {@link ServedRuns}).
 * </p>
 */
public class TestRunSubject extends BasicTestCase {

	/** May read {@link #subject}. */
	private static Person owner;

	/** May not read {@link #subject}. */
	private static Person stranger;

	/** What the resolver finds: a conversation of {@link #owner}. */
	private static AgentSession subject;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner != null) {
			return;
		}
		owner = TestPerson.createPerson("a2a-subject-owner");
		stranger = TestPerson.createPerson("a2a-subject-stranger");
		subject = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Website relaunch");
		HistoryUtils.updateSessionRevision();
	}

	/**
	 * The control case: an account that may read the subject gets it in the answer, and its context
	 * keeps it. The session stays without a subject: a role rule over the subject of a session would
	 * otherwise show the transcript of the A2A run to each reader of the object.
	 */
	public void testReadableSubjectIsKept() throws Exception {
		A2ATask task = runTask(owner, "ctx-readable").task();

		assertNotNull("The answer names the subject: " + metadata(task),
			metadata(task).get(A2AJson.SUBJECT_METADATA));
		ServedContext context = contextOf(owner, "ctx-readable");
		assertEquals("The context keeps its checked subject.", subject, context.getSubject());
		assertNull("The session of an A2A run is about the subject of the run.", context.getSession().getSubject());
	}

	/**
	 * A subject that the calling account may not read is named nowhere: not in the answer to the
	 * calling application, not on the session and not in the record of the context.
	 */
	public void testUnreadableSubjectIsNamedNowhere() throws Exception {
		assertFalse("Precondition: the caller may not read the subject.",
			new ModelAccessRightsSecurity(stranger).canRead(subject));

		Run run = runTask(stranger, "ctx-unreadable");
		A2ATask task = run.task();

		assertNull("The answer to the calling application names a subject its account may not read: "
			+ metadata(task), metadata(task).get(A2AJson.SUBJECT_METADATA));
		ServedContext context = contextOf(stranger, "ctx-unreadable");
		assertNull("The session is about a subject its owner may not read.", context.getSession().getSubject());
		assertNull("The context names a subject its account may not read.", context.getSubject());
		String recorded = recordedText(context);
		assertFalse("The record of the context names the identifier of the subject: " + recorded,
			recorded.contains(ReadFilter.idOf(subject)));
		String told = userText(run.backend().conversationLog("ctx-unreadable"));
		assertTrue("The message the agent was given: " + told, told.contains("Which tickets are still open here?"));
		assertFalse("The message names the identifier of the subject: " + told,
			told.contains(ReadFilter.idOf(subject)));
		assertFalse("The message names the subject: " + told,
			told.contains(MetaLabelProvider.INSTANCE.getLabel(subject)));
	}

	/**
	 * A context that a new backend continues, as after a restart of the application, has its checked
	 * subject again, although its session has none and no resolver finds one.
	 */
	public void testRestoredContextKeepsItsSubject() throws Exception {
		ServedRuns.runTask(owner, "ctx-restored", "ctx-restored-first", subject);

		A2ATask next = ServedRuns.runTask(owner, "ctx-restored", "ctx-restored-next", null).task();

		assertNotNull("The continued context names its subject: " + metadata(next),
			metadata(next).get(A2AJson.SUBJECT_METADATA));
		assertNull("The session of an A2A run is about the subject of the run.",
			contextOf(owner, "ctx-restored").getSession().getSubject());
	}

	/**
	 * Deleting the subject of a context leaves the context without a subject, and keeps it with its
	 * session and tasks.
	 */
	public void testDeletedSubjectLeavesTheContext() throws Exception {
		AgentSession doomed =
			AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Office move");
		HistoryUtils.updateSessionRevision();
		ServedRuns.runTask(owner, "ctx-deleted", "ctx-deleted-task", doomed);
		ServedContext context = contextOf(owner, "ctx-deleted");
		assertEquals("Precondition: the context keeps its subject.", doomed, context.getSubject());

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			doomed.tDelete();
			tx.commit();
		}

		assertTrue("The context outlives its subject.", context.tValid());
		assertNull("The context still names its deleted subject.", context.getSubject());
		assertTrue("The session of the context outlives the subject.", context.getSession().tValid());
		assertEquals("The task of the context outlives the subject.", 1,
			context.tReferers(TlAiA2aFactory.getContextServedTaskAttr()).size());
	}

	/** Runs one task of the exposed agent as the given account, with a resolver that finds {@link #subject}. */
	private static Run runTask(Person caller, String contextId) throws Exception {
		return ServedRuns.runTask(caller, contextId, contextId + "-task", subject);
	}

	/** The values of the context and of its tasks, as text. */
	private static String recordedText(ServedContext context) {
		StringBuilder result = new StringBuilder();
		appendValues(result, context);
		for (TLObject task : context.tReferers(TlAiA2aFactory.getContextServedTaskAttr())) {
			appendValues(result, (ServedTask) task);
		}
		return result.toString();
	}

	private static void appendValues(StringBuilder result, TLObject object) {
		for (TLStructuredTypePart part : object.tType().getAllParts()) {
			Object value = object.tValue(part);
			if (value instanceof TLObject reference) {
				result.append(ReadFilter.idOf(reference));
			} else {
				result.append(value);
			}
			result.append('\n');
		}
	}

	/** The text of the user turns of a conversation log. */
	private static String userText(ConversationLog log) {
		assertNotNull("The backend holds no conversation for the context.", log);
		StringBuilder result = new StringBuilder();
		for (Turn turn : log.turns()) {
			for (Part part : turn.userParts()) {
				if (part instanceof Part.TextPart text) {
					result.append(text.text()).append('\n');
				}
			}
		}
		return result.toString();
	}

	private static Map<String, Object> metadata(A2ATask task) {
		return Json.obj(task.toJson(null), "metadata");
	}

	/**
	 * The services of the conversations and of their access policy, and the tool access the context
	 * of a run is built with.
	 */
	public static Test suite() {
		return ServedRuns.suite(TestRunSubject.class);
	}
}
