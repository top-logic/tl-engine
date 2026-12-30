/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.util.function.BiFunction;

/**
 * Reports that no user name and password can be read from the authorization header a client has
 * sent.
 *
 * <p>
 * The client is at fault, not the application: the request is answered like one with wrong
 * credentials. The message contains no part of the header, since that may hold a password.
 * </p>
 *
 * @see AuthorizationUtil#retrieveBasicAuthCredentials(String, BiFunction)
 */
public class UnreadableCredentialsException extends Exception {

	/**
	 * Creates an {@link UnreadableCredentialsException}.
	 *
	 * @param message
	 *        The reason, without any part of the header.
	 */
	public UnreadableCredentialsException(String message) {
		super(message);
	}

}
