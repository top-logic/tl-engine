/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.security.auth.pac4j.config;

import java.lang.reflect.Proxy;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import junit.framework.Test;
import junit.framework.TestCase;

import org.pac4j.core.client.Clients;
import org.pac4j.core.client.IndirectClient;
import org.pac4j.core.config.Config;
import org.pac4j.core.context.CallContext;
import org.pac4j.core.context.WebContext;
import org.pac4j.core.credentials.TokenCredentials;
import org.pac4j.core.engine.savedrequest.DefaultSavedRequestHandler;
import org.pac4j.core.exception.http.FoundAction;
import org.pac4j.core.exception.http.HttpAction;
import org.pac4j.core.exception.http.OkAction;
import org.pac4j.core.http.adapter.HttpActionAdapter;
import org.pac4j.core.profile.CommonProfile;
import org.pac4j.jee.context.JEEContext;
import org.pac4j.jee.context.JEEFrameworkParameters;
import org.pac4j.jee.context.session.JEESessionStore;
import org.pac4j.oidc.exceptions.OidcTokenException;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalLoginFailure;
import com.top_logic.base.accesscontrol.I18NConstants;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.util.Resources;
import com.top_logic.security.auth.pac4j.config.LoginFailureLogic;
import com.top_logic.security.auth.pac4j.config.Pac4jConfigFactory;

/**
 * Tests {@link LoginFailureLogic}: a failed single-sign-on leads to the login retry page instead of
 * an internal error, and the page is told about the failure. A successful one leads to the address
 * requested before, or to the start page of the application, if none is remembered.
 */
@SuppressWarnings("javadoc")
public class TestLoginFailureLogic extends TestCase {

	private static final String ERROR_URL = "/app/login-retry";

	private static final String CONTEXT_PATH = "/app";

	private static final String SERVER = "https://app.test";

	private static final String CALLBACK_PATH = "/servlet/callback";

	private static final String REQUESTED_PATH = "/servlet/openid";

	private String _query;

	private final List<HttpAction> _adapted = new ArrayList<>();

	private final Map<String, Object> _sessionAttributes = new HashMap<>();

	private final HttpSession _session = (HttpSession) Proxy.newProxyInstance(
		TestLoginFailureLogic.class.getClassLoader(), new Class<?>[] { HttpSession.class },
		(proxy, method, args) -> switch (method.getName()) {
			case "getAttribute" -> _sessionAttributes.get(args[0]);
			case "setAttribute" -> _sessionAttributes.put((String) args[0], args[1]);
			case "removeAttribute" -> _sessionAttributes.remove(args[0]);
			default -> null;
		});

	private final HttpActionAdapter _adapter = (action, context) -> {
		_adapted.add(action);
		return null;
	};

	/**
	 * The identity provider refusing the client credentials of the application in the token
	 * request (here: a wrong client secret) sends the browser to the login retry page.
	 */
	public void testRefusedClientCredentials() {
		new TestableCallback().handle(
			new OidcTokenException("Bad token response, error=unauthorized_client"), _adapter, webContext());

		assertRedirectedToErrorUrl();
	}

	/** The login page is told about the failure, so that it can show the visitor a message. */
	public void testFailureReportedToLoginPage() {
		new TestableCallback().handle(
			new OidcTokenException("Bad token response, error=unauthorized_client"), _adapter, webContext());

		assertEquals(I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED, ExternalLoginFailure.take(_session));
		assertNull("Failure reported twice.", ExternalLoginFailure.take(_session));
	}

	/** A failure when the login starts sends the browser to the login retry page as well. */
	public void testFailureAtLoginStart() {
		new TestableSecurity().handle(new OidcTokenException("Provider not reachable."), _adapter, webContext());

		assertRedirectedToErrorUrl();
	}

	/** An answer pac4j sends deliberately (e.g. the redirect to the provider) is kept. */
	public void testHttpActionKept() {
		FoundAction toProvider = new FoundAction("https://provider.test/auth");
		new TestableCallback().handle(toProvider, _adapter, webContext());

		assertEquals(List.of(toProvider), _adapted);
		assertNull("Redirect reported as failure.", ExternalLoginFailure.take(_session));
	}

	/** A login without a remembered address leads to the start page of the application. */
	public void testStartPageWithoutRememberedAddress() throws Exception {
		assertEquals(CONTEXT_PATH + startPage(), callback(pac4jConfig(CONTEXT_PATH), CONTEXT_PATH, null));
	}

	/** In an application without context path, the start page is addressed with a single slash. */
	public void testStartPageWithoutContextPath() throws Exception {
		String location = callback(pac4jConfig(""), "", null);

		assertEquals(startPage(), location);
		assertTrue("Not a path on the same server: " + location, location.matches("/[^/].*"));
	}

	/** The address requested before the login takes precedence over the start page. */
	public void testRememberedAddress() throws Exception {
		rememberRequest(CONTEXT_PATH);

		assertEquals(SERVER + CONTEXT_PATH + REQUESTED_PATH,
			callback(pac4jConfig(CONTEXT_PATH), CONTEXT_PATH, null));
	}

	/**
	 * The first callback uses up the remembered address, a second one in the same session stays in
	 * the application nevertheless.
	 */
	public void testSecondCallbackInSession() throws Exception {
		Config config = pac4jConfig(CONTEXT_PATH);
		rememberRequest(CONTEXT_PATH);

		assertEquals(SERVER + CONTEXT_PATH + REQUESTED_PATH, callback(config, CONTEXT_PATH, null));
		assertEquals(CONTEXT_PATH + startPage(), callback(config, CONTEXT_PATH, null));
	}

	/** A default URL configured at the callback filter takes precedence over the start page. */
	public void testDefaultUrlOfFilter() throws Exception {
		String defaultUrl = CONTEXT_PATH + "/welcome";

		assertEquals(defaultUrl, callback(pac4jConfig(CONTEXT_PATH), CONTEXT_PATH, defaultUrl));
	}

	/**
	 * An answer without an identity (here: a cancelled login) leads to the login retry page with a
	 * message, not to the remembered address, which would reach the identity provider again.
	 */
	public void testCancelledLogin() throws Exception {
		assertEquals(retryPage(), cancel(null));
	}

	/** After a cancelled login, the login page is displayed for the link that started the login. */
	public void testCancelledLoginOfLink() throws Exception {
		assertEquals(retryPage() + "?id=a%26b&lang=de",
			cancel("force_client=x&startPage=" + encode(linkPage() + "?id=a%26b&lang=de")));
	}

	/** Parameters of the link that are given to the login directly are kept, its own are not. */
	public void testCancelledLoginWithParameters() throws Exception {
		assertEquals(retryPage() + "?id=1", cancel("id=1&force_client=x&loginWindow=w"));
	}

	/** A target outside of the application is ignored. */
	public void testCancelledLoginWithForeignTarget() throws Exception {
		for (String target : List.of("//evil.test/", "https://evil.test/", "/\\evil.test", "/../other",
			linkPage() + "/%2e%2e/%2e%2e/%2e%2e/other")) {
			assertEquals(target, retryPage(), cancel("startPage=" + encode(target)));
		}
	}

	/** A target displayed by another page is handed to the login page, which checks and opens it. */
	public void testCancelledLoginOfOtherPage() throws Exception {
		assertEquals(retryPage() + "?startPage=" + encode("/other/page?id=1"),
			cancel("startPage=" + encode("/other/page?id=1")));
	}

	/** An error reported by pac4j keeps the link like a cancelled login. */
	public void testFailureOfLink() {
		_query = "startPage=" + encode(linkPage() + "?id=1");
		rememberRequest(CONTEXT_PATH);
		_query = null;
		new LoginFailureLogic.Callback(() -> LoginFailureLogic.loginRetryUrl(CONTEXT_PATH), () -> null) {
			void handle() {
				handleException(new OidcTokenException("Bad token response"), _adapter, webContext());
			}
		}.handle();

		assertEquals(retryPage() + "?id=1", ((FoundAction) _adapted.get(0)).getLocation());
		assertEquals(I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED, ExternalLoginFailure.take(_session));
	}

	/**
	 * A cancelled identity confirmation ends on a page of its own. Nothing is left for a later login
	 * dialog, and the identity provider is not called again.
	 */
	public void testCancelledIdentityConfirmation() throws Exception {
		performCancel("force_client=x&verification=token");

		OkAction page = (OkAction) _adapted.get(0);
		assertTrue(page.getContent(), page.getContent().contains(TagUtil.encodeXML(
			Resources.getInstance().getString(I18NConstants.ERROR_IDENTITY_NOT_CONFIRMED))));
		assertFalse("The outcome is shown nowhere else.", page.getContent().contains("window.close"));
		assertNull(ExternalLoginFailure.take(_session));
	}

	/**
	 * Cancels a login requested with the given query.
	 * 
	 * @return The address the browser is redirected to.
	 */
	private String cancel(String query) throws Exception {
		performCancel(query);
		assertEquals(I18NConstants.ERROR_EXTERNAL_LOGIN_NOT_COMPLETED, ExternalLoginFailure.take(_session));
		return ((FoundAction) _adapted.get(0)).getLocation();
	}

	private void performCancel(String query) throws Exception {
		_adapted.clear();
		Config config = pac4jConfig(CONTEXT_PATH);
		config.setClients(new Clients(SERVER + CONTEXT_PATH + CALLBACK_PATH, new RefusingClient()));
		_query = query;
		rememberRequest(CONTEXT_PATH);
		_query = null;

		config.getCallbackLogic().perform(config, null, Boolean.FALSE, null,
			new JEEFrameworkParameters(request(CONTEXT_PATH, CALLBACK_PATH), response()));
		assertEquals(1, _adapted.size());
	}

	private static String retryPage() {
		return LoginFailureLogic.loginRetryUrl(CONTEXT_PATH);
	}

	/** The page displaying the login and the target of a link, relative to the context. */
	private static String linkPage() {
		return ApplicationPages.getInstance().getLoginRetrySSOPage();
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static String startPage() {
		return ApplicationPages.getInstance().getStartPage();
	}

	/**
	 * The configuration {@link Pac4jConfigFactory} builds for an application with the given context
	 * path, with a client accepting every callback.
	 */
	private Config pac4jConfig(String contextPath) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestLoginFailureLogic.class);
		ExposedFactory factory =
			new ExposedFactory(context, TypedConfiguration.newConfigItem(Pac4jConfigFactory.Config.class));
		context.checkErrors();

		Config result = factory.build((ServletContext) Proxy.newProxyInstance(
			TestLoginFailureLogic.class.getClassLoader(), new Class<?>[] { ServletContext.class },
			(proxy, method, args) -> "getContextPath".equals(method.getName()) ? contextPath : null));
		result.setClients(new Clients(SERVER + contextPath + CALLBACK_PATH, new AcceptingClient()));
		result.setHttpActionAdapter(_adapter);
		return result;
	}

	/** Lets pac4j remember the address of a request that requires a login. */
	private void rememberRequest(String contextPath) {
		new DefaultSavedRequestHandler().save(
			new CallContext(new JEEContext(request(contextPath, REQUESTED_PATH), response()), new JEESessionStore()));
	}

	/**
	 * Processes an answer of the identity provider like the callback filter does.
	 *
	 * @param defaultUrl
	 *        The default URL configured at the filter, <code>null</code> for none.
	 * @return The location the browser is redirected to.
	 */
	private String callback(Config config, String contextPath, String defaultUrl) {
		_adapted.clear();
		config.getCallbackLogic().perform(config, defaultUrl, Boolean.FALSE, null,
			new JEEFrameworkParameters(request(contextPath, CALLBACK_PATH), response()));

		assertEquals(1, _adapted.size());
		assertNull("Login failed.", ExternalLoginFailure.take(_session));
		return ((FoundAction) _adapted.get(0)).getLocation();
	}

	private void assertRedirectedToErrorUrl() {
		assertEquals(1, _adapted.size());
		HttpAction action = _adapted.get(0);
		assertTrue(action instanceof FoundAction);
		assertEquals(ERROR_URL, ((FoundAction) action).getLocation());
	}

	private WebContext webContext() {
		return new JEEContext(request(CONTEXT_PATH, CALLBACK_PATH), response());
	}

	private HttpServletRequest request(String contextPath, String path) {
		return (HttpServletRequest) Proxy.newProxyInstance(
			TestLoginFailureLogic.class.getClassLoader(), new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getMethod" -> "GET";
				case "getQueryString" -> _query;
				case "getSession" -> _session;
				case "getContextPath" -> contextPath;
				case "getRequestURL" -> new StringBuffer(SERVER + contextPath + path);
				default -> null;
			});
	}

	private static HttpServletResponse response() {
		return (HttpServletResponse) Proxy.newProxyInstance(
			TestLoginFailureLogic.class.getClassLoader(), new Class<?>[] { HttpServletResponse.class },
			(proxy, method, args) -> null);
	}

	/**
	 * {@link Pac4jConfigFactory} handing out the pac4j configuration it builds without being started
	 * as a service.
	 */
	private static class ExposedFactory extends Pac4jConfigFactory<Pac4jConfigFactory.Config<?>> {

		ExposedFactory(InstantiationContext context, Pac4jConfigFactory.Config<?> config) {
			super(context, config);
		}

		org.pac4j.core.config.Config build(ServletContext context) {
			return buildPac4jConfig(context);
		}

	}

	/** Client accepting every answer of the identity provider as login of the same user. */
	private static class AcceptingClient extends IndirectClient {

		@Override
		protected void internalInit(boolean forceReinit) {
			setRedirectionActionBuilderIfUndefined(ctx -> Optional.empty());
			setCredentialsExtractorIfUndefined(ctx -> Optional.of(new TokenCredentials("the-code")));
			setAuthenticatorIfUndefined((ctx, credentials) -> Optional.of(credentials));
			setProfileCreatorIfUndefined((ctx, credentials) -> {
				CommonProfile profile = new CommonProfile();
				profile.setId("the-user");
				return Optional.of(profile);
			});
		}

	}

	/** Client whose identity provider answers without credentials. */
	private static class RefusingClient extends AcceptingClient {

		@Override
		protected void internalInit(boolean forceReinit) {
			setCredentialsExtractorIfUndefined(ctx -> Optional.empty());
			super.internalInit(forceReinit);
		}

	}

	private static class TestableCallback extends LoginFailureLogic.Callback {

		TestableCallback() {
			super(() -> ERROR_URL, () -> {
				throw new AssertionError("No successful login.");
			});
		}

		Object handle(Exception ex, HttpActionAdapter adapter, WebContext context) {
			return handleException(ex, adapter, context);
		}

	}

	private static class TestableSecurity extends LoginFailureLogic.Security {

		TestableSecurity() {
			super(() -> ERROR_URL);
		}

		Object handle(Exception ex, HttpActionAdapter adapter, WebContext context) {
			return handleException(ex, adapter, context);
		}

	}

	/** The suite of tests to execute. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestLoginFailureLogic.class, TypeIndex.Module.INSTANCE));
	}

}
