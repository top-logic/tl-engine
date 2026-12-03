/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import java.util.List;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.login.EnrolledSecondFactorStep;
import com.top_logic.layout.view.login.LoginFlow;
import com.top_logic.layout.view.login.LoginStep;
import com.top_logic.security.selfservice.invitation.InvitationModule;

/**
 * The replacement of a forgotten password, after the user has entered the verification code mailed
 * to the account.
 *
 * <p>
 * The flow runs fixed {@link #steps() steps}: the account confirms the second factor it has set up
 * ({@link EnrolledSecondFactorStep}), then chooses the new password ({@link ResetPasswordStep}). The
 * mail code alone therefore does not replace the password of an account with a second factor. The
 * steps of the login configured in the application - e.g. accepting terms of use - do not run.
 * </p>
 *
 * <p>
 * Unlike a login, the flow does not log the account in: after the last step, the dialog closes and
 * the user is told to log in with the new password. Its time, counted from the confirmed mail code,
 * is the {@link InvitationModule.Config#getPasswortResetTimeOut() password-reset timeout}; after it,
 * the user requests a new code
 * ({@link com.top_logic.security.selfservice.I18NConstants#ERROR_PASSWORD_RESET_EXPIRED}).
 * </p>
 */
public class PasswordResetFlow extends LoginFlow {

	/** Name of the step confirming the second factor. */
	private static final String SECOND_FACTOR_STEP = "second-factor";

	/** Name of the step setting the new password. */
	private static final String RESET_PASSWORD_STEP = "reset-password";

	/**
	 * Creates a {@link PasswordResetFlow} running the {@link #steps()} within the
	 * {@link InvitationModule.Config#getPasswortResetTimeOut() password-reset timeout}.
	 *
	 * @param account
	 *        The account whose password is replaced.
	 */
	public PasswordResetFlow(Person account) {
		this(account, steps(), InvitationModule.getInstance().getConfig().getPasswortResetTimeOut());
	}

	/**
	 * Creates a {@link PasswordResetFlow}.
	 *
	 * @param account
	 *        The account whose password is replaced.
	 * @param steps
	 *        The steps to run, in their order.
	 * @param timeout
	 *        The time in milliseconds the flow has from its {@link #begin(ReactContext) begin} on.
	 */
	public PasswordResetFlow(Person account, List<? extends LoginStep> steps, long timeout) {
		super(account, steps, timeout);
	}

	/**
	 * The steps of a password reset: the {@link EnrolledSecondFactorStep}, then the
	 * {@link ResetPasswordStep}.
	 */
	public static List<LoginStep> steps() {
		EnrolledSecondFactorStep.Config<?> secondFactor =
			TypedConfiguration.newConfigItem(EnrolledSecondFactorStep.Config.class);
		secondFactor.setName(SECOND_FACTOR_STEP);

		ResetPasswordStep.Config<?> resetPassword = TypedConfiguration.newConfigItem(ResetPasswordStep.Config.class);
		resetPassword.setName(RESET_PASSWORD_STEP);

		return List.of(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(secondFactor),
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(resetPassword));
	}

	/**
	 * Never: the flow begins with the mail code, so a reset of the second factor by a further mail
	 * code would let the mailbox alone replace both the password and the second factor.
	 */
	@Override
	public boolean allowsSecondFactorReset() {
		return false;
	}

	@Override
	protected ResKey expiredMessage() {
		return com.top_logic.security.selfservice.I18NConstants.ERROR_PASSWORD_RESET_EXPIRED;
	}

	/**
	 * Closes the dialog of the last step and tells the user to log in with the new password; the
	 * account is not logged in.
	 */
	@Override
	protected void complete(ReactContext context) {
		SelfServiceSupport.closeTopDialog(context);
		ViewMessages.info(context, I18NConstants.RESET_PASSWORD_SUCCESS);
	}

}
