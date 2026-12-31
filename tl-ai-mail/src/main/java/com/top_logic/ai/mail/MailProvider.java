/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.PersonalConnectionPool;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.SignIn;
import com.top_logic.service.signin.SignInCheck;
import com.top_logic.service.signin.SignInCredentials;

/**
 * A mail provider at which persons sign in with their mailboxes: an IMAP server to read and an SMTP
 * server to send.
 *
 * <p>
 * A person may sign in with several mailboxes, and use a mailbox shared with others with the own
 * account. Whether the person may use it, the mail server decides.
 * </p>
 */
final class MailProvider implements PersonalService {

	/**
	 * Configuration options for {@link MailProvider}.
	 */
	@DisplayOrder({ Config.NAME_ATTRIBUTE, Config.IMAP, Config.SMTP, Config.SIGN_IN, Config.MAIL_DOMAIN,
		Config.STORES_SENT_MAILS, Config.TIMEOUT_SECONDS })
	@Label("Mail provider")
	public interface Config extends NamedConfigMandatory {

		/** Configuration property name for {@link #getImap()}. */
		String IMAP = "imap";

		/** Configuration property name for {@link #getSmtp()}. */
		String SMTP = "smtp";

		/** Configuration property name for {@link #getSignIn()}. */
		String SIGN_IN = "sign-in";

		/** Configuration property name for {@link #getMailDomain()}. */
		String MAIL_DOMAIN = "mail-domain";

		/** Configuration property name for {@link #getStoresSentMails()}. */
		String STORES_SENT_MAILS = "stores-sent-mails";

		/** Configuration property name for {@link #getTimeoutSeconds()}. */
		String TIMEOUT_SECONDS = "timeout-seconds";

		/**
		 * The server to read the mailboxes (IMAP). Without its host, the provider is switched off.
		 */
		@Name(IMAP)
		@Mandatory
		MailServerConfig getImap();

		/**
		 * The server to send mails (SMTP).
		 */
		@Name(SMTP)
		@Mandatory
		MailServerConfig getSmtp();

		/**
		 * How a person signs in, with the address and the password of the mailbox or on a page of the
		 * provider.
		 */
		@Name(SIGN_IN)
		@Mandatory
		PolymorphicConfiguration<? extends SignIn<?>> getSignIn();

		/**
		 * The part after the @ of the addresses, for a mail server at which persons sign in with a name
		 * instead of their address.
		 *
		 * <p>
		 * Mails are sent from the name with this domain.
		 * </p>
		 */
		@Name(MAIL_DOMAIN)
		@Nullable
		String getMailDomain();

		/**
		 * Whether the mail server itself puts each sent mail into the folder of sent mails.
		 *
		 * <p>
		 * Otherwise, the application does. A wrong setting shows as sent mails that are missing in this
		 * folder, or are in it twice.
		 * </p>
		 */
		@Name(STORES_SENT_MAILS)
		boolean getStoresSentMails();

		/**
		 * How long the application waits for each answer of the mail server, in seconds.
		 */
		@Name(TIMEOUT_SECONDS)
		@IntDefault(30)
		@Constraint(Positive.class)
		int getTimeoutSeconds();

	}

	/** The longest time the test of new credentials takes. */
	private static final int CHECK_SECONDS = 20;

	private final Config _config;

	private final SignIn<?> _signIn;

	private final MailServer _imap;

	private final MailServer _smtp;

	private final PersonalConnectionPool<MailboxConnection> _connections;

	/**
	 * Creates a {@link MailProvider}.
	 */
	MailProvider(InstantiationContext context, Config config, PersonalConnectionPool<MailboxConnection> connections) {
		_config = config;
		_signIn = context.getInstance(config.getSignIn());
		_imap = MailServer.of(MailServer.IMAP, config.getImap());
		_smtp = MailServer.of(MailServer.SMTP, config.getSmtp());
		_connections = connections;
	}

	/**
	 * Whether the provider can be used. A provider that is switched off, because its variables are not
	 * set, is not. The reason is logged.
	 */
	boolean isSetUp() {
		if (_imap == null) {
			Logger.info("Mail provider '" + name() + "' is left out, because it has no IMAP host.", MailProvider.class);
			return false;
		}
		if (_signIn == null) {
			return false;
		}
		if (!_signIn.isSetUp()) {
			Logger.info("Mail provider '" + name() + "' is left out, because its sign-in is not set up.",
				MailProvider.class);
			return false;
		}
		if (_smtp == null) {
			Logger.error("Mail provider '" + name() + "' is left out: it has an IMAP host, but no SMTP host.",
				MailProvider.class);
			return false;
		}
		return true;
	}

	@Override
	public String name() {
		return _config.getName();
	}

	@Override
	public SignIn<?> signIn() {
		return _signIn;
	}

	@Override
	public ResKey kind() {
		return I18NConstants.SERVICE_KIND;
	}

	/** Both servers: credentials go neither to another one nor over a connection secured differently. */
	@Override
	public String address() {
		return _imap.address() + " " + _smtp.address();
	}

	@Override
	public boolean multipleAccounts() {
		return true;
	}

	@Override
	public boolean sharedAccounts() {
		return true;
	}

	/** The server to read mailboxes. */
	MailServer imap() {
		return _imap;
	}

	/** The server to send mails. */
	MailServer smtp() {
		return _smtp;
	}

	/** See {@link Config#getStoresSentMails()}. */
	boolean storesSentMails() {
		return _config.getStoresSentMails();
	}

	/**
	 * The address of the given account.
	 *
	 * @return <code>null</code> if the account is a name and {@link Config#getMailDomain()} is not set.
	 */
	String mailAddress(String account) {
		if (account.indexOf('@') >= 0) {
			return account;
		}
		String domain = _config.getMailDomain();
		return domain == null ? null : account + "@" + domain;
	}

	/**
	 * Uses the given mailbox of the given person.
	 *
	 * @throws com.top_logic.service.signin.SignInRequiredException
	 *         If the person has no usable sign-in there.
	 */
	<T> T use(Person person, String account, Function<MailboxConnection, T> action) {
		return _connections.use(person, this, account, () -> new MailboxConnection(this, person, account), action);
	}

	/** How the application signs in with the given credentials. */
	MailLogin login(String account, SignInCredentials credentials) {
		return login(account, credentials, _config.getTimeoutSeconds());
	}

	private MailLogin login(String account, SignInCredentials credentials, int timeoutSeconds) {
		return new MailLogin(this, account, credentials, timeoutSeconds);
	}

	/**
	 * Signs in at both servers and opens the inbox.
	 */
	@Override
	public SignInCheck check(Person person, String account, SignInCredentials credentials) {
		MailLogin login = login(account, credentials, Math.min(CHECK_SECONDS / 2, _config.getTimeoutSeconds()));
		FutureTask<SignInCheck> check = new FutureTask<>(() -> check(login));
		Thread thread = new Thread(check, "mail-sign-in-check");
		thread.setDaemon(true);
		thread.start();
		try {
			return check.get(CHECK_SECONDS, TimeUnit.SECONDS);
		} catch (TimeoutException ex) {
			Logger.warn("Mail provider '" + name() + "' did not answer the check of a sign-in within " + CHECK_SECONDS
				+ " seconds.", MailProvider.class);
			return SignInCheck.FAILED;
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new CancellationException("The check of a sign-in at '" + name() + "' was interrupted.");
		} catch (ExecutionException ex) {
			// The kind only: the failure may hold the credentials.
			Logger.error("The check of a sign-in at mail provider '" + name() + "' failed: "
				+ ex.getCause().getClass().getName(), MailProvider.class);
			return SignInCheck.FAILED;
		}
	}

	private SignInCheck check(MailLogin login) {
		String step = MailServer.IMAP;
		try {
			login.checkMailbox();
			step = MailServer.SMTP;
			login.checkSending();
			return SignInCheck.ACCEPTED;
		} catch (AuthenticationFailedException ex) {
			boolean rejected = MailLogin.isRejection(ex);
			Logger.info("Mail provider '" + name() + "' refused a sign-in at its server for " + step + " ("
				+ MailLogin.statusCode(ex) + ").", MailProvider.class);
			return rejected ? SignInCheck.REJECTED : SignInCheck.FAILED;
		} catch (MessagingException ex) {
			Logger.warn("Mail provider '" + name() + "' could not check a sign-in at its server for " + step + ": "
				+ login.describe(ex), MailProvider.class);
			return SignInCheck.FAILED;
		}
	}

	@Override
	public void disconnect(Person person, String account) {
		_connections.close(person, name(), account);
	}

	/**
	 * Waits for the renewal of a sign-in until the run of the calling thread is stopped.
	 */
	@Override
	public <T> T await(Future<T> result, long timeout, TimeUnit unit)
			throws InterruptedException, ExecutionException, TimeoutException {
		return RunCancellationBinding.await(result, timeout, unit);
	}

}
