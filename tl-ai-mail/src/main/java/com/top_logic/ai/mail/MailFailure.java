/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

/**
 * A use of a mailbox that failed for a reason the agent can act on.
 *
 * <p>
 * The message is the sentence for the agent. It contains no text of the mail server and no credentials.
 * </p>
 */
class MailFailure extends RuntimeException {

	/**
	 * Creates a {@link MailFailure}.
	 */
	MailFailure(String message) {
		super(message);
	}

}
