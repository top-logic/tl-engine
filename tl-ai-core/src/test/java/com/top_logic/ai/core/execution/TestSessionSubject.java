/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.TaskState;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.util.model.ModelService;

/**
 * What a conversation is about: {@code tl.ai.execution:AgentSession#subject} (Issue #508).
 *
 * <p>
 * The reference names {@code tl.model:TLObject}, because which object a conversation belongs to is
 * the host's question - a project, an invoice, a contract. Nothing else in this repository points
 * at that type, so the first thing these tests establish is that the model boots with it and that
 * an object of an unrelated type can stand in the reference at all.
 * </p>
 *
 * <p>
 * The rest is what a host's scoped session list depends on: the backwards navigation the
 * {@code rows} expression uses, that deleting the subject empties that list rather than breaking
 * it, and that a session started without a subject is simply not in it - no backfill.
 * </p>
 *
 * <p>
 * Runs against a real {@link com.top_logic.knowledge.service.KnowledgeBase}, and reads through
 * {@link HistoryUtils#updateSessionRevision()}, because the store writes on its own thread at HEAD.
 * Same harness as {@link TestAgentTaskMirror}.
 * </p>
 */
public class TestSessionSubject extends BasicTestCase {

	/** The {@code rows} expression of a session list scoped to an object. */
	private static final String SESSIONS_ABOUT =
		"x -> ifElse(isEmpty($x), list(), $x.referers(`tl.ai.execution:AgentSession#subject`))";

	/** An object of an unrelated type stands in the reference and is found by navigating back. */
	public void testSubjectIsWrittenAndFoundBackwards() {
		AgentTask subject = newSubject("subject-found");
		AgentSession session = newSession("about the first task");

		assertTrue("The session had no subject yet.", store().setSubject(session, subject));
		HistoryUtils.updateSessionRevision();

		assertEquals("The subject is the object it was stamped with.", subject, session.getSubject());
		assertEquals("What a scoped <data-list> asks for.", Set.of(session), sessionsAbout(subject));
	}

	/** A session that was started without an object keeps none, and no scoped list shows it. */
	public void testSessionWithoutSubjectIsInNoScopedList() {
		AgentTask subject = newSubject("subject-unrelated");
		AgentSession unstamped = newSession("about nothing in particular");

		assertNull("Nothing stamps a session that was opened without an object.", unstamped.getSubject());
		assertEquals("An existing session is not backfilled into somebody's list.",
			Set.of(), sessionsAbout(subject));
	}

	/** Stamping is a one-off: re-opening a conversation beside another object does not move it. */
	public void testTheSubjectIsWrittenOnlyOnce() {
		AgentTask first = newSubject("subject-first");
		AgentTask second = newSubject("subject-second");
		AgentSession session = newSession("about the first one");

		assertTrue(store().setSubject(session, first));
		HistoryUtils.updateSessionRevision();
		assertFalse("The session is already about something.", store().setSubject(session, second));
		HistoryUtils.updateSessionRevision();

		assertEquals("The first object is still the subject.", first, session.getSubject());
		assertEquals(Set.of(session), sessionsAbout(first));
		assertEquals(Set.of(), sessionsAbout(second));
	}

	/** No object, no stamp - and no write either. */
	public void testNoSubjectStampsNothing() {
		AgentSession session = newSession("about nothing");

		assertFalse(store().setSubject(session, null));
		HistoryUtils.updateSessionRevision();
		assertNull(session.getSubject());
	}

	/**
	 * Deleting the subject empties the scoped list; it does not break it.
	 *
	 * <p>
	 * The conversation outlives the object it was about - which is why the reference keeps the
	 * default deletion policy, and why a session whose subject is gone is still a session.
	 * </p>
	 */
	public void testDeletingTheSubjectLeavesTheSessionIntact() {
		AgentSession owner = newSession("holds the tasks");
		AgentTask doomed = onlyTaskOf(owner, "subject-doomed");
		AgentSession session = newSession("about the doomed task");
		assertTrue(store().setSubject(session, doomed));
		HistoryUtils.updateSessionRevision();
		assertEquals(Set.of(session), sessionsAbout(doomed));

		// The plan the mirror writes is the plan the store is told; an empty one deletes the row.
		store().syncTasks(owner, List.of(), 1, null);
		HistoryUtils.updateSessionRevision();

		assertEquals("The subject is gone from the database.", 0, store().tasksOf(owner).size());
		assertNull("Deleting the object cleared the reference.", session.getSubject());
		assertEquals("The conversation itself is untouched.", "about the doomed task", session.getTitle());
	}

	/**
	 * The scoped list of an object that was deleted is empty: the {@code rows} expression answers
	 * also while a channel still holds the deleted object.
	 */
	public void testScopedListOfDeletedSubjectIsEmpty() {
		AgentSession owner = newSession("holds the task that goes");
		AgentTask doomed = onlyTaskOf(owner, "subject-vanishing");
		AgentSession session = newSession("about the vanishing task");
		assertTrue(store().setSubject(session, doomed));
		HistoryUtils.updateSessionRevision();
		assertEquals(Set.of(session), sessionsAbout(doomed));

		store().syncTasks(owner, List.of(), 1, null);
		HistoryUtils.updateSessionRevision();

		assertFalse("The subject is deleted.", doomed.tValid());
		assertEquals(Set.of(), sessionsAbout(doomed));
	}

	/** The sessions a {@code rows} expression would list for {@code subject}. */
	private static Set<?> sessionsAbout(TLObject subject) {
		return new HashSet<>((Collection<?>) TLScriptExecutor.compile(SESSIONS_ABOUT).execute(subject));
	}

	/**
	 * An object of a type that has nothing to do with the reference's declaration: one task row of a
	 * session of its own.
	 */
	private static AgentTask newSubject(String name) {
		return onlyTaskOf(newSession(name + " (holder)"), name);
	}

	private static AgentTask onlyTaskOf(AgentSession holder, String name) {
		store().syncTasks(holder, List.of(
			new TaskState("1", name, null, null, TaskStore.STATUS_PENDING, null, List.of(), 1)), 1, null);
		HistoryUtils.updateSessionRevision();
		return store().tasksOf(holder).get(0);
	}

	private static AgentSession newSession(String title) {
		AgentSession session = store().createSession(SessionKind.CHAT, null, title);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	private static AgentExecutionStore store() {
		return AgentExecutionStore.getInstance();
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSessionSubject.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
