/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.AgentCapabilities.AgentGraph;
import com.top_logic.ai.core.agent.AgentCapabilities.Unusable;
import com.top_logic.ai.core.agent.skills.Skill;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.provider.ToolLoading;
import com.top_logic.ai.core.tools.DynamicToolCatalog;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.interaction.SkillTool;
import com.top_logic.ai.core.tools.introspection.ListToolsTool;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;

/**
 * Tests that a skill is offered under its {@link SkillDefinition#condition() condition} only, at every
 * place that offers it to an agent.
 */
public class TestSkillCondition extends TestCase {

	private static final String SKILL = "report-problem";

	private static final String OTHER = "other";

	private static final String TOOL = "problems.report";

	private static final String REASON = "No system for problems is set up.";

	/** What the condition of {@link #SKILL} answers. */
	private Object _answer = Boolean.TRUE;

	/** Whether the tools are permitted. */
	private boolean _permitted = true;

	/** A skill whose condition is met is offered like any other. */
	public void testMet() {
		AgentCapabilities capabilities = capabilities();
		assertNull(capabilities.unusableReason(skill()));
		assertTrue(catalog(capabilities).contains("- `" + SKILL + "`"));
		assertTrue(load(skillTool(capabilities)).contains("content of " + SKILL));
	}

	/** Every place leaves the skill out and tells the reason of the condition. */
	public void testNotMet() {
		_answer = REASON;
		AgentCapabilities capabilities = capabilities();

		Unusable unusable = capabilities.unusableReason(skill());
		assertEquals(Unusable.Cause.CONDITION_NOT_MET, unusable.cause());
		assertEquals(REASON, unusable.message());
		assertFalse(unusable.aboutCapabilities());

		String catalog = catalog(capabilities);
		assertFalse(catalog, catalog.contains(SKILL));
		assertTrue(catalog, catalog.contains("- `" + OTHER + "`"));

		SkillTool skillTool = skillTool(capabilities);
		assertEquals("Skill '" + SKILL + "' is carried by this agent but withheld at present. " + REASON + " "
			+ AgentCapabilities.NO_CONDITION_GUESSING + " Available: [" + OTHER + "]", load(skillTool));
		assertEquals(Set.of(OTHER), skillTool.offeredSkills());
		assertEquals(Set.of(), skillTool.loadedSkills());

		String listed = list(capabilities, skillTool);
		assertTrue(listed, listed.contains(
			"- `" + SKILL + "` [withheld] - not offered at present, which is not a permission problem. " + REASON));
	}

	/** A condition that cannot be evaluated keeps the skill from being offered. */
	public void testFailing() {
		_answer = new IllegalStateException("Secret detail");
		AgentCapabilities capabilities = capabilities();

		assertFalse(catalog(capabilities).contains(SKILL));
		String answer = load(skillTool(capabilities));
		assertTrue(answer, answer.contains(SkillDefinition.CONDITION_FAILED));
		assertFalse(answer, answer.contains("Secret detail"));
	}

	/** The condition is asked before the permissions, which are asked nevertheless. */
	public void testPermissionsStillHold() {
		_permitted = false;
		assertEquals(Unusable.Cause.NO_REACHABLE_TOOL, capabilities().unusableReason(skill()).cause());
		assertFalse(catalog(capabilities()).contains("- `" + SKILL + "`"));

		_answer = REASON;
		String catalog = catalog(capabilities());
		assertFalse("No grant makes the skill available: " + catalog, catalog.contains(ToolGroups.EGRESS));
		SkillTool skillTool = skillTool(capabilities());
		_answer = Boolean.TRUE;
		assertFalse("The denied skill does not come back with its condition.", load(skillTool).contains("content of"));
	}

	/** The skill tool of a chat serves later turns, so it asks the condition at each loading. */
	public void testAnswerChangesDuringTheSession() {
		SkillTool skillTool = skillTool(capabilities());
		_answer = REASON;
		assertTrue(load(skillTool).contains(REASON));

		_answer = Boolean.TRUE;
		assertTrue(load(skillTool).contains("content of " + SKILL));

		_answer = REASON;
		assertEquals("A loaded skill stays loaded.", Set.of(OTHER, SKILL), skillTool.offeredSkills());
		assertTrue(load(skillTool).contains("already loaded"));
	}

	/** A skill an earlier run loaded is not restored when it is not offered any more. */
	public void testNotRestored() {
		_answer = REASON;
		DynamicToolCatalog catalog = emptyCatalog();
		AgentCapabilities capabilities = capabilities();
		new SkillTool(skills(capabilities), catalog, registry()::get, capabilities.permitted(), Set.of(SKILL));
		assertNull(catalog.getTool(TOOL));
	}

	/** A model that is given the tools of all skills up front does not get those of the skill. */
	public void testToolsAreNotGivenUpFront() {
		_answer = REASON;
		assertNull(upFront().getTool(TOOL));

		_answer = Boolean.TRUE;
		assertNotNull(upFront().getTool(TOOL));
	}

	/** The tools of the skill do not make a delegate useful that carries nothing else. */
	public void testDelegate() {
		AgentCapabilities capabilities = capabilities();
		assertEquals(1, capabilities.reachableTools(agent()).size());

		_answer = REASON;
		assertEquals(0, capabilities.reachableTools(agent()).size());
	}

	private DynamicToolCatalog upFront() {
		DynamicToolCatalog catalog = emptyCatalog();
		AgentCapabilities capabilities = capabilities();
		new SkillTool(skills(capabilities), catalog, registry()::get, capabilities.permitted(), Set.of());
		catalog.offer(ToolLoading.UPFRONT, List.of(), capabilities.permitted());
		return catalog;
	}

	private String catalog(AgentCapabilities capabilities) {
		return AgentFactory.skillCatalog("agent", List.of(OTHER, SKILL), List.of(), graph()::skill, capabilities);
	}

	private String list(AgentCapabilities capabilities, SkillTool skillTool) {
		ToolContext context = new ToolContext(security(), ApprovalCallback.AUTO_APPROVE);
		return new ListToolsTool("agent", List.of(), List.of(graph().skill(OTHER), skill()), skillTool)
			.execute(Map.of(), context).text();
	}

	private static String load(SkillTool skillTool) {
		return skillTool.loadSkill(SKILL).text();
	}

	private SkillTool skillTool(AgentCapabilities capabilities) {
		return new SkillTool(skills(capabilities), emptyCatalog(), registry()::get, capabilities.permitted(), null,
			AgentFactory.absenceReason(agent(), capabilities));
	}

	private Map<String, Skill> skills(AgentCapabilities capabilities) {
		return AgentFactory.buildSkillMap(agent().skills(), graph()::skill, capabilities);
	}

	private static DynamicToolCatalog emptyCatalog() {
		return new DynamicToolCatalog(new ToolCatalog().freeze());
	}

	private AgentCapabilities capabilities() {
		return new AgentCapabilities(registry()::get, security(), graph());
	}

	private SecurityContext security() {
		return new SecurityContext() {
			@Override
			public boolean hasToolPermission(Tool tool) {
				return _permitted;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}
		};
	}

	private SkillDefinition skill() {
		return new SkillDefinition(SKILL, SKILL, "content of " + SKILL, List.of(TOOL), AgentSource.CONFIG, () -> {
			if (_answer instanceof RuntimeException failure) {
				throw failure;
			}
			return _answer;
		});
	}

	private static AgentDefinition agent() {
		return new AgentDefinition("agent", null, "agent", null, "", List.of(), List.of(), List.of(OTHER, SKILL),
			List.of(), AgentSource.CONFIG);
	}

	private AgentGraph graph() {
		return new AgentGraph() {
			@Override
			public AgentDefinition agent(String name) {
				return null;
			}

			@Override
			public SkillDefinition skill(String name) {
				return SKILL.equals(name) ? TestSkillCondition.this.skill()
					: OTHER.equals(name)
						? new SkillDefinition(OTHER, OTHER, "content of " + OTHER, List.of(), AgentSource.CONFIG) : null;
			}

			@Override
			public List<Tool> mcpTools(String serverName) {
				return null;
			}
		};
	}

	private static Map<String, Tool> registry() {
		Map<String, Tool> registry = new HashMap<>();
		registry.put(TOOL, ToolStubs.builder(TOOL).group(ToolGroups.EGRESS).build());
		return registry;
	}
}
