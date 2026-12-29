/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.gui.Theme;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.gui.ThemeUtil;
import com.top_logic.gui.config.ThemeConfig;
import com.top_logic.gui.config.ThemeSettings;

/**
 * Checks that the settings of all themes on the class path of a module can be initialized without
 * an error, e.g. that no setting refers to a setting that none of the modules defines.
 *
 * <p>
 * The theme settings of a module are merged with the ones of all modules it is used with. A
 * reference is therefore only valid, if the referenced setting is defined in the module itself or in
 * one of its dependencies. A module contributing theme settings, and an application, runs this test
 * from its test suite with a class whose {@code suite()} method returns {@link #suite(Class)} for
 * itself.
 * </p>
 */
public class TestThemeReferences extends TestCase {

	/**
	 * Creates a {@link TestThemeReferences}.
	 */
	public TestThemeReferences(String name) {
		super(name);
	}

	/**
	 * Initializes all themes from freshly loaded settings and expects that no error is reported.
	 */
	public void testInitializeThemes() throws Exception {
		Map<String, ThemeConfig> configs = new TreeMap<>(ThemeUtil.readApplicationThemeConfigs());
		assertFalse("No themes found on the class path.", configs.isEmpty());

		Map<String, Theme> themes = new HashMap<>();
		List<String> problems = new ArrayList<>();
		for (String themeId : configs.keySet()) {
			initTheme(themeId, configs, themes, problems);
		}
		assertEquals("Problems in the theme settings.", List.of(), problems);
	}

	/**
	 * Initializes the theme with the given ID after the themes it extends.
	 *
	 * @param configs
	 *        The configurations of all themes by theme ID.
	 * @param themes
	 *        The themes initialized so far by theme ID, the result is added.
	 * @param problems
	 *        The errors reported so far, the ones of the initialized theme are added.
	 */
	private static Theme initTheme(String themeId, Map<String, ThemeConfig> configs, Map<String, Theme> themes,
			List<String> problems) {
		Theme existing = themes.get(themeId);
		if (existing != null) {
			return existing;
		}

		ThemeConfig config = configs.get(themeId);
		assertNotNull("Extended theme '" + themeId + "' is not defined.", config);

		List<Theme> parents = new ArrayList<>();
		for (String parentId : config.getExtends()) {
			parents.add(initTheme(parentId, configs, themes, problems));
		}

		BufferingProtocol log = new BufferingProtocol();
		ThemeSettings settings = Theme.loadLocalSettings(log, themeId);

		// A theme in deployed mode does not generate its style sheet.
		Theme theme = new Theme(themeId, true);
		theme.initializeTheme(log, ThemeFactory.getInstance().getDeclaredVars(), parents, config, settings);
		for (String error : log.getErrors()) {
			problems.add("Theme '" + themeId + "': " + error);
		}

		themes.put(themeId, theme);
		return theme;
	}

	/**
	 * The test checking the themes on the class path of this module.
	 */
	public static Test suite() {
		return suite(TestThemeReferences.class);
	}

	/**
	 * The test checking the themes on the class path of the module the test runs in.
	 *
	 * @param owner
	 *        The test class in the module, naming the suite.
	 */
	public static Test suite(Class<?> owner) {
		TestSuite suite = new TestSuite(TestThemeReferences.class, owner.getName());
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(suite,
			TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE));
	}
}
