/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.base.mail.MailSenderService;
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
import com.top_logic.layout.view.login.LoginFlow;
import com.top_logic.layout.view.login.SecondFactorLoginStep;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.invitation.VerificationCode;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ViewAction} of the dialog asking a logging-in user for the code of the authenticator app:
 * for a user who has lost the app, it mails a {@link VerificationCode} to the account and opens the
 * code dialog (see {@link CheckVerificationCodeAction}) above the dialog of the login.
 *
 * <p>
 * The reset is offered only where the account has proven itself with its password already: the
 * {@link LoginFlow#pending() login in progress} is due to confirm the second factor
 * ({@link SecondFactorLoginStep}), {@link LoginFlow#allowsSecondFactorReset() allows the reset} -
 * the replacement of a forgotten password does not - and the account has an authenticator app set
 * up. The action checks all of it again, whatever the dialog showed. Requests for the same account
 * are throttled, so that nobody can trigger a stream of mails. Without a configured mail server,
 * the request is refused.
 * </p>
 *
 * <p>
 * The user is known by the password here, so the answers need not hide anything about the account:
 * the command is shown only for an account with an e-mail address, and a mail that could not be
 * sent is reported as such.
 * </p>
 *
 * <p>
 * The code dialog carries the {@link ResetSecondFactorRequest} and the code on its channels; both
 * stay on the server. A confirmed code removes the authenticator app of the account and cancels
 * the login; cancelling the code dialog returns to the dialog of the login.
 * </p>
 *
 * @implNote The mail is sent through {@link InvitationModule#sendResetMFAMail(Person, String)},
 *           requests are throttled by {@link VerificationCode#throttleRequest(String)}. A mail not
 *           sent is refused with
 *           {@link com.top_logic.security.selfservice.I18NConstants#ERROR_VERIFICATION_CODE_NOT_SENT}.
 */
@InApp
public class RequestSecondFactorResetAction implements ViewAction {

	/** Prefix of the key under which code requests are throttled, followed by the user name. */
	private static final String THROTTLE_KEY_PREFIX = "second-factor-reset-code:";

	/**
	 * Configuration for {@link RequestSecondFactorResetAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<RequestSecondFactorResetAction> {

		/** Configuration tag of a {@link RequestSecondFactorResetAction}. */
		String TAG_NAME = "request-second-factor-reset";

		@Override
		@ClassDefault(RequestSecondFactorResetAction.class)
		Class<? extends RequestSecondFactorResetAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link RequestSecondFactorResetAction} from configuration.
	 */
	@CalledByReflection
	public RequestSecondFactorResetAction(InstantiationContext context, Config config) {
		// No configuration needed.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		LoginFlow.checkNotExpired();
		Person account = resettableAccount();
		if (account == null) {
			throw new TopLogicException(I18NConstants.SECOND_FACTOR_RESET_NOT_POSSIBLE);
		}
		sendCode(context, account, false);
		return input;
	}

	/**
	 * The account of the {@link LoginFlow#pending() login in progress} in the window of the current
	 * interaction, if its authenticator app may be reset now.
	 *
	 * @return The account, or <code>null</code> if no login is in progress, it is not due to
	 *         confirm the second factor, it does not {@link LoginFlow#allowsSecondFactorReset()
	 *         allow the reset}, or the account has no authenticator app set up.
	 */
	public static Person resettableAccount() {
		LoginFlow flow = LoginFlow.pending();
		if (flow == null || !flow.allowsSecondFactorReset()) {
			return null;
		}
		Person account = LoginFlow.pendingAccount(SecondFactorLoginStep.class);
		if (account == null || account.getMFASecret() == null) {
			return null;
		}
		return account;
	}

	/**
	 * Mails a new code to the given account and opens the code dialog.
	 *
	 * @param context
	 *        The context of the action.
	 * @param account
	 *        The account whose authenticator app is to be reset, see {@link #resettableAccount()}.
	 * @param replaceTop
	 *        Whether the code dialog takes the place of the top dialog (a code dialog asking for a
	 *        new code), instead of opening above it (the dialog of the login).
	 * @throws TopLogicException
	 *         If mail is not configured, the request must wait, or the mail could not be sent.
	 */
	static void sendCode(ReactContext context, Person account, boolean replaceTop) {
		if (!MailSenderService.isConfigured()) {
			throw new TopLogicException(
				com.top_logic.security.selfservice.I18NConstants.ERROR_MAIL_NOT_CONFIGURED);
		}
		VerificationCode.throttleRequest(THROTTLE_KEY_PREFIX + account.getName());

		VerificationCode code = new VerificationCode();
		if (Boolean.FALSE.equals(InvitationModule.getInstance().sendResetMFAMail(account, code.getCode()))) {
			throw new TopLogicException(
				com.top_logic.security.selfservice.I18NConstants.ERROR_VERIFICATION_CODE_NOT_SENT);
		}

		ResetSecondFactorRequest request = new ResetSecondFactorRequest(account);
		if (replaceTop) {
			CheckVerificationCodeAction.openCodeDialog(context, request, code);
		} else {
			CheckVerificationCodeAction.openCodeDialogAbove(context, request, code);
		}
		InfoService.showInfo(I18NConstants.SECOND_FACTOR_RESET_CODE_SENT);
	}

	/**
	 * Opens the code dialog.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
