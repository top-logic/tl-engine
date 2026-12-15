/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.base.mail.MailSenderService;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.model.TLObject;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.invitation.VerificationCode;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ViewAction} that starts the reset of a forgotten password: it mails a
 * {@link VerificationCode} to the account of the entered user name and opens the code dialog in
 * which the user enters it (see {@link CheckVerificationCodeAction}).
 *
 * <p>
 * To avoid disclosing whether a user name exists, the answer is the same whether the account was
 * found or not: the code dialog always opens, with the same message. The mail is sent only to an
 * existing account that allows a password change and has an e-mail address; for any other user
 * name, the dialog carries a code that no entry matches. Requests for the same user name are
 * throttled, so that nobody can trigger a stream of mails. Without a configured mail server, the
 * request is refused and no dialog opens: the code is only ever sent by mail.
 * </p>
 *
 * <p>
 * The dialog carries the {@link PasswordResetRequest} and the code on its channels; both stay on the
 * server. A confirmed code begins the {@link PasswordResetFlow} of the account, which confirms its
 * second factor before the new password is chosen.
 * </p>
 *
 * @implNote The mail is sent through {@link InvitationModule#sendResetPasswordMail(Person, String)},
 *           requests are throttled by {@link VerificationCode#throttleRequest(String)}.
 */
@InApp
public class RequestPasswordResetAction implements ViewAction {

	/** Attribute of the transient form model holding the entered user name. */
	public static final String USER_NAME_ATTR = "username";

	/** Prefix of the key under which code requests are throttled, followed by the user name. */
	private static final String THROTTLE_KEY_PREFIX = "password-reset-code:";

	/**
	 * Configuration for {@link RequestPasswordResetAction}.
	 */
	@TagName("request-password-reset")
	public interface Config extends PolymorphicConfiguration<RequestPasswordResetAction> {

		@Override
		@ClassDefault(RequestPasswordResetAction.class)
		Class<? extends RequestPasswordResetAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link RequestPasswordResetAction} from configuration.
	 */
	@CalledByReflection
	public RequestPasswordResetAction(InstantiationContext context, Config config) {
		// No configuration needed.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (!(input instanceof TLObject)) {
			return input;
		}
		String userName = SelfServiceSupport.stringValue((TLObject) input, USER_NAME_ATTR);
		if (SelfServiceSupport.isEmpty(userName)) {
			throw new TopLogicException(I18NConstants.RESET_MISSING_USERNAME);
		}
		requestCode(context, userName);
		return input;
	}

	/**
	 * Mails a new code to the account with the given user name, if there is a suitable one, and
	 * opens the code dialog in place of the top dialog.
	 *
	 * @param context
	 *        The context of the action.
	 * @param userName
	 *        The user name the reset is requested for.
	 * @throws TopLogicException
	 *         If mail is not configured, or the request must wait.
	 */
	public static void requestCode(ReactContext context, String userName) {
		if (!MailSenderService.isConfigured()) {
			throw new TopLogicException(
				com.top_logic.security.selfservice.I18NConstants.ERROR_MAIL_NOT_CONFIGURED);
		}
		VerificationCode.throttleRequest(THROTTLE_KEY_PREFIX + userName);

		VerificationCode code = new VerificationCode();
		Person account = Person.byName(userName);
		PasswordResetRequest request;
		if (account != null && allowsPasswordChange(account) && sendMail(account, code)) {
			request = new PasswordResetRequest(userName, account);
		} else {
			request = new PasswordResetRequest(userName, null);
			code = VerificationCode.unmatchable();
		}

		CheckVerificationCodeAction.openCodeDialog(context, request, code);
		InfoService.showInfo(I18NConstants.RESET_CODE_SENT);
	}

	/**
	 * Whether the mail was sent: the mail script answers {@link Boolean#FALSE} when it was not, e.g.
	 * for an account without e-mail address.
	 */
	private static boolean sendMail(Person account, VerificationCode code) {
		return !Boolean.FALSE.equals(InvitationModule.getInstance().sendResetPasswordMail(account, code.getCode()));
	}

	private static boolean allowsPasswordChange(Person account) {
		AuthenticationDevice device = account.getAuthenticationDevice();
		return device != null && device.allowPwdChange();
	}

	/**
	 * Opens the code dialog.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
