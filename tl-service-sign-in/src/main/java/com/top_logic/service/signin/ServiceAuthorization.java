/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

/**
 * What a service names for the sign-in of a person.
 *
 * @param issuer
 *        The authorization server, <code>null</code> if the service names none and none is configured.
 * @param scope
 *        The scope to ask for, <code>null</code> for none.
 * @param refused
 *        Whether the service refused a request without sign-in, also assumed when the service was not
 *        asked.
 *
 * @see PersonalService#discoverAuthorization()
 */
public record ServiceAuthorization(String issuer, String scope, boolean refused) {

	/** A service that names nothing. */
	public static final ServiceAuthorization UNKNOWN = new ServiceAuthorization(null, null, true);

}
