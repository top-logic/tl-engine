/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.I18NConstants;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;

/**
 * Tests the warnings of {@link PolicyChecks} about the policy being edited.
 */
public class TestPolicyChecks extends TestCase {

	private static final String TOOL = "mcp__docs__search";

	/** The checked policy consists of configuration items, which need the type index. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestPolicyChecks.class)));
	}

	/** A tool assigned to two groups is reported while the policy is edited, not only at the start. */
	public void testToolInSeveralGroups() {
		PolicyDraft draft = new PolicyDraft(TypedConfiguration.newConfigItem(AiToolAccessService.Config.class));
		draft.setAssignedTools(ToolGroups.EGRESS, List.of(TOOL));
		assertEquals(List.of(), warnings(draft));

		draft.setAssignedTools(ToolGroups.DATA_READ, List.of(TOOL));

		assertEquals(
			List.of(I18NConstants.WARN_TOOL_IN_SEVERAL_GROUPS__TOOL_GROUPS_EFFECTIVE.fill(TOOL,
				ToolGroups.EGRESS + ", " + ToolGroups.DATA_READ, ToolGroups.DATA_READ)),
			warnings(draft));
	}

	private static List<ResKey> warnings(PolicyDraft draft) {
		return PolicyChecks.warnings(draft.config(), Set.of(), Set.of());
	}

}
