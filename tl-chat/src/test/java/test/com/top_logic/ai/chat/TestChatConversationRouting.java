/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.history.RecordedChatRuns;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.view.ChatCommandDriver;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.chat.view.ChatConversationControl;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.TurnRating;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.util.TLContextManager;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * That a command acts on the conversation of the control it is sent to.
 *
 * <p>
 * A window can show more than one conversation - a page's chat beside a {@code <chat-dock>}'s, a
 * chat in a dialog over the one on the page. Every command of the browser goes to a chat control of
 * one conversation ({@link ChatControl}), which acts on the conversation on its {@code input}
 * channel ({@link ConversationRuntime}). A command to a control the window does not hold is not the
 * chat's to answer: the engine's command channel reloads such a page as a stale UI.
 * </p>
 */
public class TestChatConversationRouting extends BasicTestCase {

	private static Person user;

	private TLSubSessionContext _subSession;

	private String _windowId;

	/** The conversations a test sent commands to, closed after it. */
	private final List<Shown> _shown = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (user == null) {
			user = TestPerson.createPerson("user-with-two-conversations");
		}
		_subSession = TLContextManager.getSubSession();
		_subSession.setPerson(user);
		// The name of the window the conversations are rendered in.
		_windowId = "test-window-" + System.identityHashCode(this);
	}

	@Override
	protected void tearDown() throws Exception {
		for (Shown shown : _shown) {
			shown.close();
		}
		_shown.clear();
		super.tearDown();
	}

	/**
	 * A command acts on the conversation of the control it is sent to, and on no other.
	 *
	 * <p>
	 * The auto-approve switch is the probe because it writes one field of the addressed
	 * conversation's state. Had the page and the dock one state, switching the dock to auto-approve
	 * would switch the page's chat with it.
	 * </p>
	 */
	public void testACommandActsOnItsOwnConversationOnly() throws Exception {
		TLObject pageChat = ChatHistoryService.createSession("Auf der Seite", user);
		TLObject dockChat = ChatHistoryService.createSession("Im Dock", user);
		HistoryUtils.updateSessionRevision();
		Shown page = show(pageChat);
		Shown dock = show(dockChat);
		assertNotSame(page.runtime(), dock.runtime());
		page.runtime().chatState(user).setApprovalMode(ApprovalMode.MANUAL);
		dock.runtime().chatState(user).setApprovalMode(ApprovalMode.MANUAL);

		assertEquals(ChatControl.STATUS_OK, dock.command(ChatControl.CMD_SET_APPROVAL_MODE, switchTo(idOf(dockChat))));

		assertEquals("The dock's conversation was the one addressed.",
			ApprovalMode.AUTO_APPROVE, dock.runtime().chatState(user).approvalMode());
		assertEquals("The page's conversation was not addressed and must not have changed.",
			ApprovalMode.MANUAL, page.runtime().chatState(user).approvalMode());
	}

	/**
	 * Rating an answer and switching auto-approve act on the chat they name, and leave the chat the
	 * conversation shows where it is.
	 *
	 * <p>
	 * A rating or a switch sent for a chat the conversation has moved away from must not pull the
	 * conversation back to it.
	 * </p>
	 */
	public void testActingOnAnotherChatKeepsTheShownOne() throws Exception {
		TLObject shownChat = ChatHistoryService.createSession("Gezeigt", user);
		String shown = idOf(shownChat);
		String cached = idOf(ChatHistoryService.createSession("Vorher gezeigt", user));
		String unheld = idOf(ChatHistoryService.createSession("Nie geladen", user));
		HistoryUtils.updateSessionRevision();
		RecordedChatRuns.recordAnswer(ChatHistoryService.findAnySessionById(unheld), null, "Wie viele?", "Drei.",
			TokenUsage.EMPTY);
		Shown conversation = show(ChatHistoryService.findAnySessionById(cached));
		// The conversation showed "cached" before it moved on to "shown".
		conversation.open(shownChat);
		ConversationRuntime page = conversation.runtime();
		page.chatState(user).setApprovalMode(ApprovalMode.MANUAL);

		assertEquals(ChatControl.STATUS_OK, conversation.command(ChatControl.CMD_SET_APPROVAL_MODE, switchTo(cached)));
		assertEquals(ChatControl.STATUS_OK, conversation.command(ChatControl.CMD_SET_APPROVAL_MODE, switchTo(unheld)));
		Map<String, Object> rating = new HashMap<>();
		rating.put(ChatControl.ARG_SESSION_ID, unheld);
		rating.put(ChatControl.ARG_TURN_INDEX, Integer.valueOf(0));
		rating.put(ChatControl.ARG_RATING, ChatHistoryService.RATING_UP);
		assertEquals(ChatControl.STATUS_OK, conversation.command(ChatControl.CMD_RATE, rating));
		HistoryUtils.updateSessionRevision();

		assertEquals("The conversation still shows the chat it showed.", shown, conversation.shownSessionId());
		assertEquals("The shown chat's mode is untouched.", ApprovalMode.MANUAL, page.chatState(user).approvalMode());
		assertEquals("The state of the switched chat in memory follows the switch.",
			ApprovalMode.AUTO_APPROVE, ConversationRuntimes.of(cached).chatState(user).approvalMode());
		AgentSession rated = (AgentSession) ChatHistoryService.findAnySessionById(unheld);
		assertEquals("The rating is stored with the chat it names.", TurnRating.UP,
			AgentExecutionStore.ratingOf(AgentExecutionStore.getInstance().conversationTurns(rated).get(0)));
		assertEquals("The rating keeps the stored mode.", ApprovalMode.AUTO_APPROVE,
			AgentExecutionStore.approvalModeOf(rated));
	}

	private static Map<String, Object> switchTo(String chatId) {
		return Map.of(ChatControl.ARG_MODE, ApprovalMode.AUTO_APPROVE.name(), ChatControl.ARG_SESSION_ID, chatId);
	}

	private static String idOf(TLObject session) {
		return session.tHandle().getObjectName().toExternalForm();
	}

	/** A conversation of the test's window showing the given chat, rendered and displayed for the user. */
	private Shown show(TLObject chat) throws Exception {
		Shown shown = new Shown(_windowId);
		_shown.add(shown);
		shown.open(chat);
		return shown;
	}

	/** One conversation of the window and the driver that sends its commands. */
	private static final class Shown {

		private final ChatCommandDriver _driver;

		private final ChatConversationControl _conversation;

		Shown(String window) throws Exception {
			_driver = new ChatCommandDriver(window);
			_conversation = _driver.conversation(user);
		}

		/** Opens the given chat in the conversation, as a pick in the chat list does. */
		void open(TLObject chat) {
			_driver.open(_conversation, chat);
		}

		/** The runtime of the conversation the control shows. */
		ConversationRuntime runtime() {
			return ChatCommandDriver.runtime(_conversation);
		}

		/** The id of the chat the control shows. */
		String shownSessionId() {
			return ChatCommandDriver.shownSessionId(_conversation);
		}

		/** The status the command answered with. */
		String command(String name, Map<String, Object> arguments) {
			return (String) _driver.command(_conversation, name, arguments).get(ChatSendReply.STATUS__PROP);
		}

		void close() {
			_conversation.cleanupTree();
			_driver.close();
		}
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatConversationRouting.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE));
	}
}
