/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.bpml.display;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the function configured in {@link ConfigurableCondition}: reading scripts in the forms
 * used by persisted process definitions, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestConfigurableConditionFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "rule-condition";

	private static final String MESSAGE_SCRIPT = "process -> message -> $message";

	private static final String MESSAGE_TEXT = "Not allowed";

	/**
	 * {@link ConfigurableCondition.Config.AccessCondition} configured by its class name.
	 *
	 * <p>
	 * {@link Hidden}, because an application that uses the tests of this module would otherwise offer
	 * this class as a condition of a sequence flow.
	 * </p>
	 */
	@Hidden
	public static class AlwaysAccessible implements ConfigurableCondition.Config.AccessCondition {
		@Override
		public Object check(ProcessExecution process, ResKey message) {
			return Boolean.TRUE;
		}
	}

	/**
	 * Class that does not implement {@link ConfigurableCondition.Config.AccessCondition}.
	 */
	public static class NoCondition {
		// Not a condition.
	}

	public void testScripts() throws ConfigurationException {
		ConfigurableCondition.Config<?> config = readCondition(
			attribute(ConfigurableCondition.Config.CONDITION, MESSAGE_SCRIPT), messageElement(MESSAGE_TEXT));
		ResKey message = config.getMessage();
		assertNotNull(message);
		assertSame(message, instance(config.getCondition()).check(null, message));

		RuleCondition condition = instance(config);
		assertSame(message, condition.getMessage(null));
		assertFalse(condition.getTestCondition(null));
	}

	/**
	 * Script forms found in persisted process definitions: constant scripts, a lambda with fewer
	 * parameters than arguments, a text result, and a message as element content.
	 */
	public void testPersistedScriptForms() throws ConfigurationException {
		RuleCondition accessible = instance(readCondition(attribute(ConfigurableCondition.Config.CONDITION, "true")));
		assertNull(accessible.getMessage(null));
		assertTrue(accessible.getTestCondition(null));

		RuleCondition warning = instance(readCondition(attribute(ConfigurableCondition.Config.CONDITION, "false")
			+ attribute(ConfigurableCondition.Config.MESSAGE, "")
			+ attribute(ConfigurableCondition.Config.RULETYPE, RuleType.WARNING.name())));
		assertEquals(RuleType.WARNING, warning.getRuleType());
		assertEquals(I18NConstants.DEFAULT_MESSAGE_WARNING, warning.getMessage(null));

		RuleCondition error = instance(readCondition(attribute(ConfigurableCondition.Config.CONDITION, "false")));
		assertEquals(I18NConstants.DEFAULT_MESSAGE_ERROR, error.getMessage(null));

		RuleCondition hidden = instance(readCondition(attribute(ConfigurableCondition.Config.CONDITION, "false")
			+ attribute(ConfigurableCondition.Config.RULETYPE, RuleType.HIDDEN.name())));
		assertEquals(RuleType.HIDDEN, hidden.getRuleType());
		assertFalse(hidden.getTestCondition(null));

		ConfigurableCondition.Config<?> configured = readCondition(
			attribute(ConfigurableCondition.Config.CONDITION,
				"process -> if ($process == null, false, true)"),
			messageElement(MESSAGE_TEXT));
		assertEquals(configured.getMessage(), instance(configured).getMessage(null));

		RuleCondition text = instance(readCondition(attribute(ConfigurableCondition.Config.CONDITION,
			"process -> if ($process == null, 'Missing process', true)")));
		assertEquals(ResKey.text("Missing process"), text.getMessage(null));
	}

	public void testRoundTrip() throws Exception {
		ConfigurableCondition.Config<?> config = readCondition(
			attribute(ConfigurableCondition.Config.CONDITION, MESSAGE_SCRIPT), messageElement(MESSAGE_TEXT));
		String xml = toXML(TAG, ConfigurableCondition.Config.class, config);
		assertAttribute(xml, ConfigurableCondition.Config.CONDITION, MESSAGE_SCRIPT);
		assertEquals(config, read(TAG, ConfigurableCondition.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		ConfigurableCondition.Config<?> config =
			readCondition(attribute(ConfigurableCondition.Config.CONDITION, AlwaysAccessible.class.getName()));
		assertTrue(instance(config.getCondition()) instanceof AlwaysAccessible);
		assertNull(instance(config).getMessage(null));

		ConfigurableCondition.Config<?> copy =
			read(TAG, ConfigurableCondition.Config.class, toXML(TAG, ConfigurableCondition.Config.class, config));
		assertTrue(instance(copy.getCondition()) instanceof AlwaysAccessible);
	}

	public void testNonImplementingClass() {
		String className = NoCondition.class.getName();
		try {
			readCondition(attribute(ConfigurableCondition.Config.CONDITION, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readCondition(attribute(ConfigurableCondition.Config.CONDITION, "process -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static String messageElement(String text) {
		return "<" + ConfigurableCondition.Config.MESSAGE + "><en>" + text + "</en></"
			+ ConfigurableCondition.Config.MESSAGE + ">";
	}

	private static ConfigurableCondition.Config<?> readCondition(String attributes) throws ConfigurationException {
		return readCondition(attributes, "");
	}

	private static ConfigurableCondition.Config<?> readCondition(String attributes, String content)
			throws ConfigurationException {
		return read(TAG, ConfigurableCondition.Config.class,
			"<" + TAG + attribute(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, ConfigurableCondition.class.getName()) + attributes + ">" + content
				+ "</" + TAG + ">");
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestConfigurableConditionFunctions.class, getModules()));
	}

}
