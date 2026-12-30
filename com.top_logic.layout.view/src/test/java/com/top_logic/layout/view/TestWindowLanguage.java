/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;
import com.meterware.servletunit.ServletUnitHttpSession;

import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.layout.react.theme.UIThemeService;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.react.window.WindowName;
import com.top_logic.layout.react.window.WindowOptions;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.job.JobRunner;
import com.top_logic.layout.view.job.JobState;
import com.top_logic.util.CachePolicy;
import com.top_logic.util.Resources;

/**
 * Tests that a window bringing its own content - one opened by the application - follows a change of
 * the language: content and title are built anew, unless the window holds unsaved changes the user
 * has not decided about.
 *
 * @see ReactWindowRegistry#applyRegionalSettings(TLSessionContext, Person)
 */
public class TestWindowLanguage extends BasicTestCase {

	private static final String HOST = "http://localhost";

	private static final String VIEW_SERVLET = "/view/*";

	private static final ResKey CONTENT = I18NConstants.LANGUAGE_GROUP;

	private static final ResKey TITLE = com.top_logic.layout.react.control.button.I18NConstants.BUTTON_DISCARD;

	private ServletUnitClient _client;

	private UserSessionCleanup _userSessions;

	private TLSessionContext _session;

	private ReactWindowRegistry _registry;

	private ReactContext _opener;

	/** The channel of the view context the content of the window was built in last. */
	private DirtyChannel _dirty;

	/** The context the content of the window was built in last. */
	private ViewContext _content;

	/** How long a test waits for a job, in milliseconds. */
	private static final long PATIENCE = 20_000;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());
		ServletRunner runner = new ServletRunner();
		runner.registerServlet(VIEW_SERVLET, ViewServlet.class.getName());
		_client = runner.newClient();
		String opener = WindowName.create();

		InvocationContext login = invocation(opener, "&" + ContentHandlersRegistry.LANG_PARAMETER + "=en");
		ThreadContext.inSystemContext(TestWindowLanguage.class,
			() -> SessionService.getInstance().loginUser(login.getRequest(), login.getResponse(),
				PersonManager.getManager().getAnonymous()));
		service(login);

		HttpSession session = _client.getSession(false);
		_session = SessionService.getInstance().getSession(session);
		_registry = ReactWindowRegistry.forSession(session);
		_opener = new DefaultReactContext("", opener, _registry.getQueue(opener), _registry);
	}

	@Override
	protected void tearDown() throws Exception {
		HttpSession session = _client.getSession(false);
		if (session != null) {
			SessionService.getInstance().terminateSession(session.getId());
		}
		_client = null;
		_userSessions.deleteCreated();
		super.tearDown();
	}

	/**
	 * Tests that the content and the title of a window are built anew in the new language, and that
	 * a reload without a change of the language keeps the content.
	 */
	public void testContentAndTitleFollow() throws Exception {
		String window = open(new WindowOptions().setTitleKey(TITLE));

		assertDisplays(Locale.ENGLISH, load(window));
		ReactControl english = entry(window).getRootControl();
		load(window);
		assertSame("A reload keeps the content.", english, entry(window).getRootControl());

		switchTo(Locale.GERMAN);
		assertTrue(entry(window).isRebuildRequested());

		assertDisplays(Locale.GERMAN, load(window));
		assertNotSame(english, entry(window).getRootControl());
		assertTrue("The former content is disposed.", english.isDisposed());
		assertFalse("The rebuild is done.", entry(window).isRebuildRequested());
	}

	/**
	 * Tests that a window displayed in the language already is not built anew.
	 */
	public void testUnchangedLanguage() throws Exception {
		String window = open(new WindowOptions());
		load(window);

		switchTo(Locale.ENGLISH);

		assertFalse(entry(window).isRebuildRequested());
	}

	/**
	 * Tests that a window with unsaved changes asks about them, keeps its page and its language until
	 * they are settled, and follows afterwards.
	 */
	public void testUnsavedChangesAreKept() throws Exception {
		String window = open(new WindowOptions().setTitleKey(TITLE));
		load(window);
		ReactControl english = entry(window).getRootControl();
		StateHandler form = new Unsaved();
		_dirty.updateState(form, true);

		switchTo(Locale.GERMAN);
		String kept = load(window);

		assertDisplays(Locale.ENGLISH, kept);
		assertTrue("Marked as refused: " + kept, kept.contains(ViewServlet.REFUSED_LOAD_ATTR));
		assertSame(english, entry(window).getRootControl());
		assertFalse(english.isDisposed());
		assertEquals("The user is asked.", 1, entry(window).getQueue().getDialogManager().dirtyHandlers().size()
			+ _dirty.getDirtyHandlers().size());
		assertEquals("The window goes on in the language of its page.", Locale.ENGLISH.getLanguage(),
			_session.getSubSession(window).getCurrentLocale().getLanguage());
		assertTrue("The new language is still to come.", entry(window).isRebuildRequested());

		_dirty.updateState(form, false);
		assertDisplays(Locale.GERMAN, load(window));
	}

	/**
	 * Tests that a window whose content is outdated for another reason is built anew without asking.
	 */
	public void testRequestedRebuildDiscards() throws Exception {
		String window = open(new WindowOptions());
		load(window);
		ReactControl before = entry(window).getRootControl();
		_dirty.updateState(new Unsaved(), true);

		switchTo(Locale.GERMAN);
		entry(window).requestRebuild();
		String page = load(window);

		assertFalse(page, page.contains(ViewServlet.REFUSED_LOAD_ATTR));
		assertNotSame(before, entry(window).getRootControl());
	}

	/**
	 * Tests that a window showing a part of its opener is left to its opener.
	 */
	public void testWindowOfOpenerIsLeftAlone() throws Exception {
		String window = open(new WindowOptions().setCloseWithOpener(true));
		load(window);
		int pending = entry(window).getQueue().pendingEventCount();

		switchTo(Locale.GERMAN);

		assertFalse(entry(window).isRebuildRequested());
		assertEquals("Told to reload, the window would close.", pending,
			entry(window).getQueue().pendingEventCount());
		assertTrue(entry(_opener.getWindowName()).isRebuildRequested());
	}

	/**
	 * Tests that a window showing a running job keeps its page and its language, also when the user
	 * reloads it, and is built anew once the job has ended and its message is closed.
	 */
	public void testWindowWithRunningJobWaits() throws Exception {
		String window = open(new WindowOptions().setTitleKey(TITLE));
		load(window);
		ReactControl english = entry(window).getRootControl();
		CountDownLatch mayEnd = new CountDownLatch(1);
		DefaultViewChannel job = startJob(window, mayEnd);
		int pending = entry(window).getQueue().pendingEventCount();

		switchTo(Locale.GERMAN);

		assertEquals("Not told to reload.", pending, entry(window).getQueue().pendingEventCount());
		String kept = load(window);
		assertDisplays(Locale.ENGLISH, kept);
		assertFalse("Nothing is asked.", kept.contains(ViewServlet.REFUSED_LOAD_ATTR));
		assertSame(english, entry(window).getRootControl());
		assertEquals(Locale.ENGLISH.getLanguage(),
			_session.getSubSession(window).getCurrentLocale().getLanguage());

		mayEnd.countDown();
		await(() -> !entry(window).isWorkRunning());
		assertTrue(((JobState) job.get()).isFinished());
		assertTrue("The message about the result is shown.", snackbar(window).scriptingVisible());
		assertTrue(entry(window).isRebuildHeld());
		pending = entry(window).getQueue().pendingEventCount();
		assertEquals(Locale.ENGLISH.getLanguage(),
			_session.getSubSession(window).getCurrentLocale().getLanguage());

		snackbar(window).hide();
		assertFalse(entry(window).isRebuildHeld());
		assertTrue("Told to reload.", entry(window).getQueue().pendingEventCount() > pending);
		assertDisplays(Locale.GERMAN, load(window));
		assertTrue(english.isDisposed());
	}

	/**
	 * Tests that a reload by the user after the end of the job builds the window anew, whether its
	 * message was closed or not, and only once.
	 */
	public void testReloadAfterJob() throws Exception {
		String window = open(new WindowOptions().setTitleKey(TITLE));
		load(window);
		CountDownLatch mayEnd = new CountDownLatch(1);
		startJob(window, mayEnd);
		switchTo(Locale.GERMAN);
		mayEnd.countDown();
		await(() -> !entry(window).isWorkRunning());

		assertDisplays(Locale.GERMAN, load(window));
		ReactControl german = entry(window).getRootControl();
		assertFalse(entry(window).isRebuildRequested());
		assertEquals("Hiding the message of the former page is the only event: the page is not loaded a second time.",
			1, entry(window).getQueue().pendingEventCount());

		load(window);
		assertSame(german, entry(window).getRootControl());
	}

	/**
	 * Tests that a job changes nothing for a window whose settings stay as they are.
	 */
	public void testJobWithoutChange() throws Exception {
		String window = open(new WindowOptions());
		load(window);
		ReactControl displayed = entry(window).getRootControl();
		CountDownLatch mayEnd = new CountDownLatch(1);
		DefaultViewChannel job = startJob(window, mayEnd);
		mayEnd.countDown();
		await(() -> ((JobState) job.get()).isFinished());

		load(window);
		assertSame(displayed, entry(window).getRootControl());
	}

	/**
	 * Tests that a window with unsaved changes and a running job asks about the changes only after the
	 * job, and goes on with all its former settings until they are settled.
	 */
	public void testUnsavedChangesBesideJob() throws Exception {
		String window = open(new WindowOptions().setTitleKey(TITLE));
		load(window);
		TimeZone zone = _session.getSubSession(window).getCurrentTimeZone();
		CountDownLatch mayEnd = new CountDownLatch(1);
		startJob(window, mayEnd);
		_dirty.updateState(new Unsaved(), true);
		switchTo(Locale.GERMAN);

		assertFalse(load(window).contains(ViewServlet.REFUSED_LOAD_ATTR));

		mayEnd.countDown();
		await(() -> !entry(window).isWorkRunning());
		_session.getSubSession(window).setCurrentTimeZone(TimeZone.getTimeZone("Asia/Tokyo"));
		String asked = load(window);
		assertTrue(asked, asked.contains(ViewServlet.REFUSED_LOAD_ATTR));
		assertDisplays(Locale.ENGLISH, asked);
		assertEquals("The time zone of the page.", zone, _session.getSubSession(window).getCurrentTimeZone());
	}

	/**
	 * Starts a job in the given window that ends once it may, with a message about its result.
	 */
	private DefaultViewChannel startJob(String window, CountDownLatch mayEnd) {
		DefaultViewChannel channel = new DefaultViewChannel("job");
		ThreadContextManager.inContext(_session.getSubSession(window), () -> {
			new JobRunner(_content, channel, List.of(), false, 0,
				state -> _content.getErrorSink().showInfo(Fragments.message(CONTENT)))
					.start((job, arguments) -> {
						mayEnd.await(PATIENCE, TimeUnit.MILLISECONDS);
						return null;
					}, List.of());
		});
		return channel;
	}

	private ReactSnackbarControl snackbar(String window) {
		return entry(window).getRootControl().displayedChildren().stream()
			.filter(ReactSnackbarControl.class::isInstance)
			.map(ReactSnackbarControl.class::cast)
			.findFirst()
			.orElseThrow();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.currentTimeMillis() + PATIENCE;
		while (!condition.getAsBoolean()) {
			assertTrue("Not reached in time.", System.currentTimeMillis() < deadline);
			Thread.sleep(10);
		}
	}

	private void switchTo(Locale locale) {
		_session.setRequestLocale(locale);
		_registry.applyRegionalSettings(_session, _session.getOriginalUser());
	}

	private String open(WindowOptions options) {
		return _registry.openWindow(_opener, (context, model) -> {
			ViewContext viewContext = new DefaultViewContext(context);
			_content = viewContext;
			_dirty = viewContext.getDirtyChannel();
			return new ReactTextControl(viewContext, Resources.getInstance().getString(CONTENT));
		}, null, options);
	}

	private WindowEntry entry(String window) {
		return _registry.getWindow(window);
	}

	private static void assertDisplays(Locale locale, String page) {
		Resources resources = Resources.getInstance(locale);
		assertTrue(page, page.contains("lang=\"" + locale.getLanguage() + "\""));
		assertTrue(page, page.contains("<title>" + resources.getString(TITLE) + "</title>"));
		assertTrue(page, page.contains(resources.getString(CONTENT)));
	}

	private String load(String window) throws Exception {
		return service(invocation(window, ""));
	}

	private InvocationContext invocation(String window, String parameters) throws Exception {
		return _client.newInvocation(new GetMethodWebRequest(
			HOST + ViewServlet.ROOT_PATH + "?" + ViewServlet.WINDOW_PARAM + "=" + window + parameters));
	}

	private String service(InvocationContext invocation) throws Exception {
		invocation.service();
		HttpSession session = invocation.getRequest().getSession(false);
		_client.putCookie(ServletUnitHttpSession.SESSION_COOKIE_NAME, session.getId());
		return invocation.getServletResponse().getText();
	}

	/** Unsaved changes. */
	private static final class Unsaved implements StateHandler {

		Unsaved() {
			super();
		}

		@Override
		public boolean isDirty() {
			return true;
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
			// Not exercised.
		}

		@Override
		public String getDescription() {
			return "form";
		}
	}

	/**
	 * The suite of tests to execute, with sessions, persons and the services rendering a page of the
	 * view application.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestWindowLanguage.class),
			SessionService.Module.INSTANCE, CachePolicy.Module.INSTANCE, SchedulerService.Module.INSTANCE,
			UIThemeService.Module.INSTANCE, ClientResources.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
