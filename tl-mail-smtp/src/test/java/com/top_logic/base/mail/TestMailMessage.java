/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.mail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Properties;

import junit.framework.TestCase;

import jakarta.activation.DataSource;
import jakarta.mail.Address;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;

/**
 * Test of {@link MailMessage}.
 */
@SuppressWarnings("javadoc")
public class TestMailMessage extends TestCase {

	private static final Date DATE = new Date(1_700_000_000_000L);

	public void testText() throws Exception {
		MimeMessage mail = mail("Grüße", MailHelper.CONTENT_TYPE_TEXT, List.of());
		assertEquals("a@example.com", mail.getFrom()[0].toString());
		assertEquals("b@example.com", InternetAddress.toString(mail.getRecipients(RecipientType.TO)));
		assertEquals("c@example.com", InternetAddress.toString(mail.getRecipients(RecipientType.CC)));
		assertEquals("d@example.com", InternetAddress.toString(mail.getRecipients(RecipientType.BCC)));
		assertNull(mail.getHeader("Reply-To"));
		assertEquals("Grüße", mail.getSubject());
		assertEquals(DATE, mail.getSentDate());
		assertEquals("Schöne Grüße", mail.getContent());
	}

	/** A line break in the subject starts no other header. */
	public void testLineBreakInTheSubject() throws Exception {
		MimeMessage mail = mail("Hello\r\nX-Other: 1\n\nBody", MailHelper.CONTENT_TYPE_TEXT, List.of());
		assertEquals("Hello X-Other: 1 Body", mail.getSubject());
		assertNull(mail.getHeader("X-Other"));
		assertEquals("Schöne Grüße", mail.getContent());
	}

	public void testAttachments() throws Exception {
		ByteArrayDataSource file = new ByteArrayDataSource("content".getBytes(StandardCharsets.UTF_8), "text/plain");
		file.setName("Übersicht.txt");
		MimeMultipart parts =
			(MimeMultipart) mail("S", MailHelper.CONTENT_TYPE_TEXT, List.of(file)).getContent();
		assertEquals(2, parts.getCount());
		assertEquals("Schöne Grüße", parts.getBodyPart(0).getContent());
		assertEquals("Übersicht.txt", parts.getBodyPart(1).getFileName());
		assertEquals("content", parts.getBodyPart(1).getContent());
	}

	/** The mail as its recipient reads it. */
	private static MimeMessage mail(String subject, String contentType, List<DataSource> files) throws Exception {
		Session session = Session.getInstance(new Properties());
		MimeMessage mail = new MimeMessage(session);
		new MailMessage(address("a"), List.of(address("b")), List.of(address("c")), List.of(address("d")), List.of(),
			subject, DATE, "Schöne Grüße", contentType, files).writeTo(mail);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		mail.writeTo(out);
		return new MimeMessage(session, new ByteArrayInputStream(out.toByteArray()));
	}

	private static Address address(String name) throws Exception {
		return new InternetAddress(name + "@example.com");
	}

}
