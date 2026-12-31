/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.sched;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.security.SubjectComputation;
import com.top_logic.ai.chat.sched.AgentTask.Config;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link Config#getPromptExpression() prompt} and the {@link Config#getSubjectExpression()
 * subject} functions of an {@link AgentTask}: reading scripts in the forms the scheduler
 * configuration writes, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestAgentTaskFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "task";

	private static final String PROMPT_SCRIPT = "\"Summarise \" + \"the day.\"";

	private static final String SUBJECT_SCRIPT =
		"all(`tl.accounts:Person`).filter(p -> $p.get(`tl.accounts:Person#name`) == \"root\").firstElement()";

	/**
	 * {@link Config.PromptComputation} configured by its class name.
	 */
	public static class FixedPrompt implements Config.PromptComputation {
		@Override
		public Object prompt() {
			return "Fixed.";
		}
	}

	/**
	 * {@link SubjectComputation} configured by its class name.
	 */
	public static class RootSubject implements SubjectComputation {
		@Override
		public Object subject() {
			return root();
		}
	}

	/**
	 * Class that does not implement a function interface of {@link AgentTask}.
	 */
	public static class NoFunction {
		// Not a function.
	}

	/** The element form of the scheduler configuration. */
	public void testScripts() throws ConfigurationException {
		Config config = readTask(element(Config.PROMPT_EXPRESSION, PROMPT_SCRIPT)
			+ element(Config.SUBJECT_EXPRESSION, SUBJECT_SCRIPT));
		assertEquals("Summarise the day.", instance(config.getPromptExpression()).prompt());
		SubjectComputation subject = instance(config.getSubjectExpression());
		assertEquals(root(), ThreadContext.<Object, RuntimeException, RuntimeException> withoutSecurityChecks(
			subject::subject));
	}

	public void testNoFunctions() throws ConfigurationException {
		Config config = readTask("<prompt>Plain text.</prompt>");
		assertNull(instance(config.getPromptExpression()));
		assertNull(instance(config.getSubjectExpression()));
	}

	public void testRoundTrip() throws Exception {
		Config config = readTask(element(Config.PROMPT_EXPRESSION, PROMPT_SCRIPT)
			+ element(Config.SUBJECT_EXPRESSION, SUBJECT_SCRIPT));
		String xml = toXML(TAG, Config.class, config);
		assertContainsScript(xml, PROMPT_SCRIPT);
		assertContainsScript(xml, SUBJECT_SCRIPT);
		assertEquals(config, read(TAG, Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		Config config = readTask(attribute(Config.PROMPT_EXPRESSION, FixedPrompt.class.getName())
			+ attribute(Config.SUBJECT_EXPRESSION, RootSubject.class.getName()), "");
		assertEquals("Fixed.", instance(config.getPromptExpression()).prompt());
		assertEquals(root(), instance(config.getSubjectExpression()).subject());

		Config copy = read(TAG, Config.class, toXML(TAG, Config.class, config));
		assertTrue(instance(copy.getPromptExpression()) instanceof FixedPrompt);
		assertTrue(instance(copy.getSubjectExpression()) instanceof RootSubject);
	}

	public void testNonImplementingClass() {
		String className = NoFunction.class.getName();
		try {
			readTask(attribute(Config.SUBJECT_EXPRESSION, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readTask(element(Config.PROMPT_EXPRESSION, "\"a\" + + "));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static Config readTask(String content) throws ConfigurationException {
		return readTask("", content);
	}

	private static Config readTask(String attributes, String content) throws ConfigurationException {
		return read(TAG, Config.class, "<" + TAG + attribute(NamedConfigMandatory.NAME_ATTRIBUTE, "Nightly")
			+ attributes + ">" + content + "</" + TAG + ">");
	}

	private static String element(String name, String script) {
		return "<" + name + "><![CDATA[" + script + "]]></" + name + ">";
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
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestAgentTaskFunctions.class, getModules()));
	}

}
