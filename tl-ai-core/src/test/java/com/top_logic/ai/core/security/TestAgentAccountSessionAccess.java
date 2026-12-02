/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.NewInteraction;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.TaskState;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The responsible person of an agent account reads the runs of the agent account and is asked what
 * they ask, under the shipped access policy for conversations.
 *
 * <p>
 * Nothing is stubbed: the roles come from the role rules of {@code tl-ai-core.chatSecurity.config.xml},
 * the grants and access parents from its {@code <security-config>}.
 * </p>
 */
public class TestAgentAccountSessionAccess extends BasicTestCase {

	/** Every session the acting user can see. */
	private static final String ALL_SESSIONS = "all(`tl.ai.execution:AgentSession`)";

	private static Person agentAccount;

	private static Person responsible;

	private static Person successor;

	private static Person stranger;

	private static AgentSession session;

	private static AgentExecution execution;

	private static AgentTask task;

	private static InteractionRequest question;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (agentAccount != null) {
			return;
		}
		agentAccount = TestPerson.createPerson("responsible-agent-account");
		responsible = TestPerson.createPerson("responsible-person");
		successor = TestPerson.createPerson("responsible-successor");
		stranger = TestPerson.createPerson("responsible-stranger");
		ThreadContext.inSystemContext(TestAgentAccountSessionAccess.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				agentAccount.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				agentAccount.tUpdateByName(Person.RESPONSIBLE_PERSON_ATTR, responsible);
				tx.commit();
			}
		});

		AgentExecutionStore store = AgentExecutionStore.getInstance();
		session = store.createSession(SessionKind.CHAT, agentAccount, "run of the agent account");
		execution = store.beginExecution(session, "responsible-run", "agent", null, null, null);
		store.syncTasks(session, List.of(new TaskState("1", "a step", null, TaskStore.STATUS_PENDING, 1)), null);
		question = store.createInteraction(execution, new NewInteraction(InteractionType.QUESTION,
			"responsible-question", "A question", "Which one?", null, null, false, null, null));
		HistoryUtils.updateSessionRevision();
		task = store.tasksOf(session).get(0);
	}

	/**
	 * Runs each test with the security checks on, so that the rights are decided for the account
	 * each question names.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> withSecurityChecks(true, () -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * The responsible person reads the session, its runs, its plan and its questions, and the agent
	 * account, whose name the chat history shows.
	 */
	public void testTheResponsiblePersonReadsTheRuns() {
		assertTrue(rights(responsible).canRead(agentAccount));
		assertTrue(rights(responsible).canRead(session));
		assertTrue(rights(responsible).canRead(execution));
		assertTrue(rights(responsible).canRead(task));
		assertTrue(rights(responsible).canRead(question));
		assertTrue(asSet(evalAs(responsible, ALL_SESSIONS)).contains(session));
	}

	/** Reading is all: the responsible person neither sends into the session nor renames it. */
	public void testTheResponsiblePersonDoesNotWriteTheRuns() {
		assertFalse(rights(responsible).canWrite(session));
		assertFalse(rights(responsible).canWrite(agentAccount));
	}

	/** Another account reads nothing of it. */
	public void testAnotherAccountDoesNotReadTheRuns() {
		assertFalse(rights(stranger).canRead(agentAccount));
		assertFalse(rights(stranger).canRead(session));
		assertFalse(rights(stranger).canRead(execution));
		assertFalse(asSet(evalAs(stranger, ALL_SESSIONS)).contains(session));
	}

	/** A new responsible person takes the right over, and the previous one loses it. */
	public void testANewResponsiblePersonTakesTheRightOver() {
		setResponsible(successor);
		try {
			assertTrue(rights(successor).canRead(session));
			assertFalse(rights(responsible).canRead(session));
		} finally {
			setResponsible(responsible);
		}
		assertTrue(rights(responsible).canRead(session));
		assertFalse(rights(successor).canRead(session));
	}

	/** What a run of the agent account asks is addressed to its responsible person. */
	public void testTheResponsiblePersonIsAsked() {
		assertEquals(responsible, question.getResponder());
	}

	private static void setResponsible(Person person) {
		ThreadContext.inSystemContext(TestAgentAccountSessionAccess.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				agentAccount.tUpdateByName(Person.RESPONSIBLE_PERSON_ATTR, person);
				tx.commit();
			}
		});
	}

	private static ModelSecurity rights(Person account) {
		return new ModelAccessRightsSecurity(account);
	}

	/** Evaluates the given TL-Script for the given account, with the security checks on. */
	private static Object evalAs(Person account, String script, Object... args) {
		return TLContextManager.<Object, RuntimeException, RuntimeException> inPersonContext(account,
			() -> TLScriptExecutor.compile(script).executeWith(Args.some(args)));
	}

	private static Set<Object> asSet(Object value) {
		if (value == null) {
			return Set.of();
		}
		if (value instanceof Collection<?> collection) {
			return new HashSet<>(collection);
		}
		return Set.of(value);
	}

	/**
	 * The services the policy is made of: the model, the access manager that derives the roles, the
	 * rights service that grants them, and the store of the conversations.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestAgentAccountSessionAccess.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
