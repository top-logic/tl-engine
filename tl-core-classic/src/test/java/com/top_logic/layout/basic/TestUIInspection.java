/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.layout.scripting.recorder.ScriptingRecorder;

/**
 * Test for {@link UIInspection}.
 */
@SuppressWarnings("javadoc")
public class TestUIInspection extends TestCase {

	public void testCondition() {
		AtomicBoolean active = new AtomicBoolean(false);
		BooleanSupplier condition = active::get;
		boolean before = UIInspection.isEnabled();
		UIInspection.addCondition(condition);
		try {
			assertEquals(before, UIInspection.isEnabled());
			active.set(true);
			assertTrue(UIInspection.isEnabled());
		} finally {
			UIInspection.removeCondition(condition);
		}
		assertEquals(before, UIInspection.isEnabled());
	}

	/** The elements can be inspected, if the script recorder is enabled. */
	public void testEnabledByScriptRecorder() {
		boolean configured = DebuggingConfig.configuredInstance().getInspectEnabled();

		assertEquals(configured || ScriptingRecorder.isEnabled(), UIInspection.isEnabled());
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestUIInspection.class, ScriptingRecorder.Module.INSTANCE));
	}

}
