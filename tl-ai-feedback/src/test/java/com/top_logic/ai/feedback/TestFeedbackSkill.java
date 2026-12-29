/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.SkillDefinition;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.util.Resources;

/**
 * Test of the skill the module configures and of the tools it names, in an application without
 * settings for an issue tracker.
 */
@SuppressWarnings("javadoc")
public class TestFeedbackSkill extends TestCase {

	private static final String SKILL = "tl-feedback";

	public void testTheSkillIsWithheldWithAReason() {
		SkillDefinition skill = skill();
		assertTrue(TopLogicAgentDefinitions.getInstance().getConfigAgent("TL_SingleAgent").skills().contains(SKILL));
		assertEquals(Resources.getInstance(Locale.ENGLISH).getString(I18NConstants.NO_TRACKER),
			skill.withheldReason());
	}

	public void testTheToolsExistAndCannotAct() {
		List<String> names = skill().tools();
		assertEquals(3, names.size());
		for (String name : names) {
			Tool tool = ToolRegistryService.getInstance().getTool(name);
			assertNotNull(name, tool);
			assertNotNull(name, tool.unavailableReason(ToolContext.EMPTY));
			assertEquals(name, !name.endsWith("searchIssues"), tool.confirmEveryCall());
		}
	}

	private static SkillDefinition skill() {
		return TopLogicAgentDefinitions.getInstance().getConfigSkill(SKILL);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(new TestSuite(TestFeedbackSkill.class),
			FeedbackService.Module.INSTANCE, ToolRegistryService.Module.INSTANCE,
			TopLogicAgentDefinitions.Module.INSTANCE));
	}

}
