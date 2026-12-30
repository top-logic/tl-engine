/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.ai.core.security.ToolAccessPolicy.PolicyServerRef;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;

/**
 * That the editor's tool assignments leave the presentation of a group alone.
 *
 * <p>
 * A {@code <tool-groups>} entry gives a group its label, description and preselection and may assign
 * tools. Removing the tools of such an entry in the editor must not drop the entry, or the group would
 * lose its label in the next saved policy.
 * </p>
 */
public class TestPolicyDraftGroupAssignments extends TestCase {

	private static final String TOOL = "mcp__docs__search";

	/** The draft copies configuration items, which resolve their types through the type index. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestPolicyDraftGroupAssignments.class)));
	}

	/** An entry that only describes a group is no assignment. */
	public void testDescribedGroupIsNoAssignment() {
		PolicyDraft draft = draft(described(ToolGroups.DATA_READ));

		assertEquals(List.of(), draft.assignedGroups());
		assertEquals("A described group without tools is free for an assignment.", ToolGroups.AGENT_AUTHORING,
			draft.unassignedGroup());
		assertTrue(draft.assignableGroups(ToolGroups.EGRESS).contains(ToolGroups.DATA_READ));
	}

	/** Removing the tools of a described group keeps its description. */
	public void testRemovingAnAssignmentKeepsTheDescription() {
		PolicyDraft draft = draft(described(ToolGroups.DATA_READ));
		draft.setAssignedTools(ToolGroups.DATA_READ, List.of(TOOL));
		assertEquals(List.of(ToolGroups.DATA_READ), draft.assignedGroups());

		draft.removeAssignment(ToolGroups.DATA_READ);

		assertEquals(List.of(), draft.assignedGroups());
		GroupMembership entry = draft.config().getToolGroups().get(ToolGroups.DATA_READ);
		assertNotNull("The entry still describes the group.", entry);
		assertEquals(List.of(), entry.getTools());
		assertNotNull(entry.getLabel());
		assertTrue(entry.isPreselected());
	}

	/** Moving an assignment away from a described group keeps that group's description. */
	public void testRenamingAnAssignmentKeepsTheDescription() {
		PolicyDraft draft = draft(described(ToolGroups.DATA_READ));
		draft.setAssignedTools(ToolGroups.DATA_READ, List.of(TOOL));

		draft.renameAssignment(ToolGroups.DATA_READ, ToolGroups.EGRESS);

		assertEquals(List.of(ToolGroups.EGRESS), draft.assignedGroups());
		assertEquals(List.of(TOOL), draft.assignedTools(ToolGroups.EGRESS));
		assertNotNull(draft.config().getToolGroups().get(ToolGroups.DATA_READ).getLabel());
	}

	/** Removing the tools of a group keeps the MCP servers whose tools belong to it. */
	public void testRemovingAnAssignmentKeepsTheServers() {
		GroupMembership entry = TypedConfiguration.newConfigItem(GroupMembership.class);
		entry.setName(ToolGroups.DATA_READ);
		PolicyServerRef server = TypedConfiguration.newConfigItem(PolicyServerRef.class);
		server.setName("docs");
		entry.getServers().add(server);
		PolicyDraft draft = draft(entry);
		draft.setAssignedTools(ToolGroups.DATA_READ, List.of(TOOL));

		draft.removeAssignment(ToolGroups.DATA_READ);

		GroupMembership kept = draft.config().getToolGroups().get(ToolGroups.DATA_READ);
		assertNotNull("The entry still assigns the tools of its server.", kept);
		assertEquals(List.of(), kept.getTools());
		assertEquals(List.of("docs"), TopLogicAgentDefinitions.toNames(kept.getServers()));
	}

	/** An entry that only assigned tools disappears with its tools. */
	public void testRemovingAPlainAssignmentDropsTheEntry() {
		PolicyDraft draft = draft();
		draft.setAssignedTools(ToolGroups.EGRESS, List.of(TOOL));

		draft.setAssignedTools(ToolGroups.EGRESS, List.of());

		assertNull(draft.config().getToolGroups().get(ToolGroups.EGRESS));
	}

	private static GroupMembership described(String group) {
		GroupMembership entry = TypedConfiguration.newConfigItem(GroupMembership.class);
		entry.setName(group);
		entry.setLabel(ResKey.text(group));
		entry.setPreselected(true);
		return entry;
	}

	private static PolicyDraft draft(GroupMembership... entries) {
		AiToolAccessService.Config<?> config = TypedConfiguration.newConfigItem(AiToolAccessService.Config.class);
		for (GroupMembership entry : entries) {
			config.getToolGroups().put(entry.getName(), entry);
		}
		return new PolicyDraft(config);
	}
}
