/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.internal;

import java.io.IOException;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.xml.TagWriter;

/**
 * Tests that a {@link WindowRegistry} keeps an existing browser window name only, if it is one of
 * its own names ({@link WindowId#GENERATED_WINDOW_NAME_PATTERN} or the
 * {@link WindowRegistry#getPreferredRawWindowName() preferred window name}).
 */
public class TestWindowNameAdoption extends TestCase {

	/** The preferred (stable) window name of the registry under test. */
	private static final String STABLE_WINDOW_NAME = "myStableWindow";

	/** Window name for a browser window that gets a new name. */
	private static final String NEW_WINDOW_NAME = "w1a2b3c";

	/**
	 * Every name created by {@link WindowId#WindowId()} is recognized as an own window name.
	 */
	public void testAcceptsGeneratedNames() {
		for (int n = 0; n < 1000; n++) {
			String windowName = new WindowId().getWindowName();
			assertTrue(windowName, WindowId.isGeneratedWindowName(windowName));
		}
		assertTrue(WindowId.isGeneratedWindowName("w0"));
		assertTrue(WindowId.isGeneratedWindowName("wffffffffffffffff"));
	}

	/**
	 * Names of other UIs and arbitrary names are not recognized as own window names.
	 */
	public void testRejectsForeignNames() {
		// Window name of the React UI.
		assertFalse(WindowId.isGeneratedWindowName("v0123456789abcdef"));
		assertFalse(WindowId.isGeneratedWindowName(STABLE_WINDOW_NAME));
		assertFalse(WindowId.isGeneratedWindowName("w"));
		assertFalse(WindowId.isGeneratedWindowName("W1a"));
		assertFalse(WindowId.isGeneratedWindowName("w1g"));
		assertFalse(WindowId.isGeneratedWindowName("w0123456789abcdef0"));
		assertFalse(WindowId.isGeneratedWindowName("xw1a"));
		assertFalse(WindowId.isGeneratedWindowName(""));
	}

	/**
	 * The installer script keeps an existing window name only, if it matches the pattern of the
	 * generated names or equals the preferred window name, and installs the new name otherwise.
	 */
	public void testInstallerWithPreferredName() throws IOException {
		String script = installerScript(STABLE_WINDOW_NAME);

		assertTrue(script, script.contains("var ownWindowName = new RegExp('^"
			+ WindowId.GENERATED_WINDOW_NAME_PATTERN + "$').test(oldWindowName) || oldWindowName == '"
			+ STABLE_WINDOW_NAME + "';"));
		assertInstallsNewName(script);
	}

	/**
	 * Without preferred window name, only names matching the pattern of the generated names are
	 * kept.
	 */
	public void testInstallerWithoutPreferredName() throws IOException {
		String script = installerScript(null);

		assertTrue(script, script.contains("var ownWindowName = new RegExp('^"
			+ WindowId.GENERATED_WINDOW_NAME_PATTERN + "$').test(oldWindowName);"));
		assertInstallsNewName(script);
	}

	private void assertInstallsNewName(String script) {
		int check = script.indexOf("if (ownWindowName) {");
		int keep = script.indexOf("encodeWindowName(oldWindowName)", check);
		int otherwise = script.indexOf("} else {", keep);
		int install = script.indexOf("window.name = newWindowName;", otherwise);
		assertTrue(script, check >= 0 && keep > check && otherwise > keep && install > otherwise);
		assertTrue(script, script.contains("var newWindowName = '" + NEW_WINDOW_NAME + "';"));
		assertTrue(script, script.contains("newSubsessionId = '" + NEW_WINDOW_NAME + "';"));
	}

	private static String installerScript(String preferredRawWindowName) throws IOException {
		WindowRegistry<SubsessionHandler> registry = new WindowRegistry<>(SubsessionHandler.class) {
			@Override
			protected String getPreferredRawWindowName() {
				return preferredRawWindowName;
			}
		};
		TagWriter out = new TagWriter();
		out.beginScript();
		registry.writeWindowNameInstallerScript(out, new WindowId(NEW_WINDOW_NAME, null), NEW_WINDOW_NAME);
		out.endScript();
		return out.toString();
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestWindowNameAdoption.class, SecureRandomService.Module.INSTANCE));
	}
}
