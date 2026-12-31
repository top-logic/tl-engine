/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

/**
 * A mailbox a person signed in with.
 *
 * @param name
 *        What the agent calls it: the account, together with the provider if the person has the same
 *        account at several ones.
 */
record Mailbox(MailProvider provider, String account, String name) {
	// Pure data.
}
