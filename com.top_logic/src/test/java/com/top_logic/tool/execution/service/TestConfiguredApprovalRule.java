/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution.service;

import java.util.Collections;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.ComponentTestUtils;
import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.filter.CommandOfComponent;
import com.top_logic.tool.execution.service.filter.CommandWithGroup;

/**
 * Test of the contexts in which a {@link ConfiguredApprovalRule} applies, with the filters
 * {@link CommandWithGroup} and {@link CommandOfComponent}.
 *
 * <p>
 * All rules under test refuse the execution in each context in which they apply, see
 * {@link Refuse}.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestConfiguredApprovalRule extends TestCase {

	private static final BoundCommandGroup WRITE = SimpleBoundCommandGroup.WRITE;

	private static final BoundCommandGroup READ = SimpleBoundCommandGroup.READ;

	private static final String WRITE_GROUP = "<command-with-group command-group='Write'/>";

	private static final String COMMAND_A = "commandA";

	private static final String COMMAND_B = "commandB";

	private static final String OTHER_COMMAND = "otherCommand";

	private static final String COMPONENT = "testComponent";

	private static final String OTHER_COMPONENT = "otherComponent";

	/** Value for a request that is no command with an ID. */
	private static final String NO_COMMAND = null;

	public void testExcludedCommand() throws ConfigurationException {
		CommandApprovalRule rule = rule(WRITE_GROUP, command(COMMAND_A));

		assertRefused(rule, null, WRITE, NO_COMMAND);
		assertAllowed(rule, null, WRITE, COMMAND_A);
		assertRefused(rule, null, WRITE, OTHER_COMMAND);
	}

	public void testSeveralExcludedCommands() throws ConfigurationException {
		CommandApprovalRule rule = rule(WRITE_GROUP, command(COMMAND_A) + command(COMMAND_B));

		assertRefused(rule, null, WRITE, NO_COMMAND);
		assertAllowed(rule, null, WRITE, COMMAND_A);
		assertAllowed(rule, null, WRITE, COMMAND_B);
		assertRefused(rule, null, WRITE, OTHER_COMMAND);
	}

	/**
	 * Without contexts, the rule applies everywhere except in the excluded contexts.
	 */
	public void testExcludedCommandWithoutContexts() throws ConfigurationException {
		CommandApprovalRule rule = rule("", command(COMMAND_A));

		assertRefused(rule, null, READ, NO_COMMAND);
		assertAllowed(rule, null, READ, COMMAND_A);
		assertRefused(rule, null, READ, OTHER_COMMAND);
	}

	public void testCommandAsContext() throws ConfigurationException {
		CommandApprovalRule rule = rule(command(COMMAND_A), "");

		assertAllowed(rule, null, WRITE, NO_COMMAND);
		assertRefused(rule, null, WRITE, COMMAND_A);
		assertAllowed(rule, null, WRITE, OTHER_COMMAND);
	}

	/**
	 * A command ID among several contexts does not prevent the match of another context.
	 */
	public void testCommandAmongContexts() throws ConfigurationException {
		CommandApprovalRule rule = rule(command(COMMAND_A) + WRITE_GROUP, "");

		assertRefused(rule, null, WRITE, NO_COMMAND);
		assertRefused(rule, null, READ, COMMAND_A);
		assertAllowed(rule, null, READ, NO_COMMAND);
	}

	public void testExcludedComponent() throws ConfigurationException {
		CommandApprovalRule rule = rule(WRITE_GROUP, "<command-of-component component='" + COMPONENT + "'/>");

		LayoutComponent excluded = component(COMPONENT);
		assertAllowed(rule, excluded, WRITE, NO_COMMAND);
		assertAllowed(rule, excluded, WRITE, COMMAND_A);

		LayoutComponent other = component(OTHER_COMPONENT);
		assertRefused(rule, other, WRITE, NO_COMMAND);
		assertRefused(rule, other, WRITE, COMMAND_A);

		assertRefused(rule, null, WRITE, NO_COMMAND);
	}

	public void testExcludedCommandOfComponent() throws ConfigurationException {
		CommandApprovalRule rule = rule(WRITE_GROUP,
			"<command-of-component command-id='" + COMMAND_A + "' component='" + COMPONENT + "'/>");

		LayoutComponent excluded = component(COMPONENT);
		assertRefused(rule, excluded, WRITE, NO_COMMAND);
		assertAllowed(rule, excluded, WRITE, COMMAND_A);
		assertRefused(rule, excluded, WRITE, OTHER_COMMAND);

		assertRefused(rule, component(OTHER_COMPONENT), WRITE, COMMAND_A);
	}

	public void testOtherGroupIsNotChecked() throws ConfigurationException {
		CommandApprovalRule rule = rule(WRITE_GROUP, command(COMMAND_A));

		assertAllowed(rule, null, READ, NO_COMMAND);
		assertAllowed(rule, null, READ, COMMAND_A);
		assertAllowed(rule, null, READ, OTHER_COMMAND);
	}

	private static void assertRefused(CommandApprovalRule rule, LayoutComponent component, BoundCommandGroup group,
			String commandId) {
		assertFalse("Rule not applied.", isExecutable(rule, component, group, commandId));
	}

	private static void assertAllowed(CommandApprovalRule rule, LayoutComponent component, BoundCommandGroup group,
			String commandId) {
		assertTrue("Rule applied.", isExecutable(rule, component, group, commandId));
	}

	private static boolean isExecutable(CommandApprovalRule rule, LayoutComponent component, BoundCommandGroup group,
			String commandId) {
		return rule.isExecutable(component, group, commandId, new Object(), Collections.emptyMap()).isExecutable();
	}

	private static LayoutComponent component(String name) {
		return ComponentTestUtils.newSimpleComponent(name, "", "");
	}

	private static String command(String commandId) {
		return "<command-of-component command-id='" + commandId + "'/>";
	}

	/**
	 * Creates a rule that refuses the execution in the given contexts except the excluded ones.
	 */
	private static CommandApprovalRule rule(String contexts, String excludedContexts) throws ConfigurationException {
		String xml = "<rule>"
			+ "<contexts>" + contexts + "</contexts>"
			+ "<excluded-contexts>" + excludedContexts + "</excluded-contexts>"
			+ "<executability><rule class='" + Refuse.class.getName() + "'/></executability>"
			+ "</rule>";
		ConfiguredApprovalRule.Config config = TypedConfiguration.parse("rule", ConfiguredApprovalRule.Config.class,
			CharacterContents.newContent(xml));
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * {@link ExecutabilityRule} that refuses every execution.
	 */
	public static class Refuse implements ExecutabilityRule {
		@Override
		public ExecutableState isExecutable(LayoutComponent component, Object model, Map<String, Object> someValues) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestConfiguredApprovalRule.class), CommandGroupRegistry.Module.INSTANCE));
	}

}
