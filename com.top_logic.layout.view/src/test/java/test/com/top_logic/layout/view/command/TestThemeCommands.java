/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.theme.ColorScheme;
import com.top_logic.layout.react.theme.UIThemeService;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.command.ThemeCommands;
import com.top_logic.util.Resources;

/**
 * Tests for {@link ThemeCommands}: the entry following the operating system stands apart from the
 * themes and says which theme it follows.
 */
public class TestThemeCommands extends TestCase {

	/**
	 * The system entry has no clique, the themes share one, so that a separator stands between
	 * them; the entry comes first.
	 */
	public void testTheSystemEntryStandsApartFromTheThemes() {
		List<CommandModel> commands = commands();

		assertEquals("system", commands.get(0).getName());
		assertNull(commands.get(0).getClique());
		for (CommandModel theme : commands.subList(1, commands.size())) {
			assertEquals("themes", theme.getClique());
		}
		assertEquals(UIThemeService.getInstance().getSelectableThemes().size() + 1, commands.size());
	}

	/** The system entry describes the theme of each appearance preference of the operating system. */
	public void testTheSystemEntryNamesTheThemeItFollows() {
		UIThemeService themes = UIThemeService.getInstance();
		CommandModel system = commands().get(0);

		assertEquals(description(themes, ColorScheme.LIGHT), system.getDescription());
		assertEquals(description(themes, ColorScheme.DARK), system.getDescriptionDark());
		assertFalse("The two appearances differ.", system.getDescription().equals(system.getDescriptionDark()));
	}

	/** A theme describes nothing. */
	public void testAThemeHasNoDescription() {
		assertNull(commands().get(1).getDescription());
	}

	private static String description(UIThemeService themes, ColorScheme scheme) {
		Resources resources = Resources.getInstance();
		return resources.getString(I18NConstants.THEME_FOLLOW_SYSTEM_DESCRIPTION__THEME
			.fill(resources.getString(themes.getSystemTheme(scheme).getLabel())));
	}

	private static List<CommandModel> commands() {
		return new ThemeCommands(new DefaultInstantiationContext(TestThemeCommands.class),
			TypedConfiguration.newConfigItem(ThemeCommands.Config.class)).getCommands(null);
	}

	/** The suite of tests to execute, with the themes and the resources their labels come from. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestThemeCommands.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE, UIThemeService.Module.INSTANCE));
	}
}
