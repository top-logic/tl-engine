/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.registry;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.tools.registry.ScriptToolFactory.ScriptToolConfig;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link ScriptToolConfig#getSummary() summary} of a script tool: reading scripts,
 * writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestScriptToolConfigFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "tool";

	private static final String SUMMARY_SCRIPT = "rows -> $rows.size() + \" invoices\"";

	/**
	 * {@link ScriptToolConfig.Summary} configured by its class name.
	 */
	public static class Count implements ScriptToolConfig.Summary {
		@Override
		public Object summarize(Object result) {
			return Integer.valueOf(((List<?>) result).size());
		}
	}

	/**
	 * Class that does not implement {@link ScriptToolConfig.Summary}.
	 */
	public static class NoSummary {
		// Not a function.
	}

	public void testScript() throws ConfigurationException {
		ScriptToolConfig config = readTool(attribute(ScriptToolConfig.SUMMARY, SUMMARY_SCRIPT));
		assertEquals("3 invoices", instance(config.getSummary()).summarize(List.of("a", "b", "c")));
	}

	public void testNoSummary() throws ConfigurationException {
		assertNull(instance(readTool("").getSummary()));
	}

	public void testRoundTrip() throws Exception {
		ScriptToolConfig config = readTool(attribute(ScriptToolConfig.SUMMARY, SUMMARY_SCRIPT));
		String xml = toXML(TAG, ScriptToolConfig.class, config);
		assertContainsScript(xml, SUMMARY_SCRIPT);
		assertEquals(config, read(TAG, ScriptToolConfig.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		ScriptToolConfig config = readTool(attribute(ScriptToolConfig.SUMMARY, Count.class.getName()));
		assertEquals(Integer.valueOf(2), instance(config.getSummary()).summarize(List.of("a", "b")));

		ScriptToolConfig copy = read(TAG, ScriptToolConfig.class, toXML(TAG, ScriptToolConfig.class, config));
		assertTrue(instance(copy.getSummary()) instanceof Count);
	}

	public void testNonImplementingClass() {
		String className = NoSummary.class.getName();
		try {
			readTool(attribute(ScriptToolConfig.SUMMARY, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readTool(attribute(ScriptToolConfig.SUMMARY, "rows -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static ScriptToolConfig readTool(String attributes) throws ConfigurationException {
		return read(TAG, ScriptToolConfig.class, "<" + TAG + attribute(NamedConfigMandatory.NAME_ATTRIBUTE, "count")
			+ attribute(ScriptToolConfig.IMPLEMENTATION, "list(1, 2, 3)") + attributes + "/>");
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
			ServiceTestSetup.createSetup(TestScriptToolConfigFunctions.class, getModules()));
	}

}
