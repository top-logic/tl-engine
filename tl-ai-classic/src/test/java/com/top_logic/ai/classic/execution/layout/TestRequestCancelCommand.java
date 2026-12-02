/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.execution.layout;

import java.util.Map;
import java.util.UUID;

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
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.conditional.CommandStep;
import com.top_logic.tool.boundsec.conditional.Failure;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The stop command of the agent activity stops a run only by the rule of every channel: the owner of
 * the run and the responsible person of an agent account may stop it, another account that sees the
 * command may not.
 *
 * <p>
 * The test asks the decision of the command ({@code prepare}), not the gate of its command group
 * before it: that gate needs the layout component of the view, and it only decides who sees the
 * button. The group can make the command narrower than the rule (a view whose group asks
 * {@code Write} on the run shows no button to the responsible person, who may only read the run),
 * never wider, because the stop needs the group and the rule.
 * </p>
 */
public class TestRequestCancelCommand extends BasicTestCase {

	private static Person owner;

	private static Person stranger;

	private static Person agentAccount;

	private static Person responsible;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner != null) {
			return;
		}
		owner = TestPerson.createPerson("cancel-command-owner");
		stranger = TestPerson.createPerson("cancel-command-stranger");
		agentAccount = TestPerson.createPerson("cancel-command-agent-account");
		responsible = TestPerson.createPerson("cancel-command-responsible");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			agentAccount.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			agentAccount.tUpdateByName(Person.RESPONSIBLE_PERSON_ATTR, responsible);
			tx.commit();
		}
	}

	/**
	 * Runs each test with the security checks on, so that the rights are decided for the account
	 * each call names.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> withSecurityChecks(true, () -> {
			super.runTest();
			return null;
		});
	}

	/** The owner of a run may stop it with the command. */
	public void testTheOwnerStops() throws Exception {
		assertFalse(prepareAs(owner, runOf(owner)) instanceof Failure);
	}

	/** Another account that sees the command may not stop the run of the owner. */
	public void testAnotherAccountIsRefused() throws Exception {
		CommandStep step = prepareAs(stranger, runOf(owner));
		assertTrue(step instanceof Failure);
		assertEquals(I18NConstants.REQUEST_CANCEL_DISABLED_NOT_ALLOWED, ((Failure) step).getError());
	}

	/** The responsible person of an agent account stops its runs, as through aiAgentRunCancel. */
	public void testTheResponsiblePersonStops() throws Exception {
		assertFalse(prepareAs(responsible, runOf(agentAccount)) instanceof Failure);
	}

	private static AgentExecution runOf(Person account) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.BACKGROUND, account, "cancel-command");
		AgentExecution execution =
			store.beginExecution(session, "cancel-command-" + UUID.randomUUID(), "agent", null, null, null);
		HistoryUtils.updateSessionRevision();
		return execution;
	}

	private static CommandStep prepareAs(Person account, AgentExecution execution) throws Exception {
		RequestCancelCommand command = new RequestCancelCommand(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(RequestCancelCommand.Config.class));
		return TLContextManager.<CommandStep, RuntimeException, RuntimeException> inPersonContext(account,
			() -> command.prepare(null, execution, Map.of()));
	}

	/**
	 * The services the rule is made of: the model, the access manager that derives the roles, the
	 * rights service that grants them, and the store of the runs.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRequestCancelCommand.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
