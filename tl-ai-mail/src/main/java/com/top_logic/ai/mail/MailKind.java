/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import com.top_logic.basic.config.annotation.Label;

/**
 * What a mail of an agent is.
 */
@Label("Kind of mail")
public enum MailKind {

	/** A mail that belongs to no other one. */
	NEW,

	/** An answer to the sender of a mail. */
	REPLY,

	/** An answer to the sender and to all other recipients of a mail. */
	REPLY_ALL,

	/** A received mail for somebody else, with its text and its attachments. */
	FORWARD;

}
