/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the functions of a {@link SubjectTypeConfig}: the {@link SubjectTypeConfig.Fact#getValue()
 * value of a fact} and the {@link SubjectTypeConfig#getInstructions() instructions}, reading
 * scripts, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestSubjectTypeConfigFunctions extends AbstractConfiguredFunctionTest {

	private static final String PERSON = "tl.accounts:Person";

	private static final String FACT_SCRIPT = "p -> $p.get(`tl.accounts:Person#name`)";

	private static final String INSTRUCTIONS_SCRIPT = "e -> \"Name the date and the room of an event.\"";

	/**
	 * {@link SubjectTypeConfig.Fact.Value} configured by its class name.
	 */
	public static class Kind implements SubjectTypeConfig.Fact.Value {
		@Override
		public Object value(TLObject subject) {
			return subject.tType().getName();
		}
	}

	/**
	 * {@link SubjectTypeConfig.Instructions} configured by its class name.
	 */
	public static class Rule implements SubjectTypeConfig.Instructions {
		@Override
		public String instructions(TLObject subject) {
			return "Be brief.";
		}
	}

	/**
	 * Class that implements none of the function interfaces.
	 */
	public static class NoFunction {
		// Not a function.
	}

	public void testScripts() throws ConfigurationException {
		SubjectTypeConfig config = readEntry(fact(FACT_SCRIPT) + instructions(INSTRUCTIONS_SCRIPT));
		assertEquals("root", instance(config.getFacts().get(0).getValue()).value(root()));
		assertEquals("Name the date and the room of an event.",
			instance(config.getInstructions()).instructions(root()));
	}

	/**
	 * A function whose result is no string gives the text of its value as instructions.
	 */
	public void testInstructionsConversion() throws ConfigurationException {
		SubjectTypeConfig config = readEntry(instructions("p -> 42"));
		assertEquals("42", instance(config.getInstructions()).instructions(root()));
	}

	public void testNoInstructions() throws ConfigurationException {
		SubjectTypeConfig config = readEntry(fact(FACT_SCRIPT));
		assertNull(instance(config.getInstructions()));
	}

	public void testRoundTrip() throws Exception {
		SubjectTypeConfig config = readEntry(fact(FACT_SCRIPT) + instructions(INSTRUCTIONS_SCRIPT));
		String xml = toXML(SubjectTypeConfig.TAG_NAME, SubjectTypeConfig.class, config);
		assertContainsScript(xml, FACT_SCRIPT);
		assertContainsScript(xml, INSTRUCTIONS_SCRIPT);
		assertEquals(config, read(SubjectTypeConfig.TAG_NAME, SubjectTypeConfig.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		SubjectTypeConfig config = readEntry(fact(Kind.class.getName()) + instructions(Rule.class.getName()));
		assertEquals("Person", instance(config.getFacts().get(0).getValue()).value(root()));
		assertEquals("Be brief.", instance(config.getInstructions()).instructions(root()));

		SubjectTypeConfig copy = read(SubjectTypeConfig.TAG_NAME, SubjectTypeConfig.class,
			toXML(SubjectTypeConfig.TAG_NAME, SubjectTypeConfig.class, config));
		assertTrue(instance(copy.getFacts().get(0).getValue()) instanceof Kind);
		assertTrue(instance(copy.getInstructions()) instanceof Rule);
	}

	public void testNonImplementingClass() {
		String className = NoFunction.class.getName();
		try {
			readEntry(fact(className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
		try {
			readEntry(instructions(className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readEntry(instructions("p -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static SubjectTypeConfig readEntry(String content) throws ConfigurationException {
		return read(SubjectTypeConfig.TAG_NAME, SubjectTypeConfig.class, "<" + SubjectTypeConfig.TAG_NAME
			+ attribute(SubjectTypeConfig.TYPE, PERSON) + ">" + content + "</" + SubjectTypeConfig.TAG_NAME + ">");
	}

	private static String fact(String value) {
		return "<" + SubjectTypeConfig.Fact.TAG_NAME + attribute(NamedConfigMandatory.NAME_ATTRIBUTE, "Login") + ">"
			+ "<" + SubjectTypeConfig.Fact.VALUE + ">" + escape(value) + "</" + SubjectTypeConfig.Fact.VALUE + ">"
			+ "</" + SubjectTypeConfig.Fact.TAG_NAME + ">";
	}

	private static String instructions(String function) {
		return "<" + SubjectTypeConfig.INSTRUCTIONS + ">" + escape(function) + "</" + SubjectTypeConfig.INSTRUCTIONS
			+ ">";
	}

	private static String escape(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;");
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
			ServiceTestSetup.createSetup(TestSubjectTypeConfigFunctions.class, getModules()));
	}

}
