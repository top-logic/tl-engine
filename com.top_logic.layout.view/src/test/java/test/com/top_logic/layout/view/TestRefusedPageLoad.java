/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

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
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.theme.UIThemeService;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowName;
import com.top_logic.layout.view.ViewServlet;
import com.top_logic.util.CachePolicy;

/**
 * Tests the page answering a load the displayed page refuses: it is marked with the URL refused, by
 * which the client knows that it has to return to the history entry it came from.
 *
 * @see ViewServlet#REFUSED_LOAD_ATTR
 */
public class TestRefusedPageLoad extends BasicTestCase {

	private static final String HOST = "http://localhost";

	private static final String VIEW_SERVLET = "/view/*";

	private static final String SHOWN = TestForwardToView.VIEW + "?" + TestForwardToView.NR_PARAM + "=1";

	private static final String OTHER = TestForwardToView.VIEW + "?" + TestForwardToView.NR_PARAM + "=2";

	private ServletUnitClient _client;

	private UserSessionCleanup _userSessions;

	private String _window;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());
		ServletRunner runner = new ServletRunner();
		runner.registerServlet(VIEW_SERVLET, ViewServlet.class.getName());
		_client = runner.newClient();
		_window = WindowName.create();

		InvocationContext login = invocation(SHOWN);
		ThreadContext.inSystemContext(TestRefusedPageLoad.class,
			() -> SessionService.getInstance().loginUser(login.getRequest(), login.getResponse(),
				PersonManager.getManager().getAnonymous()));
		assertNotRefused(service(login));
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
	 * Tests that a page without unsaved changes takes up another URL.
	 */
	public void testAcceptedLoad() throws Exception {
		assertNotRefused(load(OTHER));
	}

	/**
	 * Tests that a page kept over another URL names that URL, and that the page is not marked when it
	 * is loaded with its own URL afterwards.
	 */
	public void testRefusedLoad() throws Exception {
		openDirtyDialog();

		assertRefused(OTHER, load(OTHER));
		assertNotRefused(load(SHOWN));
		assertRefused(OTHER, load(OTHER));
	}

	/**
	 * Tests that a page that would be replaced, because another language is requested, is marked as
	 * well.
	 */
	public void testRefusedReplacement() throws Exception {
		openDirtyDialog();

		String german = SHOWN + "&" + ContentHandlersRegistry.LANG_PARAMETER + "=de";
		String english = SHOWN + "&" + ContentHandlersRegistry.LANG_PARAMETER + "=en";
		String first = load(german);
		// One of both is not the language displayed.
		assertRefused(first.contains(ViewServlet.REFUSED_LOAD_ATTR) ? german : english,
			first.contains(ViewServlet.REFUSED_LOAD_ATTR) ? first : load(english));
	}

	/**
	 * Tests that a page replaces the one displayed before, even if that one fails to be disposed.
	 */
	public void testReplacedPageFailsToBeDisposed() throws Exception {
		SSEUpdateQueue queue = ReactWindowRegistry.forSession(_client.getSession(false)).getQueue(_window);
		ReactControl replaced = queue.getRootControl();
		replaced.addCleanupAction(() -> {
			throw new IllegalStateException("Expected in test.");
		});

		// One of both is not the language displayed.
		assertNotRefused(load(SHOWN + "&" + ContentHandlersRegistry.LANG_PARAMETER + "=de"));
		assertNotRefused(load(SHOWN + "&" + ContentHandlersRegistry.LANG_PARAMETER + "=en"));

		assertTrue(replaced.isDisposed());
		assertNotSame(replaced, queue.getRootControl());
		assertFalse(queue.getRootControl().isDisposed());
	}

	private void openDirtyDialog() {
		SSEUpdateQueue queue = ReactWindowRegistry.forSession(_client.getSession(false)).getQueue(_window);
		DialogManager dialogs = queue.getDialogManager();
		DirtyChannel dirty = new DirtyChannel();
		dirty.updateState(new StubHandler(), true);
		ReactWindowControl dialog = new ReactWindowControl(queue.getRootControl().getReactContext(), "Edited",
			DisplayDimension.px(450), () -> {
				// Not closed by the user.
			});
		dialogs.openDialog(true, dialog, dirty, result -> {
			// No result expected.
		});
		assertEquals(1, dialogs.dirtyHandlers().size());
	}

	private static void assertRefused(String url, String page) {
		String attribute = ViewServlet.REFUSED_LOAD_ATTR + "=\"" + url.replace("&", "&amp;") + "\"";
		assertTrue("Missing " + attribute + ": " + page, page.contains(attribute));
	}

	private static void assertNotRefused(String page) {
		assertTrue("Not the page: " + page, page.contains("data-window-name"));
		assertFalse("Marked as refused: " + page, page.contains(ViewServlet.REFUSED_LOAD_ATTR));
	}

	/** Loads the page with the given URL in the window. */
	private String load(String url) throws Exception {
		return service(invocation(url));
	}

	private InvocationContext invocation(String url) throws Exception {
		return _client.newInvocation(new GetMethodWebRequest(
			HOST + ViewServlet.ROOT_PATH + url + "&" + ViewServlet.WINDOW_PARAM + "=" + _window));
	}

	private String service(InvocationContext invocation) throws Exception {
		invocation.service();
		HttpSession session = invocation.getRequest().getSession(false);
		_client.putCookie(ServletUnitHttpSession.SESSION_COOKIE_NAME, session.getId());
		return invocation.getServletResponse().getText();
	}

	/** Unsaved changes. */
	private static final class StubHandler implements StateHandler {

		StubHandler() {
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
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestRefusedPageLoad.class),
			SessionService.Module.INSTANCE, CachePolicy.Module.INSTANCE, SchedulerService.Module.INSTANCE,
			UIThemeService.Module.INSTANCE, ClientResources.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
