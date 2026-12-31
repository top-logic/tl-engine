/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import com.top_logic.basic.util.InvisibleCharacters;

/**
 * Reads the headers of a mail, which anybody may have written: a malformed one counts as missing.
 */
final class MailHeaders {

	/** The header with the identifier of a mail, which the answers name. */
	static final String MESSAGE_ID = "Message-ID";

	/** The header naming the mail that is answered. */
	static final String IN_REPLY_TO = "In-Reply-To";

	/** The header naming all mails of a conversation. */
	static final String REFERENCES = "References";

	/** An identifier in one of these headers. */
	private static final Pattern IDENTIFIER = Pattern.compile("<[!-;=?-~]{1,250}>");

	/** A header to read. */
	private interface Header<T> {

		/** Reads the header. */
		T read() throws MessagingException;

	}

	private MailHeaders() {
		// Static utility.
	}

	private static <T> T read(Header<T> header) {
		try {
			return header.read();
		} catch (MessagingException ex) {
			return null;
		}
	}

	/** The subject on one line, empty if there is none. */
	static String subject(Message mail) {
		String subject = read(mail::getSubject);
		return subject == null ? "" : oneLine(subject);
	}

	/** The given text on one line, without characters that cannot be seen. */
	static String oneLine(String text) {
		return InvisibleCharacters.remove(text.replaceAll("\\p{Cntrl}+", " ")).replaceAll(" {2,}", " ").strip();
	}

	/** The senders, <code>null</code> if they are missing. */
	static Address[] from(Message mail) {
		return read(mail::getFrom);
	}

	/** Where answers go, the senders if nothing else is said. */
	static Address[] replyTo(Message mail) {
		return read(mail::getReplyTo);
	}

	/** The recipients of the given kind, <code>null</code> if there are none. */
	static Address[] recipients(Message mail, Message.RecipientType type) {
		return read(() -> mail.getRecipients(type));
	}

	/** When the mail was written, else when it arrived; <code>null</code> if both is unknown. */
	static Date date(Message mail) {
		Date sent = read(mail::getSentDate);
		return sent != null ? sent : read(mail::getReceivedDate);
	}

	/** The given addresses as text, each with its name. */
	static String text(Address[] addresses) {
		return addresses == null ? "" : text(Arrays.asList(addresses));
	}

	/** See {@link #text(Address[])}. */
	static String text(List<? extends Address> addresses) {
		return addresses.stream().map(MailHeaders::text).collect(Collectors.joining(", "));
	}

	private static String text(Address address) {
		return oneLine(address instanceof InternetAddress internet ? internet.toUnicodeString() : address.toString());
	}

	/** The identifiers in the given header. */
	static List<String> identifiers(MimeMessage mail, String header) {
		String[] values = read(() -> mail.getHeader(header));
		List<String> result = new ArrayList<>();
		if (values != null) {
			for (String value : values) {
				Matcher matcher = IDENTIFIER.matcher(value);
				while (matcher.find()) {
					result.add(matcher.group());
				}
			}
		}
		return result;
	}

	/** The identifiers of the mails the given one belongs to, the first one of the conversation first. */
	static List<String> conversation(MimeMessage mail) {
		List<String> result = new ArrayList<>(identifiers(mail, REFERENCES));
		if (result.isEmpty()) {
			result.addAll(identifiers(mail, IN_REPLY_TO));
		}
		result.addAll(identifiers(mail, MESSAGE_ID));
		return result.stream().distinct().toList();
	}

}
