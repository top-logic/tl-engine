/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.StartPage;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.StartPageCommands;

/**
 * Tests for {@link StartPageCommands}: a switch that is on while the page is the start page, and
 * remembers or forgets it when run.
 */
public class TestStartPageCommands extends TestCase {

	private static final String PAGE = "/orders.view.xml";

	/** The switch is on exactly while the page in view is the stored start page, also after navigating. */
	public void testTheSwitchFollowsTheStartPageOfThePageInView() {
		ThreadContext.inSystemContext(TestStartPageCommands.class, () -> {
			DefaultReactContext react = reactContext(PAGE);
			CommandModel startPage = command(react);
			try {
				assertTrue(startPage.isToggle());
				assertFalse(startPage.isActive());

				StartPage.set(PAGE);
				assertTrue(startPage.isActive());

				react.getRouteManager().setPagePath("/customers.view.xml");
				assertFalse("The model follows a navigation.", startPage.isActive());
				react.getRouteManager().setPagePath(PAGE);
				assertTrue(startPage.isActive());
			} finally {
				StartPage.set(null);
			}
		});
	}

	/** Running the switch remembers the page, running it again forgets it; no message is shown. */
	public void testRunningTheSwitchRemembersAndForgets() {
		ThreadContext.inSystemContext(TestStartPageCommands.class, () -> {
			DefaultReactContext react = reactContext(PAGE);
			CommandModel startPage = command(react);
			try {
				startPage.perform(react);
				assertEquals(PAGE, StartPage.get());
				assertTrue(startPage.isActive());

				startPage.perform(react);
				assertNull(StartPage.get());
				assertFalse(startPage.isActive());

				StartPage.set("/other.view.xml");
				startPage.perform(react);
				assertEquals("The page replaces another start page.", PAGE, StartPage.get());
			} finally {
				StartPage.set(null);
			}
		});
	}

	/** A page without an address is not offered the switch, and running it changes nothing. */
	public void testAPageWithoutAddressHasNoSwitch() {
		ThreadContext.inSystemContext(TestStartPageCommands.class, () -> {
			DefaultReactContext react = reactContext(null);
			CommandModel startPage = command(react);
			try {
				StartPage.set("/other.view.xml");

				assertFalse(startPage.isVisible());
				assertFalse(startPage.isActive());
				startPage.perform(react);
				assertEquals("/other.view.xml", StartPage.get());

				react.getRouteManager().setPagePath(PAGE);
				assertTrue("It appears with an address.", startPage.isVisible());
			} finally {
				StartPage.set(null);
			}
		});
	}

	private static DefaultReactContext reactContext(String pagePath) {
		DefaultReactContext result =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		result.getRouteManager().setPagePath(pagePath);
		return result;
	}

	private static CommandModel command(DefaultReactContext react) {
		ViewContext context = new DefaultViewContext(react);
		List<CommandModel> commands =
			new StartPageCommands(null, TypedConfiguration.newConfigItem(StartPageCommands.Config.class))
				.getCommands(context);
		assertEquals(1, commands.size());
		return commands.get(0);
	}

	/** The suite of tests to execute, with the person whose personal configuration stores the start page. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestStartPageCommands.class,
			ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
