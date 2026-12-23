/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution.service;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.ComponentTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.knowledge.gui.layout.person.AnonymousAccountDisabled;
import com.top_logic.knowledge.gui.layout.person.I18NConstants;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.CombinedExecutabilityRule;
import com.top_logic.tool.execution.ExecutabilityCheck;
import com.top_logic.tool.execution.ExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Tests {@link ConfiguredApprovalRule} with checks that do not depend on a user interface, and with
 * {@link ExecutabilityRule}s deciding on a {@link LayoutComponent}.
 */
public class TestConfiguredApprovalRule extends BasicTestCase {

	private static final String COMMAND = "edit";

	private static final ApprovalContext FOREIGN = () -> ComponentName.newName("my.view.xml", "view");

	/** Rule executable in a component only. */
	public static class NeedsComponent implements ExecutabilityRule {
		@Override
		public ExecutableState isExecutable(LayoutComponent component, Object model, Map<String, Object> arguments) {
			return component == null ? ExecutableState.NO_EXEC_NOT_SUPPORTED : ExecutableState.EXECUTABLE;
		}
	}

	/** Rule that allows the execution, also without a component. */
	public static class Allowing implements ExecutabilityRule {
		@Override
		public ExecutableState isExecutable(LayoutComponent component, Object model, Map<String, Object> arguments) {
			return ExecutableState.EXECUTABLE;
		}
	}

	/** Rule hiding a command. */
	public static class Hiding implements ExecutabilityRule {
		@Override
		public ExecutableState isExecutable(LayoutComponent component, Object model, Map<String, Object> arguments) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
	}

	/** Check that must not be evaluated. */
	public static class Failing implements ExecutabilityCheck {
		@Override
		public ExecutableState isExecutable(ApprovalContext context, Object model, Map<String, Object> arguments) {
			throw new AssertionError("Not evaluated after a hidden state.");
		}
	}

	/**
	 * The anonymous account is protected without any user interface, and in each of them.
	 */
	public void testAnonymousAccount() throws ConfigurationException {
		ConfiguredApprovalRule rule = rule(AnonymousAccountDisabled.class);
		PersonManager persons = PersonManager.getManager();

		for (ApprovalContext context : new ApprovalContext[] { null, FOREIGN, component() }) {
			ExecutableState denied = check(rule, context, persons.getAnonymous());
			assertTrue(denied.isDisabled());
			assertEquals(I18NConstants.ERROR_NOT_EXECUTABLE_FOR_ANONYMOUS_ACCOUNT, denied.getI18NReasonKey());

			assertSame(ExecutableState.EXECUTABLE, check(rule, context, persons.getRoot()));
			assertSame(ExecutableState.EXECUTABLE, check(rule, context, null));
		}
	}

	/**
	 * A check independent of the user interface can be used in the rules of a classic command.
	 */
	public void testCheckInCommand() throws ConfigurationException {
		CommandHandler.ExecutabilityConfig config =
			TypedConfiguration.newConfigItem(CommandHandler.ExecutabilityConfig.class);
		config.getExecutability().add(config(AnonymousAccountDisabled.class));
		config.getExecutability().add(config(NeedsComponent.class));
		ExecutabilityRule rule =
			CombinedExecutabilityRule.combine(TypedConfigUtil.createInstanceList(config.getExecutability()));

		PersonManager persons = PersonManager.getManager();
		assertTrue(rule.isExecutable(component(), persons.getAnonymous(), noArguments()).isDisabled());
		assertSame(ExecutableState.EXECUTABLE, rule.isExecutable(component(), persons.getRoot(), noArguments()));
	}

	/**
	 * A rule of a component receives the component, or <code>null</code> without a context.
	 */
	public void testRuleOfComponent() throws ConfigurationException {
		ConfiguredApprovalRule rule = rule(NeedsComponent.class);

		assertSame(ExecutableState.EXECUTABLE, check(rule, component(), "model"));
		assertSame(ExecutableState.NO_EXEC_NOT_SUPPORTED, check(rule, null, "model"));
	}

	/**
	 * A rule of a component cannot decide in the context of another user interface: the execution is
	 * denied, even if the rule allows it without a component.
	 */
	public void testRuleOfComponentInForeignContext() throws ConfigurationException {
		ConfiguredApprovalRule rule = rule(Allowing.class);

		assertSame(ExecutableState.EXECUTABLE, check(rule, null, "model"));
		assertSame(ExecutableState.NO_EXEC_NOT_SUPPORTED, check(rule, FOREIGN, "model"));
	}

	/**
	 * Rules of both kinds are combined in order: the strongest restriction wins, and nothing is
	 * evaluated after a hidden state.
	 */
	public void testCombination() throws ConfigurationException {
		Object anonymous = PersonManager.getManager().getAnonymous();

		assertSame("Without a rule, everything is allowed.", ExecutableState.EXECUTABLE,
			check(rule(), null, anonymous));

		assertEquals("The first of equally strong restrictions.",
			I18NConstants.ERROR_NOT_EXECUTABLE_FOR_ANONYMOUS_ACCOUNT,
			check(rule(AnonymousAccountDisabled.class, NeedsComponent.class), null, anonymous).getI18NReasonKey());
		assertSame("The first of equally strong restrictions.", ExecutableState.NO_EXEC_NOT_SUPPORTED,
			check(rule(NeedsComponent.class, AnonymousAccountDisabled.class), null, anonymous));

		assertSame("Hidden is stronger than disabled.", ExecutableState.NOT_EXEC_HIDDEN,
			check(rule(AnonymousAccountDisabled.class, Hiding.class, Failing.class), null, anonymous));
	}

	private static LayoutComponent component() {
		return ComponentTestUtils.newSimpleComponent("component", "header", "content");
	}

	private static ExecutableState check(ConfiguredApprovalRule rule, ApprovalContext context, Object model) {
		return rule.isExecutable(context, SimpleBoundCommandGroup.WRITE, COMMAND, model, noArguments());
	}

	private static Map<String, Object> noArguments() {
		return Collections.emptyMap();
	}

	@SafeVarargs
	private static ConfiguredApprovalRule rule(Class<? extends ExecutabilityCheck>... checks)
			throws ConfigurationException {
		ConfiguredApprovalRule.Config config = TypedConfiguration.newConfigItem(ConfiguredApprovalRule.Config.class);
		for (Class<? extends ExecutabilityCheck> check : List.of(checks)) {
			config.getExecutability().add(config(check));
		}
		return new ConfiguredApprovalRule(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	private static <T extends ExecutabilityCheck> PolymorphicConfiguration<T> config(Class<T> check)
			throws ConfigurationException {
		return TypedConfiguration.createConfigItemForImplementationClass(check);
	}

	/**
	 * The suite of tests to run.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestConfiguredApprovalRule.class));
	}

}
