/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.eclipse.angus.mail.iap.ProtocolException;
import org.eclipse.angus.mail.imap.IMAPStore;
import org.eclipse.angus.mail.imap.protocol.IMAPProtocol;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPTransport;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Folder;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.Session;
import jakarta.mail.URLName;
import jakarta.mail.internet.MimeMessage;

import com.top_logic.basic.Logger;
import com.top_logic.service.signin.SignInCredentials;
import com.top_logic.service.signin.SignInMethod;

/**
 * Signs in at the servers of a {@link MailProvider} with the credentials of a person.
 *
 * <p>
 * The credentials go to the mail library only. It writes no trace of a sign-in, and what it reports
 * about a failure passes {@link #describe(MessagingException)} before it is logged.
 * </p>
 */
final class MailLogin {

	private static final int FETCH_BYTES = 1024 * 1024;

	private static final String PLAIN = "PLAIN";

	private static final String XOAUTH2 = "XOAUTH2";

	/** Response codes of IMAP (RFC 5530) for a refusal that has nothing to do with the credentials. */
	private static final Pattern IMAP_TEMPORARY =
		Pattern.compile("\\[(UNAVAILABLE|INUSE|LIMIT|SERVERBUG|CONTACTADMIN)\\b", Pattern.CASE_INSENSITIVE);

	/** The status at the start of an answer of an SMTP server. */
	private static final Pattern SMTP_STATUS = Pattern.compile("^\\s*([245]\\d\\d)(?:[ -]+(\\d\\.\\d{1,3}\\.\\d{1,3})\\b)?");

	/** What a message of a failure is cut at. */
	private static final int MAX_DESCRIPTION = 300;

	private final MailProvider _provider;

	private final String _account;

	private final SignInCredentials _credentials;

	private final int _timeoutSeconds;

	/**
	 * Creates a {@link MailLogin}.
	 *
	 * @param account
	 *        The mailbox. The person signs in with {@link SignInCredentials#user()}.
	 */
	MailLogin(MailProvider provider, String account, SignInCredentials credentials, int timeoutSeconds) {
		_provider = provider;
		_account = account;
		_credentials = credentials;
		_timeoutSeconds = timeoutSeconds;
	}

	private boolean usesPassword() {
		return _provider.effectiveSignIn().getMethod() == SignInMethod.PASSWORD;
	}

	/** Whether the mailbox is another one than that of the account the person signs in with. */
	boolean isShared() {
		return !_account.equals(_credentials.user());
	}

	/**
	 * Opens the mailbox.
	 *
	 * <p>
	 * A mailbox shared with others is named as the account in a sign-in with a token (XOAUTH2), and as
	 * the identity to act as in a sign-in with a password (RFC 4616).
	 * </p>
	 *
	 * @throws AuthenticationFailedException
	 *         If the server refused the sign-in, see
	 *         {@link #isRejection(AuthenticationFailedException)}.
	 */
	IMAPStore openStore() throws MessagingException {
		MailServer server = _provider.imap();
		Properties properties = properties(server);
		// Reading leaves the state of a mail as it is.
		properties.setProperty("mail.imap.peek", "true");
		// Parts of a mail come in pieces of this size, each by a request of its own.
		properties.setProperty("mail.imap.fetchsize", Integer.toString(FETCH_BYTES));
		// Without it, the library would load all mails to search in them itself.
		properties.setProperty("mail.imap.throwsearchexception", "true");
		String mechanism = null;
		if (!usesPassword()) {
			mechanism = XOAUTH2;
		} else if (isShared()) {
			mechanism = PLAIN;
			properties.setProperty("mail.imap.sasl.authorizationid", _account);
		}
		if (mechanism != null) {
			properties.setProperty("mail.imap.auth.mechanisms", mechanism);
		}
		IMAPStore store =
			new MechanismStore(session(properties), server.security() == MailSecurity.TLS, mechanism);
		store.connect(server.host(), server.port(), usesPassword() ? _credentials.user() : _account,
			_credentials.secret());
		return store;
	}

	/** Tests whether the mailbox can be opened. */
	void checkMailbox() throws MessagingException {
		try (IMAPStore store = openStore()) {
			Folder inbox = store.getFolder(MailboxConnection.INBOX);
			try {
				inbox.open(Folder.READ_ONLY);
			} catch (MessagingException ex) {
				if (store.isConnected()) {
					// Some servers accept the sign-in and refuse the mailbox.
					throw new AuthenticationFailedException("The mailbox cannot be opened.");
				}
				throw ex;
			}
			inbox.close(false);
		}
	}

	/** Tests whether the person can send mails. */
	void checkSending() throws MessagingException {
		openTransport().close();
	}

	/**
	 * Sends the given mail to exactly the given recipients.
	 *
	 * @throws MessagingException
	 *         If the sign-in at the server failed.
	 * @throws MailFailure
	 *         If the server did not take the mail, or did not say that it did.
	 */
	void send(MimeMessage mail, Address[] recipients) throws MessagingException {
		SMTPTransport transport = openTransport();
		try {
			transport.sendMessage(mail, recipients);
		} catch (MessagingException ex) {
			Logger.warn("Mail provider '" + _provider.name() + "' did not take a mail: " + describe(ex), MailLogin.class);
			if (ex instanceof SendFailedException refused && !isConnectionLost(refused)) {
				throw new MailFailure("Nothing was sent: the mail server refused the mail (" + statusCode(ex) + ")."
					+ refusedRecipients(refused));
			}
			throw new MailFailure("The mail server did not confirm that it took the mail, so it may have been sent or "
				+ "not. Look into the folder of sent mails, tell the user, and do not send it again unless the user "
				+ "says so.");
		} finally {
			try {
				transport.close();
			} catch (MessagingException ex) {
				// The server has taken the mail, or the failure is on its way.
			}
		}
	}

	/** Whether the server gave no answer in place of a refusal. */
	private static boolean isConnectionLost(SendFailedException ex) {
		return ex instanceof SMTPSendFailedException answer && answer.getReturnCode() <= 0;
	}

	private static String refusedRecipients(SendFailedException ex) {
		Address[] invalid = ex.getInvalidAddresses();
		return invalid == null || invalid.length == 0 ? ""
			: " It does not accept these recipients: "
				+ Arrays.stream(invalid).map(Address::toString).collect(Collectors.joining(", ")) + ".";
	}

	private SMTPTransport openTransport() throws MessagingException {
		MailServer server = _provider.smtp();
		Properties properties = properties(server);
		properties.setProperty("mail.smtp.auth", "true");
		// The mail goes to all recipients or to none.
		properties.setProperty("mail.smtp.sendpartial", "false");
		// Not the name of this machine.
		properties.setProperty("mail.smtp.localhost", "localhost");
		if (!usesPassword()) {
			properties.setProperty("mail.smtp.auth.mechanisms", XOAUTH2);
		} else {
			properties.setProperty("mail.smtp.auth.mechanisms", "PLAIN LOGIN");
		}
		SMTPTransport transport = new SMTPTransport(session(properties),
			new URLName(server.protocol(), server.host(), server.port(), null, null, null));
		transport.connect(server.host(), server.port(), usesPassword() ? _credentials.user() : _account,
			_credentials.secret());
		return transport;
	}

	private Properties properties(MailServer server) {
		String prefix = "mail." + server.protocol() + ".";
		String millis = Integer.toString(_timeoutSeconds * 1000);
		Properties result = new Properties();
		result.setProperty(prefix + "connectiontimeout", millis);
		result.setProperty(prefix + "timeout", millis);
		result.setProperty(prefix + "writetimeout", millis);
		result.setProperty(prefix + "ssl.checkserveridentity", "true");
		result.setProperty(prefix + "ssl.enable", Boolean.toString(server.security() == MailSecurity.TLS));
		boolean startTls = server.security() == MailSecurity.STARTTLS;
		result.setProperty(prefix + "starttls.enable", Boolean.toString(startTls));
		result.setProperty(prefix + "starttls.required", Boolean.toString(startTls));
		result.setProperty("mail.debug", "false");
		result.setProperty("mail.debug.auth", "false");
		return result;
	}

	private static Session session(Properties properties) {
		return Session.getInstance(properties);
	}

	/**
	 * Whether the server refused the credentials. Otherwise it cannot check them now.
	 */
	static boolean isRejection(AuthenticationFailedException ex) {
		String message = message(ex);
		Matcher status = SMTP_STATUS.matcher(message);
		return !IMAP_TEMPORARY.matcher(message).find() && !(status.find() && status.group(1).startsWith("4"));
	}

	/**
	 * The status codes in the answer of an SMTP server, e.g. <code>535 5.7.139</code>.
	 */
	static String statusCode(MessagingException ex) {
		Matcher status = SMTP_STATUS.matcher(message(ex));
		if (!status.find()) {
			return "no status code";
		}
		return status.group(2) == null ? status.group(1) : status.group(1) + " " + status.group(2);
	}

	/**
	 * What went wrong, for the log: without the credentials, whatever the server answered, and on one
	 * line.
	 */
	String describe(MessagingException ex) {
		String message = message(ex);
		String secret = _credentials.secret();
		for (String hidden : new String[] { base64(secret), base64("\0" + _credentials.user() + "\0" + secret),
			base64(_account + "\0" + _credentials.user() + "\0" + secret),
			base64("user=" + _account + "\1auth=Bearer " + secret + "\1\1"), secret }) {
			message = message.replace(hidden, "***");
		}
		message = message.replaceAll("\\p{Cntrl}+", " ").strip();
		return ex.getClass().getSimpleName() + ": "
			+ (message.length() > MAX_DESCRIPTION ? message.substring(0, MAX_DESCRIPTION) + "..." : message);
	}

	private static String base64(String text) {
		return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
	}

	private static String message(MessagingException ex) {
		return ex.getMessage() == null ? "" : ex.getMessage();
	}

	/**
	 * A store that signs in with one given mechanism or not at all.
	 *
	 * <p>
	 * The library falls back to another way to sign in when the server does not offer the mechanism. This
	 * would open the own mailbox of the person in place of the shared one.
	 * </p>
	 */
	private static final class MechanismStore extends IMAPStore {

		private final String _mechanism;

		MechanismStore(Session session, boolean ssl, String mechanism) {
			super(session, new URLName(MailServer.IMAP, null, -1, null, null, null), MailServer.IMAP, ssl);
			_mechanism = mechanism;
		}

		@Override
		protected void preLogin(IMAPProtocol protocol) throws ProtocolException {
			super.preLogin(protocol);
			if (_mechanism != null && !protocol.hasCapability("AUTH=" + _mechanism)) {
				throw new ProtocolException("The server does not offer the sign-in with " + _mechanism + ".");
			}
		}

	}

}
