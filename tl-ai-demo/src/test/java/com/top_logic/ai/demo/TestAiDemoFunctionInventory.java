/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.model.search.expr.config.operations.TestScriptFunctionInventory;

/**
 * {@link TestScriptFunctionInventory} of the TL-Script functions of the modules used by the
 * demo application with AI agents.
 */
@SuppressWarnings("javadoc")
public class TestAiDemoFunctionInventory extends TestScriptFunctionInventory {

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestAiDemoFunctionInventory.class, getModules()));
	}

}
