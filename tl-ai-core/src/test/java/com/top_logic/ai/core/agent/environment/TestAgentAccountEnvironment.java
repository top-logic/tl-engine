/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The environment block of a run of an agent account: it names the account and says that no person
 * is present, so that the model does not address a user who is not there.
 */
public class TestAgentAccountEnvironment extends BasicTestCase {

	private static Person agentAccount;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (agentAccount == null) {
			agentAccount = TestPerson.createPerson("environment-agent-account");
			ThreadContext.inSystemContext(TestAgentAccountEnvironment.class, () -> {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					agentAccount.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					tx.commit();
				}
			});
		}
	}

	/** The user line of an agent account names the account and says more than its name. */
	public void testTheUserOfAnAgentAccountIsNoPerson() {
		String user = userOf(agentAccount);

		assertTrue(user, user.contains(agentAccount.getFullName()));
		assertFalse("The line must say that no person is present: " + user,
			user.equals(agentAccount.getFullName()));
	}

	/** The value of the placeholder {@code {{user}}} in a run of the given account. */
	private static String userOf(Person account) {
		return TLContextManager.<String, RuntimeException, RuntimeException> inPersonContext(account,
			() -> RunEnvironment.compose(null, "TestAgent", "test-model", null).values()
				.get(PromptPlaceholders.USER));
	}

	/** The model and the persons a run is composed for. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAgentAccountEnvironment.class),
				ModelService.Module.INSTANCE));
	}
}
