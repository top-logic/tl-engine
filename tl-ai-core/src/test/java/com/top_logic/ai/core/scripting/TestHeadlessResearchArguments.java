/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunInitiator;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.SecurityContextProxy;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Who a research started by {@code aiResearch} acts as, and how thoroughly it researches (#767).
 *
 * <p>
 * The run itself is covered end to end by {@code TestHeadlessResearch} in tl-ai-eval, on a scripted
 * model; this pins the two rules a caller meets before anything runs.
 * </p>
 */
public class TestHeadlessResearchArguments extends BasicTestCase {

	/** The login name of the agent account that the configuration of this test links to the research agent. */
	private static final String RESEARCH_ACCOUNT = "research-agent-account";

	private static Person anna;

	private static Person ben;

	/** An agent account that no agent links. */
	private static Person robot;

	/** The agent account of the research agent, as the configuration of this test names it. */
	private static Person researchAccount;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("research-anna");
			ben = TestPerson.createPerson("research-ben");
			robot = TestPerson.createPerson("research-robot");
			researchAccount = TestPerson.createPerson(RESEARCH_ACCOUNT);
			ThreadContext.inSystemContext(TestHeadlessResearchArguments.class, () -> {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					robot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					researchAccount.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					tx.commit();
				}
			});
		}
	}

	/** A user researches for themselves; naming oneself is the same. */
	public void testAUserResearchesForThemselves() {
		assertSame(anna, HeadlessResearch.ownerOf(anna, null));
		assertSame(anna, HeadlessResearch.ownerOf(anna, ""));
		assertSame(anna, HeadlessResearch.ownerOf(anna, anna));
		assertEquals(anna, HeadlessResearch.ownerOf(anna, anna.getName()));
	}

	/** A user cannot start a research that spends another account's budget with its rights. */
	public void testAUserCannotNameAnotherAccount() {
		assertRefused(anna, ben);
		assertRefused(anna, ben.getName());
	}

	/**
	 * Without a calling account, for example in a scheduled task, the named owner is an agent account,
	 * by account or login name: no run without a person borrows the account of a person.
	 */
	public void testASystemContextNamesAnAgentAccount() {
		assertSame(robot, HeadlessResearch.ownerOf(null, robot));
		assertEquals(robot, HeadlessResearch.ownerOf(null, robot.getName()));
		assertRefused(null, ben);
		assertRefused(null, ben.getName());
		assertRefused(null, "no-such-account");
		assertRefused(null, Integer.valueOf(42));
	}

	/** Without a calling account and without a named owner, the agent account of the research agent. */
	public void testASystemContextWithoutOwnerTakesTheAccountOfTheResearchAgent() {
		assertEquals(researchAccount, HeadlessResearch.ownerOf(null, null));
	}

	/**
	 * A research names the person who calls it, and the script where no person calls. Started by
	 * the script of another run, it names who or what started that run.
	 */
	public void testAResearchNamesWhoStartedIt() {
		assertEquals(RunInitiator.person(anna), HeadlessResearch.initiatorOf(null, anna));
		assertEquals(RunInitiator.SCRIPT, HeadlessResearch.initiatorOf(null, null));
		assertEquals("An agent account is no person.", RunInitiator.SCRIPT, HeadlessResearch.initiatorOf(null, robot));

		RunInitiator task = RunInitiator.task("WeeklyFundingResearch");
		SecurityContext outer = new SecurityContextProxy(SecurityContext.UNRESTRICTED) {
			@Override
			public RunPrincipal principal() {
				return new RunPrincipal(robot, RunEntryPoint.SCHEDULED, task, true);
			}
		};
		assertEquals(task, HeadlessResearch.initiatorOf(outer, robot));
	}

	/** The skill's three levels, in any case; standard when none is named; nothing else. */
	public void testTheEffortIsOneOfTheSkillsLevels() {
		assertEquals("standard", HeadlessResearch.effortOf(null));
		assertEquals("standard", HeadlessResearch.effortOf(" "));
		assertEquals("deep", HeadlessResearch.effortOf("Deep"));
		assertEquals("quick", HeadlessResearch.effortOf(" quick "));
		try {
			HeadlessResearch.effortOf("thorough");
			fail("Not a level of the skill.");
		} catch (TopLogicException expected) {
			// Expected.
		}
	}

	/** The lead is told the skill, the effort, that nobody answers, and the question as given. */
	public void testTheLeadIsToldWhatTheSkillNeeds() {
		String prompt = HeadlessResearch.prompt("What changed?", "deep");
		assertTrue(prompt, prompt.contains("TL_deepResearch"));
		assertTrue(prompt, prompt.contains("Effort: deep."));
		assertTrue(prompt, prompt.contains("nobody can answer"));
		assertTrue(prompt, prompt.endsWith("Question:\nWhat changed?"));
	}

	private static void assertRefused(Person current, Object requested) {
		try {
			HeadlessResearch.ownerOf(current, requested);
			fail("Must be refused: " + current + " naming " + requested);
		} catch (TopLogicException expected) {
			// Expected.
		}
	}

	/** Boots the model, the persons, the rights and the configured agents of this test. */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestHeadlessResearchArguments.class),
			ModelService.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			TopLogicAgentDefinitions.Module.INSTANCE);
		String config = CustomPropertiesDecorator.createFileName(TestHeadlessResearchArguments.class);
		return PersonManagerSetup.createPersonManagerSetup(new CustomPropertiesSetup(test, config, true));
	}
}
