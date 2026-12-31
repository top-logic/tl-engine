/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

import jakarta.activation.DataSource;
import jakarta.mail.Address;
import jakarta.mail.Header;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.util.ByteArrayDataSource;

import com.top_logic.ai.core.execution.ConversationFiles.UniqueNames;
import com.top_logic.ai.core.tools.perception.BinaryPerception;
import com.top_logic.base.mail.MailHelper;
import com.top_logic.base.mail.MailMessage;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;

/**
 * Builds the mails an agent writes for a person.
 */
final class MailComposer {

	/** The most recipients of a mail. */
	static final int MAX_RECIPIENTS = 50;

	/** The most bytes of all attachments of a mail together. */
	static final int MAX_BYTES = BinaryPerception.MAX_SOURCE_BYTES;

	/** The longest text that is taken from another mail. */
	static final int MAX_TEXT = BinaryPerception.MAX_TEXT_CHARS;

	private static final int MAX_REFERENCES = 20;

	private static final Pattern REPLY_PREFIX = Pattern.compile("(?i)^(re|aw|antw)\\s*:.*");

	private static final Pattern FORWARD_PREFIX = Pattern.compile("(?i)^(fwd?|wg)\\s*:.*");

	/** The headers of a draft that are sent as they are, beside those the user is shown. */
	private static final Set<String> DRAFT_HEADERS = Set.of("mime-version", "in-reply-to", "references");

	/** The start of the names of the headers that describe the content. */
	private static final String CONTENT_HEADERS = "content-";

	/**
	 * What the agent wants to write.
	 *
	 * @param original
	 *        The mail to answer or to forward, <code>null</code> for {@link MailKind#NEW}.
	 * @param subject
	 *        <code>null</code> to derive it from the original.
	 */
	record Request(MailKind kind, MailId original, List<InternetAddress> to, List<InternetAddress> cc,
			List<InternetAddress> bcc, String subject, String text, List<File> files) {
		// Pure data.
	}

	/**
	 * A file of the chat.
	 *
	 * @param fileId
	 *        The identifier of the file in the chat.
	 */
	record File(BinaryData data, String fileId) {
		// Pure data.
	}

	private final MailboxConnection _connection;

	private final Mailbox _mailbox;

	private final Person _person;

	private final Function<Date, String> _dateFormat;

	/**
	 * Creates a {@link MailComposer} for mails from the given open mailbox.
	 */
	MailComposer(MailboxConnection connection, Mailbox mailbox, Person person, Function<Date, String> dateFormat) {
		_connection = connection;
		_mailbox = mailbox;
		_person = person;
		_dateFormat = dateFormat;
	}

	/**
	 * Builds the given mail.
	 */
	OutgoingMail compose(Request request) throws MessagingException {
		return request.kind() == MailKind.NEW ? compose(request, null)
			: _connection.inFolder(request.original().folder(), false,
				folder -> compose(request, MailboxConnection.mail(folder, request.original())));
	}

	private OutgoingMail compose(Request request, MimeMessage original) throws MessagingException {
		InternetAddress from = sender();
		List<InternetAddress> to = new ArrayList<>();
		List<InternetAddress> cc = new ArrayList<>();
		if (request.kind() == MailKind.REPLY || request.kind() == MailKind.REPLY_ALL) {
			addReplyRecipients(original, from, request.kind() == MailKind.REPLY_ALL, to, cc);
		}
		request.to().forEach(address -> MailAddresses.addNew(to, address));
		request.cc().stream().filter(address -> isNew(address, to)).forEach(address -> MailAddresses.addNew(cc, address));
		List<InternetAddress> bcc = new ArrayList<>();
		request.bcc().forEach(address -> MailAddresses.addNew(bcc, address));

		String text = request.text();
		List<OutgoingMail.File> files = new ArrayList<>();
		List<DataSource> attachments = new ArrayList<>();
		UniqueNames names = new UniqueNames();
		long total = 0;
		for (File file : request.files()) {
			BinaryData data = file.data();
			total = checkSize(total, data.getSize());
			add(attachments, files, names.unique(data.getName()), data.getContentType(), bytes(data), file.fileId());
		}
		if (request.kind() == MailKind.FORWARD) {
			MailContent content = MailContent.read(original, MAX_TEXT, MailContent.Preference.PLAIN);
			if (content.isTruncated()) {
				throw new MailFailure("This mail is too large to forward it completely.");
			}
			text = text + "\n\n" + forwarded(original) + "\n\n" + content.text();
			for (MailContent.Attachment attachment : content.attachments()) {
				byte[] data = read(attachment, MAX_BYTES);
				total = checkSize(total, data.length);
				add(attachments, files, names.unique(attachment.name()), attachment.contentType(), data, null);
			}
		}

		String subject = request.subject() != null ? request.subject() : derivedSubject(request.kind(), original);
		OutgoingMessage mail = new OutgoingMessage(from);
		new MailMessage(from, to, cc, bcc, List.of(), subject, new Date(), text, MailHelper.CONTENT_TYPE_TEXT_UTF8,
			attachments).writeTo(mail);
		if (request.kind() == MailKind.REPLY || request.kind() == MailKind.REPLY_ALL) {
			setConversation(mail, original);
		}
		mail.saveChanges();
		return new OutgoingMail(_mailbox, from, to, cc, bcc, subject, text, files, mail, null,
			original == null || request.kind() == MailKind.FORWARD ? null : request.original());
	}

	/**
	 * The given draft, ready to be sent.
	 */
	OutgoingMail draft(MailId id) throws MessagingException {
		String drafts = _connection.find(MailboxConnection.Role.DRAFTS) == null ? null
			: _connection.find(MailboxConnection.Role.DRAFTS).getFullName();
		if (!id.folder().equals(drafts)) {
			// Otherwise the agent could send a mail of somebody else in the name of the user.
			throw new MailFailure("Only a mail in the folder of drafts can be sent as a draft"
				+ (drafts == null ? "." : " (\"" + drafts + "\")."));
		}
		return _connection.inFolder(id.folder(), false, folder -> draft(id, MailboxConnection.mail(folder, id)));
	}

	private OutgoingMail draft(MailId id, MimeMessage draft) throws MessagingException {
		if (draft.getSize() > 2L * MAX_BYTES) {
			throw tooLarge();
		}
		List<InternetAddress> to = draftRecipients(draft, RecipientType.TO);
		List<InternetAddress> cc = draftRecipients(draft, RecipientType.CC);
		List<InternetAddress> bcc = draftRecipients(draft, RecipientType.BCC);
		List<InternetAddress> written = MailAddresses.usable(MailHeaders.from(draft));
		InternetAddress from = written.size() == 1 && !MailAddresses.same(written.get(0), sender()) ? written.get(0) : sender();
		String subject = MailHeaders.subject(draft);

		OutgoingMessage mail = new OutgoingMessage(from, draft);
		List<String> removed = new ArrayList<>();
		for (Enumeration<Header> headers = mail.getAllHeaders(); headers.hasMoreElements();) {
			String name = headers.nextElement().getName();
			String key = name.toLowerCase(Locale.ROOT);
			if (!DRAFT_HEADERS.contains(key) && !key.startsWith(CONTENT_HEADERS)) {
				removed.add(name);
			}
		}
		for (String name : removed) {
			mail.removeHeader(name);
		}
		mail.setFrom(from);
		mail.setRecipients(RecipientType.TO, to.toArray(Address[]::new));
		mail.setRecipients(RecipientType.CC, cc.toArray(Address[]::new));
		mail.setRecipients(RecipientType.BCC, bcc.toArray(Address[]::new));
		mail.setSubject(subject, StandardCharsets.UTF_8.name());
		mail.setSentDate(new Date());
		mail.saveChanges();

		MailContent content = MailContent.read(mail, MAX_TEXT, MailContent.Preference.COMPLETE_HTML);
		if (content.isTruncated()) {
			throw new MailFailure("This draft is too large to show it to the user completely. The user can send it with "
				+ "the own mail program.");
		}
		List<OutgoingMail.File> files = new ArrayList<>();
		long total = 0;
		for (MailContent.Attachment attachment : content.attachments()) {
			int size = read(attachment, MAX_BYTES).length;
			total = checkSize(total, size);
			files.add(new OutgoingMail.File(attachment.name(), size, attachment.contentType(), null));
		}
		return new OutgoingMail(_mailbox, from, to, cc, bcc, subject, content.text(), files, mail, id, null);
	}

	private static List<InternetAddress> draftRecipients(MimeMessage draft, RecipientType type) {
		Address[] written = MailHeaders.recipients(draft, type);
		List<InternetAddress> result = MailAddresses.usable(written);
		if (result.size() != (written == null ? 0 : written.length)) {
			throw new MailFailure("The draft has a recipient that is no mail address: "
				+ MailHeaders.text(written) + ". Write the mail anew.");
		}
		return result;
	}

	/** The user as sender. The mailbox of a team is the sender itself. */
	private InternetAddress sender() {
		String address = _mailbox.provider().mailAddress(_mailbox.account());
		if (address == null) {
			throw new MailFailure("The address of this mailbox is not known, so it cannot send mails. The administrator "
				+ "sets the domain of the provider (mail-domain).");
		}
		InternetAddress result = MailAddresses.parse(address);
		if (_connection.isOwn()) {
			try {
				result.setPersonal(MailHeaders.oneLine(_person.getFullName()), StandardCharsets.UTF_8.name());
			} catch (UnsupportedEncodingException ex) {
				throw new AssertionError("UTF-8 is always supported.", ex);
			}
		}
		return result;
	}

	private static void addReplyRecipients(MimeMessage original, InternetAddress self, boolean all,
			List<InternetAddress> to, List<InternetAddress> cc) {
		List<InternetAddress> senders = MailAddresses.usable(MailHeaders.from(original));
		List<InternetAddress> originalTo = MailAddresses.usable(MailHeaders.recipients(original, RecipientType.TO));
		boolean own = senders.stream().anyMatch(sender -> MailAddresses.same(sender, self));
		// An answer to an own mail goes to those who got it.
		List<InternetAddress> receivers = own ? originalTo : MailAddresses.usable(MailHeaders.replyTo(original));
		receivers.forEach(address -> MailAddresses.addNew(to, address));
		if (to.isEmpty()) {
			throw new MailFailure("The mail names no address to answer to.");
		}
		if (all) {
			List<InternetAddress> others = new ArrayList<>(originalTo);
			others.addAll(MailAddresses.usable(MailHeaders.recipients(original, RecipientType.CC)));
			others.stream().filter(address -> !MailAddresses.same(address, self) && isNew(address, to))
				.forEach(address -> MailAddresses.addNew(cc, address));
		}
	}

	private static boolean isNew(InternetAddress address, List<InternetAddress> existing) {
		return existing.stream().noneMatch(other -> MailAddresses.same(other, address));
	}

	private static String derivedSubject(MailKind kind, MimeMessage original) {
		String subject = MailHeaders.subject(original);
		if (kind == MailKind.FORWARD) {
			return FORWARD_PREFIX.matcher(subject).matches() ? subject : "Fwd: " + subject;
		}
		return REPLY_PREFIX.matcher(subject).matches() ? subject : "Re: " + subject;
	}

	private String forwarded(MimeMessage original) {
		Date date = MailHeaders.date(original);
		return "---------- " + text(I18NConstants.FORWARDED_MESSAGE) + " ----------\n"
			+ text(I18NConstants.PREVIEW_FROM) + ": " + MailHeaders.text(MailHeaders.from(original)) + "\n"
			+ text(I18NConstants.FORWARDED_DATE) + ": " + (date == null ? "" : _dateFormat.apply(date)) + "\n"
			+ text(I18NConstants.PREVIEW_SUBJECT) + ": " + MailHeaders.subject(original) + "\n"
			+ text(I18NConstants.PREVIEW_TO) + ": " + MailHeaders.text(MailHeaders.recipients(original, RecipientType.TO));
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	private static void setConversation(MimeMessage mail, MimeMessage original) throws MessagingException {
		List<String> answered = MailHeaders.identifiers(original, MailHeaders.MESSAGE_ID);
		if (answered.isEmpty()) {
			return;
		}
		mail.setHeader(MailHeaders.IN_REPLY_TO, answered.get(0));
		List<String> all = new ArrayList<>(MailHeaders.conversation(original));
		while (all.size() > MAX_REFERENCES) {
			// The first one identifies the conversation.
			all.remove(1);
		}
		mail.setHeader(MailHeaders.REFERENCES, String.join("\r\n ", all));
	}

	private static void add(List<DataSource> attachments, List<OutgoingMail.File> files, String name, String contentType,
			byte[] data, String fileId) {
		String type = contentType == null ? BinaryData.CONTENT_TYPE_OCTET_STREAM : contentType;
		ByteArrayDataSource source = new ByteArrayDataSource(data, type);
		source.setName(name);
		attachments.add(source);
		files.add(new OutgoingMail.File(name, data.length, type, fileId));
	}

	private static byte[] bytes(BinaryData data) {
		try (var in = data.getStream()) {
			return in.readAllBytes();
		} catch (IOException ex) {
			throw new MailFailure("The file \"" + data.getName() + "\" cannot be read.");
		}
	}

	/** Reads an attachment that may have the given size at most. */
	static byte[] read(MailContent.Attachment attachment, int limit) throws MessagingException {
		byte[] result;
		try {
			result = attachment.size() > limit + limit / 10 ? null : attachment.read(limit);
		} catch (IOException ex) {
			throw new MessagingException("An attachment cannot be read.", ex);
		}
		if (result == null || result.length > limit) {
			throw tooLarge();
		}
		return result;
	}

	private static long checkSize(long total, long added) {
		if (total + added > MAX_BYTES) {
			throw tooLarge();
		}
		return total + added;
	}

	private static MailFailure tooLarge() {
		return new MailFailure("The attachments are too large: at most " + MAX_BYTES / (1024 * 1024)
			+ " MB can be read or sent.");
	}

	/** A mail whose identifier does not tell the name of this machine. */
	private static final class OutgoingMessage extends MimeMessage {

		private final String _domain;

		OutgoingMessage(InternetAddress from) {
			super(newSession());
			_domain = domain(from);
		}

		OutgoingMessage(InternetAddress from, MimeMessage content) throws MessagingException {
			super(content);
			_domain = domain(from);
		}

		private static Session newSession() {
			return Session.getInstance(new Properties());
		}

		private static String domain(InternetAddress address) {
			return address.getAddress().substring(address.getAddress().lastIndexOf('@') + 1);
		}

		@Override
		protected void updateMessageID() throws MessagingException {
			if (getHeader(MailHeaders.MESSAGE_ID) == null) {
				setHeader(MailHeaders.MESSAGE_ID, "<" + UUID.randomUUID() + "@" + _domain + ">");
			}
		}

	}

}
