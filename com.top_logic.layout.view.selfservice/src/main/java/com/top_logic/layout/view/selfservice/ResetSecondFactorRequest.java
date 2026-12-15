/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.MfaRequirement;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.login.LoginFlow;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link MailCodeRequest} of a logging-in user who has lost the authenticator app of the account,
 * see {@link RequestSecondFactorResetAction}.
 *
 * <p>
 * A confirmed code removes the authenticator app (the stored secret) of the account and cancels the
 * login, which is not let in; the user is told to log in again. The account's
 * {@link MfaRequirement} is kept: an account {@link MfaRequirement#REQUIRED required} to use a
 * second factor is led to set up a new one at that login, any other account logs in with its
 * password and may set up a new one in its settings.
 * </p>
 *
 * <p>
 * The reset happens only for the login the code was requested in: it must still be in progress,
 * within its time, due to confirm the second factor, allow the reset, and be the login of the same
 * account.
 * </p>
 */
public class ResetSecondFactorRequest implements MailCodeRequest {

	private final Person _account;

	/**
	 * Creates a {@link ResetSecondFactorRequest}.
	 *
	 * @param account
	 *        The account a code was mailed to, whose authenticator app is to be removed.
	 */
	public ResetSecondFactorRequest(Person account) {
		_account = account;
	}

	/**
	 * The account a code was mailed to.
	 */
	public Person getAccount() {
		return _account;
	}

	@Override
	public void sendNewCode(ReactContext context) {
		RequestSecondFactorResetAction.sendCode(context, checkedAccount(), true);
	}

	/**
	 * Removes the authenticator app of the account and cancels the login.
	 *
	 * @throws TopLogicException
	 *         If the login the code was requested in is no longer in progress, its time has run out,
	 *         or it no longer allows the reset; nothing is changed then.
	 */
	@Override
	public void codeConfirmed(ReactContext context) {
		// The code dialog is done: the login dialog below it either ends now or is closed by a refusal.
		SelfServiceSupport.closeTopDialog(context);
		Person account = checkedAccount();

		try (Transaction tx = account.tKnowledgeBase()
			.beginTransaction(com.top_logic.layout.view.login.I18NConstants.MFA_RESET__USER.fill(account.getName()))) {
			account.setMFASecret(null);
			tx.commit();
		}

		LoginFlow flow = LoginFlow.pending();
		if (flow != null) {
			flow.cancel();
		}
		ViewMessages.info(context, I18NConstants.SECOND_FACTOR_RESET_SUCCESS);
	}

	/**
	 * The account, after checking that the login in progress still allows the reset of its
	 * authenticator app.
	 */
	private Person checkedAccount() {
		LoginFlow.checkNotExpired();
		Person account = RequestSecondFactorResetAction.resettableAccount();
		if (account == null || !account.equals(_account)) {
			throw new TopLogicException(I18NConstants.SECOND_FACTOR_RESET_NOT_POSSIBLE);
		}
		return account;
	}

}
