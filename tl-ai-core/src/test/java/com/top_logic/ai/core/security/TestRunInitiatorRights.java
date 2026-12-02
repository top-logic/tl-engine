/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import static com.top_logic.model.search.expr.I18NConstants.WRITE_PERMISSION_DENIED__OBJECT_ATTRIBUTE;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Who or what started a run is written by the recording only: neither the owner of the session nor
 * a run of the account changes it, although both may change other attributes of the run.
 */
public class TestRunInitiatorRights extends BasicTestCase {

	private static final String STARTED_BY = "task:NightlySummary";

	private static Person owner;

	private static AgentExecution run;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner != null) {
			return;
		}
		owner = TestPerson.createPerson("initiator-rights-owner");
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, owner, "initiator-rights");
		run = store.beginExecution(session, "initiator-rights-run", "agent", null, null, null, STARTED_BY);
		HistoryUtils.updateSessionRevision();
	}

	/** Runs each test with the security checks on, as a run and a script of a person do. */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> withSecurityChecks(true, () -> {
			super.runTest();
			return null;
		});
	}

	/** The recording writes the value, in a system context. */
	public void testTheRecordingWritesIt() {
		assertEquals(STARTED_BY, run.getInitiator());
	}

	/**
	 * A run of the account, for example an object tool, checks a change with the model rights of
	 * the account: they refuse the initiator and allow another attribute of the run.
	 */
	public void testARunOfTheOwnerCannotChangeIt() {
		ModelAccessRightsSecurity rights = new ModelAccessRightsSecurity(owner);

		assertFalse(rights.canWrite(run, part(AgentExecution.INITIATOR_ATTR)));
		assertTrue("Control: the owner writes the run as such.",
			rights.canWrite(run, part(AgentExecution.CANCEL_REQUESTED_ATTR)));
	}

	/** A script of the owner of the session cannot set the initiator. */
	public void testTheOwnerCannotSetIt() {
		try {
			TLContextManager.<Object, RuntimeException, RuntimeException> inPersonContext(owner, () -> {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					TLScriptExecutor.compile("r -> $r.set(`tl.ai.execution:AgentExecution#initiator`, 'person:other')")
						.executeWith(Args.some(run));
					tx.commit();
				}
				return null;
			});
			fail("The owner changed who started the run.");
		} catch (RuntimeException ex) {
			assertTrue("Refused for another reason than the model rights: " + ex, isWriteRefusal(ex));
		}
		HistoryUtils.updateSessionRevision();
		assertEquals(STARTED_BY, run.getInitiator());
	}

	/** Whether the given problem is, or is caused by, the refusal of a write by the model rights. */
	private static boolean isWriteRefusal(Throwable problem) {
		for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
			if (cause instanceof TopLogicException refusal
				&& WRITE_PERMISSION_DENIED__OBJECT_ATTRIBUTE.getKey().equals(refusal.getErrorKey().getKey())) {
				return true;
			}
		}
		return false;
	}

	private static TLStructuredTypePart part(String name) {
		return run.tType().getPart(name);
	}

	/** The model and the shipped access policy for conversations, with the execution store. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRunInitiatorRights.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
