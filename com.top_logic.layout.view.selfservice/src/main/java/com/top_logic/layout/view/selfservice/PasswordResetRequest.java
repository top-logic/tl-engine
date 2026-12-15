/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.security.selfservice.invitation.VerificationCode;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link MailCodeRequest} of a user who has forgotten the password of an account.
 *
 * <p>
 * The request is made for a user name, whether an account of that name exists or not, so that the
 * answers do not tell which user names exist. Only for an account that a code was mailed to, the
 * request knows the {@link #getAccount() account}; for any other user name the code dialog carries
 * a {@link VerificationCode#unmatchable() code that no entry matches}, so that the request never
 * gets as far as {@link #codeConfirmed(ReactContext)}.
 * </p>
 *
 * <p>
 * A new code is requested for the same user name, see
 * {@link RequestPasswordResetAction#requestCode(ReactContext, String)}. A confirmed code begins the
 * {@link PasswordResetFlow} of the account.
 * </p>
 */
public class PasswordResetRequest implements MailCodeRequest {

	private final String _userName;

	private final Person _account;

	/**
	 * Creates a {@link PasswordResetRequest}.
	 *
	 * @param userName
	 *        The user name the reset was requested for.
	 * @param account
	 *        The account a code was mailed to, <code>null</code> if no code was mailed.
	 */
	public PasswordResetRequest(String userName, Person account) {
		_userName = userName;
		_account = account;
	}

	/**
	 * The user name the reset was requested for.
	 */
	public String getUserName() {
		return _userName;
	}

	/**
	 * The account a code was mailed to, <code>null</code> if no code was mailed.
	 */
	public Person getAccount() {
		return _account;
	}

	@Override
	public void sendNewCode(ReactContext context) {
		RequestPasswordResetAction.requestCode(context, _userName);
	}

	/**
	 * Begins the {@link PasswordResetFlow} of the account.
	 *
	 * @throws TopLogicException
	 *         If no code was mailed; cannot happen for a code checked by
	 *         {@link VerificationCode#check(String)}.
	 */
	@Override
	public void codeConfirmed(ReactContext context) {
		if (_account == null) {
			throw new TopLogicException(
				com.top_logic.security.selfservice.I18NConstants.ERROR_VERIFICATION_CODE_MISMATCH);
		}
		new PasswordResetFlow(_account).begin(context);
	}

}
