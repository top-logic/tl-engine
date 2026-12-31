/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import com.top_logic.basic.util.ResKey;

/**
 * What a card needs that asks the person of a run to sign in at a service.
 *
 * <p>
 * Holds no token, no password and nothing that leads to one. The texts are keys, so that each window shows them
 * in the language of its reader.
 * </p>
 *
 * @param service
 *        The name of the service as configured. What the answer to the card refers to, never a
 *        name the browser sends.
 * @param label
 *        What the person calls the service.
 * @param hint
 *        Where the person creates a token, <code>null</code> for none.
 * @param method
 *        How the person signs in: {@link #METHOD_TOKEN}, {@link #METHOD_PASSWORD} or
 *        {@link #METHOD_OAUTH}.
 * @param agent
 *        What the person calls the agent that needs the sign-in.
 * @param multipleAccounts
 *        Whether the person can have several accounts at the service, and therefore names the account
 *        when signing in.
 * @param sharedAccounts
 *        Whether the person may name another account to use with the sign-in, see
 *        {@link com.top_logic.service.signin.PersonalService#sharedAccounts()}.
 * @param account
 *        The account the agent needs, proposed to the person, <code>null</code> if any will do.
 *
 * @see UserInteractionStore#createSignInRequest(SignInRequest, String, String)
 */
public record SignInRequest(String service, ResKey label, ResKey hint, String method, ResKey agent,
		boolean multipleAccounts, boolean sharedAccounts, String account) {

	/**
	 * The method of a sign-in with a token the person enters.
	 */
	public static final String METHOD_TOKEN = "token";

	/**
	 * The method of a sign-in with an account at the service and its password.
	 */
	public static final String METHOD_PASSWORD = "password";

	/**
	 * The method of a sign-in at the page of the service (OAuth), which opens in a window of its
	 * own.
	 */
	public static final String METHOD_OAUTH = "oauth";

}
