/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.config.annotation.Label;

/**
 * How a service answered the test of credentials.
 *
 * @see PersonalService#check(com.top_logic.knowledge.wrap.person.Person, String, SignInCredentials)
 */
@Label("Sign-in check")
public enum SignInCheck {

	/** The service accepted the credentials. */
	ACCEPTED,

	/** The service refused the credentials. */
	REJECTED,

	/** The service gave no answer, e.g. it is not reachable. */
	FAILED;

}
