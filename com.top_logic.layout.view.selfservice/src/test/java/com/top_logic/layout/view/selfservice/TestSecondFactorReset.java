/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.mail.MailSenderService;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.security.util.Password;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.MfaRequirement;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.login.EnrolledSecondFactorStep;
import com.top_logic.layout.view.login.LoginFlow;
import com.top_logic.layout.view.login.LoginStep;
import com.top_logic.layout.view.login.SecondFactor;
import com.top_logic.layout.view.login.SecondFactorLoginStep;
import com.top_logic.model.TLObject;
import com.top_logic.model.TransientObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.security.captcha.CaptchaService;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.invitation.VerificationCode;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the reset of a lost authenticator app by the user logging in: the
 * {@link RequestSecondFactorResetAction}, and the {@link ResetSecondFactorRequest} confirmed in the
 * code dialog by the production {@link CheckVerificationCodeAction}.
 *
 * <p>
 * The login runs the production {@link LoginFlow} and {@link PasswordResetFlow} with the production
 * second-factor steps; only their method is a stand-in recording its dialog instead of opening it,
 * and the account keeps its secret in a field, with a knowledge base whose transactions do nothing.
 * The mail of the code is not sent: the code dialog is set up with a known code, as the action sets
 * it up after the mail.
 * </p>
 */
public class TestSecondFactorReset extends TestCase {

	private static final long TIMEOUT = 60_000;

	private final List<String> _events = new ArrayList<>();

	private long _now = 1_000_000;

	/**
	 * During a login at its second-factor step, a confirmed code removes the authenticator app and
	 * ends the login without logging the account in.
	 */
	public void testResetDuringLogin() {
		Account account = new Account();
		ViewContext context = beginLogin(account);
		assertEquals(List.of("verify"), _events);
		assertSame(account, RequestSecondFactorResetAction.resettableAccount());

		VerificationCode code = openCodeDialog(context, account);
		newCheckAction().execute(context, codeForm(code.getCode()));

		assertNull("The authenticator app is removed.", account.getMFASecret());
		assertNull("The login is ended.", LoginFlow.pending());
		assertEquals("The account is not logged in.", List.of("verify"), _events);
	}

	/**
	 * Without a configured mail server, the request of a login that allows the reset is refused for
	 * the missing mail only: the code is sent by mail alone.
	 */
	public void testRequestNeedsMail() {
		assertFalse(MailSenderService.isConfigured());
		Account account = new Account();
		ViewContext context = beginLogin(account);

		TopLogicException problem = refused(() -> newRequestAction().execute(context, null));

		assertEquals(com.top_logic.security.selfservice.I18NConstants.ERROR_MAIL_NOT_CONFIGURED,
			problem.getErrorKey());
		assertFalse(SecondFactorResetFunctions.available());
	}

	/**
	 * During the replacement of a forgotten password, the reset is neither offered nor done: the
	 * mailbox must not replace both factors.
	 */
	public void testRefusedDuringPasswordReset() {
		Account account = new Account();
		ViewContext context = beginPasswordReset(account);
		assertEquals(List.of("verify"), _events);
		assertNotNull("The reset flow waits for the second factor.",
			LoginFlow.pendingAccount(SecondFactorLoginStep.class));
		assertNull(RequestSecondFactorResetAction.resettableAccount());

		TopLogicException requestProblem = refused(() -> newRequestAction().execute(context, null));
		assertEquals(I18NConstants.SECOND_FACTOR_RESET_NOT_POSSIBLE, requestProblem.getErrorKey());

		// A request made up for the account is not confirmed either.
		VerificationCode code = openCodeDialog(context, account);
		TopLogicException confirmProblem =
			refused(() -> newCheckAction().execute(context, codeForm(code.getCode())));
		assertEquals(I18NConstants.SECOND_FACTOR_RESET_NOT_POSSIBLE, confirmProblem.getErrorKey());

		assertNotNull("The authenticator app stays.", account.getMFASecret());
	}

	/**
	 * After three wrong codes, not even the correct code removes the authenticator app.
	 */
	public void testWrongCodes() {
		Account account = new Account();
		ViewContext context = beginLogin(account);
		VerificationCode code = openCodeDialog(context, account);

		String wrong = wrong(code);
		assertCheckRefused(context, wrong,
			com.top_logic.security.selfservice.I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH);
		assertCheckRefused(context, wrong,
			com.top_logic.security.selfservice.I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH);
		assertCheckRefused(context, wrong,
			com.top_logic.security.selfservice.I18NConstants.ERROR_VERIFICATION_CODE_TOO_MANY_MISMATCHES);
		assertCheckRefused(context, code.getCode(),
			com.top_logic.security.selfservice.I18NConstants.ERROR_VERIFICATION_CODE_EXPIRED);

		assertNotNull("The authenticator app stays.", account.getMFASecret());
		assertSame("The login goes on.", account, LoginFlow.pendingAccount(SecondFactorLoginStep.class));
	}

	/**
	 * A code confirmed after the time of the login is refused with the expired message of the login.
	 */
	public void testLoginExpired() {
		Account account = new Account();
		ViewContext context = beginLogin(account);
		VerificationCode code = openCodeDialog(context, account);

		_now += TIMEOUT + 1;
		assertCheckRefused(context, code.getCode(),
			com.top_logic.layout.component.configuration.I18NConstants.ERROR_LOGIN_EXPIRED);

		assertNotNull("The authenticator app stays.", account.getMFASecret());
		assertNull(LoginFlow.pending());
	}

	/**
	 * A code requested for another account than the one logging in removes nothing.
	 */
	public void testOtherAccount() {
		Account account = new Account();
		Account other = new Account();
		ViewContext context = beginLogin(account);
		VerificationCode code = openCodeDialog(context, other);

		assertCheckRefused(context, code.getCode(), I18NConstants.SECOND_FACTOR_RESET_NOT_POSSIBLE);

		assertNotNull(account.getMFASecret());
		assertNotNull(other.getMFASecret());
	}

	private void assertCheckRefused(ViewContext context, String entered, ResKey expected) {
		TopLogicException problem = refused(() -> newCheckAction().execute(context, codeForm(entered)));
		assertEquals(expected.plain().getKey(), problem.getErrorKey().plain().getKey());
	}

	/**
	 * Begins a login of the given account that has proven its password, running the production
	 * {@link SecondFactorLoginStep}.
	 */
	private ViewContext beginLogin(Account account) {
		ViewContext context = viewContext();
		new LoginFlow(account, List.of(secondFactorStep(newStepConfig(SecondFactorLoginStep.Config.class))),
			TIMEOUT) {
			@Override
			protected long now() {
				return _now;
			}

			@Override
			protected void complete(ReactContext completeContext) {
				_events.add("complete");
			}
		}.begin(context);
		return context;
	}

	/**
	 * Begins the replacement of the forgotten password of the given account, as a confirmed mail
	 * code does.
	 */
	private ViewContext beginPasswordReset(Account account) {
		ViewContext context = viewContext();
		List<LoginStep> steps = List.of(secondFactorStep(newStepConfig(EnrolledSecondFactorStep.Config.class)));
		new PasswordResetFlow(account, steps, TIMEOUT) {
			@Override
			protected long now() {
				return _now;
			}

			@Override
			protected void complete(ReactContext completeContext) {
				_events.add("complete");
			}
		}.begin(context);
		return context;
	}

	private static <C extends SecondFactorLoginStep.Config<?>> C newStepConfig(Class<C> type) {
		C config = TypedConfiguration.newConfigItem(type);
		config.setName("second-factor");
		return config;
	}

	/**
	 * The production step of the given configuration with a {@link Method} as only second-factor
	 * method.
	 */
	private LoginStep secondFactorStep(SecondFactorLoginStep.Config<?> config) {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestSecondFactorReset.class);
		if (config instanceof EnrolledSecondFactorStep.Config) {
			return new EnrolledSecondFactorStep(context, (EnrolledSecondFactorStep.Config<?>) config) {
				@Override
				protected List<SecondFactor> methods() {
					return List.of(new Method());
				}
			};
		}
		return new SecondFactorLoginStep(context, config) {
			@Override
			protected List<SecondFactor> methods() {
				return List.of(new Method());
			}
		};
	}

	/**
	 * Sets up the channels of the code dialog in the given context, as
	 * {@link RequestSecondFactorResetAction} does after mailing the code.
	 */
	private static VerificationCode openCodeDialog(ViewContext context, Person account) {
		VerificationCode code = new VerificationCode();
		channel(context, MailCodeRequest.REQUEST_CHANNEL).set(new ResetSecondFactorRequest(account));
		channel(context, MailCodeRequest.VERIFICATION_CHANNEL).set(code);
		return code;
	}

	private static ViewContext viewContext() {
		ViewContext result =
			new DefaultViewContext(new DefaultReactContext("", "test", null, new ReactWindowRegistry("test")));
		result.registerChannel(MailCodeRequest.REQUEST_CHANNEL,
			new DefaultViewChannel(MailCodeRequest.REQUEST_CHANNEL));
		result.registerChannel(MailCodeRequest.VERIFICATION_CHANNEL,
			new DefaultViewChannel(MailCodeRequest.VERIFICATION_CHANNEL));
		return result;
	}

	private static ViewChannel channel(ViewContext context, String name) {
		return context.resolveChannel(new ChannelRef(name));
	}

	/**
	 * A code of the same size differing from the given one.
	 */
	private static String wrong(VerificationCode code) {
		String digits = code.getCode();
		char last = digits.charAt(digits.length() - 1);
		return digits.substring(0, digits.length() - 1) + (last == '0' ? '1' : '0');
	}

	private static TLObject codeForm(String code) {
		return new Form(code);
	}

	private static CheckVerificationCodeAction newCheckAction() {
		return new CheckVerificationCodeAction(new DefaultInstantiationContext(TestSecondFactorReset.class),
			TypedConfiguration.newConfigItem(CheckVerificationCodeAction.Config.class));
	}

	private static RequestSecondFactorResetAction newRequestAction() {
		return new RequestSecondFactorResetAction(new DefaultInstantiationContext(TestSecondFactorReset.class),
			TypedConfiguration.newConfigItem(RequestSecondFactorResetAction.Config.class));
	}

	private static TopLogicException refused(Runnable action) {
		try {
			action.run();
		} catch (TopLogicException ex) {
			return ex;
		}
		throw new AssertionError("Not refused.");
	}

	@Override
	protected void runTest() throws Throwable {
		// A login is bound to the sub-session of its window.
		ThreadContextManager.inContext(ThreadContextManager.getManager().newSubSessionContext(), () -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * A second-factor method that every account has set up, recording its verification.
	 */
	private class Method implements SecondFactor {

		@Override
		public ResKey getLabel() {
			return ResKey.text("method");
		}

		@Override
		public ThemeImage getIcon() {
			return null;
		}

		@Override
		public boolean isEnrolled(Person account) {
			return true;
		}

		@Override
		public boolean canEnroll(Person account) {
			return true;
		}

		@Override
		public void verify(ReactContext context, Person account) {
			_events.add("verify");
		}

		@Override
		public void enroll(ReactContext context, Person account) {
			_events.add("enroll");
		}
	}

	/**
	 * An account with an authenticator app, keeping its secret in a field, with a knowledge base
	 * whose transactions do nothing.
	 */
	private static class Account extends Person {

		private Password _secret = new Password("secret");

		Account() {
			super(null);
		}

		@Override
		public String getName() {
			return "account";
		}

		@Override
		public MfaRequirement getMFARequirement() {
			return MfaRequirement.OPTIONAL;
		}

		@Override
		public Password getMFASecret() {
			return _secret;
		}

		@Override
		public void setMFASecret(Password secret) {
			_secret = secret;
		}

		@Override
		public KnowledgeBase tKnowledgeBase() {
			Transaction tx = (Transaction) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { Transaction.class }, (proxy, method, args) -> null);
			return (KnowledgeBase) Proxy.newProxyInstance(getClass().getClassLoader(),
				new Class<?>[] { KnowledgeBase.class },
				(proxy, method, args) -> method.getReturnType() == Transaction.class ? tx : null);
		}

		@Override
		public boolean equals(Object other) {
			// Identity: the account has no knowledge item to compare.
			return other == this;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(this);
		}
	}

	/** A transient model of the code dialog answering with the entered code. */
	private static class Form extends TransientObject {

		private final String _code;

		Form(String code) {
			_code = code;
		}

		@Override
		public Object tGetData(String property) {
			return CheckVerificationCodeAction.CODE_ATTR.equals(property) ? _code : null;
		}
	}

	/**
	 * Test suite with the {@link InvitationModule} that configures the codes.
	 *
	 * <p>
	 * The {@link MailSenderService} is not started: mail is not configured, whatever the
	 * environment of the test says about the mail server (e.g. the variable {@code smtp_active}).
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSecondFactorReset.class),
				ModelService.Module.INSTANCE,
				PersonManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				LoginFailuresModule.Module.INSTANCE,
				CaptchaService.Module.INSTANCE,
				InvitationModule.Module.INSTANCE));
	}

}
