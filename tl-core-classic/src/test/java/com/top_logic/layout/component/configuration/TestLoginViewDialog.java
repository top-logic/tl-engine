/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.component.configuration;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.servlet.http.HttpSession;

import test.com.top_logic.ComponentTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.base.accesscontrol.FailedLoginCounts;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;
import test.com.top_logic.layout.TestControl;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalAuthentication;
import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.ExternalLoginFailure;
import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethod;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethodProvider;
import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.security.util.Password;
import com.top_logic.base.services.simpleajax.JSSnipplet;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.DialogWindowScope;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.mig.html.layout.LoginHook;
import com.top_logic.mig.html.layout.MainLayout.GlobalConfig;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.gui.layout.TLLayoutServlet;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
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
import com.top_logic.layout.internal.ExternalLoginForLinks;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.messagebox.AbstractDialog;
import com.top_logic.layout.structure.DialogWindowControl;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.util.Resources;
import com.top_logic.util.license.LicenseTool;
import com.top_logic.util.TLContext;
import com.top_logic.util.TopLogicServlet;

/**
 * Test for the external logins offered by {@link LoginViewDialog} and the page they return to, see
 * {@link OpenLoginDialogHook}, and for links leading directly to the external login, see
 * {@link ExternalLoginForLinks}.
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

	/** Hook that handles links with the parameter {@link #PARAM}. */
	public static final class LinkHook implements LoginHook {

		static final String PARAM = "testLink";

		static final List<String> _calls = new ArrayList<>();

		@Override
		public void handleLogin(MainLayout mainLayout, Runnable callback) {
			_calls.add("login");
			callback.run();
		}

		@Override
		public void handleLink(MainLayout mainLayout, Runnable callback) {
			DisplayContext context = DefaultDisplayContext.getDisplayContext();
			if (context.asRequest().getParameter(PARAM) != null) {
				_calls.add("link");
				context.set(SubsessionHandler.BOOKMARK_HANDLED, true);
			}
			callback.run();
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

	private static final String LOGIN_PAGE = "/servlet/openid";

	static List<LoginMethod> _methods = List.of();

	static String _returnTo;

	static String _windowName;

	private ServletRunner _runner;

	private InvocationContext _invocation;

	private UserSessionCleanup _userSessions;

	private Person _userBefore;

	private static final String POWERED_BY_LINK =
		"<a href=\"https://www.top-logic.com\" target=\"_blank\" rel=\"noopener noreferrer\">Powered by TopLogic</a>";

	private final List<JSSnipplet> _actions = new ArrayList<>();

	private WindowScope _window;

	private final Deque<Runnable> _restoreConfig = new ArrayDeque<>();

	private String _redirect;

	private Map<String, Object> _bookmark;

	private MainLayout _mainLayout;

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
		LinkHook._calls.clear();
		_returnTo = null;
		_windowName = null;
	}

	@Override
	protected void tearDown() throws Exception {
		_methods = List.of();
		while (!_restoreConfig.isEmpty()) {
			_restoreConfig.pop().run();
		}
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

	/** The dialog links to the web site of TopLogic and names the edition behind the link. */
	public void testPoweredBy() {
		LoginViewDialog dialog = new LoginViewDialog();
		dialog.open(displayContext());

		String html = html(dialog);
		assertContains(POWERED_BY_LINK + " · open-source</div>", html);
		assertFalse("The long product name is only part of the metadata.", html.contains(LicenseTool.productType()));
	}

	/** Without an edition, the link stands alone. */
	public void testPoweredByWithoutEdition() throws IOException {
		TagWriter out = new TagWriter();
		LoginViewDialog.writePoweredBy(out, null);

		assertEquals("<div class=\"tlLink\">" + POWERED_BY_LINK + "</div>", out.toString());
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

	/** A wrong password is counted once as a failed login. */
	public void testWrongPasswordCounted() {
		LoginViewDialog dialog = new LoginViewDialog();
		dialog.open(displayContext());
		dialog.getFormContext().getField(LoginViewDialog.USERNAME_FIELD).setValue("root");
		dialog.getFormContext().getField(LoginViewDialog.PASSWORD_FIELD).setValue(Password.fromPlainText("wrong"));
		try (FailedLoginCounts failedLogins = new FailedLoginCounts()) {
			dialog.getApplyClosure().executeCommand(displayContext());
			failedLogins.assertOne(FailedLoginMetric.PASSWORD);
		}
	}

	/** A login refused after the password check is counted once. */
	public void testRefusedAccountCounted() {
		Person account = PersonManager.getManager().getRoot();
		setLocked(account, true);
		try (FailedLoginCounts failedLogins = new FailedLoginCounts()) {
			assertFalse(LoginViewDialog.loginUserAndReload(displayContext(), account).isSuccess());
			failedLogins.assertOne(FailedLoginMetric.PASSWORD);
		} finally {
			setLocked(account, false);
		}
	}

	private static void setLocked(Person account, boolean locked) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		ThreadContext.inSystemContext(TestLoginViewDialog.class, () -> {
			try (Transaction tx = kb.beginTransaction()) {
				account.setLocked(locked);
				tx.commit();
			}
		});
	}

	/** A wrong second factor is counted during the login only, not when it is set up by a logged-in user. */
	public void testWrongSecondFactorCounted() {
		Person account = PersonManager.getManager().getRoot();
		Password secret = Password.fromPlainText("JBSWY3DPEHPK3PXP");
		try (FailedLoginCounts failedLogins = new FailedLoginCounts()) {
			submitCode(account, secret);
			failedLogins.assertOne(FailedLoginMetric.SECOND_FACTOR);

			TLContext.getContext().setPerson(account);
			submitCode(account, secret);
			failedLogins.assertNone();
		}
	}

	private void submitCode(Person account, Password secret) {
		CheckOTPDialog dialog = new CheckOTPDialog(context -> {
			throw new AssertionError("Wrong code accepted.");
		}, account, secret).withoutToolbarCommands();
		dialog.open(displayContext());
		dialog.getFormContext().getField(CheckOTPDialog.OTP_FIELD).setValue("no code");
		dialog.getApplyClosure().executeCommand(displayContext());
	}

	/** By default, a link opens the dialog. */
	public void testLoginForLinksOffByDefault() {
		assertFalse(ApplicationConfig.getInstance().getConfig(ExternalAuthentication.class).getLoginForLinks());
	}

	/** The link of an anonymous user leads to the external login with all its parameters. */
	public void testLinkToExternalLogin() throws Exception {
		enableLoginForLinks();
		request("?type=my.module%3AType&id=a%26b+c&lang=de");
		HttpSession before = loginAnonymous();

		runHook();
		assertEquals("No dialog.", 0, openDialogs().size());

		String location = openLink();
		assertNotNull(location);
		String[] parts = location.split("\\?");
		assertEquals(displayContext().getContextPath() + LOGIN_PAGE, parts[0]);
		assertTrue(parts[1].startsWith(TopLogicServlet.PARAM_START_PAGE + "="));
		String target = URLDecoder.decode(parts[1].substring(parts[1].indexOf('=') + 1), StandardCharsets.UTF_8);
		assertEquals(ExternalLoginForLinks.requestedPage(_invocation.getRequest()), target);
		assertTrue(TopLogicServlet.isApplicationPath(target));
		assertEquals(set("type=my.module%3AType", "id=a%26b+c", "lang=de"),
			toSet(List.of(target.substring(target.indexOf('?') + 1).split("&"))));

		assertNotSame(before, _invocation.getRequest().getSession(false));
		try {
			before.getAttribute("any");
			fail("Anonymous session has ended.");
		} catch (IllegalStateException ex) {
			// Expected, the session is invalid.
		}
	}

	/** A link opened in a window already showing the dialog leads to the external login, too. */
	public void testLinkWithOpenDialog() throws Exception {
		enableLoginForLinks();
		openByHook();

		request("?id=1");
		assertNotNull(openLink());
	}

	/** If switched off, a link opens the dialog. */
	public void testLinkWithoutOption() throws Exception {
		enableLoginForLinks();
		configure(ExternalAuthentication.class, ExternalAuthentication.LOGIN_FOR_LINKS, false);
		assertDialogForLink();
	}

	/** Without external authentication, a link opens the dialog. */
	public void testLinkWithoutExternalAuthentication() throws Exception {
		enableLoginForLinks();
		configure(ExternalAuthentication.class, ExternalAuthentication.XML_KEY_EXTAUTH_ACTIVATE, false);
		assertDialogForLink();
	}

	/** A login page that is the classic UI itself offers no other login than the dialog. */
	public void testLoginPageWithoutExternalLogin() throws Exception {
		enableLoginForLinks();
		configure(ApplicationPages.Config.class, "loginPage", layoutServlet());
		assertDialogForLink();
	}

	/** A rejected login ends in the dialog with the reason, not in another redirect. */
	public void testLinkAfterRejection() throws Exception {
		enableLoginForLinks();
		request("?id=1");
		assertNotNull(openLink());
		ExternalLoginFailure.report(_invocation.getRequest(), FAILURE);

		assertContains(TagUtil.encodeXML(text(FAILURE)), html(assertDialogForLink()));
	}

	/**
	 * A browser returning without login and without reason (also by the back button) ends in the
	 * dialog. The next link leads to the external login again.
	 */
	public void testLinkAfterUncompletedLogin() throws Exception {
		enableLoginForLinks();
		request("?id=1");
		assertNotNull(openLink());

		String message = html(assertDialogForLink());
		assertContains(TagUtil.encodeXML(
			text(com.top_logic.base.accesscontrol.I18NConstants.ERROR_EXTERNAL_LOGIN_NOT_COMPLETED)), message);

		displayContext().reset(SubsessionHandler.BOOKMARK_HANDLED);
		assertTrue(ExternalLoginForLinks.isRequired(displayContext()));
	}

	/** A link handled by another hook (e.g. an invitation) does not require a login. */
	public void testHandledLink() throws Exception {
		enableLoginForLinks();
		request("?invitation=1");
		displayContext().set(SubsessionHandler.BOOKMARK_HANDLED, true);
		assertFalse(ExternalLoginForLinks.isRequired(displayContext()));
	}

	/** The layout servlet without a target opens the dialog. */
	public void testNoLink() throws Exception {
		enableLoginForLinks();
		for (String query : List.of("", "?lang=de&zone=UTC&layout=main.layout.xml",
			"?" + TopLogicServlet.SESSION_CHECK + "=true")) {
			request(query);
			assertFalse(query, ExternalLoginForLinks.isRequired(displayContext()));
		}
		openByHook();
	}

	/** A logged in user follows a link without another login. */
	public void testLinkOfLoggedInUser() throws Exception {
		enableLoginForLinks();
		request("?id=1");
		TLContext.getContext().setPerson(PersonManager.getManager().getRoot());
		assertFalse(ExternalLoginForLinks.isRequired(displayContext()));
	}

	private void enableLoginForLinks() {
		configure(ExternalAuthentication.class, ExternalAuthentication.XML_KEY_EXTAUTH_ACTIVATE, true);
		configure(ExternalAuthentication.class, ExternalAuthentication.LOGIN_FOR_LINKS, true);
		configure(ApplicationPages.Config.class, "loginPage", LOGIN_PAGE);
	}

	/** Changes an option of the application until the end of the test. */
	private void configure(Class<? extends ConfigurationItem> type, String name, Object value) {
		ConfigurationItem config = ApplicationConfig.getInstance().getConfig(type);
		PropertyDescriptor property = config.descriptor().getProperty(name);
		Object before = config.value(property);
		_restoreConfig.push(() -> config.update(property, before));
		config.update(property, value);
	}

	/** Opens the link of the current request (or any other) expecting the dialog. */
	private LoginViewDialog assertDialogForLink() throws Exception {
		if (_invocation.getRequest().getParameterMap().isEmpty()) {
			request("?id=1");
		}
		assertFalse(ExternalLoginForLinks.isRequired(displayContext()));
		LoginViewDialog result = openByHook();
		assertFalse("The dialog takes over the link.", ExternalLoginForLinks.isRequired(displayContext()));
		return result;
	}

	/**
	 * Lets the window process the link of the current request.
	 * 
	 * @return The address the browser is redirected to.
	 */
	private String openLink() throws Exception {
		return openLink(true);
	}

	/**
	 * Lets the window process the link of the current request.
	 * 
	 * @param windowOpened
	 *        Whether the window is opened for the link.
	 */
	private String openLink(boolean windowOpened) throws Exception {
		_redirect = null;
		_bookmark = null;
		new SubsessionHandler(new ContentHandlersRegistry(), new WindowId("link"), null, null) {
			void open() throws Exception {
				internalHandleBookmark(displayContext(), null, null, windowOpened);
			}

			@Override
			public MainLayout getMainLayout() {
				return _mainLayout;
			}

			@Override
			public void processBookmark(DisplayContext context, CommandHandler handler,
					Map<String, Object> gotoArguments) {
				_bookmark = gotoArguments;
			}
		}.open();
		return _redirect;
	}

	/** Creates the content of a window with the hook opening the dialog and the {@link LinkHook}. */
	private void openWindow() throws Exception {
		GlobalConfig config = ApplicationConfig.getInstance().getConfig(GlobalConfig.class);
		configure(GlobalConfig.class, GlobalConfig.LOGIN_HOOKS, List.of(
			TypedConfiguration.createConfigItemForImplementationClass(LinkHook.class),
			TypedConfiguration.createConfigItemForImplementationClass(OpenLoginDialogHook.class)));
		assertEquals(2, config.getLoginHooks().size());
		_mainLayout = ComponentTestUtils.newMainLayout();
		assertEquals("Window is opened.", List.of("login"), LinkHook._calls);
		LinkHook._calls.clear();
	}

	/**
	 * A hook takes over its link in an open window. The window is neither sent to the external login,
	 * nor is the link resolved as bookmark.
	 */
	public void testHookHandlesLinkInOpenWindow() throws Exception {
		enableLoginForLinks();
		openWindow();
		request("?" + LinkHook.PARAM + "=1");
		HttpSession before = loginAnonymous();

		String location = openLink(false);

		assertEquals(List.of("link"), LinkHook._calls);
		assertFalse("Redirected to login: " + location, location.contains(LOGIN_PAGE));
		assertNull(_bookmark);
		assertSame("Session is kept.", before, _invocation.getRequest().getSession(false));
		SessionService.getInstance().terminateSession(before.getId());
	}

	/** The link of a window being opened is processed by the login only. */
	public void testHookNotCalledTwiceForNewWindow() throws Exception {
		openWindow();
		request("?" + LinkHook.PARAM + "=1");
		openLink(true);
		assertEquals(List.of(), LinkHook._calls);
	}

	/**
	 * Without the option, an ordinary link in an open anonymous window is displayed in that window,
	 * which keeps its state.
	 */
	public void testOrdinaryLinkInOpenWindow() throws Exception {
		openWindow();
		List<DialogWindowControl> dialogs = openDialogs();
		request("?id=1");

		String location = openLink(false);

		assertEquals("The login is not processed again.", List.of(), LinkHook._calls);
		assertEquals("The window keeps its dialogs.", dialogs, openDialogs());
		assertEquals(Map.of("id", "1"), _bookmark);
		assertFalse("Parameters dropped: " + location, location.contains("?"));
	}

	/** With the option, an ordinary link in an open anonymous window leads to the external login. */
	public void testOrdinaryLinkInOpenWindowWithOption() throws Exception {
		enableLoginForLinks();
		openWindow();
		request("?id=1");
		assertContains(LOGIN_PAGE, openLink(false));
		assertNull(_bookmark);
	}

	/** A hook takes over its link in the open window of a logged in user, too. */
	public void testLinkHookOfLoggedInUser() throws Exception {
		openWindow();
		request("?" + LinkHook.PARAM + "=1");
		TLContext.getContext().setPerson(PersonManager.getManager().getRoot());
		openLink(false);
		assertEquals(List.of("link"), LinkHook._calls);
		assertNull(_bookmark);
	}

	/** An ordinary link in the open window of a logged in user is displayed in that window. */
	public void testOrdinaryLinkOfLoggedInUser() throws Exception {
		enableLoginForLinks();
		openWindow();
		List<DialogWindowControl> dialogs = openDialogs();
		request("?id=1");
		TLContext.getContext().setPerson(PersonManager.getManager().getRoot());

		String location = openLink(false);

		assertEquals(List.of(), LinkHook._calls);
		assertEquals(Map.of("id", "1"), _bookmark);
		assertEquals("The window keeps its dialogs.", dialogs, openDialogs());
		assertFalse("Parameters dropped: " + location, location.contains("?"));
	}

	/** A failed login of a user who is logged in leaves no message for a later dialog. */
	public void testNoFailureForLoggedInUser() throws Exception {
		HttpServletRequest request = _invocation.getRequest();
		HttpSession session = ThreadContext.inSystemContext(TestLoginViewDialog.class,
			() -> SessionService.getInstance().loginUser(request, _invocation.getResponse(),
				PersonManager.getManager().getRoot()));
		try {
			ExternalLoginFailure.report(request, FAILURE);
			assertFalse(ExternalLoginFailure.isReported(session));
		} finally {
			SessionService.getInstance().terminateSession(session.getId());
		}
	}

	private HttpSession loginAnonymous() {
		return ThreadContext.inSystemContext(TestLoginViewDialog.class, () -> SessionService.getInstance()
			.loginUser(_invocation.getRequest(), _invocation.getResponse(), PersonManager.getManager().getAnonymous()));
	}

	private void runHook() {
		new OpenLoginDialogHook().handleLogin(MainLayout.getMainLayout(displayContext()), () -> {
			// No further hook.
		});
	}

	private List<DialogWindowControl> openDialogs() {
		return new ArrayList<>(DialogWindowScope.of(displayContext().getWindowScope()).getDialogs());
	}

	private LoginViewDialog openByHook() {
		runHook();
		List<DialogWindowControl> dialogs = openDialogs();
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
		for (DialogWindowControl control : DialogWindowScope.of(displayContext().getWindowScope()).getDialogs()) {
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
				return new HttpServletResponseWrapper(_invocation.getResponse()) {
					@Override
					public void sendRedirect(String location) {
						_redirect = location;
					}
				};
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
		_window = proxy(DialogWindowScope.class, "getTopLevelFrameScope", arguments -> frame, window);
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
			SessionService.Module.INSTANCE, Login.Module.INSTANCE, MaintenanceWindowManager.Module.INSTANCE,
			LoginFailuresModule.Module.INSTANCE);
		test = PersonManagerSetup.createPersonManagerSetup(test);
		return TestControl.suite(new CustomPropertiesSetup(test,
			CustomPropertiesDecorator.createFileName(TestLoginViewDialog.class), true));
	}

}
