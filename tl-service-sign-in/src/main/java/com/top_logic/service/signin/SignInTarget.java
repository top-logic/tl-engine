/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

/**
 * What the stored credentials of a sign-in are bound to: the service, its address and the account
 * there.
 *
 * <p>
 * The {@link ServiceSignInService} encrypts the credentials for the target they were stored for, and
 * they decrypt only for this target. When an administrator changes the address of the service, the
 * stored credentials do not decrypt any more: they never go to the new address, and the person signs
 * in again.
 * </p>
 *
 * @param service
 *        The name of the service as configured, see {@link PersonalService#name()}.
 * @param address
 *        The address of the service, see {@link PersonalService#address()}.
 * @param account
 *        The account of the person at the service, <code>null</code> for a service at which a person
 *        has one sign-in only, see {@link PersonalService#multipleAccounts()}.
 */
public record SignInTarget(String service, String address, String account) {

	/**
	 * The target of the sign-ins with the given account at the given service.
	 */
	public static SignInTarget of(PersonalService service, String account) {
		return new SignInTarget(service.name(), service.address(), account);
	}

}
