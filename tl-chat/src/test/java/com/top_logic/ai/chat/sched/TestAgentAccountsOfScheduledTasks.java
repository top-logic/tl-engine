/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.sched;

import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentAccounts;
import com.top_logic.ai.core.agent.AgentAccountsOfScheduledTasks;
import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.TlAiCoreFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.base.services.InitialGroupManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

/**
 * The migration step {@link AgentAccountsOfScheduledTasks}: each agent that a scheduled
 * {@link AgentTask} starts gets an agent account, from the account that the task ran as.
 *
 * <p>
 * The configuration of this test declares the scheduled tasks. They are read, not started:
 * </p>
 *
 * <ul>
 * <li>{@value #SAME} has two tasks that ran as {@link #anna}.</li>
 * <li>{@value #MIXED} has one task that ran as {@link #anna} and one that ran as {@link #ben}.</li>
 * <li>The stored agent {@value #STORED} has a task without {@code run-as}, which ran as
 * {@code root}.</li>
 * <li>The stored agent {@value #TAKEN} has a task, and its login is taken by a person.</li>
 * <li>{@code TestChatPlanner} has a task and already has an agent account.</li>
 * <li>{@value #NAMED} names the login {@value #NAMED_LOGIN} of its agent account, which does not
 * exist yet, and has a task that ran as {@link #anna}.</li>
 * </ul>
 */
public class TestAgentAccountsOfScheduledTasks extends BasicTestCase {

	/** A configured agent whose tasks ran as one account. */
	private static final String SAME = "TestAgentWithoutSummary";

	/** A configured agent whose tasks ran as two accounts. */
	private static final String MIXED = "TestGatedAgent";

	private static final String STORED = "migration-stored-agent";

	private static final String TAKEN = "migration-taken-agent";

	private static final String PREFIX = "agent-";

	/** The agent account that the test application links to {@code TestChatPlanner}. */
	private static final String PLANNER_ACCOUNT = "test-chat-planner-account";

	/** A configured agent that names the login of its agent account. */
	private static final String NAMED = "MigrationNamedAgent";

	/** The login that {@value #NAMED} names, of an account that does not exist before the step. */
	private static final String NAMED_LOGIN = "migration-named-account";

	private static Person anna;

	private static Person ben;

	private static Group annasGroup;

	private static BoundedRole annasRole;

	private static Agent context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna != null) {
			return;
		}
		anna = TestPerson.createPerson("migration-anna");
		ben = TestPerson.createPerson("migration-ben");
		TestPerson.createPerson(PREFIX + TAKEN);
		Person planner = Person.byName(PLANNER_ACCOUNT);
		Person plannerAccount = planner != null ? planner : TestPerson.createPerson(PLANNER_ACCOUNT);
		change(() -> {
			plannerAccount.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			annasGroup = Group.createGroup("migrationGroup");
			annasGroup.addMember(anna);
			annasRole = BoundedRole.createBoundedRole("migrationRole");
			context = TlAiCoreFactory.getInstance().createAgent();
			context.setName("migration-role-context");
			BoundedRole.assignRole(context, anna, annasRole);
			TlAiCoreFactory.getInstance().createAgent().setName(STORED);
			TlAiCoreFactory.getInstance().createAgent().setName(TAKEN);
		});
		// The step finds the role assignments with a query of the database, which reads at the
		// revision of this thread: in a running application, they were committed long before.
		HistoryUtils.updateSessionRevision();
		change(() -> new AgentAccountsOfScheduledTasks().perform());
		HistoryUtils.updateSessionRevision();
	}

	/**
	 * Tasks that ran as one person give the new agent account the groups and the role assignments of
	 * this person, the roles through a group of their own, and the person becomes the responsible
	 * person. The configured agent is not changed: an administrator adds the account to its
	 * configuration.
	 */
	public void testTheAccountOfOnePersonGivesItsRights() {
		Person account = Person.byName(PREFIX + SAME);

		assertNotNull("No agent account was created for " + SAME + ".", account);
		assertTrue(account.isAgentAccount());
		assertTrue(Group.getGroups(account, false, false).contains(annasGroup));
		Set<BoundRole> roles = BoundedRole.getLocalAndGlobalAndGroupRoles(context, account);
		assertTrue("The role assignment of the person is copied: " + roles, roles.contains(annasRole));
		assertEquals(anna, account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR));
		assertNull("A configured agent is not changed.",
			AgentDefinitionQuery.getInstance().findAgentByName(SAME, ModelSecurity.UNCHECKED).account());
	}

	/** Tasks that ran as different accounts give the new agent account no groups and no roles. */
	public void testDifferentAccountsGiveNoRights() {
		Person account = Person.byName(PREFIX + MIXED);

		assertNotNull("No agent account was created for " + MIXED + ".", account);
		assertFalse(Group.getGroups(account, false, false).contains(annasGroup));
		assertTrue(BoundedRole.getLocalAndGlobalAndGroupRoles(context, account).isEmpty());
		assertNull(account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR));
	}

	/**
	 * A task without {@code run-as} ran as {@code root}: the new account does not get the
	 * administrator right, {@code root} does not become its responsible person, and the stored agent
	 * is linked to it.
	 */
	public void testATaskOfRootGivesNoAdministratorRight() {
		Person account = Person.byName(PREFIX + STORED);

		assertNotNull("No agent account was created for " + STORED + ".", account);
		assertFalse(account.isAdmin());
		assertNull(account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR));
		assertEquals(account.getName(),
			AgentDefinitionQuery.getInstance().findAgentByName(STORED, ModelSecurity.UNCHECKED).account());
	}

	/**
	 * The tasks of an agent that the step gave an agent account start after its commit: the run of
	 * the account finds its agent, also the stored one, which the account must be allowed to read.
	 */
	public void testTheTasksOfTheNewAgentAccountsStart() {
		assertEquals(Person.byName(PREFIX + STORED), AgentAccounts.require(STORED));
		assertEquals(Person.byName(NAMED_LOGIN), AgentAccounts.require(NAMED));
	}

	/** A login that belongs to a person is not changed, and the agent is not linked to it. */
	public void testALoginOfAPersonIsNotChanged() {
		assertFalse(Person.byName(PREFIX + TAKEN).isAgentAccount());
		assertNull(AgentDefinitionQuery.getInstance().findAgentByName(TAKEN, ModelSecurity.UNCHECKED).account());
	}

	/**
	 * A configured agent that names the login of an account that does not exist yet gets its agent
	 * account under this login, with the rights of the account its tasks ran as: the configuration
	 * that an operator wrote before the first start after the update must not leave the agent without
	 * an account.
	 */
	public void testTheNamedLoginOfAConfiguredAgentIsCreated() {
		Person account = Person.byName(NAMED_LOGIN);

		assertNotNull("No agent account was created under the login that " + NAMED + " names.", account);
		assertTrue(account.isAgentAccount());
		assertTrue(Group.getGroups(account, false, false).contains(annasGroup));
		assertEquals(anna, account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR));
		assertNull("No second account under the default login.", Person.byName(PREFIX + NAMED));
	}

	/** An agent that has an agent account keeps it, and no second account is created. */
	public void testAnAgentWithAnAccountKeepsIt() {
		assertNull(Person.byName(PREFIX + "TestChatPlanner"));
	}

	/** Commits the given change in a system context. */
	private static void change(Runnable change) {
		ThreadContext.inSystemContext(TestAgentAccountsOfScheduledTasks.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				change.run();
				tx.commit();
			}
		});
	}

	/**
	 * The model, the accounts, the configured agents, and the scheduled tasks of this test, with the
	 * model rights that the step asks after its commit.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestAgentAccountsOfScheduledTasks.class),
			ModelService.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			InitialGroupManager.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			TopLogicAgentDefinitions.Module.INSTANCE);
		String config = CustomPropertiesDecorator.createFileName(TestAgentAccountsOfScheduledTasks.class);
		return PersonManagerSetup.createPersonManagerSetup(new CustomPropertiesSetup(test, config, true));
	}
}
