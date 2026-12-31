/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.util.ResKey;

/**
 * What came of the return from an OAuth sign-in.
 *
 * @param outcome
 *        The outcome.
 * @param message
 *        What the page of the return tells the person.
 *
 * @see ServiceSignInService#completeOAuthSignIn(com.top_logic.knowledge.wrap.person.Person, String,
 *      String, String, String)
 */
record OAuthCompletion(OAuthOutcome outcome, ResKey message) {
	// Result only.
}
