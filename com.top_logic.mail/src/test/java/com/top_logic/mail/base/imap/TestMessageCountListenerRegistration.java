/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mail.base.imap;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.URLName;
import jakarta.mail.event.MessageCountAdapter;
import jakarta.mail.event.MessageCountEvent;
import jakarta.mail.event.MessageCountListener;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;

/**
 * Test case for adding and removing {@link MessageCountListener}s of an {@link IMAPMailFolder} in
 * one thread, while another thread informs them. Needs no mail server.
 */
@SuppressWarnings("javadoc")
public class TestMessageCountListenerRegistration extends BasicTestCase {

	private final Folder _serverFolder = new TestingFolder();

	private final TestingMailFolder _folder = new TestingMailFolder(_serverFolder);

	/** Names of the called listeners in the order of their calls. */
	private final List<String> _calls = new ArrayList<>();

	/** What another thread does during the next call of any listener. */
	private Reaction _reaction;

	/** Another thread removes a listener exactly while it is called. */
	public void testRemoveDuringNotification() {
		add("a");
		add("b");
		_reaction = _folder::removeMessageCountListener;

		messagesAdded();
		assertEquals(Set.of("a", "b"), Set.copyOf(_calls));
		assertEquals(2, _calls.size());
		String removed = _calls.get(0);
		String remaining = _calls.get(1);
		assertFalse(removed.equals(remaining));

		messagesAdded();
		assertEquals(List.of(remaining), _calls);
	}

	/** Another thread adds a listener exactly while another one is called. */
	public void testAddDuringNotification() {
		add("a");
		add("b");
		_reaction = called -> add("late");

		messagesAdded();
		// A listener added during the notification may be called or not.
		_calls.remove("late");
		assertEquals(2, _calls.size());
		assertEquals(Set.of("a", "b"), Set.copyOf(_calls));

		messagesAdded();
		assertEquals(3, _calls.size());
		assertEquals(Set.of("a", "b", "late"), Set.copyOf(_calls));
	}

	/** Another thread removes the only listener exactly while it is called. */
	public void testRemoveOnlyDuringNotification() {
		add("only");
		_reaction = _folder::removeMessageCountListener;

		messagesAdded();
		assertEquals(List.of("only"), _calls);
		messagesAdded();
		assertEquals(List.of(), _calls);

		add("next");
		messagesAdded();
		assertEquals(List.of("next"), _calls);
	}

	public void testSameListener() {
		MessageCountListener same = add("same");
		_folder.addMessageCountListener(same);
		messagesAdded();
		assertEquals(List.of("same"), _calls);

		_folder.removeMessageCountListener(same);
		messagesAdded();
		assertEquals(List.of(), _calls);
	}

	/** Without a connection to the server, the listeners do not change. */
	public void testWithoutConnection() {
		MessageCountListener connected = add("connected");

		_folder._connection = null;
		add("unconnected");
		_folder.removeMessageCountListener(connected);

		messagesAdded();
		assertEquals(List.of("connected"), _calls);
	}

	private void messagesAdded() {
		_calls.clear();
		_folder.notifyMessageCountAddListeners(
			new MessageCountEvent(_serverFolder, MessageCountEvent.ADDED, false, new Message[0]));
	}

	private MessageCountListener add(String name) {
		MessageCountListener result = new MessageCountAdapter() {
			@Override
			public void messagesAdded(MessageCountEvent e) {
				_calls.add(name);
				Reaction reaction = _reaction;
				if (reaction != null) {
					_reaction = null;
					try {
						inParallel(() -> reaction.onCall(this)).check();
					} catch (InterruptedException ex) {
						throw new RuntimeException(ex);
					}
				}
			}
		};
		_folder.addMessageCountListener(result);
		return result;
	}

	/** Something to do while a listener is called. */
	private interface Reaction {
		void onCall(MessageCountListener called);
	}

	/** {@link IMAPMailFolder} that is connected without a mail server. */
	private static class TestingMailFolder extends IMAPMailFolder {

		/** The connected folder, <code>null</code> to simulate a missing connection. */
		Folder _connection;

		TestingMailFolder(Folder connection) {
			super(null);
			_connection = connection;
		}

		@Override
		protected synchronized Folder connectFolder() {
			return _connection;
		}
	}

	/** {@link Store} without any content. */
	private static class TestingStore extends Store {

		TestingStore() {
			super(Session.getInstance(new Properties()), null);
		}

		@Override
		public Folder getDefaultFolder() {
			throw new UnsupportedOperationException();
		}

		@Override
		public Folder getFolder(String name) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Folder getFolder(URLName url) {
			throw new UnsupportedOperationException();
		}
	}

	/** {@link Folder} that only serves as the source of events. */
	private static class TestingFolder extends Folder {

		TestingFolder() {
			super(new TestingStore());
		}

		@Override
		public String getName() {
			return "test";
		}

		@Override
		public String getFullName() {
			return getName();
		}

		@Override
		public Folder getParent() {
			return null;
		}

		@Override
		public boolean exists() {
			return true;
		}

		@Override
		public Folder[] list(String pattern) {
			return new Folder[0];
		}

		@Override
		public char getSeparator() {
			return '/';
		}

		@Override
		public int getType() {
			return HOLDS_MESSAGES;
		}

		@Override
		public boolean create(int type) {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean hasNewMessages() {
			return false;
		}

		@Override
		public Folder getFolder(String name) {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean delete(boolean recurse) {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean renameTo(Folder f) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void open(int mode) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void close(boolean expunge) {
			throw new UnsupportedOperationException();
		}

		@Override
		public boolean isOpen() {
			return true;
		}

		@Override
		public Flags getPermanentFlags() {
			return new Flags();
		}

		@Override
		public int getMessageCount() {
			return 0;
		}

		@Override
		public Message getMessage(int msgnum) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void appendMessages(Message[] msgs) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Message[] expunge() {
			return new Message[0];
		}
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(TestMessageCountListenerRegistration.class);
	}

}
