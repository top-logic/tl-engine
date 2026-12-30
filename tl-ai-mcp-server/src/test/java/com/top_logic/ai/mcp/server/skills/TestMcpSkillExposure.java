/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.skills;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.agent.AgentSource;
import com.top_logic.ai.core.agent.SkillDefinition;
import com.top_logic.ai.core.tools.script.QueryLanguage;
import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpSkill;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Test of the configuration check and the naming of {@link McpSkillExposure}.
 */
public class TestMcpSkillExposure extends TestCase {

	private static final Map<String, SkillDefinition> SKILLS = Map.of(
		"queryingData", skill("queryingData"),
		"QueryingData", skill("QueryingData"),
		"scripting", skill("scripting", "Rules:\n" + QueryLanguage.RULES_PLACEHOLDER + "\nSheet:\n"
			+ QueryLanguage.CHEAT_SHEET_PLACEHOLDER));

	private static final McpSkillExposure.SkillLookup LOOKUP = new McpSkillExposure.SkillLookup() {
		@Override
		public SkillDefinition configured(String name) {
			return SKILLS.get(name);
		}

		@Override
		public SkillDefinition find(McpCaller caller, String name) {
			return SKILLS.get(name);
		}
	};

	/**
	 * Creating configuration items needs the type index.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestMcpSkillExposure.class));
	}

	/**
	 * The default name follows the naming rules of the Agent Skills specification: lower case, words
	 * joined by single hyphens.
	 */
	public void testDefaultName() {
		assertEquals("querying-data", McpSkillExposure.skillName("queryingData"));
		assertEquals("my-model-exploration", McpSkillExposure.skillName("My_modelExploration"));
		assertEquals("design-html-page", McpSkillExposure.skillName("DesignHtmlPage"));
		assertEquals("get-tl-script-reference", McpSkillExposure.skillName("getTLScriptReference"));
		assertTrue(McpSkill.isValidName(McpSkillExposure.skillName("__A--b__")));
	}

	/** A name in the form of the Agent Skills specification is published as it is. */
	public void testConformingNameIsKept() {
		assertEquals("tl-query-data", McpSkillExposure.skillName("tl-query-data"));
		assertEquals("ingredient-costs-2", McpSkillExposure.skillName("ingredient-costs-2"));
	}

	/** A configured name is published as it is. */
	public void testConfiguredName() {
		List<McpSkill> skills = McpSkillExposure.resolve(List.of(entry("queryingData", "query", null)), List.of(),
			LOOKUP).announced();

		assertEquals(1, skills.size());
		assertEquals("query", skills.get(0).name());
		assertEquals("skill://query/SKILL.md", skills.get(0).uri());
	}

	/** A configured name that is no valid skill name is refused. */
	public void testAnInvalidNameIsRefused() {
		assertRefused(List.of(entry("queryingData", "Query_Data", null)), "Query_Data");
		assertRefused(List.of(entry("queryingData", "query--data", null)), "query--data");
	}

	/** Two skills may not be published under the same name. */
	public void testAClashIsRefused() {
		assertRefused(List.of(entry("queryingData", null, null), entry("QueryingData", null, null)),
			"querying-data");
	}

	/** A skill may be listed once only. */
	public void testADuplicateIsRefused() {
		assertRefused(List.of(entry("queryingData", null, null), entry("queryingData", "other", null)),
			"twice");
	}

	/** A configured description longer than the specification allows is refused. */
	public void testATooLongDescriptionIsRefused() {
		assertRefused(List.of(entry("queryingData", null, "x".repeat(McpSkill.MAX_DESCRIPTION_LENGTH + 1))),
			"description");
	}

	/** A configured description replaces the skill's own. */
	public void testConfiguredDescription() {
		McpSkill skill = McpSkillExposure.resolve(List.of(entry("queryingData", null, " For external models. ")),
			List.of(), LOOKUP).skill(null, "querying-data");

		assertEquals("For external models.", skill.description());
		assertEquals("Its content.\n", skill.body());
	}

	/**
	 * The client gets the texts of the query language, not the placeholders the application writes.
	 */
	public void testPlaceholdersAreExpanded() {
		McpSkill skill = McpSkillExposure.resolve(List.of(entry("scripting", null, null)), List.of(), LOOKUP)
			.skill(null, "scripting");

		assertEquals("Rules:\n" + QueryLanguage.RULES.strip() + "\nSheet:\n" + QueryLanguage.CHEAT_SHEET.strip() + "\n",
			skill.body());
	}

	private static void assertRefused(List<ExposedSkill> entries, String expected) {
		try {
			McpSkillExposure.resolve(entries, List.of(), LOOKUP);
			fail("Must be refused: " + entries);
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(expected));
		}
	}

	private static ExposedSkill entry(String skill, String name, String description) {
		ExposedSkill entry = TypedConfiguration.newConfigItem(ExposedSkill.class);
		entry.setSkill(skill);
		entry.setName(name);
		entry.setDescription(description);
		return entry;
	}

	private static SkillDefinition skill(String name) {
		return skill(name, "Its content.");
	}

	private static SkillDefinition skill(String name, String content) {
		return new SkillDefinition(name, "Its description.", content, List.of(), AgentSource.CONFIG);
	}
}
