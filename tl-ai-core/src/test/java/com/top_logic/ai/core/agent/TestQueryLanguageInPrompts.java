/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.skills.Skill;
import com.top_logic.ai.core.provider.AgentModelAssignment;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.tools.script.QueryLanguage;
import com.top_logic.util.model.ModelService;

/**
 * That the shipped agents and skills reach a model with the shared texts of {@link QueryLanguage} in
 * place of their placeholders.
 */
public class TestQueryLanguageInPrompts extends BasicTestCase {

	/** What every placeholder of a prompt starts with. */
	private static final String PLACEHOLDER_START = "<<";

	private static final String SCRIPT_AGENT = "TL_ScriptWriter";

	private static final String SCRIPT_SKILL = "tl-change-data";

	private static final AgentModelAssignment ASSIGNMENT = new AgentModelAssignment(new ModelRef(null, "test-model"),
		null, null, null, null, null, null, null, null, null, null, null, null);

	/** No agent sends a placeholder, and the script agent has the language rules. */
	public void testSystemPrompts() {
		TopLogicAgentDefinitions definitions = TopLogicAgentDefinitions.getInstance();
		for (AgentDefinition agent : definitions.getAllConfigAgents().values()) {
			String prompt = prompt(agent);
			assertFalse(agent.name() + ": " + prompt, prompt.contains(PLACEHOLDER_START));
		}
		assertContains(QueryLanguage.RULES.strip(), prompt(definitions.getConfigAgent(SCRIPT_AGENT)));
	}

	/** No skill hands over a placeholder, and the skill for changes has the whole sheet, once. */
	public void testSkills() {
		TopLogicAgentDefinitions definitions = TopLogicAgentDefinitions.getInstance();
		List<String> names = List.copyOf(definitions.getAllConfigSkills().keySet());
		Map<String, Skill> skills = AgentFactory.buildSkillMap(names, definitions::getConfigSkill, capabilities());

		assertTrue(skills.keySet().toString(), skills.containsKey(SCRIPT_SKILL));
		for (Map.Entry<String, Skill> skill : skills.entrySet()) {
			assertFalse(skill.getKey(), skill.getValue().content().contains(PLACEHOLDER_START));
		}
		String content = skills.get(SCRIPT_SKILL).content();
		assertContains(QueryLanguage.CHEAT_SHEET.strip(), content);
		String rules = QueryLanguage.RULES;
		assertEquals("The rules occur once.", content.indexOf(rules), content.lastIndexOf(rules));
	}

	private static String prompt(AgentDefinition agent) {
		return AgentFactory.getInstance().buildConfig(agent, ASSIGNMENT, capabilities(), null).systemPrompt();
	}

	private static AgentCapabilities capabilities() {
		return AgentCapabilities.forRun(ToolContext.unrestricted().security());
	}

	/** The services the prompt of a run is composed with. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestQueryLanguageInPrompts.class),
				ModelService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE));
	}
}
