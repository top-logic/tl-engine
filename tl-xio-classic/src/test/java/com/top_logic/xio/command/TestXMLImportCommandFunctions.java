/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.xio.command;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link XMLImportCommand.Config#getPostProcessing() post processing} of an
 * {@link XMLImportCommand}: reading scripts, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestXMLImportCommandFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "button";

	private static final String POST_PROCESSING_SCRIPT = "result -> model -> [$result, $model]";

	/**
	 * {@link XMLImportCommand.Config.PostProcessing} configured by its class name.
	 */
	public static class KeepResult implements XMLImportCommand.Config.PostProcessing {
		@Override
		public Object process(Object result, Object model) {
			return result;
		}
	}

	/**
	 * Class that does not implement {@link XMLImportCommand.Config.PostProcessing}.
	 */
	public static class NoPostProcessing {
		// Not a function.
	}

	public void testScript() throws ConfigurationException {
		XMLImportCommand.Config config =
			readCommand(attribute(XMLImportCommand.Config.POST_PROCESSING, POST_PROCESSING_SCRIPT), "");
		Object result = instance(config.getPostProcessing()).process("imported", root());
		assertEquals(List.of("imported", root()), result);
	}

	/**
	 * Script form of the documentation: a function as element content, here creating nothing and
	 * returning the target model.
	 */
	public void testElementContent() throws ConfigurationException {
		XMLImportCommand.Config config = readCommand("", "<" + XMLImportCommand.Config.POST_PROCESSING
			+ "><![CDATA[result -> model -> {\n"
			+ "  $model\n"
			+ "}]]></" + XMLImportCommand.Config.POST_PROCESSING + ">");
		assertEquals(root(), instance(config.getPostProcessing()).process(null, root()));
	}

	public void testNoPostProcessing() throws ConfigurationException {
		XMLImportCommand.Config config = readCommand("", "");
		assertNull(instance(config.getPostProcessing()));
	}

	public void testRoundTrip() throws Exception {
		XMLImportCommand.Config config =
			readCommand(attribute(XMLImportCommand.Config.POST_PROCESSING, POST_PROCESSING_SCRIPT), "");
		String xml = toXML(TAG, XMLImportCommand.Config.class, config);
		assertAttribute(xml, XMLImportCommand.Config.POST_PROCESSING, POST_PROCESSING_SCRIPT);
		assertEquals(config, read(TAG, XMLImportCommand.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		XMLImportCommand.Config config =
			readCommand(attribute(XMLImportCommand.Config.POST_PROCESSING, KeepResult.class.getName()), "");
		assertTrue(instance(config.getPostProcessing()) instanceof KeepResult);

		XMLImportCommand.Config copy =
			read(TAG, XMLImportCommand.Config.class, toXML(TAG, XMLImportCommand.Config.class, config));
		assertTrue(instance(copy.getPostProcessing()) instanceof KeepResult);
	}

	public void testNonImplementingClass() {
		String className = NoPostProcessing.class.getName();
		try {
			readCommand(attribute(XMLImportCommand.Config.POST_PROCESSING, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readCommand(attribute(XMLImportCommand.Config.POST_PROCESSING, "result -> -> 1"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static XMLImportCommand.Config readCommand(String attributes, String content)
			throws ConfigurationException {
		return read(TAG, XMLImportCommand.Config.class,
			"<" + TAG + attribute(XMLImportCommand.Config.ID_PROPERTY, "importXml") + attributes + ">" + content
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
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestXMLImportCommandFunctions.class, getModules()));
	}

}
