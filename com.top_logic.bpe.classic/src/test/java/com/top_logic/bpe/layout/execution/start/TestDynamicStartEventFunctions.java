/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.layout.execution.start;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the function configured in {@link DynamicStartEvent}: reading scripts, writing them
 * back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestDynamicStartEventFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "start-event";

	private static final String FUNCTION_SCRIPT = "context -> if ($context == null, null, $context)";

	/**
	 * {@link DynamicStartEvent.Config.StartEventComputation} configured by its class name.
	 */
	public static class NoStartEvent implements DynamicStartEvent.Config.StartEventComputation {
		@Override
		public StartEvent getStartEvent(Object context) {
			return null;
		}
	}

	/**
	 * Class that does not implement {@link DynamicStartEvent.Config.StartEventComputation}.
	 */
	public static class NoComputation {
		// Not a computation.
	}

	public void testScript() throws ConfigurationException {
		DynamicStartEvent.Config config = readStartEvent(attribute(DynamicStartEvent.Config.FUNCTION, FUNCTION_SCRIPT));
		DynamicStartEvent.Config.StartEventComputation function = instance(config.getFunction());
		assertNull(function.getStartEvent(null));
		assertNotNull(instance(config));
	}

	public void testWrongResult() throws ConfigurationException {
		DynamicStartEvent.Config config =
			readStartEvent(attribute(DynamicStartEvent.Config.FUNCTION, "context -> $context"));
		DynamicStartEvent.Config.StartEventComputation function = instance(config.getFunction());
		try {
			function.getStartEvent(root());
			fail("An account is no start event.");
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	public void testRoundTrip() throws Exception {
		DynamicStartEvent.Config config = readStartEvent(attribute(DynamicStartEvent.Config.FUNCTION, FUNCTION_SCRIPT));
		String xml = toXML(TAG, DynamicStartEvent.Config.class, config);
		assertAttribute(xml, DynamicStartEvent.Config.FUNCTION, FUNCTION_SCRIPT);
		assertEquals(config, read(TAG, DynamicStartEvent.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		DynamicStartEvent.Config config =
			readStartEvent(attribute(DynamicStartEvent.Config.FUNCTION, NoStartEvent.class.getName()));
		assertTrue(instance(config.getFunction()) instanceof NoStartEvent);

		DynamicStartEvent.Config copy =
			read(TAG, DynamicStartEvent.Config.class, toXML(TAG, DynamicStartEvent.Config.class, config));
		assertTrue(instance(copy.getFunction()) instanceof NoStartEvent);
	}

	public void testNonImplementingClass() {
		String className = NoComputation.class.getName();
		try {
			readStartEvent(attribute(DynamicStartEvent.Config.FUNCTION, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readStartEvent(attribute(DynamicStartEvent.Config.FUNCTION, "context -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static DynamicStartEvent.Config readStartEvent(String attributes) throws ConfigurationException {
		return read(TAG, DynamicStartEvent.Config.class, "<" + TAG
			+ attribute(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, DynamicStartEvent.class.getName())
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
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestDynamicStartEventFunctions.class, getModules()));
	}

}
