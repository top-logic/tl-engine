/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonAction;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * The OAuth sign-in of the dialog "Sign in to service" ({@link ServiceSignInWithOAuthAction}) starts
 * only on a click that the browser of the person sent: an agent or a script that operates the page
 * cannot start it.
 *
 * <p>
 * The input of the action is no entry of the dialog here. An action that passed the check of the
 * browser therefore ends without a sign-in and without an error, while a refused one fails before
 * it reads its input.
 * </p>
 */
public class TestServiceSignInWithOAuthAction extends TestCase {

	/** An input that is no entry of the dialog. */
	private static final Object NO_ENTRY = "no-entry";

	private final ReactContext _context =
		new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));

	/** A click the browser of the person sent passes the check. */
	public void testClickOfTheBrowserPasses() {
		ReactButtonControl button = button(context -> assertSame(NO_ENTRY, action().execute(context, NO_ENTRY)));

		button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	/** A click that an agent or a script sends through the headless interface is refused. */
	public void testClickNotFromTheBrowserIsRefused() {
		ReactButtonControl button = button(context -> action().execute(context, NO_ENTRY));

		assertRefused(() -> button.executeCommand(ReactButtonControl.CMD_CLICK, Map.of()));
	}

	/**
	 * A click that code runs on the button while it handles a click of the browser on another
	 * control is refused: the person did not press this button.
	 */
	public void testClickByCodeDuringAClickOfTheBrowserIsRefused() {
		ReactButtonControl signIn = button(context -> action().execute(context, NO_ENTRY));
		ReactButtonControl other =
			button(context -> assertRefused(() -> signIn.executeCommand(ReactButtonControl.CMD_CLICK, Map.of())));

		other.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	/** A call outside of every command, e.g. from code an agent runs, is refused. */
	public void testCallOutsideOfACommandIsRefused() {
		assertRefused(() -> action().execute(_context, NO_ENTRY));
	}

	private ReactButtonControl button(ButtonAction onClick) {
		return new ReactButtonControl(_context, "Sign in", onClick);
	}

	private static ServiceSignInWithOAuthAction action() {
		return new ServiceSignInWithOAuthAction(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(ServiceSignInWithOAuthAction.Config.class));
	}

	private static void assertRefused(Runnable start) {
		try {
			start.run();
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SIGN_IN_ONLY_IN_BROWSER, ex.getErrorKey());
			return;
		}
		fail("A sign-in started without a click of the browser.");
	}

	/**
	 * The test suite, started with the resource bundles a refusal needs for its message.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestServiceSignInWithOAuthAction.class, ResourcesModule.Module.INSTANCE));
	}
}
