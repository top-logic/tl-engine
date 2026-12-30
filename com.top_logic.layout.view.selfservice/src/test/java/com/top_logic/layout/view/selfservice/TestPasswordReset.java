/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.mail.MailSenderService;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.base.security.device.interfaces.SecurityDevice;
import com.top_logic.base.security.password.PasswordValidator;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.MfaRequirement;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.login.ChangePasswordApplyAction;
import com.top_logic.layout.view.login.EnrolledSecondFactorStep;
import com.top_logic.layout.view.login.LoginAction;
import com.top_logic.layout.view.login.LoginFlow;
import com.top_logic.layout.view.login.LoginStep;
import com.top_logic.layout.view.login.SecondFactor;
import com.top_logic.layout.view.login.SecondFactorLoginStep;
import com.top_logic.model.TLObject;
import com.top_logic.model.TransientObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the reset of a forgotten password in the React UI: the request of the code, and the
 * {@link PasswordResetFlow} following a confirmed code.
 *
 * <p>
 * The flow runs with the production {@link ResetPasswordStep} and {@link EnrolledSecondFactorStep},
 * and the password is set by the production {@link ChangePasswordApplyAction}. Only what needs a
 * running application is replaced: the dialogs of the steps are not opened but recorded, the
 * second-factor method is a stand-in finished as the dialogs of the real methods finish it
 * ({@link LoginFlow#finish(ReactContext, Class, Person)} with {@link SecondFactorLoginStep}), and
 * the account stores the password in its device instead of a knowledge base.
 * </p>
 */
public class TestPasswordReset extends TestCase {

	private static final String NEW_PASSWORD = "new secret";

	private static final long TIMEOUT = 60_000;

	private final List<String> _events = new ArrayList<>();

	private long _now = 1_000_000;

	/**
	 * Without a configured mail server, a code is neither sent nor shown anywhere: the request is
	 * refused.
	 */
	public void testRequestRefusedWithoutMail() {
		assertFalse(MailSenderService.isConfigured());

		TopLogicException problem = refused(() -> newRequestAction().execute(viewContext(null),
			form(Map.of(RequestPasswordResetAction.USER_NAME_ATTR, "root"))));

		assertEquals(com.top_logic.security.selfservice.I18NConstants.ERROR_MAIL_NOT_CONFIGURED,
			problem.getErrorKey());
	}

	/**
	 * The steps of a reset are the confirmation of a second factor set up, then the new password.
	 */
	public void testSteps() {
		List<LoginStep> steps = PasswordResetFlow.steps();

		assertEquals(2, steps.size());
		assertEquals(EnrolledSecondFactorStep.class, steps.get(0).getClass());
		assertEquals(ResetPasswordStep.class, steps.get(1).getClass());
	}

	/**
	 * An account without second factor chooses the new password right after the confirmed code;
	 * the password is set and the account is not logged in.
	 */
	public void testResetWithoutSecondFactor() {
		Account account = new Account(MfaRequirement.OPTIONAL, false);
		ViewContext context = beginReset(account);
		assertEquals(List.of("reset-password"), _events);

		newApplyAction().execute(context, passwordForm());

		assertEquals(NEW_PASSWORD, account.device().password());
		assertEquals(List.of("reset-password", "complete"), _events);
		assertNull("The reset leaves nothing pending.", LoginFlow.pending());
	}

	/**
	 * An account required to use a second factor but without one set up is not led to set one up:
	 * the reset proves the account holder, and setting a factor up proves nothing.
	 */
	public void testNoSecondFactorEnrollment() {
		Account account = new Account(MfaRequirement.REQUIRED, false);
		beginReset(account);

		assertEquals(List.of("reset-password"), _events);
	}

	/**
	 * An account with a second factor confirms it before the new password is chosen: setting the
	 * password before is refused and changes nothing, after the confirmation it succeeds.
	 */
	public void testResetWithSecondFactor() {
		Account account = new Account(MfaRequirement.OPTIONAL, true);
		ViewContext context = beginReset(account);
		assertEquals(List.of("verify"), _events);

		TopLogicException problem = refused(() -> newApplyAction().execute(context, passwordForm()));
		assertEquals(com.top_logic.layout.view.login.I18NConstants.LOGIN_FAILED, problem.getErrorKey());
		assertNull("The password stays unchanged.", account.device().password());
		assertNotNull("The reset waits for the second factor.",
			LoginFlow.pendingAccount(SecondFactorLoginStep.class));

		// What the dialog of a second-factor method does once the account has confirmed it.
		LoginFlow.finish(context, SecondFactorLoginStep.class, account);
		assertEquals(List.of("verify", "reset-password"), _events);

		newApplyAction().execute(context, passwordForm());
		assertEquals(NEW_PASSWORD, account.device().password());
		assertEquals(List.of("verify", "reset-password", "complete"), _events);
	}

	/**
	 * After the time of the reset, the new password is refused and the password stays unchanged.
	 */
	public void testResetExpires() {
		Account account = new Account(MfaRequirement.OPTIONAL, false);
		ViewContext context = beginReset(account);

		_now += TIMEOUT + 1;
		TopLogicException problem = refused(() -> newApplyAction().execute(context, passwordForm()));

		assertEquals(com.top_logic.security.selfservice.I18NConstants.ERROR_PASSWORD_RESET_EXPIRED,
			problem.getErrorKey());
		assertNull(account.device().password());
		assertEquals(List.of("reset-password"), _events);
		assertNull(LoginFlow.pending());
	}

	/**
	 * Begins the reset of the given account, as a confirmed code does, in a dialog naming the
	 * account.
	 */
	private ViewContext beginReset(Account account) {
		ViewContext context = viewContext(account);
		new PasswordResetFlow(account, List.of(secondFactorStep(), resetPasswordStep()), TIMEOUT) {
			@Override
			protected long now() {
				return _now;
			}

			@Override
			protected void complete(ReactContext completeContext) {
				super.complete(completeContext);
				_events.add("complete");
			}
		}.begin(context);
		return context;
	}

	/**
	 * The production {@link EnrolledSecondFactorStep} with a {@link Method} as only second-factor
	 * method.
	 */
	private EnrolledSecondFactorStep secondFactorStep() {
		EnrolledSecondFactorStep.Config<?> config =
			TypedConfiguration.newConfigItem(EnrolledSecondFactorStep.Config.class);
		config.setName("second-factor");
		return new EnrolledSecondFactorStep(new DefaultInstantiationContext(TestPasswordReset.class), config) {
			@Override
			protected List<SecondFactor> methods() {
				return List.of(new Method());
			}
		};
	}

	/**
	 * The production {@link ResetPasswordStep}, recording its dialog instead of opening it.
	 */
	private ResetPasswordStep resetPasswordStep() {
		ResetPasswordStep.Config<?> config = TypedConfiguration.newConfigItem(ResetPasswordStep.Config.class);
		config.setName("reset-password");
		return new ResetPasswordStep(new DefaultInstantiationContext(TestPasswordReset.class), config) {
			@Override
			public void start(ReactContext context, LoginFlow flow) {
				assertEquals(I18NConstants.RESET_PASSWORD_REASON, reason(flow));
				_events.add("reset-password");
			}
		};
	}

	/**
	 * A context of a dialog naming the given account on its {@link LoginAction#ACCOUNT_CHANNEL}
	 * channel.
	 */
	private static ViewContext viewContext(Person account) {
		ViewContext result =
			new DefaultViewContext(new DefaultReactContext("", "test", null, new ReactWindowRegistry("test")));
		ViewChannel channel = new DefaultViewChannel(LoginAction.ACCOUNT_CHANNEL);
		channel.set(account);
		result.registerChannel(LoginAction.ACCOUNT_CHANNEL, channel);
		return result;
	}

	private static TLObject passwordForm() {
		return form(Map.of(
			LoginAction.NEW_PASSWORD_ATTR, NEW_PASSWORD,
			LoginAction.NEW_PASSWORD_CONFIRM_ATTR, NEW_PASSWORD));
	}

	private static TLObject form(Map<String, Object> values) {
		return new Form(new HashMap<>(values));
	}

	private static ChangePasswordApplyAction newApplyAction() {
		return new ChangePasswordApplyAction(new DefaultInstantiationContext(TestPasswordReset.class),
			TypedConfiguration.newConfigItem(ChangePasswordApplyAction.Config.class));
	}

	private static RequestPasswordResetAction newRequestAction() {
		return new RequestPasswordResetAction(new DefaultInstantiationContext(TestPasswordReset.class),
			TypedConfiguration.newConfigItem(RequestPasswordResetAction.Config.class));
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
		// A reset, as a login, is bound to the sub-session of its window.
		ThreadContextManager.inContext(ThreadContextManager.getManager().newSubSessionContext(), () -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * A second-factor method that the account has set up as it was told, recording its
	 * verification.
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
			return ((Account) account).hasSecondFactor();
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
	 * An account storing its password in its {@link Device}, with a knowledge base whose
	 * transactions do nothing.
	 */
	private static class Account extends Person {

		private final MfaRequirement _requirement;

		private final boolean _secondFactor;

		private final Device _device = new Device();

		Account(MfaRequirement requirement, boolean secondFactor) {
			super(null);
			_requirement = requirement;
			_secondFactor = secondFactor;
		}

		boolean hasSecondFactor() {
			return _secondFactor;
		}

		Device device() {
			return _device;
		}

		@Override
		public boolean tValid() {
			return true;
		}

		@Override
		public String getName() {
			return "account";
		}

		@Override
		public MfaRequirement getMFARequirement() {
			return _requirement;
		}

		@Override
		public AuthenticationDevice getAuthenticationDevice() {
			return _device;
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

	/** A transient model answering with the values it was created with. */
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

	/**
	 * A device allowing a password change without password policy, recording the password set.
	 */
	private static class Device implements AuthenticationDevice {

		private String _password;

		String password() {
			return _password;
		}

		@Override
		public boolean allowPwdChange() {
			return true;
		}

		@Override
		public void setPassword(Person account, char[] password) {
			_password = new String(password);
		}

		@Override
		public PasswordValidator getPasswordValidator() {
			return null;
		}

		@Override
		public SecurityDevice.Config<?> getConfig() {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean authentify(LoginCredentials login) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void expirePassword(Person account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean isPasswordChangeRequested(Person account, char[] password) {
			throw new UnsupportedOperationException();
		}

		@Override
		public MfaRequirement getMFARequirement() {
			throw new UnsupportedOperationException();
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, the thread contexts and the resources of
	 * the reported messages.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestPasswordReset.class, TypeIndex.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
