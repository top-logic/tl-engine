/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletException;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;

import junit.framework.Test;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.base.accesscontrol.FailedLoginCounts;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.accesscontrol.RetryDeniedException;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.security.util.Password;
import com.top_logic.base.services.simpleajax.PingServlet;
import com.top_logic.base.security.util.CryptSupport;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TransientObject;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that the login of the React UI counts each refused attempt once, see
 * {@link FailedLoginMetric}.
 */
@SuppressWarnings("javadoc")
public class TestFailedLogins extends BasicTestCase {

	private static final String USER = "no-such-account";

	private FailedLoginCounts _failedLogins;

	private Person _root;

	private Person _userBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_root = PersonManager.getManager().getRoot();
		_userBefore = TLContext.getContext().getPerson();
		_failedLogins = new FailedLoginCounts();
	}

	@Override
	protected void tearDown() throws Exception {
		_failedLogins.close();
		TLContext.getContext().setPerson(_userBefore);
		super.tearDown();
	}

	/** A wrong password is counted, also when it is refused without a check. */
	public void testPassword() throws Exception {
		InvocationContext invocation = newInvocation();
		String key = LoginFailuresModule.accountKey(USER, invocation.getRequest());
		try {
			assertRefused(() -> login(invocation));
			_failedLogins.assertOne(FailedLoginMetric.PASSWORD);

			while (LoginFailuresModule.getInstance().getFailureFor(key).allowRetry()) {
				LoginFailuresModule.getInstance().notifyLoginFailed(key);
			}
			assertTrue(assertRefused(() -> login(invocation)) instanceof RetryDeniedException);
			_failedLogins.assertOne(FailedLoginMetric.PASSWORD);
		} finally {
			LoginFailuresModule.getInstance().notifyLoginSuccessed(key);
		}
	}

	/** A wrong code of the second factor is counted at the login, but not when it is set up. */
	public void testSecondFactor() {
		Password secret = Password.fromPlainText("JBSWY3DPEHPK3PXP");
		String key = LoginFailuresModule.secretKey(secret);
		ViewContext context = context(secret);
		VerifyOtpAction action = new VerifyOtpAction(new DefaultInstantiationContext(TestFailedLogins.class),
			TypedConfiguration.newConfigItem(VerifyOtpAction.Config.class));
		try {
			TLContext.getContext().setPerson(_root);
			assertRefused(() -> action.execute(context, form(Map.of("code", "wrong"))));
			_failedLogins.assertNone();

			TLContext.getContext().setPerson(PersonManager.getManager().getAnonymous());
			new LoginFlow(_root, List.of(secondFactor()), Long.MAX_VALUE).begin(context);
			assertRefused(() -> action.execute(context, form(Map.of("code", "wrong"))));
			_failedLogins.assertOne(FailedLoginMetric.SECOND_FACTOR);
		} finally {
			LoginFailuresModule.getInstance().notifyLoginSuccessed(key);
		}
	}

	/** An account locked while its login was in progress is refused at the last step. */
	public void testLockedDuringLogin() {
		ReactContext context = context(null);
		setLocked(true);
		try {
			assertRefused(() -> new LoginFlow(_root, List.of(), Long.MAX_VALUE).begin(context));
			_failedLogins.assertOne(FailedLoginMetric.PASSWORD);

			LoginFlow passkeyLogin = new LoginFlow(_root, List.of(), Long.MAX_VALUE);
			passkeyLogin.set(SecondFactorLoginStep.PROVEN, Boolean.TRUE);
			assertRefused(() -> passkeyLogin.begin(context));
			_failedLogins.assertOne(FailedLoginMetric.PASSKEY);
		} finally {
			setLocked(false);
		}
	}

	private static void login(InvocationContext invocation) {
		LoginAction action = new LoginAction(new DefaultInstantiationContext(TestFailedLogins.class),
			TypedConfiguration.newConfigItem(LoginAction.Config.class));
		inDisplayContext(invocation,
			() -> action.execute(context(null, null), form(Map.of("name", USER, "password", "wrong-password"))));
	}

	private static void inDisplayContext(InvocationContext invocation, Runnable job) {
		try {
			var request = invocation.getRequest();
			var response = invocation.getResponse();
			var servletContext = invocation.getServlet().getServletConfig().getServletContext();
			Throwable[] problem = { null };
			Thread thread = new Thread(() -> {
				DefaultDisplayContext.setupDisplayContext(servletContext, request, response);
				try {
					ThreadContext.inSystemContext(TestFailedLogins.class, job::run);
				} catch (Throwable ex) {
					problem[0] = ex;
				} finally {
					DefaultDisplayContext.teardownDisplayContext(request);
				}
			});
			thread.start();
			thread.join();
			if (problem[0] instanceof RuntimeException ex) {
				throw ex;
			}
			assertNull(problem[0]);
		} catch (InterruptedException | ServletException ex) {
			throw new AssertionError(ex);
		}
	}

	private static SecondFactorLoginStep secondFactor() {
		SecondFactorLoginStep.Config<?> config = TypedConfiguration.newConfigItem(SecondFactorLoginStep.Config.class);
		config.setName("second-factor");
		return new SecondFactorLoginStep(new DefaultInstantiationContext(TestFailedLogins.class), config) {
			@Override
			public boolean appliesTo(LoginFlow flow) {
				return true;
			}

			@Override
			public void start(ReactContext context, LoginFlow flow) {
				// The dialog is not displayed in this test.
			}
		};
	}

	private void setLocked(boolean locked) {
		ThreadContext.inSystemContext(TestFailedLogins.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase()
				.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				_root.setLocked(locked);
				tx.commit();
			}
		});
	}

	private ViewContext context(Password secret) {
		return context(_root, secret);
	}

	private static ViewContext context(Person account, Password secret) {
		ViewContext result =
			new DefaultViewContext(new DefaultReactContext("", "test", null, new ReactWindowRegistry("test")));
		channel(result, LoginAction.ACCOUNT_CHANNEL, account);
		channel(result, LoginAction.SECRET_CHANNEL, secret);
		return result;
	}

	private static void channel(ViewContext context, String name, Object value) {
		ViewChannel channel = new DefaultViewChannel(name);
		channel.set(value);
		context.registerChannel(name, channel);
	}

	private static TLObject form(Map<String, Object> values) {
		return new Form(new HashMap<>(values));
	}

	private static TopLogicException assertRefused(Runnable action) {
		try {
			action.run();
		} catch (TopLogicException ex) {
			return ex;
		}
		throw new AssertionError("Not refused.");
	}

	private static InvocationContext newInvocation() throws Exception {
		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", PingServlet.class.getName());
		return runner.newClient().newInvocation(new PostMethodWebRequest("http://ignore/lpServlet"));
	}

	/** The transient input of an action. */
	private static class Form extends TransientObject {

		private final Map<String, Object> _values;

		Form(Map<String, Object> values) {
			_values = values;
		}

		@Override
		public Object tGetData(String property) {
			return _values.get(property);
		}
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestFailedLogins.class, TypeIndex.Module.INSTANCE,
				LoginFailuresModule.Module.INSTANCE, SessionService.Module.INSTANCE, Login.Module.INSTANCE,
				CryptSupport.Module.INSTANCE));
	}

}
