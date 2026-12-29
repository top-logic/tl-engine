/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.filter.CommandOfComponent;
import com.top_logic.tool.execution.service.filter.ExecutionContextFilter.MatchResult;

/**
 * Tests that {@link CommandApprovalRule}s work with an {@link ApprovalContext} of any user
 * interface.
 */
public class TestApprovalContext extends TestCase {

	private static final String COMMAND = "delete";

	private static final ComponentName VIEW = ComponentName.newName("my.view.xml", "view");

	private static final ApprovalContext CONTEXT = () -> VIEW;

	/**
	 * Combined rules are all asked with the context of the check.
	 */
	public void testCombinedRules() {
		List<ApprovalContext> asked = new ArrayList<>();
		CommandApprovalRule allow = new CommandApprovalRule() {
			@Override
			public ExecutableState isExecutable(ApprovalContext component, BoundCommandGroup commandGroup,
					String commandId, Object model, Map<String, Object> arguments) {
				asked.add(component);
				return ExecutableState.EXECUTABLE;
			}
		};
		CommandApprovalRule deny = new CommandApprovalRule() {
			@Override
			public ExecutableState isExecutable(ApprovalContext component, BoundCommandGroup commandGroup,
					String commandId, Object model, Map<String, Object> arguments) {
				asked.add(component);
				return ExecutableState.NO_EXEC_PERMISSION;
			}
		};

		CommandApprovalRule combined = CommandApprovalRule.ALLOW.combine(allow).combine(deny);

		assertFalse(check(combined, CONTEXT));
		assertEquals(Arrays.asList(CONTEXT, CONTEXT), asked);

		asked.clear();
		assertFalse("Check without context.", check(combined, null));
		assertEquals(Arrays.asList(null, null), asked);
	}

	private static boolean check(CommandApprovalRule rule, ApprovalContext context) {
		return rule
			.isExecutable(context, SimpleBoundCommandGroup.DELETE, COMMAND, new Object(), Collections.emptyMap())
			.isExecutable();
	}

	/**
	 * A rule can be restricted to a part of the user interface by its name.
	 */
	public void testNameOfContext() {
		CommandOfComponent.Config config = TypedConfiguration.newConfigItem(CommandOfComponent.Config.class);
		config.update(config.descriptor().getProperty("component"), VIEW);
		CommandOfComponent filter =
			new CommandOfComponent(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		assertEquals(MatchResult.MATCHES, match(filter, CONTEXT));
		assertEquals(MatchResult.NOT_MATCHES, match(filter, () -> ComponentName.newName("other.view.xml", "view")));
		assertEquals(MatchResult.NOT_MATCHES, match(filter, null));
	}

	private static MatchResult match(CommandOfComponent filter, ApprovalContext context) {
		return filter.matchesExecutionContext(context, SimpleBoundCommandGroup.DELETE, COMMAND);
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup
			.setupModule(ServiceTestSetup.createSetup(TestApprovalContext.class, TypeIndex.Module.INSTANCE));
	}

}
