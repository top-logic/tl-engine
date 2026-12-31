/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.order.DisplayOrder;

/**
 * Where a server of a mail provider is reached.
 */
@DisplayOrder({ MailServerConfig.HOST, MailServerConfig.PORT, MailServerConfig.SECURITY })
@Label("Mail server")
public interface MailServerConfig extends ConfigurationItem {

	/** Configuration property name for {@link #getHost()}. */
	String HOST = "host";

	/** Configuration property name for {@link #getPort()}. */
	String PORT = "port";

	/** Configuration property name for {@link #getSecurity()}. */
	String SECURITY = "security";

	/**
	 * Name of the server, e.g. <code>imap.example.com</code>.
	 */
	@Name(HOST)
	@Nullable
	String getHost();

	/**
	 * Port of the server.
	 *
	 * <p>
	 * Without it, the usual port: 993 for IMAP and 465 for SMTP with <code>TLS</code>, else 143 for
	 * IMAP and 587 for SMTP.
	 * </p>
	 */
	@Name(PORT)
	int getPort();

	/**
	 * How the connection is encrypted.
	 */
	@Name(SECURITY)
	@Label("Encryption")
	@FormattedDefault("TLS")
	MailSecurity getSecurity();

}
