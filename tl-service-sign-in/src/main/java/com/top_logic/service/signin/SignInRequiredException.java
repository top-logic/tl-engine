/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.util.error.TopLogicException;

/**
 * The use of a service on behalf of a person needs a new sign-in of the person.
 *
 * <p>
 * Either the person has no sign-in at the service that the application can read, and nothing was sent
 * to it. Or the service rejected the stored sign-in, see {@link #isRejected()}. In both cases the
 * person signs in, and the same call can run again.
 * </p>
 *
 * <p>
 * The message names the service only. The exception has no cause: the failure of a protocol library
 * may hold the rejected request, and with it the credentials.
 * </p>
 */
public class SignInRequiredException extends TopLogicException {

	private final String _service;

	private final String _account;

	private final boolean _rejected;

	/**
	 * Creates a {@link SignInRequiredException} for {@link #getService()}, {@link #getAccount()} and
	 * {@link #isRejected()}.
	 */
	public SignInRequiredException(String service, String account, boolean rejected) {
		super(rejected
			? I18NConstants.ERROR_SIGN_IN_REJECTED__SERVICE.fill(service)
			: I18NConstants.ERROR_SIGN_IN_MISSING__SERVICE.fill(service));
		_service = service;
		_account = account;
		_rejected = rejected;
	}

	/**
	 * The name of the service, see {@link PersonalService#name()}.
	 */
	public String getService() {
		return _service;
	}

	/**
	 * The account at the service, <code>null</code> for a service at which a person has one sign-in
	 * only.
	 */
	public String getAccount() {
		return _account;
	}

	/**
	 * Whether the service rejected the stored sign-in of the person.
	 *
	 * <p>
	 * Whoever asks the person for a new sign-in removes the rejected one, and only this: a stored
	 * sign-in that cannot be decrypted is not rejected. It stays, because it is usable again once the
	 * former key or address of the service is back, and a new sign-in replaces it.
	 * </p>
	 */
	public boolean isRejected() {
		return _rejected;
	}

}
