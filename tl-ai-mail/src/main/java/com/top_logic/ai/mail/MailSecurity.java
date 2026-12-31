/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import com.top_logic.basic.config.annotation.Label;

import com.top_logic.basic.config.annotation.Label;

/**
 * How the connection to a mail server is encrypted.
 */
@Label("Encryption of the connection")
public enum MailSecurity {

	/** The connection is encrypted from the start. The certificate of the server is checked. */
	@Label("TLS")
	TLS,

	/**
	 * The connection starts without encryption and is encrypted before the sign-in. A server that does
	 * not offer this is refused. The certificate of the server is checked.
	 */
	@Label("STARTTLS")
	STARTTLS,

	/**
	 * The connection is not encrypted: passwords and mails can be read on the way. Only for a server on
	 * the same machine.
	 */
	NONE;

}
