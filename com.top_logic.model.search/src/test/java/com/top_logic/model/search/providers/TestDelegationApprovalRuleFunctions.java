/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link DelegationApprovalRule.Config#getTransformation() transformation} of a
 * {@link DelegationApprovalRule}: reading scripts, running them, writing them back, and Java
 * implementations.
 */
@SuppressWarnings("javadoc")
public class TestDelegationApprovalRuleFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "delegation-rule";

	private static final String TRANSFORMATION_SCRIPT = "model -> $model.get(`tl.accounts:Person#name`)";

	/**
	 * {@link DelegationApprovalRule.Config.ModelTransformation} configured by its class name.
	 */
	public static class Identity implements DelegationApprovalRule.Config.ModelTransformation {
		@Override
		public Object transform(Object model) {
			return model;
		}
	}

	/**
	 * Class that does not implement {@link DelegationApprovalRule.Config.ModelTransformation}.
	 */
	public static class NoTransformation {
		// Not a transformation.
	}

	public void testScript() throws ConfigurationException {
		DelegationApprovalRule.Config<?> config =
			readRule(attribute(DelegationApprovalRule.Config.TRANSFORMATION, TRANSFORMATION_SCRIPT));
		assertEquals("root", instance(config.getTransformation()).transform(root()));
		assertNotNull("Rule without command group is created.", instance(config));
	}

	/** The element form of the script, as in an approval rule written in an XML configuration. */
	public void testElementForm() throws ConfigurationException {
		DelegationApprovalRule.Config<?> config = readRule("", "<" + DelegationApprovalRule.Config.TRANSFORMATION
			+ "><![CDATA[" + TRANSFORMATION_SCRIPT + "]]></" + DelegationApprovalRule.Config.TRANSFORMATION + ">");
		assertEquals("root", instance(config.getTransformation()).transform(root()));
	}

	public void testNoTransformation() throws ConfigurationException {
		assertNull(instance(readRule("").getTransformation()));
	}

	public void testRoundTrip() throws Exception {
		DelegationApprovalRule.Config<?> config =
			readRule(attribute(DelegationApprovalRule.Config.TRANSFORMATION, TRANSFORMATION_SCRIPT));
		String xml = toXML(TAG, DelegationApprovalRule.Config.class, config);
		assertContainsScript(xml, TRANSFORMATION_SCRIPT);
		assertEquals(config, read(TAG, DelegationApprovalRule.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		DelegationApprovalRule.Config<?> config =
			readRule(attribute(DelegationApprovalRule.Config.TRANSFORMATION, Identity.class.getName()));
		assertSame(root(), instance(config.getTransformation()).transform(root()));

		DelegationApprovalRule.Config<?> copy =
			read(TAG, DelegationApprovalRule.Config.class, toXML(TAG, DelegationApprovalRule.Config.class, config));
		assertTrue(instance(copy.getTransformation()) instanceof Identity);
	}

	public void testNonImplementingClass() {
		String className = NoTransformation.class.getName();
		try {
			readRule(attribute(DelegationApprovalRule.Config.TRANSFORMATION, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readRule(attribute(DelegationApprovalRule.Config.TRANSFORMATION, "model -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static DelegationApprovalRule.Config<?> readRule(String attributes) throws ConfigurationException {
		return readRule(attributes, "");
	}

	private static DelegationApprovalRule.Config<?> readRule(String attributes, String content)
			throws ConfigurationException {
		return read(TAG, DelegationApprovalRule.Config.class,
			"<" + TAG + attributes + ">" + content + "</" + TAG + ">");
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
			ServiceTestSetup.createSetup(TestDelegationApprovalRuleFunctions.class, getModules()));
	}

}
