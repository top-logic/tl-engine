/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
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

	private ReactWindowRegistry _registry;

	/** The windows whose sub-session a test has created. */
	private final List<String> _windows = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_registry = new ReactWindowRegistry("test");
		_context = new DefaultReactContext("", "test", _queue, _registry);
		_dialogs = new ReactDialogManagerControl(_context);
		_window = new DirtyChannel();
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		for (String window : _windows) {
			session().removeSubSession(window);
			_registry.getQueue(window).shutdown();
		}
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

	/**
	 * Tests that every window the user works in takes the new language and is built anew, while a
	 * window in which another user is logged in keeps its language.
	 */
	public void testOtherWindowsFollow() {
		displayWindow();
		TLSubSessionContext other = window("other", _responsible);
		TLSubSessionContext foreign = window("foreign", _outsider);
		Locale before = foreign.getCurrentLocale();

		LanguageCommands.applyLanguage(_context, target());

		assertSwitched();
		assertEquals("The other window has the new language.", target().getLanguage(),
			other.getCurrentLocale().getLanguage());
		assertTrue("The other window is built anew.", _registry.getWindow("other").isRebuildRequested());
		assertFalse("Its unsaved changes are asked about.", _registry.getWindow("other").isUnsavedDiscarded());
		assertEquals("The other window is told to reload.", 1,
			_registry.getQueue("other").pendingEventCount());
		assertEquals(before, foreign.getCurrentLocale());
		assertFalse(_registry.getWindow("foreign").isRebuildRequested());
	}

	/**
	 * Tests that a window left behind in the former language can be switched to the language the
	 * account has already.
	 */
	public void testWindowBehindAccountSwitches() {
		displayWindow();
		Locale former = TLContext.getContext().getCurrentLocale();
		LanguageCommands.applyLanguage(_context, target());
		TLContext.getContext().setCurrentLocale(former);
		int pending = _queue.pendingEventCount();

		LanguageCommands.applyLanguage(_context, target());

		assertSwitched();
		assertEquals("The page is loaded in the language.", pending + 1, _queue.pendingEventCount());
	}

	/** Creates another window of the session, displayed to the given user. */
	private TLSubSessionContext window(String name, Person user) {
		_registry.getOrCreateWindow(name);
		TLContext result = new TLContext();
		result.setSessionContext(session());
		result.setPerson(user);
		session().setIfAbsent(name, result);
		_windows.add(name);
		return result;
	}

	private static TLSessionContext session() {
		return TLContext.getContext().getSessionContext();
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
