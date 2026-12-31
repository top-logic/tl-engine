/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.nio.file.Path;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.agent.TopLogicAgentDefinitions.FactConfig;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions.SkillConfig;
import com.top_logic.ai.core.tools.I18NConstants;
import com.top_logic.ai.core.tools.context.DevelopmentSourceCondition;
import com.top_logic.ai.core.tools.context.DevelopmentWorkspace;
import com.top_logic.ai.core.tools.registry.ToolDescriptions;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link FactConfig#getValue() value} of a fact of an agent and of the
 * {@link SkillConfig#getOfferedIf() condition} of a skill: reading scripts, writing them back, and Java
 * implementations.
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

	/** A skill whose condition is met is offered. */
	public void testConditionMet() throws ConfigurationException {
		assertNull(withheldReason("<offered-if>1 + 1 == 2</offered-if>"));
		assertNull("A skill without a condition is always offered.", withheldReason(""));
	}

	/** The reason of a script is told in English, whatever the language of the user. */
	public void testConditionWithReason() throws ConfigurationException {
		assertEquals("No system is set up.", withheldReason("<offered-if>"
			+ "if(1 == 2, true, #('No system is set up.'@en, 'Kein System eingerichtet.'@de))</offered-if>"));
		assertEquals("A plain text.", withheldReason("<offered-if>'A plain text.'</offered-if>"));
	}

	/** Anything else than {@code true} keeps the skill from being offered. */
	public void testConditionWithoutReason() throws ConfigurationException {
		for (String script : new String[] { "false", "null", "''", "42" }) {
			assertEquals(script, SkillDefinition.CONDITION_NOT_MET,
				withheldReason("<offered-if>" + script + "</offered-if>"));
		}
	}

	/** A script that fails keeps the skill from being offered, and its message is told to nobody. */
	public void testConditionFails() throws ConfigurationException {
		assertEquals(SkillDefinition.CONDITION_FAILED,
			withheldReason("<offered-if>throw('Secret detail')</offered-if>"));
	}

	/** A Java class is a condition as well, here the one of the skill that writes into the source. */
	public void testConditionOfJavaClass() throws Exception {
		String xml = "<offered-if class=\"" + DevelopmentSourceCondition.class.getName() + "\"/>";
		assertEquals(ToolDescriptions.englishPlainText(I18NConstants.SKILL_NEEDS_SOURCE), withheldReason(xml));

		DevelopmentWorkspace.setWebappForTests(Path.of("src", "main", "webapp"));
		try {
			assertNull(withheldReason(xml));
		} finally {
			DevelopmentWorkspace.setWebappForTests(null);
		}
	}

	/** A condition is written back as it was read. */
	public void testConditionRoundTrip() throws Exception {
		SkillConfig config = readSkill("<offered-if>1 == 2</offered-if>");
		assertEquals(config, read("skill", SkillConfig.class, toXML("skill", SkillConfig.class, config)));
	}

	/** Why the skill with the given content is not offered, asked from the service configured with it. */
	private static String withheldReason(String content) throws ConfigurationException {
		SkillConfig skill = readSkill(content);
		@SuppressWarnings("unchecked")
		TopLogicAgentDefinitions.Config<TopLogicAgentDefinitions> config =
			(TopLogicAgentDefinitions.Config<TopLogicAgentDefinitions>) TypedConfiguration
				.newConfigItem(TopLogicAgentDefinitions.Config.class);
		config.getSkills().put(skill.getName(), skill);
		TopLogicAgentDefinitions definitions = new TopLogicAgentDefinitions(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		definitions.startUp();
		try {
			return definitions.getConfigSkill(skill.getName()).withheldReason();
		} finally {
			definitions.shutDown();
		}
	}

	private static SkillConfig readSkill(String content) throws ConfigurationException {
		return read("skill", SkillConfig.class,
			"<skill" + attribute(NamedConfigMandatory.NAME_ATTRIBUTE, "my-skill") + ">" + content + "</skill>");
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
