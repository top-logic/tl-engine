/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component.configuration;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;
import test.com.top_logic.layout.TestControl;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.ExternalLoginFailure;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethod;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethodProvider;
import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.services.simpleajax.JSSnipplet;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.gui.layout.TLLayoutServlet;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.ControlScope;
import com.top_logic.layout.FrameScope;
import com.top_logic.layout.WindowScope;
import com.top_logic.layout.basic.AbstractDisplayContext;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.CommandField;
import com.top_logic.layout.messagebox.AbstractDialog;
import com.top_logic.layout.structure.DialogWindowControl;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TopLogicServlet;

/**
 * Test for the external logins offered by {@link LoginViewDialog} and the page they return to, see
 * {@link OpenLoginDialogHook}.
 */
@SuppressWarnings("javadoc")
public class TestLoginViewDialog extends TestControl {

	/** {@link LoginMethod} recording the page to return to. */
	private static final class TestingMethod implements LoginMethod {

		private final String _id;

		private final ResKey _label;

		private final ThemeImage _icon;

		private final boolean _available;

		TestingMethod(String id, ResKey label, ThemeImage icon, boolean available) {
			_id = id;
			_label = label;
			_icon = icon;
			_available = available;
		}

		@Override
		public String getId() {
			return _id;
		}

		@Override
		public ResKey getLabel() {
			return _label;
		}

		@Override
		public ThemeImage getIcon() {
			return _icon;
		}

		@Override
		public boolean isAvailable() {
			return _available;
		}

		@Override
		public String getInitiationUrl(String returnToUrl, String windowName) {
			_returnTo = returnToUrl;
			_windowName = windowName;
			return "/external?id=" + _id + "&startPage=" + URLEncoder.encode(returnToUrl, StandardCharsets.UTF_8);
		}
	}

	/** Provider of the {@link TestLoginViewDialog#_methods}. */
	public static final class TestingProvider implements LoginMethodProvider {
		@Override
		public List<? extends LoginMethod> getLoginMethods() {
			return _methods;
		}
	}

	private static final ResKey FIRST_LABEL = I18NConstants.CHANGE_PASSWORD;

	private static final ResKey SECOND_LABEL = I18NConstants.LOGOUT;

	private static final ResKey FAILURE =
		com.top_logic.base.accesscontrol.I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED;

	static List<LoginMethod> _methods = List.of();

	static String _returnTo;

	static String _windowName;

	private ServletRunner _runner;

	private InvocationContext _invocation;

	private UserSessionCleanup _userSessions;

	private Person _userBefore;

	private final List<JSSnipplet> _actions = new ArrayList<>();

	private WindowScope _window;

	@Override
	protected void setUp() throws Exception {
		_runner = new ServletRunner();
		_runner.registerServlet("lpServlet", TLLayoutServlet.class.getName());
		_invocation = newInvocation("");

		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());
		_userBefore = TLContext.getContext().getPerson();
		TLContext.getContext().setPerson(PersonManager.getManager().getAnonymous());
		_methods = List.of();
		_returnTo = null;
		_windowName = null;
	}

	@Override
	protected void tearDown() throws Exception {
		_methods = List.of();
		TLContext.getContext().setPerson(_userBefore);
		ThreadContext.inSystemContext(TestLoginViewDialog.class, () -> {
			_userSessions.deleteCreated();
			return null;
		});
		super.tearDown();
	}

	/** One button for each available method, with its label, with or without icon. */
	public void testButtons() {
		_methods = List.of(
			new TestingMethod("first", FIRST_LABEL, null, true),
			new TestingMethod("hidden", I18NConstants.LOGIN, null, false),
			new TestingMethod("second", SECOND_LABEL, com.top_logic.layout.Icons.APP_LOGO, true));
		LoginViewDialog dialog = new LoginViewDialog();
		dialog.open(displayContext());

		List<CommandField> buttons = loginButtons(dialog);
		assertEquals(2, buttons.size());
		assertEquals(text(FIRST_LABEL), buttons.get(0).getLabel());
		assertNull(buttons.get(0).getImage());
		assertEquals(text(SECOND_LABEL), buttons.get(1).getLabel());
		assertNotNull(buttons.get(1).getImage());

		String html = html(dialog);
		assertContains("loginMethods", html);
		assertContains(TagUtil.encodeXML(text(FIRST_LABEL)), html);
		assertContains(TagUtil.encodeXML(text(SECOND_LABEL)), html);
		assertTrue("The buttons follow the password field.",
			html.indexOf("type=\"password\"") < html.indexOf(TagUtil.encodeXML(text(FIRST_LABEL))));

		assertEquals("Enter submits name and password.", text(I18NConstants.LOGIN),
			((CommandModel) dialog.getDialogModel().getDefaultCommand()).getLabel());
	}

	/** Without a login method, the dialog has neither a button nor a place for one. */
	public void testNoMethod() {
		LoginViewDialog dialog = new LoginViewDialog();
		dialog.open(displayContext());

		assertEquals(0, loginButtons(dialog).size());
		assertFalse(html(dialog).contains("loginMethods"));
	}

	/** The external login returns to the link with all its parameters, encoded once. */
	public void testReturnToLink() throws Exception {
		_methods = List.of(new TestingMethod("first", FIRST_LABEL, null, true));
		request("?type=my.module%3AType&id=a%26b+c&" + ContentHandlersRegistry.LANG_PARAMETER + "=de&"
			+ TopLogicServlet.SESSION_CHECK + "=true&" + TopLogicServlet.PARAM_START_PAGE + "=x&"
			+ ExternalAuthenticationServlet.WINDOW_PARAM + "=w");

		press(openByHook());

		assertTrue(TopLogicServlet.isApplicationPath(_returnTo));
		String[] parts = _returnTo.split("\\?");
		assertEquals(layoutServlet(), parts[0]);
		assertEquals(set("type=" + URLEncoder.encode("my.module:Type", StandardCharsets.UTF_8),
			"id=" + URLEncoder.encode("a&b c", StandardCharsets.UTF_8), "lang=de"),
			toSet(List.of(parts[1].split("&"))));
		assertNull("The login applies to the whole session.", _windowName);

		// Navigating back opens the link again.
		assertContains(replaceState(displayContext().getContextPath() + _returnTo), redirectScript());
	}

	/** Without a link, the external login returns to the layout servlet without parameters. */
	public void testReturnWithoutLink() {
		_methods = List.of(new TestingMethod("first", FIRST_LABEL, null, true));

		press(openByHook());
		assertEquals(layoutServlet(), _returnTo);
	}

	/** The dialog opened from the menu returns to the layout servlet. */
	public void testReturnFromMenu() throws Exception {
		_methods = List.of(new TestingMethod("first", FIRST_LABEL, null, true));
		LoginViewDialog dialog = new LoginViewDialog();
		dialog.open(displayContext());

		press(dialog);
		assertEquals(layoutServlet(), _returnTo);
		assertContains(replaceState(displayContext().getContextPath() + layoutServlet()), redirectScript());
	}

	/** The button ends the anonymous session, keeps the dialog open and sends the browser away. */
	public void testEndsSession() throws Exception {
		_methods = List.of(new TestingMethod("first", FIRST_LABEL, null, true));
		SessionService service = SessionService.getInstance();
		HttpServletRequest request = _invocation.getRequest();
		HttpSession session = ThreadContext.inSystemContext(TestLoginViewDialog.class,
			() -> service.loginUser(request, _invocation.getResponse(), PersonManager.getManager().getAnonymous()));
		String sessionId = session.getId();
		assertNotNull(service.getSession(session));

		LoginViewDialog dialog = new LoginViewDialog();
		dialog.open(displayContext());
		press(dialog);

		assertContains("services.ajax.mainLayout.location = ", redirectScript());
		assertContains("external", redirectScript());
		assertFalse("Session still registered.", service.getSessionIDs().contains(sessionId));
		HttpSession after = request.getSession(false);
		assertTrue("HTTP session still valid.", after == null || !after.getId().equals(sessionId));
		assertFalse("The bookmark of the link must not be displayed in the ended session.",
			dialog.getDialogModel().isClosed());
	}

	/** The navigation carries the URLs as JavaScript strings; the history is changed before leaving. */
	public void testRedirectScript() throws Exception {
		TagWriter out = new TagWriter();
		MainLayout.createFullRedirect("/external?a=1&b='x'", "/app/page?c='y'").getCodeFragment().append(displayContext(), out);
		String script = out.toString();
		assertContains("services.ajax.skipNotifyUnload=true;", script);
		assertContains("services.ajax.mainLayout.location = ", script);
		assertFalse("Quote not escaped: " + script, script.contains("b='x'"));
		assertContains(replaceState("/app/page?c='y'"), script);
		assertFalse("Quote not escaped: " + script, script.contains("c='y'"));
		assertTrue("History changed too late: " + script,
			script.indexOf("history.replaceState(") < script.indexOf("mainLayout.location = "));
	}

	/** The reason of a rejection is shown as text by one dialog, however often it is rendered. */
	public void testFailureShownOnce() {
		ExternalLoginFailure.report(_invocation.getRequest(), ResKey.text("<b>rejected</b>"));
		LoginViewDialog dialog = openByHook();
		assertContains("&lt;b>rejected&lt;/b>", html(dialog).replace("&gt;", ">"));
		assertFalse(html(dialog).contains("<b>rejected"));
		assertNull(ExternalLoginFailure.take(_invocation.getRequest().getSession(false)));

		LoginViewDialog next = new LoginViewDialog();
		next.open(displayContext());
		assertFalse(html(next).contains("rejected"));
	}

	/** The dialog opened from the menu shows the reason as well. */
	public void testFailureFromMenu() {
		ExternalLoginFailure.report(_invocation.getRequest(), FAILURE);
		LoginViewDialog dialog = new LoginViewDialog();
		dialog.open(displayContext());
		assertContains(TagUtil.encodeXML(text(FAILURE)), html(dialog));
	}

	/** The reason survives the anonymous login that precedes the dialog. */
	public void testFailureSurvivesAnonymousLogin() throws Exception {
		HttpServletRequest request = _invocation.getRequest();
		ExternalLoginFailure.report(request, FAILURE);
		HttpSession session = ThreadContext.inSystemContext(TestLoginViewDialog.class,
			() -> SessionService.getInstance().loginUser(request, _invocation.getResponse(),
				PersonManager.getManager().getAnonymous()));
		try {
			assertContains(TagUtil.encodeXML(text(FAILURE)), html(openByHook()));
		} finally {
			SessionService.getInstance().terminateSession(session.getId());
		}
	}

	private LoginViewDialog openByHook() {
		MainLayout mainLayout = MainLayout.getMainLayout(displayContext());
		new OpenLoginDialogHook().handleLogin(mainLayout, () -> {
			// No further hook.
		});
		List<DialogWindowControl> dialogs = new ArrayList<>(displayContext().getWindowScope().getDialogs());
		return (LoginViewDialog) AbstractDialog
			.getDialog(dialogs.get(dialogs.size() - 1).getDialogModel());
	}

	private void press(LoginViewDialog dialog) {
		assertTrue(loginButtons(dialog).get(0).executeCommand(displayContext()).isSuccess());
	}

	private static List<CommandField> loginButtons(LoginViewDialog dialog) {
		List<CommandField> result = new ArrayList<>();
		for (var it = dialog.getFormContext().getMembers(); it.hasNext();) {
			FormMember member = (FormMember) it.next();
			if (member instanceof CommandField button) {
				result.add(button);
			}
		}
		return result;
	}

	private String html(LoginViewDialog dialog) {
		for (DialogWindowControl control : displayContext().getWindowScope().getDialogs()) {
			if (control.getDialogModel() == dialog.getDialogModel()) {
				return writeControl(control.getChildControl());
			}
		}
		throw new AssertionError("Dialog not open.");
	}

	/** The script sent to the browser by the button pressed. */
	private String redirectScript() throws IOException {
		assertEquals(1, _actions.size());
		TagWriter out = new TagWriter();
		_actions.get(0).getCodeFragment().append(displayContext(), out);
		return out.toString();
	}

	private static String replaceState(String url) throws IOException {
		TagWriter out = new TagWriter();
		TagUtil.writeJsString(out, url);
		return "services.ajax.mainLayout.history.replaceState(null, '', " + out + ");";
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	private static String layoutServlet() {
		return ApplicationPages.getInstance().getLayoutServletPath();
	}

	/** Starts processing a request with the given query string. */
	private void request(String query) throws Exception {
		_invocation = newInvocation(query);
		newInteraction();
	}

	private InvocationContext newInvocation(String query) throws Exception {
		return _runner.newClient().newInvocation(new GetMethodWebRequest("http://ignore/lpServlet" + query));
	}

	@Override
	protected AbstractDisplayContext createDisplayContext(ControlScope scope) {
		DummyDisplayContext result = new DummyDisplayContext() {
			@Override
			public HttpServletRequest asRequest() {
				return _invocation.getRequest();
			}

			@Override
			public HttpServletResponse asResponse() {
				return _invocation.getResponse();
			}

			@Override
			public WindowScope getWindowScope() {
				return _window;
			}
		};
		// The window of the test is not displayed, so that its frame accepts no actions.
		WindowScope window = scope.getFrameScope().getWindowScope();
		FrameScope frame = proxy(FrameScope.class, "addClientAction", arguments -> {
			_actions.add((JSSnipplet) arguments[0]);
			return null;
		}, window);
		_window = proxy(WindowScope.class, "getTopLevelFrameScope", arguments -> frame, window);
		result.initScope(scope);
		result.installSubSessionContext(TLContext.getContext());
		return result;
	}

	private static <T> T proxy(Class<T> type, String method, Function<Object[], Object> implementation,
			Object delegate) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
			(self, called, arguments) -> called.getName().equals(method) ? implementation.apply(arguments)
				: called.invoke(delegate, arguments)));
	}

	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestLoginViewDialog.class),
			SessionService.Module.INSTANCE, Login.Module.INSTANCE, MaintenanceWindowManager.Module.INSTANCE);
		test = PersonManagerSetup.createPersonManagerSetup(test);
		return TestControl.suite(new CustomPropertiesSetup(test,
			CustomPropertiesDecorator.createFileName(TestLoginViewDialog.class), true));
	}

}
