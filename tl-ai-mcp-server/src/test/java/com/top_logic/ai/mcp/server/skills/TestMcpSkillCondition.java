/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.skills;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentSource;
import com.top_logic.ai.core.agent.SkillCondition;
import com.top_logic.ai.core.agent.SkillDefinition;
import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpSkillSource;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the MCP server offers a skill with a {@link SkillDefinition#condition() condition} only
 * to a caller for whose account the condition is met.
 */
public class TestMcpSkillCondition extends BasicTestCase {

	/** The accounts the condition was evaluated for. */
	private final List<Person> _asked = new ArrayList<>();

	/** The published skill is decided for the account of each request. */
	public void testOfferedToTheCaller() {
		McpSkillSource skills = source(() -> {
			_asked.add(TLContext.currentUser());
			return Boolean.TRUE;
		});

		assertEquals(1, skills.announced().size());
		assertEquals("Without a caller, there is nobody to decide it for.", List.of(), _asked);

		assertEquals(1, skills.skills(caller()).size());
		assertNotNull(skills.skill(caller(), "my-skill"));
		assertEquals(List.of(root(), root()), _asked);
	}

	/** A skill whose condition is not met is neither listed nor read. */
	public void testNotOffered() {
		assertNotOffered(() -> "No system is set up.");
		assertNotOffered(() -> Boolean.FALSE);
	}

	/** A condition that cannot be evaluated keeps the skill from being published. */
	public void testFailing() {
		assertNotOffered(() -> {
			throw new IllegalStateException("Broken.");
		});
	}

	private static void assertNotOffered(SkillCondition condition) {
		McpSkillSource skills = source(condition);
		assertEquals(List.of(), skills.skills(caller()));
		assertNull(skills.skill(caller(), "my-skill"));
	}

	private static McpSkillSource source(SkillCondition condition) {
		SkillDefinition skill =
			new SkillDefinition("my-skill", "Its description.", "Its content.", List.of(), AgentSource.CONFIG, condition);
		ExposedSkill entry = TypedConfiguration.newConfigItem(ExposedSkill.class);
		entry.setSkill(skill.name());
		return McpSkillExposure.resolve(List.of(entry), List.of(), new McpSkillExposure.SkillLookup() {
			@Override
			public SkillDefinition configured(String name) {
				return skill;
			}

			@Override
			public SkillDefinition find(McpCaller caller, String name) {
				return skill;
			}
		});
	}

	private static McpCaller caller() {
		return new McpCaller(root(), null);
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/** The services an account needs. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestMcpSkillCondition.class), ModelService.Module.INSTANCE));
	}
}
