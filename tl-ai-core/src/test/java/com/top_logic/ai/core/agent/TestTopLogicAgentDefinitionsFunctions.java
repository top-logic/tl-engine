/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.agent.TopLogicAgentDefinitions.FactConfig;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link FactConfig#getValue() value} of a fact of an agent: reading scripts, writing
 * them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestTopLogicAgentDefinitionsFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "fact";

	private static final String VALUE_SCRIPT = "'ACME'";

	/**
	 * {@link FactConfig.Value} configured by its class name.
	 */
	public static class Constant implements FactConfig.Value {
		@Override
		public Object value() {
			return "constant";
		}
	}

	/**
	 * Class that does not implement {@link FactConfig.Value}.
	 */
	public static class NoValue {
		// Not a function.
	}

	public void testScript() throws ConfigurationException {
		FactConfig config = readFact(attribute(FactConfig.VALUE, VALUE_SCRIPT), "");
		assertEquals("ACME", instance(config.getValue()).value());
	}

	/**
	 * Script form of the configurations: an expression without arguments as element content, whose
	 * result is no string.
	 */
	public void testElementContent() throws ConfigurationException {
		FactConfig config = readFact("", "<" + FactConfig.VALUE + ">list(1, 2).size()</" + FactConfig.VALUE + ">");
		assertEquals(2, ((Number) instance(config.getValue()).value()).intValue());
	}

	/**
	 * A script calling a function of the agent module, as an agent of the evaluation does, is read
	 * and written back unchanged.
	 */
	public void testToolCallRoundTrip() throws Exception {
		String script = "aiCallTool(\"framework-wiring.listFrameworkAgents\", null)";
		FactConfig config = readFact("", "<" + FactConfig.VALUE + ">" + script + "</" + FactConfig.VALUE + ">");
		String xml = toXML(TAG, FactConfig.class, config);
		assertContainsScript(xml, script);
		assertEquals(config, read(TAG, FactConfig.class, xml));
	}

	public void testRoundTrip() throws Exception {
		FactConfig config = readFact(attribute(FactConfig.VALUE, VALUE_SCRIPT), "");
		String xml = toXML(TAG, FactConfig.class, config);
		assertAttribute(xml, FactConfig.VALUE, VALUE_SCRIPT);
		assertEquals(config, read(TAG, FactConfig.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		FactConfig config = readFact(attribute(FactConfig.VALUE, Constant.class.getName()), "");
		assertEquals("constant", instance(config.getValue()).value());

		FactConfig copy = read(TAG, FactConfig.class, toXML(TAG, FactConfig.class, config));
		assertTrue(instance(copy.getValue()) instanceof Constant);
	}

	public void testNonImplementingClass() {
		String className = NoValue.class.getName();
		try {
			readFact(attribute(FactConfig.VALUE, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readFact(attribute(FactConfig.VALUE, "1 +"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static FactConfig readFact(String attributes, String content) throws ConfigurationException {
		return read(TAG, FactConfig.class, "<" + TAG + attribute(NamedConfigMandatory.NAME_ATTRIBUTE, "Tenant")
			+ attributes + ">" + content + "</" + TAG + ">");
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
			ServiceTestSetup.createSetup(TestTopLogicAgentDefinitionsFunctions.class, getModules()));
	}

}
