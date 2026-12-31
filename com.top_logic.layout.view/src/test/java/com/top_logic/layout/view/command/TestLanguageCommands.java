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
import java.util.TimeZone;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.I18NConstants;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.RebuildHold;
import com.top_logic.layout.react.window.RegionalSettings;
import com.top_logic.layout.react.window.WindowOptions;
import com.top_logic.layout.view.RenderedView;
import com.top_logic.util.Country;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * Tests that {@link LanguageCommands#applyLanguage(ReactContext, Locale)} asks about the unsaved
 * changes of the window before it switches the language, and switches it right away where nothing
 * is unsaved.
 */
public class TestLanguageCommands extends AbstractModelAccessTest {

	private static final String WINDOW = "test";

	private SSEUpdateQueue _queue;

	private ReactSnackbarControl _messages;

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
		_registry = new ReactWindowRegistry("test");
		_queue = _registry.getOrCreateQueue(WINDOW);
		_registry.getOrCreateWindow(WINDOW);
		session().setIfAbsent(WINDOW, TLContext.getContext());
		DefaultReactContext window = new DefaultReactContext("", WINDOW, _queue, _registry);
		_messages = new ReactSnackbarControl(window, "", ReactSnackbarControl.Variant.SUCCESS, () -> {
			// Not observed.
		});
		_messages.attach();
		ErrorSink messages = _messages.asErrorSink();
		_context = new ForwardingReactContext(window) {
			@Override
			public ErrorSink getErrorSink() {
				return messages;
			}
		};
		_dialogs = new ReactDialogManagerControl(_context);
		_window = new DirtyChannel();
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		session().removeSubSession(WINDOW);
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
	 * Tests that windows failing to take the language keep neither the remaining windows nor a display
	 * outside of the registry from taking it.
	 */
	public void testEachWindowIsReached() {
		displayWindow();
		int[] attempts = new int[1];
		TLContext failing = new TLContext() {
			@Override
			public void setCurrentLocale(Locale locale) {
				if (_registry != null && _registry.getWindow("failing1") != null) {
					attempts[0]++;
					throw new IllegalStateException("Failure provoked by the test.");
				}
				super.setCurrentLocale(locale);
			}
		};
		TLContext display = new TLContext();
		display.setSessionContext(session());
		display.setPerson(_responsible);
		SSEUpdateQueue queue = new SSEUpdateQueue();
		failing.setSessionContext(session());
		failing.setPerson(_responsible);
		TLSubSessionContext other = window("other", _responsible);
		for (String name : List.of("failing1", "failing2")) {
			_registry.getOrCreateWindow(name);
			session().setIfAbsent(name, failing);
			_windows.add(name);
		}
		try {
			ReactContext context = new DefaultReactContext("", "unregistered", queue, _registry);
			ThreadContextManager.inContext(display, () -> LanguageCommands.applyLanguage(context, target()));
			fail("The failure is reported.");
		} catch (IllegalStateException ex) {
			assertEquals("Failure provoked by the test.", ex.getMessage());
		} finally {
			queue.shutdown();
		}

		assertEquals("Each failing window was tried.", 2, attempts[0]);
		assertSwitched();
		assertEquals(target().getLanguage(), other.getCurrentLocale().getLanguage());
		assertEquals(target().getLanguage(), display.getCurrentLocale().getLanguage());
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

	/**
	 * Tests that the window showing a running job goes on in its language and says so, while the other
	 * windows follow at once.
	 */
	public void testWindowShowingJobSaysThatItWaits() {
		displayWindow();
		TLSubSessionContext other = window("other", _responsible);
		Locale before = TLContext.getContext().getCurrentLocale();
		RebuildHold job = _registry.holdRebuild(WINDOW);

		LanguageCommands.applyLanguage(_context, target());

		assertTrue("The choice is stored.", isAccountLanguage(target()));
		assertEquals(before, TLContext.getContext().getCurrentLocale());
		assertEquals(target().getLanguage(), other.getCurrentLocale().getLanguage());
		String notice = Resources.getInstance().getString(
			com.top_logic.layout.view.command.I18NConstants.NOTICE_SETTINGS_APPLIED_AFTER_JOB);
		assertTrue(_messages.stateAsJSON(), _messages.stateAsJSON().contains(notice));

		job.release();
		assertSwitched();
	}

	/**
	 * Tests that nothing is said where nothing waits.
	 */
	public void testNoNoticeWithoutJob() {
		displayWindow();

		LanguageCommands.applyLanguage(_context, target());

		assertFalse(_messages.scriptingVisible());
	}

	/**
	 * Tests that storing another country and time zone reaches every window of the user, and that the
	 * action leaves the windows alone while the settings are as displayed.
	 */
	public void testCountryAndTimeZoneFollow() {
		displayWindow();
		TLSubSessionContext other = window("other", _responsible);
		LanguageCommands.applyLanguage(_context, target());
		_registry.getWindow("other").setRootControl(_dialogs);
		int pending = _registry.getQueue("other").pendingEventCount();
		ApplyRegionalSettingsAction action = action();

		action.execute(_context, null);
		assertFalse("Nothing has changed.", _registry.getWindow("other").isRebuildRequested());
		assertEquals(pending, _registry.getQueue("other").pendingEventCount());

		TimeZone zone = TimeZone.getTimeZone("Asia/Tokyo");
		try (Transaction tx = _responsible.tKnowledgeBase().beginTransaction(ResKey.text("test"))) {
			_responsible.setTimeZone(zone);
			_responsible.setCountry(new Country("CH"));
			tx.commit();
		}
		assertEquals("input", action.execute(_context, "input"));

		assertEquals(zone, other.getCurrentTimeZone());
		assertEquals("CH", other.getCurrentLocale().getCountry());
		assertEquals(target().getLanguage(), other.getCurrentLocale().getLanguage());
		assertTrue(_registry.getWindow("other").isRebuildRequested());
		assertEquals(pending + 1, _registry.getQueue("other").pendingEventCount());
		assertEquals("The own window as well.", zone, TLContext.getContext().getCurrentTimeZone());
	}

	/**
	 * Tests that an account without an own language takes its country together with the language of the
	 * request.
	 */
	public void testCountryWithoutLanguage() {
		displayWindow();
		TLSubSessionContext other = window("other", _responsible);
		Locale former = session().getRequestLocale();
		session().setRequestLocale(Locale.ENGLISH);
		try {
			store(null, new Country("CH"));

			action().execute(_context, null);

			assertEquals(new Locale("en", "CH"), other.getCurrentLocale());
			assertTrue(_registry.getWindow("other").isRebuildRequested());
		} finally {
			session().setRequestLocale(former);
		}
	}

	/**
	 * Tests a language command in a window that goes with its opener: the page of the opener is built
	 * anew, which closes the window. Once the opener is gone, the window is built anew itself.
	 */
	public void testCommandInDetachedPanel() {
		TLSubSessionContext opener = window("opener", _responsible);
		ReactContext openerContext =
			new DefaultReactContext("", "opener", _registry.getOrCreateQueue("opener"), _registry);
		String panel = _registry.openWindow(openerContext, (context, model) -> new ReactControl(context, null, "Demo"),
			null, new WindowOptions().setCloseWithOpener(true));
		int openerEvents = _registry.getQueue("opener").pendingEventCount();
		TLContext panelSession = new TLContext();
		panelSession.setSessionContext(session());
		panelSession.setPerson(_responsible);
		session().setIfAbsent(panel, panelSession);
		ReactContext context = new DefaultReactContext("", panel, _registry.getQueue(panel), _registry);
		Locale before = panelSession.getCurrentLocale();
		try {
			ThreadContextManager.inContext(panelSession, () -> LanguageCommands.applyLanguage(context, target()));

			assertEquals(target().getLanguage(), opener.getCurrentLocale().getLanguage());
			assertTrue(_registry.getWindow("opener").isRebuildRequested());
			assertEquals(openerEvents + 1, _registry.getQueue("opener").pendingEventCount());
			assertFalse(_registry.getWindow(panel).isRebuildRequested());
			assertEquals(before, panelSession.getCurrentLocale());

			session().removeSubSession("opener");
			_windows.remove("opener");
			_registry.windowClosed("opener");
			ThreadContextManager.inContext(panelSession, () -> LanguageCommands.applyLanguage(context, target()));

			assertEquals(target().getLanguage(), panelSession.getCurrentLocale().getLanguage());
			assertTrue(_registry.getWindow(panel).isRebuildRequested());
			assertEquals(1, _registry.getQueue(panel).pendingEventCount());
		} finally {
			session().removeSubSession(panel);
			_registry.getQueue(panel).shutdown();
		}
	}

	/**
	 * Tests a language command in a display that is no window of the registry: the display itself
	 * takes the language and is loaded again, like the windows of the session.
	 */
	public void testCommandOutsideRegisteredWindow() {
		displayWindow();
		TLContext display = new TLContext();
		display.setSessionContext(session());
		display.setPerson(_responsible);
		SSEUpdateQueue queue = new SSEUpdateQueue();
		try {
			ReactContext context = new DefaultReactContext("", "unregistered", queue, _registry);

			ThreadContextManager.inContext(display, () -> LanguageCommands.applyLanguage(context, target()));

			assertSwitched();
			assertEquals(target().getLanguage(), display.getCurrentLocale().getLanguage());
			assertEquals("The page is loaded again.", 1, queue.pendingEventCount());

			ThreadContextManager.inContext(display, () -> {
				action().execute(context, null);
			});
			assertEquals("Nothing has changed.", 1, queue.pendingEventCount());
		} finally {
			queue.shutdown();
		}
	}

	private void store(Locale language, Country country) {
		try (Transaction tx = _responsible.tKnowledgeBase().beginTransaction(ResKey.text("test"))) {
			_responsible.setLanguage(language);
			_responsible.setCountry(country);
			tx.commit();
		}
	}

	private static ApplyRegionalSettingsAction action() {
		return (ApplyRegionalSettingsAction) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(TypedConfiguration.newConfigItem(ApplyRegionalSettingsAction.Config.class));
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
			new RenderedView("/WEB-INF/views/app.view.xml", null, RegionalSettings.of(TLContext.getContext()),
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
