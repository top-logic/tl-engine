/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link DialogStep.Config#getCondition() condition} of a {@link DialogStep}: reading
 * scripts, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestDialogStepFunctions extends AbstractConfiguredFunctionTest {

	private static final String CONDITION_SCRIPT = "account -> $account.get(`tl.accounts:Person#name`) == 'root'";

	/**
	 * {@link DialogStep.Config.AccountCondition} configured by its class name.
	 */
	public static class Never implements DialogStep.Config.AccountCondition {
		@Override
		public boolean appliesTo(Person account) {
			return false;
		}
	}

	/**
	 * Class that does not implement {@link DialogStep.Config.AccountCondition}.
	 */
	public static class NoCondition {
		// Not a condition.
	}

	public void testScript() throws ConfigurationException {
		DialogStep.Config<?> config = readStep(attribute(DialogStep.Config.CONDITION, CONDITION_SCRIPT));
		assertTrue(instance(config.getCondition()).appliesTo(root()));
		assertFalse(instance(config.getCondition()).appliesTo(null));

		DialogStep step = (DialogStep) instance(config);
		assertTrue(step.appliesTo(new LoginFlow(root())));
	}

	/**
	 * Script form found in the configuration of an application: a negated call of a TL-Script
	 * function.
	 */
	public void testNegatedCall() throws ConfigurationException {
		DialogStep.Config<?> config =
			readStep(attribute(DialogStep.Config.CONDITION, "account -> !list($account).isEmpty()"));
		assertTrue(instance(config.getCondition()).appliesTo(root()));
	}

	public void testNoCondition() throws ConfigurationException {
		DialogStep step = (DialogStep) instance(readStep(""));
		assertTrue("Without condition, the step applies to every account.", step.appliesTo(new LoginFlow(root())));
	}

	public void testRoundTrip() throws Exception {
		DialogStep.Config<?> config = readStep(attribute(DialogStep.Config.CONDITION, CONDITION_SCRIPT));
		String xml = toXML(DialogStep.Config.TAG_NAME, DialogStep.Config.class, config);
		assertAttribute(xml, DialogStep.Config.CONDITION, CONDITION_SCRIPT);
		assertEquals(config, read(DialogStep.Config.TAG_NAME, DialogStep.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		DialogStep.Config<?> config = readStep(attribute(DialogStep.Config.CONDITION, Never.class.getName()));
		DialogStep step = (DialogStep) instance(config);
		assertFalse(step.appliesTo(new LoginFlow(root())));

		DialogStep.Config<?> copy = read(DialogStep.Config.TAG_NAME, DialogStep.Config.class,
			toXML(DialogStep.Config.TAG_NAME, DialogStep.Config.class, config));
		assertTrue(instance(copy.getCondition()) instanceof Never);
	}

	public void testNonImplementingClass() {
		String className = NoCondition.class.getName();
		try {
			readStep(attribute(DialogStep.Config.CONDITION, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readStep(attribute(DialogStep.Config.CONDITION, "account -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static DialogStep.Config<?> readStep(String attributes) throws ConfigurationException {
		return read(DialogStep.Config.TAG_NAME, DialogStep.Config.class, "<" + DialogStep.Config.TAG_NAME
			+ attribute(DialogStep.Config.NAME_ATTRIBUTE, "step")
			+ attribute(DialogStep.Config.VIEW, "dialog.view.xml")
			+ attributes + "/>");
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
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestDialogStepFunctions.class, getModules()));
	}

}
