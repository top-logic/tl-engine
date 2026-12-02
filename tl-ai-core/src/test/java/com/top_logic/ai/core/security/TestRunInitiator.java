/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Who or what a run names as the one that started it, where the entry point is a script.
 */
public class TestRunInitiator extends BasicTestCase {

	private static Person anna;

	/** An agent account. */
	private static Person robot;

	private Person _previous;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("initiator-anna");
			robot = TestPerson.createPerson("initiator-robot");
			ThreadContext.inSystemContext(TestRunInitiator.class, () -> {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					robot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					tx.commit();
				}
			});
		}
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previous = subSession.getPerson();
		subSession.setPerson(anna);
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previous);
		super.tearDown();
	}

	/**
	 * A script names the person who calls it. Without a calling account, and for an agent account,
	 * which is no person, the script itself started the run.
	 */
	public void testAScriptNamesTheCallingPerson() {
		assertEquals(RunInitiator.person(anna), RunInitiator.scriptOf(anna));
		assertEquals(RunInitiator.SCRIPT, RunInitiator.scriptOf(robot));
		assertEquals(RunInitiator.SCRIPT, RunInitiator.scriptOf(null));
	}

	/**
	 * A run that the script of another run starts, for example {@code aiAgentChat} in a script tool
	 * that an MCP request calls, has the initiator of that run, not the account that executes the
	 * script. A subject that the script states does not change this.
	 */
	public void testARunStartedByTheScriptOfARunHasItsInitiator() {
		ToolContext mcpRun = ToolContext.forBackgroundRun(anna);

		try (RunSecurityBinding.Binding binding = RunSecurityBinding.bind(mcpRun.security())) {
			assertEquals(RunInitiator.MCP, ToolContext.forCurrentUser().initiator());
			assertEquals(RunInitiator.MCP, ToolContext.forCurrentUser(anna).initiator());
		}
		assertEquals("Outside a run, the script names its calling person.", RunInitiator.person(anna),
			ToolContext.forCurrentUser().initiator());
	}

	/**
	 * The stored form reads back to the same initiator, so that tables and forms show its label. A
	 * value of an unknown kind has no initiator, and its label is the value as it is.
	 */
	public void testTheStoredFormReadsBack() {
		for (RunInitiator initiator : List.of(RunInitiator.person(anna), RunInitiator.task("NightlySummary"),
			RunInitiator.MCP, RunInitiator.A2A, RunInitiator.SCRIPT)) {
			assertEquals(initiator, RunInitiator.parse(initiator.storedForm()));
		}
		assertEquals("A name may contain the separator.", RunInitiator.task("a:b"), RunInitiator.parse("task:a:b"));
		assertNull(RunInitiator.parse("robot:x"));
		assertNull(RunInitiator.parse(null));
		assertEquals("robot:x", RunInitiatorLabelProvider.INSTANCE.getLabel("robot:x"));
	}

	/** Each run states who or what started it. */
	public void testTheInitiatorIsMandatory() {
		try {
			new RunPrincipal(anna, RunEntryPoint.CHAT, null, false);
			fail("A run that does not state who started it must be refused.");
		} catch (NullPointerException expected) {
			// Expected.
		}
	}

	/** The persons, the model rights and the tool access policy that a run context is built with. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRunInitiator.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE));
	}
}
