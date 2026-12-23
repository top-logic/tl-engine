/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.io.IOException;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.FileManager;

/**
 * Test that an application with the React UI only contains no classic UI.
 *
 * <p>
 * A failure means that a module of the React UI or a neutral module depends on a module of the
 * classic UI: <code>mvn dependency:tree -Dincludes=com.top-logic:tl-core-classic</code> shows the
 * path. Remove the dependency instead of adapting this test.
 * </p>
 */
public class TestNoClassicUI extends TestCase {

	/**
	 * Central classes of the classic UI. They are given by name, because the module does not see
	 * them.
	 */
	private static final String[] CLASSIC_CLASSES = {
		"com.top_logic.mig.html.layout.LayoutComponent",
		"com.top_logic.tool.boundsec.CommandHandler",
		"com.top_logic.base.services.simpleajax.AJAXServlet",
	};

	/** Configuration of the classic UI, its presence activates the classic UI in other modules. */
	private static final String CLASSIC_CONFIGURATION = "/WEB-INF/conf/tl-core-classic.conf.config.xml";

	/** Configuration that is present in every application. */
	private static final String CORE_CONFIGURATION = "/WEB-INF/conf/top-logic.config.xml";

	/**
	 * No class of the classic UI is on the class path.
	 */
	public void testNoClassicClasses() {
		for (String name : CLASSIC_CLASSES) {
			String resource = name.replace('.', '/') + ".class";
			assertNull("Class of the classic UI: " + name, getClass().getClassLoader().getResource(resource));
		}
	}

	/**
	 * The configuration activating the classic UI is not among the resources of the application.
	 */
	public void testNoClassicConfiguration() throws IOException {
		assertTrue("Resources are found.", FileManager.getInstance().exists(CORE_CONFIGURATION));
		assertFalse("Configuration of the classic UI is present.",
			FileManager.getInstance().exists(CLASSIC_CONFIGURATION));
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestNoClassicUI.class);
	}

}
