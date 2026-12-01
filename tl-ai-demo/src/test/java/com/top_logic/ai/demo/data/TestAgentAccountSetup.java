/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.data;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.services.InitialGroupManager;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

/**
 * The startup hook {@link AgentAccountSetup}, which seeds the agent account of the scheduled agent
 * tasks of the demo. It runs at every start, so a second run must change nothing.
 */
public class TestAgentAccountSetup extends BasicTestCase {

	/** The group of the demo that reads the event data (scheduled-agents.config.xml). */
	private static final String GROUP = "eventReporters";

	/** A seeded agent account joins its groups, once, and has no responsible person without one configured. */
	public void testSeedsTheAgentAccount() {
		AgentAccountSetup setup = setup("seeded-agent-account", null);
		setup.perform();
		setup.perform();

		Person account = Person.byName("seeded-agent-account");
		assertNotNull(account);
		assertTrue(account.isAgentAccount());
		assertTrue(Group.getGroupByName(GROUP).getMembers().contains(account));
		assertNull(account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR));
	}

	/** A configured responsible person is named for an account that has none. */
	public void testNamesTheResponsiblePerson() {
		Person responsible = TestPerson.createPerson("seeded-responsible");

		setup("seeded-agent-with-responsible", responsible.getName()).perform();

		assertEquals(responsible,
			Person.byName("seeded-agent-with-responsible").tValueByName(Person.RESPONSIBLE_PERSON_ATTR));
	}

	/** An account of a person with the configured login is not changed. */
	public void testAnAccountOfAPersonIsNotChanged() {
		TestPerson.createPerson("seeded-person");

		setup("seeded-person", null).perform();

		Person account = Person.byName("seeded-person");
		assertFalse(account.isAgentAccount());
		assertFalse(Group.getGroupByName(GROUP).getMembers().contains(account));
	}

	private static AgentAccountSetup setup(String login, String responsible) {
		AgentAccountSetup.Config<?> config = TypedConfiguration.newConfigItem(AgentAccountSetup.Config.class);
		config.update(config.descriptor().getProperty(AgentAccountSetup.Config.LOGIN), login);
		config.update(config.descriptor().getProperty(AgentAccountSetup.Config.GROUPS), List.of(GROUP));
		config.update(config.descriptor().getProperty(AgentAccountSetup.Config.RESPONSIBLE_PERSON), responsible);
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/** The model, the accounts and the groups of the demo. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAgentAccountSetup.class),
				ModelService.Module.INSTANCE,
				InitialGroupManager.Module.INSTANCE));
	}
}
