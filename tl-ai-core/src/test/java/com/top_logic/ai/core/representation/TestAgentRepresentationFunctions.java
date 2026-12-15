/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.representation;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link AgentRepresentation#getFull() full} and {@link AgentRepresentation#getBrief()
 * brief} descriptions of an {@link AgentRepresentation}: reading scripts, writing them back, and
 * Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestAgentRepresentationFunctions extends AbstractConfiguredFunctionTest {

	private static final String FULL_SCRIPT = "x -> \"Person **\" + $x.get(`tl.accounts:Person#name`) + \"**\"";

	private static final String BRIEF_SCRIPT = "x -> \"Person \" + $x.get(`tl.accounts:Person#name`)";

	/**
	 * {@link AgentRepresentation.Description} configured by its class name.
	 */
	public static class TypeName implements AgentRepresentation.Description {
		@Override
		public Object describe(TLObject object) {
			return object.tType().getName();
		}
	}

	/**
	 * Class that does not implement {@link AgentRepresentation.Description}.
	 */
	public static class NoDescription {
		// Not a function.
	}

	public void testScripts() throws ConfigurationException {
		AgentRepresentation config = readRepresentation(element(AgentRepresentation.FULL, FULL_SCRIPT)
			+ element(AgentRepresentation.BRIEF, BRIEF_SCRIPT));
		assertEquals("Person **root**", instance(config.getFull()).describe(root()));
		assertEquals("Person root", instance(config.getBrief()).describe(root()));
	}

	/**
	 * Script form of the model files: an HTML literal, whose result is an {@link HTMLFragment}.
	 */
	public void testHtmlLiteral() throws ConfigurationException {
		AgentRepresentation config = readRepresentation(
			element(AgentRepresentation.FULL, "t -> {{{<b>{$t.get(`tl.accounts:Person#name`)}</b>}}}"));
		assertTrue(instance(config.getFull()).describe(root()) instanceof HTMLFragment);
	}

	public void testNoBrief() throws ConfigurationException {
		AgentRepresentation config = readRepresentation(element(AgentRepresentation.FULL, FULL_SCRIPT));
		assertNull(instance(config.getBrief()));
	}

	public void testRoundTrip() throws Exception {
		AgentRepresentation config = readRepresentation(element(AgentRepresentation.FULL, FULL_SCRIPT)
			+ element(AgentRepresentation.BRIEF, BRIEF_SCRIPT));
		String xml = toXML(AgentRepresentation.TAG_NAME, AgentRepresentation.class, config);
		assertContainsScript(xml, FULL_SCRIPT);
		assertContainsScript(xml, BRIEF_SCRIPT);
		assertEquals(config, read(AgentRepresentation.TAG_NAME, AgentRepresentation.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		AgentRepresentation config = readRepresentation(element(AgentRepresentation.FULL, TypeName.class.getName()));
		assertEquals("Person", instance(config.getFull()).describe(root()));

		AgentRepresentation copy = read(AgentRepresentation.TAG_NAME, AgentRepresentation.class,
			toXML(AgentRepresentation.TAG_NAME, AgentRepresentation.class, config));
		assertTrue(instance(copy.getFull()) instanceof TypeName);
	}

	public void testNonImplementingClass() {
		String className = NoDescription.class.getName();
		try {
			readRepresentation(element(AgentRepresentation.FULL, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readRepresentation(element(AgentRepresentation.FULL, "x -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static AgentRepresentation readRepresentation(String content) throws ConfigurationException {
		return read(AgentRepresentation.TAG_NAME, AgentRepresentation.class,
			"<" + AgentRepresentation.TAG_NAME + ">" + content + "</" + AgentRepresentation.TAG_NAME + ">");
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
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestAgentRepresentationFunctions.class, getModules()));
	}

}
