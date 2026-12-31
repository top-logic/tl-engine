/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.config.annotation.Label;

/**
 * The outcome of the return from an OAuth sign-in.
 *
 * @see OAuthCompletion
 */
@Label("OAuth outcome")
public enum OAuthOutcome {

	/** The credentials are stored. */
	SIGNED_IN,

	/** No login with the state is open: unknown, expired, or completed already. */
	UNKNOWN,

	/** The login belongs to another person than the one of the session. Nothing is stored. */
	OTHER_ACCOUNT,

	/** The person refused at the service, or the service failed. Nothing is stored. */
	CANCELLED,

	/**
	 * The issuer did not match, the authorization server did not exchange the code, the service did
	 * not accept the credentials, or they could not be stored. Nothing is stored.
	 */
	FAILED;

}
