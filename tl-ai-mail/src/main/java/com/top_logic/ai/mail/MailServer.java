/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

/**
 * A server of a {@link MailProvider}.
 *
 * @param protocol
 *        {@link #IMAP} or {@link #SMTP}.
 */
record MailServer(String protocol, String host, int port, MailSecurity security) {

	/** The protocol to read a mailbox. */
	static final String IMAP = "imap";

	/** The protocol to send mails. */
	static final String SMTP = "smtp";

	/**
	 * The configured server.
	 *
	 * @return <code>null</code> without a host.
	 */
	static MailServer of(String protocol, MailServerConfig config) {
		if (config == null || config.getHost() == null || config.getHost().isBlank()) {
			return null;
		}
		MailSecurity security = config.getSecurity();
		int port = config.getPort() > 0 ? config.getPort() : defaultPort(protocol, security);
		return new MailServer(protocol, config.getHost().strip(), port, security);
	}

	private static int defaultPort(String protocol, MailSecurity security) {
		boolean tls = security == MailSecurity.TLS;
		return IMAP.equals(protocol) ? (tls ? 993 : 143) : (tls ? 465 : 587);
	}

	/** The server as an address. */
	String address() {
		return protocol + "://" + host + ":" + port + "?security=" + security;
	}

}
