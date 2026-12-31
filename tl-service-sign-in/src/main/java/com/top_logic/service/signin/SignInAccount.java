/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

/**
 * The account a person names when signing in at a {@link PersonalService}.
 *
 * <p>
 * Usually the person signs in with the account the application then uses. For a service with
 * {@link PersonalService#sharedAccounts() shared accounts}, both can differ: the person signs in with
 * the own account and uses another one, e.g. the mailbox of a team.
 * </p>
 *
 * @param user
 *        The account the person signs in with, <code>null</code> for a service without
 *        {@link PersonalService#multipleAccounts() several accounts}.
 * @param shared
 *        The other account the person uses with this sign-in, <code>null</code> for none.
 */
public record SignInAccount(String user, String shared) {

	/** The account at a service at which a person has one sign-in only. */
	public static final SignInAccount NONE = new SignInAccount(null, null);

	/**
	 * The own account of a person.
	 */
	public static SignInAccount of(String user) {
		return user == null ? NONE : new SignInAccount(user, null);
	}

	/**
	 * The account the application uses at the service, which identifies the sign-in among those of the
	 * person there, see {@link SignInTarget#account()}.
	 */
	public String account() {
		return shared == null ? user : shared;
	}

}
