/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.ChatStatusReply;
import com.top_logic.ai.chat.api.messages.SessionDeleteReply;
import com.top_logic.ai.chat.api.messages.SessionOpenReply;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatSessionRegistry;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * That the chat decides the access to a conversation by the rights of the model-based security, not
 * by its owner, and that the {@code writable} function of a {@code <chat-conversation>} narrows the
 * right to write.
 *
 * <p>
 * Three accounts: {@link #anna} owns the chat (the shipped policy gives her Read and Write),
 * {@link #ben} holds the role {@link #READER_ROLE} on it, which the test configuration grants Read
 * only, and {@link #carl} holds nothing. The commands are run as the browser sends them
 * ({@link ChatCommandDriver}), with the security checks on.
 * </p>
 */
public class TestChatReadAccess extends BasicTestCase {

	/** The role of the test configuration that may read a conversation but not write it. */
	private static final String READER_ROLE = "TestChatReader";

	private static final String WINDOW = "readAccessWindow";

	/** The channel whose object the composer makes a reference of. */
	private static final String REFERENCE_CHANNEL = "referenced";

	/** The state holding the reference the composer inserts. */
	private static final String REFERENCE_WRITE = "referenceWrite";

	/** The title of a subject that is in use. */
	private static final String ACTIVE = "Aktiv";

	/** The title of a subject that is archived: a chat about it is read-only. */
	private static final String ARCHIVED = "Archiviert";

	/** The channel the conversation's subject stands in. */
	private static final String SUBJECT = "readAccessSubject";

	/**
	 * A {@code writable} function making a chat read-only whose subject is {@link #ARCHIVED}, and
	 * refusing to begin one about such a subject.
	 */
	private static final String WRITABLE_UNLESS_ARCHIVED = ChatConversationElement.Config.WRITABLE
		+ "='session -> subject -> $subject.get(`tl.ai.execution:AgentSession#title`) != \"" + ARCHIVED + "\"'";

	/** {@link #WRITABLE_UNLESS_ARCHIVED} of a conversation whose subject is in {@link #SUBJECT}. */
	private static final String ABOUT_SUBJECT_UNLESS_ARCHIVED =
		ChatConversationElement.Config.SUBJECT + "='" + SUBJECT + "' " + WRITABLE_UNLESS_ARCHIVED;

	/** The accounts and the chat, made once: no test here changes the chat but in its metadata. */
	private static Person anna;

	private static Person ben;

	private static Person carl;

	private static TLObject annasChat;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-shares-a-chat");
			ben = TestPerson.createPerson("ben-reads-it");
			carl = TestPerson.createPerson("carl-may-not");
			annasChat = ChatHistoryService.createSession("Annas geteilter Chat", anna);
			HistoryUtils.updateSessionRevision();
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				BoundedRole.assignRole(annasChat, ben, BoundedRole.getRoleByName(READER_ROLE));
				tx.commit();
			}
		}
		ChatSessionRegistry.register(TLContextManager.getSubSession(), null, new TaskProgressTracker());
	}

	/** A reader opens the chat and reads its history, and the conversation shows it read-only. */
	public void testAReaderOpensTheChatReadOnly() throws Exception {
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(ben);
		try {
			assertEquals(Boolean.TRUE, open(driver, conversation).get(SessionOpenReply.OPENED__PROP));
			assertEquals(id(), ChatCommandDriver.tracker(conversation).getActiveSessionId());
			assertNotNull("The history is delivered over the data route.",
				driver.data(conversation, sessionKey()));

			assertEquals(Boolean.TRUE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
			conversation.render();
			assertEquals("A render writes it again.", Boolean.TRUE,
				conversation.state(ChatConversationControl.STATE_READ_ONLY));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/** Every command that changes the chat is refused for the reader, and the chat stays as it was. */
	public void testAReaderChangesNothing() throws Exception {
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(ben);
		try {
			open(driver, conversation);

			assertEquals(ChatControl.STATUS_FORBIDDEN, status(driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Darf ich?", ChatControl.ARG_SESSION_ID, id()))));
			assertEquals(ChatControl.STATUS_FORBIDDEN, status(driver.command(conversation,
				ChatControl.CMD_EDIT_SEND, Map.of(ChatControl.ARG_SESSION_ID, id(),
					ChatControl.ARG_FROM_TURN, Integer.valueOf(0), ChatControl.ARG_TEXT, "Anders"))));
			assertEquals(ChatControl.STATUS_FORBIDDEN, status(driver.command(conversation,
				ChatControl.CMD_REGENERATE, Map.of(ChatControl.ARG_SESSION_ID, id()))));
			assertEquals(ChatControl.STATUS_FORBIDDEN, status(driver.command(conversation, ChatControl.CMD_RATE,
				Map.of(ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_TURN_INDEX, Integer.valueOf(0),
					ChatControl.ARG_RATING, "up"))));
			assertEquals(ChatControl.STATUS_FORBIDDEN, status(driver.command(conversation,
				ChatControl.CMD_SET_APPROVAL_MODE, Map.of(ChatControl.ARG_SESSION_ID, id(),
					ChatControl.ARG_MODE, ApprovalMode.AUTO_APPROVE.name()))));
			assertFalse("A reader answers no question of the chat's runs.",
				ChatControl.STATUS_OK.equals(status(driver.command(conversation, ChatControl.CMD_RESPOND,
					Map.of(ChatControl.ARG_REQUEST_ID, "no-such-request", ChatControl.ARG_RESPONSE, "APPROVED")))));
			assertEquals(Boolean.FALSE, driver.command(conversation, ChatControl.CMD_DELETE_SESSION,
				Map.of(ChatControl.ARG_SESSION_ID, id())).get(SessionDeleteReply.DELETED__PROP));
			HistoryUtils.updateSessionRevision();

			assertNotNull("The chat must still be there.", ChatHistoryService.findAnySessionById(id()));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A reader's window stores nothing on the chat: neither that it was seen when it is opened, nor
	 * the window's copy of its settings when the window moves on to another chat.
	 */
	public void testAReadersWindowStoresNothingOnTheChat() throws Exception {
		TLObject bensOwn = ChatHistoryService.createSession("Bens eigener Chat", ben);
		HistoryUtils.updateSessionRevision();
		long before = annasChat.tHandle().getLastUpdate();
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(ben);
		try {
			open(driver, conversation);
			assertEquals(Boolean.TRUE, driver.command(conversation, ChatControl.CMD_SELECT_SESSION,
				Map.of(ChatControl.ARG_SESSION_ID, ChatSessionIds.idOf(bensOwn))).get(SessionOpenReply.OPENED__PROP));
			HistoryUtils.updateSessionRevision();

			assertEquals("The reader's window wrote on the chat.", before, annasChat.tHandle().getLastUpdate());
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * An account without any right on the chat cannot open it, read it or change it, and is answered
	 * exactly as for a chat that does not exist.
	 */
	public void testAnAccountWithoutRightsFindsNothing() throws Exception {
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(carl);
		try {
			assertEquals(Boolean.FALSE, open(driver, conversation).get(SessionOpenReply.OPENED__PROP));
			assertNull(ChatCommandDriver.tracker(conversation).getActiveSessionId());
			assertNull(driver.data(conversation, sessionKey()));

			assertEquals(ChatControl.STATUS_NOT_FOUND, status(driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hallo?", ChatControl.ARG_SESSION_ID, id()))));
			assertEquals(ChatControl.STATUS_NOT_FOUND, status(driver.command(conversation, ChatControl.CMD_RATE,
				Map.of(ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_TURN_INDEX, Integer.valueOf(0),
					ChatControl.ARG_RATING, "up"))));
			assertEquals(Boolean.FALSE, driver.command(conversation, ChatControl.CMD_DELETE_SESSION,
				Map.of(ChatControl.ARG_SESSION_ID, id())).get(SessionDeleteReply.DELETED__PROP));

			driver.command(conversation, ChatConversationControl.CMD_PUBLISH_SESSION,
				Map.of(ChatConversationControl.ARG_PUBLISHED_ID, id()));
			assertEquals("A chat the account may not read is not selected.", "",
				conversation.state(SessionSelection.SELECTED));
			assertEquals(Boolean.TRUE, conversation.state(SessionSelection.NONE_CHOSEN));
			assertEquals(Boolean.TRUE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * An object the account may not discover is named neither to the agent nor in the message being
	 * written: as selection of the page it is marked as hidden, as text of the draft it is the
	 * placeholder, and it makes no reference.
	 */
	public void testAnObjectWithoutRightsIsNotNamed() throws Exception {
		assertNamed(carl, false);
		assertNamed(anna, true);
	}

	private void assertNamed(Person person, boolean named) throws Exception {
		ChatCommandDriver driver = driver();
		ViewChannel reference = new DefaultViewChannel(REFERENCE_CHANNEL);
		driver.registerChannel(REFERENCE_CHANNEL, reference);
		ChatCommandDriver.Conversation conversation = driver.conversation(person,
			ChatConversationElement.Config.REFERENCE + "='" + REFERENCE_CHANNEL + "'", "");
		try {
			String selection = driver.inWindow(() -> ChatSelection.describe(annasChat, null));
			String text = driver.inWindow(() -> ChatQuotes.text(annasChat));
			driver.inWindow(() -> reference.set(annasChat));
			Object written = conversation.state(REFERENCE_WRITE);

			if (named) {
				assertTrue(selection, selection.contains(ReadFilter.idOf(annasChat)));
				assertEquals(MetaLabelProvider.INSTANCE.getLabel(annasChat), text);
				assertEquals(ReadFilter.idOf(annasChat), ((Map<?, ?>) written).get("id"));
			} else {
				assertEquals(ReadFilter.json(Map.of(ReadFilter.HIDDEN, Boolean.TRUE)), selection);
				assertEquals(MaskedValues.placeholder(), text);
				assertNull(written);
			}
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/** The owner writes the chat, and the conversation offers it for writing. */
	public void testTheOwnerWrites() throws Exception {
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(anna);
		try {
			open(driver, conversation);

			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
			assertEquals(ChatControl.STATUS_OK, status(driver.command(conversation, ChatControl.CMD_SET_APPROVAL_MODE,
				Map.of(ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_MODE, ApprovalMode.MANUAL.name()))));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A {@code writable} function that refuses the chat makes it read-only for its owner too, while a
	 * new conversation the function admits can still be started.
	 */
	public void testWritableNarrowsTheOwnersWrite() throws Exception {
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(anna,
			ChatConversationElement.Config.WRITABLE + "='session -> subject -> $session.transient()'", "");
		try {
			assertEquals("The function admits a new conversation.", Boolean.FALSE,
				conversation.state(ChatConversationControl.STATE_READ_ONLY));
			Map<String, Object> first = driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Ein neuer Anfang", ChatControl.ARG_TITLE, "Neu " + getName()));
			assertEquals(first.toString(), ChatControl.STATUS_PROCESSING, status(first));

			open(driver, conversation);
			assertEquals(Boolean.TRUE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
			assertEquals(ChatControl.STATUS_FORBIDDEN, status(driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Noch etwas", ChatControl.ARG_SESSION_ID, id()))));
			assertEquals(ChatControl.STATUS_FORBIDDEN, status(driver.command(conversation, ChatControl.CMD_RATE,
				Map.of(ChatControl.ARG_SESSION_ID, id(), ChatControl.ARG_TURN_INDEX, Integer.valueOf(0),
					ChatControl.ARG_RATING, "up"))));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A commit changing what the {@code writable} function reads of the chat's subject decides the
	 * conversation's read-only state again, without the chat being opened again; resetting it makes
	 * the chat writable again.
	 */
	public void testArchivingTheSubjectMakesTheOpenChatReadOnly() throws Exception {
		TLObject subject = newChat(ACTIVE + " " + getName());
		TLObject chat = chatAbout(subject);
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(anna, WRITABLE_UNLESS_ARCHIVED, "");
		try {
			open(driver, conversation, chat);
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));

			conversation.clearWritten();
			ChatHistoryService.updateTitle(subject, ARCHIVED);
			driver.deliverCommits();
			assertEquals("Archiving the subject makes the open chat read-only.", List.of(Boolean.TRUE),
				conversation.written(ChatConversationControl.STATE_READ_ONLY));

			conversation.clearWritten();
			ChatHistoryService.updateTitle(subject, ACTIVE);
			driver.deliverCommits();
			assertEquals("Reactivating the subject makes the chat writable again.", List.of(Boolean.FALSE),
				conversation.written(ChatConversationControl.STATE_READ_ONLY));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A commit changing an object the decision did not read sends no read-only state.
	 */
	public void testAnUnrelatedCommitSendsNoReadOnlyState() throws Exception {
		TLObject subject = newChat(ACTIVE + " " + getName());
		TLObject chat = chatAbout(subject);
		TLObject unrelated = newChat("Unbeteiligt " + getName());
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(anna, WRITABLE_UNLESS_ARCHIVED, "");
		try {
			open(driver, conversation, chat);

			conversation.clearWritten();
			ChatHistoryService.updateTitle(unrelated, ARCHIVED);
			driver.deliverCommits();
			assertEquals(List.of(), conversation.written(ChatConversationControl.STATE_READ_ONLY));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * After another chat is opened, the subject of the chat shown before decides nothing any more.
	 */
	public void testTheSubjectOfAChatNoLongerShownDecidesNothing() throws Exception {
		TLObject subject = newChat(ACTIVE + " " + getName());
		TLObject chat = chatAbout(subject);
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(anna, WRITABLE_UNLESS_ARCHIVED, "");
		try {
			open(driver, conversation, chat);
			open(driver, conversation, annasChat);
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));

			conversation.clearWritten();
			ChatHistoryService.updateTitle(subject, ARCHIVED);
			driver.deliverCommits();
			assertEquals(List.of(), conversation.written(ChatConversationControl.STATE_READ_ONLY));
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A {@code writable} function that refuses a new conversation about the subject the page shows:
	 * the conversation shows no input line, and its first message is refused with a reason before a
	 * chat comes into being - no chat about the subject, no run, no file attached.
	 */
	public void testWritableRefusesTheFirstMessageAboutASubject() throws Exception {
		TLObject subject = archivedChat();
		ChatCommandDriver driver = driver();
		ViewChannel channel = subjectChannel(driver);
		channel.set(subject);
		ChatCommandDriver.Conversation conversation = driver.conversation(anna, ABOUT_SUBJECT_UNLESS_ARCHIVED, "");
		try {
			assertEquals(Boolean.TRUE, conversation.state(ChatConversationControl.STATE_READ_ONLY));

			Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Darf ich anfangen?", ChatControl.ARG_TITLE, "Neu " + getName()));
			assertEquals(reply.toString(), ChatControl.STATUS_FORBIDDEN, status(reply));
			assertEquals(Resources.getInstance().getString(I18NConstants.ERROR_NEW_CONVERSATION_NOT_WRITABLE),
				reply.get(ChatSendReply.REASON__PROP));
			assertNull("No chat: " + reply, reply.get(ChatSendReply.SESSION_ID__PROP));
			assertNull("No run.", ChatCommandDriver.tracker(conversation).getActiveSessionId());

			assertEquals(Map.of(), driver.upload(conversation, "plan.png", "image/png", new byte[] { 1 }));
			assertEquals("No file is attached.", List.of(),
				ChatCommandDriver.attachments(conversation, null).entries());
			HistoryUtils.updateSessionRevision();
			assertEquals("No chat about the subject.", Set.of(), chatsAbout(subject));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A {@code writable} function that admits a new conversation about the subject the page shows:
	 * the first message creates the chat about it, as without a function.
	 */
	public void testWritableAdmitsTheFirstMessageAboutASubject() throws Exception {
		TLObject subject = newChat(ACTIVE + " " + getName());
		ChatCommandDriver driver = driver();
		ViewChannel channel = subjectChannel(driver);
		channel.set(subject);
		ChatCommandDriver.Conversation conversation = driver.conversation(anna, ABOUT_SUBJECT_UNLESS_ARCHIVED, "");
		try {
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
			assertFirstMessageCreatesTheChatAbout(driver, conversation, subject);
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/** Without a {@code writable} function, the first message creates the chat about the subject. */
	public void testWithoutWritableTheFirstMessageCreatesTheChat() throws Exception {
		TLObject subject = archivedChat();
		ChatCommandDriver driver = driver();
		ViewChannel channel = subjectChannel(driver);
		channel.set(subject);
		ChatCommandDriver.Conversation conversation =
			driver.conversation(anna, ChatConversationElement.Config.SUBJECT + "='" + SUBJECT + "'", "");
		try {
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
			assertFirstMessageCreatesTheChatAbout(driver, conversation, subject);
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * Whether a new conversation may be begun is decided again when the subject channel changes, and
	 * when a commit changes what the function read of the subject.
	 */
	public void testTheSubjectDecidesTheNewConversationAgain() throws Exception {
		TLObject subject = newChat(ACTIVE + " " + getName());
		TLObject archived = archivedChat();
		ChatCommandDriver driver = driver();
		ViewChannel channel = subjectChannel(driver);
		channel.set(subject);
		ChatCommandDriver.Conversation conversation = driver.conversation(anna, ABOUT_SUBJECT_UNLESS_ARCHIVED, "");
		try {
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));

			conversation.clearWritten();
			channel.set(archived);
			assertEquals("Another subject in the channel.", List.of(Boolean.TRUE),
				conversation.written(ChatConversationControl.STATE_READ_ONLY));

			conversation.clearWritten();
			channel.set(subject);
			assertEquals(List.of(Boolean.FALSE), conversation.written(ChatConversationControl.STATE_READ_ONLY));

			conversation.clearWritten();
			ChatHistoryService.updateTitle(subject, ARCHIVED);
			driver.deliverCommits();
			assertEquals("Archiving the subject in the channel.", List.of(Boolean.TRUE),
				conversation.written(ChatConversationControl.STATE_READ_ONLY));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A new conversation without subject: the function gets the transient session and no subject.
	 */
	public void testWithoutSubjectTheFunctionGetsNothing() throws Exception {
		ChatCommandDriver driver = driver();
		subjectChannel(driver);
		ChatCommandDriver.Conversation conversation = driver.conversation(anna,
			ChatConversationElement.Config.SUBJECT + "='" + SUBJECT + "' " + ChatConversationElement.Config.WRITABLE
				+ "='session -> subject -> !$session.transient() or $subject != null'",
			"");
		try {
			assertEquals(Boolean.TRUE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
			Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Über nichts", ChatControl.ARG_TITLE, "Neu " + getName()));
			assertEquals(reply.toString(), ChatControl.STATUS_FORBIDDEN, status(reply));
			assertNull(ChatCommandDriver.tracker(conversation).getActiveSessionId());
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * An existing chat: the function gets the session and the session's subject.
	 */
	public void testTheFunctionGetsTheSubjectOfTheSession() throws Exception {
		TLObject subject = newChat(ACTIVE + " " + getName());
		TLObject chat = chatAbout(subject);
		ChatCommandDriver driver = driver();
		ChatCommandDriver.Conversation conversation = driver.conversation(anna,
			ChatConversationElement.Config.WRITABLE + "='session -> subject -> $session.get(`"
				+ "tl.ai.execution:AgentSession#subject`) == $subject and $subject != null'",
			"");
		try {
			open(driver, conversation, chat);
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_READ_ONLY));
			open(driver, conversation, annasChat);
			assertEquals("A chat without subject.", Boolean.TRUE,
				conversation.state(ChatConversationControl.STATE_READ_ONLY));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * Sends the first message of a new conversation and checks that it created a chat about the
	 * given subject.
	 */
	private void assertFirstMessageCreatesTheChatAbout(ChatCommandDriver driver,
			ChatCommandDriver.Conversation conversation, TLObject subject) {
		Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SEND,
			Map.of(ChatControl.ARG_TEXT, "Ich fange an", ChatControl.ARG_TITLE, "Neu " + getName()));
		assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, status(reply));
		HistoryUtils.updateSessionRevision();
		Set<? extends TLObject> chats = chatsAbout(subject);
		assertEquals(chats.toString(), 1, chats.size());
		assertEquals(ChatSessionIds.idOf(chats.iterator().next()),
			ChatCommandDriver.tracker(conversation).getActiveSessionId());
	}

	/** The chats about the given subject. */
	private static Set<? extends TLObject> chatsAbout(TLObject subject) {
		return subject.tReferers(TlAiExecutionFactory.getSubjectAgentSessionAttr());
	}

	/** A new chat of {@link #anna} titled {@link #ARCHIVED}, committed. */
	private static TLObject archivedChat() {
		TLObject chat = newChat(ACTIVE);
		ChatHistoryService.updateTitle(chat, ARCHIVED);
		HistoryUtils.updateSessionRevision();
		return chat;
	}

	/** Registers the {@link #SUBJECT} channel in the view of the given driver. */
	private static ViewChannel subjectChannel(ChatCommandDriver driver) {
		ViewChannel channel = new DefaultViewChannel(SUBJECT);
		driver.registerChannel(SUBJECT, channel);
		return channel;
	}

	/**
	 * A new chat of {@link #anna} with the given title, committed and visible to the test.
	 */
	private static TLObject newChat(String title) {
		TLObject chat = ChatHistoryService.createSession(title, anna);
		HistoryUtils.updateSessionRevision();
		return chat;
	}

	/**
	 * A chat of {@link #anna} about the given subject, committed.
	 */
	private static TLObject chatAbout(TLObject subject) {
		TLObject chat = newChat("Chat über " + ChatHistoryService.getTitle(subject));
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			((AgentSession) chat).setSubject(subject);
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		return chat;
	}

	/**
	 * Opens {@link #annasChat} in the conversation as the browser does: the pick, then the report of
	 * what it shows.
	 */
	private static Map<String, Object> open(ChatCommandDriver driver, ChatCommandDriver.Conversation conversation) {
		return open(driver, conversation, annasChat);
	}

	/**
	 * Opens the given chat in the conversation as the browser does: the pick, then the report of
	 * what it shows.
	 */
	private static Map<String, Object> open(ChatCommandDriver driver, ChatCommandDriver.Conversation conversation,
			TLObject chat) {
		String id = ChatSessionIds.idOf(chat);
		Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SELECT_SESSION,
			Map.of(ChatControl.ARG_SESSION_ID, id));
		if (Boolean.TRUE.equals(reply.get(SessionOpenReply.OPENED__PROP))) {
			driver.command(conversation, ChatConversationControl.CMD_PUBLISH_SESSION,
				Map.of(ChatConversationControl.ARG_PUBLISHED_ID, id));
		}
		return reply;
	}

	private ChatCommandDriver driver() {
		return new ChatCommandDriver(WINDOW, "read-access-" + getName());
	}

	private static String status(Map<String, Object> reply) {
		Object status = reply.get(ChatSendReply.STATUS__PROP);
		return status == null ? (String) reply.get(ChatStatusReply.STATUS__PROP) : (String) status;
	}

	private static String sessionKey() {
		return ChatControl.DATA_SESSION + ChatControl.DATA_KEY_SEPARATOR + id();
	}

	private static String id() {
		return ChatSessionIds.idOf(annasChat);
	}

	/** The model, the model-based security, a login, the agents and the services a chat control reads. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatReadAccess.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
