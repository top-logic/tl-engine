/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.locks.ReentrantLock;

import org.eclipse.angus.mail.imap.AppendUID;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.eclipse.angus.mail.imap.IMAPStore;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.FetchProfile;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.UIDFolder;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.search.SearchException;
import jakarta.mail.search.SearchTerm;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.PersonalConnectionPool;
import com.top_logic.service.signin.SignInCredentials;
import com.top_logic.service.signin.SignInRequiredException;

/**
 * The open mailbox of a person.
 *
 * <p>
 * It serves one call at a time. A folder is open only during a call, and read only unless the call
 * changes something in it.
 * </p>
 */
final class MailboxConnection implements PersonalConnectionPool.Connection {

	/** The name of the folder of incoming mails, the same at every server (RFC 3501). */
	static final String INBOX = "INBOX";

	/** The longest list of folders. */
	private static final int MAX_FOLDERS = 500;

	/** What a folder is for, as the server says (RFC 6154), or as its name says at others. */
	enum Role {
		SENT("\\Sent", "Sent", "sent items", "sent messages", "sent mail", "gesendet", "gesendete elemente",
				"gesendete objekte", "gesendete nachrichten"),

		DRAFTS("\\Drafts", "Drafts", "draft", "entwürfe", "entwurf"),

		TRASH("\\Trash", "Trash", "deleted items", "deleted messages", "papierkorb", "gelöschte elemente",
				"gelöschte objekte");

		private final String _attribute;

		private final String _name;

		private final Set<String> _names;

		private Role(String attribute, String name, String... otherNames) {
			_attribute = attribute;
			_name = name;
			_names = Set.of(otherNames);
		}

		boolean isNameOf(Folder folder) {
			String name = folder.getName();
			return _name.equalsIgnoreCase(name) || _names.contains(name.toLowerCase(Locale.ROOT));
		}

	}

	/** A use of an open mailbox. */
	@FunctionalInterface
	interface MailOperation<T> {

		/** Runs the operation. */
		T run() throws MessagingException;

	}

	/** A use of an open folder. */
	@FunctionalInterface
	interface FolderOperation<T> {

		/** Runs the operation. */
		T run(IMAPFolder folder) throws MessagingException;

	}

	private final MailProvider _provider;

	private final Person _person;

	private final String _account;

	private final ReentrantLock _lock = new ReentrantLock(true);

	/** The credentials that opened {@link #_store}. */
	private volatile MailLogin _login;

	private volatile IMAPStore _store;

	/**
	 * Creates a {@link MailboxConnection}, not yet open.
	 */
	MailboxConnection(MailProvider provider, Person person, String account) {
		_provider = provider;
		_person = person;
		_account = account;
	}

	@Override
	public void connect() {
		withCredentials(login -> {
			_store = login.openStore();
			_login = login;
			return null;
		});
	}

	/** A use of credentials of the person. */
	@FunctionalInterface
	private interface LoginOperation<T> {

		/** Runs the operation. */
		T run(MailLogin login) throws MessagingException;

	}

	/**
	 * Signs in with the stored credentials. When the server refuses them, once more with renewed ones, if
	 * the sign-in can renew them.
	 *
	 * @throws SignInRequiredException
	 *         If the server refuses all of them.
	 */
	private <T> T withCredentials(LoginOperation<T> operation) {
		String rejected = null;
		while (true) {
			SignInCredentials credentials =
				_provider.effectiveSignIn().usable(_person, _provider, _account, rejected);
			MailLogin login = _provider.login(_account, credentials);
			try {
				return operation.run(login);
			} catch (AuthenticationFailedException ex) {
				if (!MailLogin.isRejection(ex)) {
					throw failure(login, ex);
				}
				if (rejected != null) {
					throw new SignInRequiredException(_provider.name(), _account, true);
				}
				rejected = credentials.secret();
			} catch (MessagingException ex) {
				throw failure(login, ex);
			}
		}
	}

	@Override
	public boolean isConnected() {
		IMAPStore store = _store;
		// Asks the server, unless another call is using the connection right now.
		return store != null && (_lock.isLocked() || store.isConnected());
	}

	@Override
	public void close() {
		IMAPStore store = _store;
		_store = null;
		_login = null;
		if (store != null) {
			try {
				store.close();
			} catch (MessagingException ex) {
				// The connection is gone, which is what the caller wants.
			}
		}
	}

	/** Whether the person signs in with the mailbox itself, and not with the own account at that of others. */
	boolean isOwn() {
		MailLogin login = _login;
		return login == null || !login.isShared();
	}

	/**
	 * Runs the given operation while no other call uses the mailbox.
	 *
	 * @throws MailFailure
	 *         If it failed.
	 */
	<T> T run(MailOperation<T> operation) {
		try {
			RunCancellationBinding.whileBlocked(() -> {
				_lock.lockInterruptibly();
				return null;
			});
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new CancellationException("The wait for a mailbox was interrupted.");
		}
		try {
			return operation.run();
		} catch (AuthenticationFailedException ex) {
			// The library opens a further connection with the credentials from before, which are no longer
			// valid. The next call takes a new one.
			close();
			throw new MailFailure("The connection to the mailbox was lost. Repeat the call.");
		} catch (SearchException ex) {
			throw new MailFailure("The mail server cannot search for this. Use fewer or simpler conditions.");
		} catch (MessagingException ex) {
			throw failure(_login, ex);
		} finally {
			_lock.unlock();
		}
	}

	private MailFailure failure(MailLogin login, MessagingException ex) {
		Logger.warn("A request to mail provider '" + _provider.name() + "' failed: "
			+ (login == null ? ex.getClass().getSimpleName() : login.describe(ex)), MailboxConnection.class);
		return new MailFailure("The mail server did not carry this out or cannot be reached. The log of the "
			+ "application has the reason. Tell the user if it happens again.");
	}

	/**
	 * Runs the given operation in the folder of the given name.
	 *
	 * @param write
	 *        Whether the operation changes the folder.
	 */
	<T> T inFolder(String name, boolean write, FolderOperation<T> operation) throws MessagingException {
		return inFolder(folder(name), write, operation);
	}

	private static <T> T inFolder(IMAPFolder folder, boolean write, FolderOperation<T> operation)
			throws MessagingException {
		folder.open(write ? Folder.READ_WRITE : Folder.READ_ONLY);
		try {
			return operation.run(folder);
		} finally {
			if (folder.isOpen()) {
				// Without removing mails that somebody else marked as deleted.
				folder.close(false);
			}
		}
	}

	/** The folder of the given name, which exists and holds mails. */
	IMAPFolder folder(String name) throws MessagingException {
		if (name.chars().anyMatch(Character::isISOControl)) {
			throw noFolder(name);
		}
		IMAPFolder folder = (IMAPFolder) store().getFolder(name);
		if (!folder.exists() || (folder.getType() & Folder.HOLDS_MESSAGES) == 0) {
			throw noFolder(name);
		}
		return folder;
	}

	private static MailFailure noFolder(String name) {
		return new MailFailure("There is no folder \"" + name.replaceAll("\\p{Cntrl}", " ")
			+ "\" for mails in this mailbox. Use listFolders and copy the name unchanged.");
	}

	/** The folders that hold mails. */
	List<IMAPFolder> folders() throws MessagingException {
		List<IMAPFolder> result = new ArrayList<>();
		for (Folder folder : store().getDefaultFolder().list("*")) {
			if (result.size() < MAX_FOLDERS && (folder.getType() & Folder.HOLDS_MESSAGES) != 0) {
				result.add((IMAPFolder) folder);
			}
		}
		return result;
	}

	/** Which of the {@link Role}s the given folder has, <code>null</code> for none. */
	static Role role(IMAPFolder folder, List<IMAPFolder> all) throws MessagingException {
		for (Role role : Role.values()) {
			if (folder.equals(find(role, all))) {
				return role;
			}
		}
		return null;
	}

	/** The folder with the given role, <code>null</code> if there is none. */
	IMAPFolder find(Role role) throws MessagingException {
		return find(role, folders());
	}

	private static IMAPFolder find(Role role, List<IMAPFolder> all) throws MessagingException {
		for (IMAPFolder folder : all) {
			if (Arrays.stream(folder.getAttributes()).anyMatch(role._attribute::equalsIgnoreCase)) {
				return folder;
			}
		}
		return all.stream().filter(role::isNameOf).min(Comparator.comparingInt(folder -> folder.getFullName().length()))
			.orElse(null);
	}

	/** The folder with the given role, which is created if the mailbox has none. */
	private IMAPFolder findOrCreate(Role role) throws MessagingException {
		IMAPFolder result = find(role);
		if (result != null) {
			return result;
		}
		Folder[] roots = store().getPersonalNamespaces();
		Folder root = roots.length == 0 ? store().getDefaultFolder() : roots[0];
		IMAPFolder created = (IMAPFolder) root.getFolder(role._name);
		if (!created.create(Folder.HOLDS_MESSAGES)) {
			throw new MailFailure("The mailbox has no folder \"" + role._name + "\", and it could not be created.");
		}
		return created;
	}

	/**
	 * Puts the given mail into the folder with the given role.
	 *
	 * @return The identifier of the mail there, <code>null</code> if the server does not tell it.
	 */
	MailId append(Role role, MimeMessage mail, Flags.Flag... flags) throws MessagingException {
		IMAPFolder folder = findOrCreate(role);
		mail.setFlags(mail.getFlags(), false);
		for (Flags.Flag flag : flags) {
			mail.setFlag(flag, true);
		}
		AppendUID[] uids = folder.appendUIDMessages(new Message[] { mail });
		return uids == null || uids.length == 0 || uids[0] == null ? null
			: new MailId(uids[0].uidvalidity, uids[0].uid, folder.getFullName());
	}

	/** The mails the server finds with the given condition, the one that came last first. */
	static List<Message> search(IMAPFolder folder, SearchTerm condition, int limit) throws MessagingException {
		if (folder.getMessageCount() == 0) {
			return List.of();
		}
		Message[] found = condition == null ? folder.getMessages() : folder.search(condition);
		List<Message> result = new ArrayList<>(Arrays.asList(found));
		result.sort(Comparator.comparingInt(Message::getMessageNumber).reversed());
		List<Message> shown = result.subList(0, Math.min(limit, result.size()));
		fetch(folder, shown);
		return result;
	}

	/** Loads what a list of mails shows, for all given mails at once. */
	static void fetch(IMAPFolder folder, List<Message> mails) throws MessagingException {
		FetchProfile profile = new FetchProfile();
		profile.add(FetchProfile.Item.ENVELOPE);
		profile.add(FetchProfile.Item.FLAGS);
		profile.add(FetchProfile.Item.CONTENT_INFO);
		profile.add(UIDFolder.FetchProfileItem.UID);
		folder.fetch(mails.toArray(Message[]::new), profile);
	}

	/** The identifier of the given mail of the given open folder. */
	static MailId idOf(IMAPFolder folder, Message mail) throws MessagingException {
		return new MailId(folder.getUIDValidity(), folder.getUID(mail), folder.getFullName());
	}

	/** The mail of the given identifier, which is in the given open folder. */
	static MimeMessage mail(IMAPFolder folder, MailId id) throws MessagingException {
		if (folder.getUIDValidity() != id.validity()) {
			throw new MailFailure("The mail server has numbered the mails of this folder anew, so the identifier " + id
				+ " is no longer valid. Search for the mail again.");
		}
		Message result = folder.getMessageByUID(id.uid());
		if (result == null || result.isExpunged()) {
			throw new MailFailure("The mail " + id + " is no longer in this folder. Search for it again, it may have been "
				+ "moved or deleted.");
		}
		return (MimeMessage) result;
	}

	/**
	 * Moves the given mails of the given open folder to another one.
	 *
	 * @return Whether they left the folder. Otherwise they are marked as deleted there, because the server
	 *         could only remove them together with all others that are.
	 */
	boolean move(IMAPFolder from, List<Message> mails, IMAPFolder to) throws MessagingException {
		Message[] all = mails.toArray(Message[]::new);
		if (store().hasCapability("MOVE")) {
			from.moveMessages(all, to);
			return true;
		}
		from.copyMessages(all, to);
		from.setFlags(all, new Flags(Flags.Flag.DELETED), true);
		if (!store().hasCapability("UIDPLUS")) {
			return false;
		}
		from.expunge(all);
		return true;
	}

	/**
	 * Sends the given mail to exactly the given recipients.
	 *
	 * @throws SignInRequiredException
	 *         If the credentials of the person are no longer valid.
	 * @throws MailFailure
	 *         If the server did not take the mail, or did not say that it did.
	 */
	void send(MimeMessage mail, Address[] recipients) {
		try {
			withCredentials(login -> {
				login.send(mail, recipients);
				return null;
			});
		} catch (SignInRequiredException ex) {
			// Fails the same way, if the credentials are of no use for the mailbox either.
			withCredentials(login -> {
				login.openStore().close();
				return null;
			});
			throw new MailFailure("Nothing was sent: the server for sending does not accept the sign-in of the user, "
				+ "although the mailbox can be read. The provider may have switched off sending for this account. Tell "
				+ "the user, and offer a draft.");
		}
	}

	private IMAPStore store() {
		IMAPStore store = _store;
		if (store == null) {
			throw new MailFailure("The connection to the mailbox was closed. Repeat the call.");
		}
		return store;
	}

}
