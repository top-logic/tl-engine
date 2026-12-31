/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.util.List;
import java.util.stream.Stream;

import jakarta.mail.Address;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

/**
 * A mail that is ready to be sent: what the user confirms is this and nothing else.
 *
 * @param mailbox
 *        The mailbox it is sent from.
 * @param from
 *        The sender.
 * @param text
 *        The complete text.
 * @param files
 *        The attachments.
 * @param mail
 *        The mail itself.
 * @param draft
 *        The draft that is sent, <code>null</code> for a mail that was none.
 * @param answered
 *        The mail that is answered, <code>null</code> for none.
 */
record OutgoingMail(Mailbox mailbox, InternetAddress from, List<InternetAddress> to, List<InternetAddress> cc,
		List<InternetAddress> bcc, String subject, String text, List<File> files, MimeMessage mail, MailId draft, MailId answered) {

	/**
	 * An attachment.
	 *
	 * @param fileId
	 *        The identifier of the file in the chat, <code>null</code> if it comes from a mail.
	 */
	record File(String name, long size, String contentType, String fileId) {
		// Pure data.
	}

	/** Everybody the mail goes to. */
	Address[] recipients() {
		return Stream.of(to, cc, bcc).flatMap(List::stream).toArray(Address[]::new);
	}

}
