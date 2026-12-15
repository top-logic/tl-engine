/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.I18NConstants;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.RenderedView;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * Tests that {@link LanguageCommands#applyLanguage(ReactContext, Locale)} asks about the unsaved
 * changes of the window before it switches the language, and switches it right away where nothing
 * is unsaved.
 */
public class TestLanguageCommands extends AbstractModelAccessTest {

	private SSEUpdateQueue _queue;

	private ReactContext _context;

	private ReactDialogManagerControl _dialogs;

	private DirtyChannel _window;

	private Locale _target;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_dialogs = new ReactDialogManagerControl(_context);
		_window = new DirtyChannel();
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _responsible;
	}

	/**
	 * Tests that a window without unsaved changes switches the language right away.
	 */
	public void testCleanWindowSwitches() {
		displayWindow();

		LanguageCommands.applyLanguage(_context, target());

		assertEquals("Nothing is asked.", 0, openDialogs());
		assertSwitched();
	}

	/**
	 * Tests that unsaved changes of the window are asked about before anything changes, and that
	 * the language is switched once they are discarded.
	 */
	public void testUnsavedChangesAskFirst() {
		displayWindow();
		Unsaved form = new Unsaved();
		_window.updateState(form, true);
		Locale before = TLContext.getContext().getCurrentLocale();

		LanguageCommands.applyLanguage(_context, target());

		assertEquals("The user is asked about the unsaved changes.", 1, openDialogs());
		assertFalse("The language of the account is not changed yet.", isAccountLanguage(target()));
		assertEquals("The session renders in its language until the user decided.", before,
			TLContext.getContext().getCurrentLocale());

		click(Resources.getInstance().getString(I18NConstants.BUTTON_DISCARD));

		assertTrue("The changes are discarded.", form._discarded);
		assertEquals(0, openDialogs());
		assertSwitched();
	}

	/**
	 * Tests that the unsaved input of an open dialog is asked about as well.
	 */
	public void testUnsavedDialogInputAsksFirst() {
		displayWindow();
		DirtyChannel dialog = new DirtyChannel();
		dialog.updateState(new Unsaved(), true);
		ReactWindowControl window = new ReactWindowControl(_context, "dialog", DisplayDimension.px(450), () -> {
			// Not closed by this test.
		});
		_dialogs.openDialog(false, window, dialog, result -> {
			// Not closed by this test.
		});

		LanguageCommands.applyLanguage(_context, target());

		assertEquals("The question opens above the dialog.", 2, openDialogs());
		assertFalse(isAccountLanguage(target()));
	}

	private void displayWindow() {
		RenderedView.store(ThreadContextManager.getSubSession(),
			new RenderedView("/WEB-INF/views/app.view.xml", null, TLContext.getContext().getCurrentLocale(),
				_responsible, _window));
	}

	/**
	 * A supported language the account does not have.
	 */
	private Locale target() {
		if (_target == null) {
			List<Locale> supported = ResourcesModule.getInstance().getSupportedLocales();
			assertTrue("Two languages to switch between.", supported.size() > 1);
			_target = supported.stream()
				.filter(locale -> !isAccountLanguage(locale))
				.findFirst()
				.orElseThrow();
		}
		return _target;
	}

	private void assertSwitched() {
		assertTrue("The account has the new language.", isAccountLanguage(target()));
		assertEquals("The session renders in the new language.", target().getLanguage(),
			TLContext.getContext().getCurrentLocale().getLanguage());
	}

	private boolean isAccountLanguage(Locale locale) {
		Locale language = _responsible.getLanguage();
		return language != null && language.getLanguage().equals(locale.getLanguage());
	}

	private int openDialogs() {
		return _dialogs.displayedChildren().size();
	}

	private void click(String label) {
		List<ReactControl> dialogs = _dialogs.displayedChildren();
		ReactButtonControl button = findButton(dialogs.get(dialogs.size() - 1), label);
		assertNotNull("The question offers '" + label + "'.", button);
		button.executeCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private static ReactButtonControl findButton(ReactControl control, String label) {
		if (control instanceof ReactButtonControl button
			&& button.scriptingScalarState().containsValue(label)) {
			return button;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = findButton(child, label);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * A form with unsaved input.
	 */
	private static class Unsaved implements StateHandler {

		boolean _discarded;

		@Override
		public boolean isDirty() {
			return !_discarded;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			// Not exercised.
		}

		@Override
		public void executeDiscard() {
			_discarded = true;
		}

		@Override
		public String getDescription() {
			return "form";
		}
	}

	/**
	 * The suite, providing the account whose language is switched.
	 */
	public static Test suite() {
		return suite(TestLanguageCommands.class);
	}

}
