/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.selfservice;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.security.selfservice.invitation.VerificationCode;

/**
 * A request of a person who is not logged in that continues only after the person has proven with
 * a {@link VerificationCode} sent by mail that they read the mails of an address.
 *
 * <p>
 * The code dialog ({@link CheckVerificationCodeAction#CODE_VIEW}) is shared by all such requests: it
 * carries the request on its channel {@link #REQUEST_CHANNEL} and the code on its channel
 * {@link #VERIFICATION_CHANNEL}, both of which stay on the server, and leaves to the request what
 * differs - sending a new code and what follows a confirmed code.
 * </p>
 *
 * @see AccountRequest
 * @see PasswordResetRequest
 */
public interface MailCodeRequest {

	/** Dialog channel carrying the {@link MailCodeRequest}. */
	String REQUEST_CHANNEL = "request";

	/** Dialog channel carrying the {@link VerificationCode} that was mailed. */
	String VERIFICATION_CHANNEL = "verification";

	/**
	 * Sends a new verification code, or leads the person to where a new code is requested.
	 *
	 * @param context
	 *        The context of the dialog asking for the new code.
	 */
	void sendNewCode(ReactContext context);

	/**
	 * Continues after the person has entered the code that was mailed.
	 *
	 * @param context
	 *        The context of the code dialog, which is replaced by what follows.
	 * @throws com.top_logic.util.error.TopLogicException
	 *         With the reason why the request cannot be continued.
	 */
	void codeConfirmed(ReactContext context);

}
