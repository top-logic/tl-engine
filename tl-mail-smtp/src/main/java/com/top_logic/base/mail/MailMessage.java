/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.mail;

import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.activation.DataHandler;
import jakarta.activation.DataSource;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;

/**
 * The content of a mail, independent of the server that sends it.
 *
 * @param from
 *        The sender.
 * @param to
 *        The primary recipients.
 * @param cc
 *        The recipients of a copy.
 * @param bcc
 *        The recipients the others do not see.
 * @param replyTo
 *        Where answers go, empty for the sender.
 * @param subject
 *        The subject. It is sent as one line: a line break would start another header, so each becomes a
 *        blank.
 * @param date
 *        The time of sending.
 * @param content
 *        The text.
 * @param contentType
 *        The content type of the text.
 * @param attachments
 *        The files sent along, each under the name of its {@link DataSource}.
 */
public record MailMessage(Address from, List<? extends Address> to, List<? extends Address> cc,
		List<? extends Address> bcc, List<? extends Address> replyTo, String subject, Date date, String content,
		String contentType, List<? extends DataSource> attachments) {

	private static final Pattern LINE_BREAKS = Pattern.compile("[\\r\\n]+[ \\t]*");

	/**
	 * Writes this content into the given message, which has none yet.
	 */
	public void writeTo(MimeMessage message) throws MessagingException {
		message.setFrom(from);
		message.addRecipients(Message.RecipientType.TO, addresses(to));
		message.addRecipients(Message.RecipientType.CC, addresses(cc));
		message.addRecipients(Message.RecipientType.BCC, addresses(bcc));
		message.setReplyTo(addresses(replyTo));
		message.setSubject(LINE_BREAKS.matcher(subject).replaceAll(" "), "UTF-8");
		message.setSentDate(date);

		// Without a character set, the text would be sent in the one of the platform.
		String type =
			MailHelper.CONTENT_TYPE_TEXT.equals(contentType) ? MailHelper.CONTENT_TYPE_TEXT_UTF8 : contentType;
		if (attachments.isEmpty()) {
			message.setContent(content, type);
			return;
		}
		MimeBodyPart text = new MimeBodyPart();
		text.setContent(content, type);
		MimeMultipart parts = new MimeMultipart(text);
		for (DataSource attachment : attachments) {
			parts.addBodyPart(attachmentPart(attachment));
		}
		message.setContent(parts);
	}

	private static MimeBodyPart attachmentPart(DataSource attachment) throws MessagingException {
		MimeBodyPart part = new MimeBodyPart();
		part.setDataHandler(new DataHandler(attachment));
		part.setFileName(attachment.getName());
		part.setDescription(attachment.getName());
		return part;
	}

	private static Address[] addresses(List<? extends Address> addresses) {
		return addresses.toArray(Address[]::new);
	}

}
