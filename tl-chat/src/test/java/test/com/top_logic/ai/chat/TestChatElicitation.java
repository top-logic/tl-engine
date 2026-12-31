/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.ai.chat.TestChatCancelOwnership.Window;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.AccountRuns;
import com.top_logic.ai.chat.api.DtoMapper;
import com.top_logic.ai.chat.api.messages.ElicitationDto;
import com.top_logic.ai.chat.api.messages.UserInteractionEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatRuns;
import com.top_logic.ai.chat.layout.ChatWindowsInteractionListener;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.chat.view.I18NConstants;
import com.top_logic.ai.core.agent.approval.ElicitationForm;
import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The question of an MCP server to the person of a waiting run, answered with
 * {@link ChatControl#CMD_ANSWER_ELICITATION}: only the browser of this person answers it.
 *
 * <p>
 * The run is set up as in {@link TestChatPendingInteraction}.
 * </p>
 */
public class TestChatElicitation extends BasicTestCase {

	private static final String FIELD = "city";

	/** What the person enters. */
	private static final String SECRET = "Entenhausen-4711";

	private static Person anna;

	private static Person ben;

	private static TLObject annasChat;

	private final List<Window> _windows = new ArrayList<>();

	private UserInteractionStore _store;

	private UserInteractionRequest _card;

	private String _taskId;

	private Window _window;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-who-is-asked");
			ben = TestPerson.createPerson("ben-who-is-not-asked");
			annasChat = ChatHistoryService.createSession("Annas Chat", anna);
		}
		_window = newWindow(anna);
		_store = new UserInteractionStore();
		_store.addListener(new ChatWindowsInteractionListener(anna, ConversationRuntimes.of(chatId())));
		AIProcessingState run = new AIProcessingState();
		_taskId = UUID.randomUUID().toString();
		run.setCurrentTaskId(_taskId);
		run.setSessionId(chatId());
		run.setUserInteractionStore(_store);
		ChatRuns.add(ConversationRuntimes.of(chatId()), run);
		_card = _store.createElicitation(ElicitationRequest.form("travel", ResKey.text("Travel service"),
			"Where to? ![x](https://evil.example.com/pixel.png) <img src=x>",
			ElicitationForm.parse(Map.of("type", "object", "required", List.of(FIELD), "properties",
				Map.of(FIELD, Map.of("type", "string", "maxLength", 20))))),
			"Question");
		PendingInteractionRegistry.register(_taskId, anna, ConversationRuntimes.of(chatId()), run);
	}

	@Override
	protected void tearDown() throws Exception {
		PendingInteractionRegistry.unregister(_taskId);
		ConversationRuntimes.of(chatId()).removeRun(_taskId);
		for (Window window : _windows) {
			window.close();
		}
		_windows.clear();
		super.tearDown();
	}

	/** The person answers, also from another window of the account. No log line holds the values. */
	public void testAnswerOfThePerson() throws Exception {
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			assertEquals(ChatControl.STATUS_OK,
				answer(newWindow(anna), anna, ElicitationRequest.ACCEPTED, Map.of(FIELD, SECRET)).get("status"));
		} finally {
			log.deactivate();
		}

		InteractionAnswer answer = _store.await(_card.getId(), Duration.ZERO);
		assertEquals(InteractionState.RESOLVED, answer.state());
		assertEquals("The answer names the decision, never the values.", ElicitationRequest.ACCEPTED, answer.response());
		assertEquals(Map.of(FIELD, SECRET), _card.getElicitation().getContent());
		for (LogEntry entry : log.getLogEntries()) {
			assertFalse(entry.getMessage(), entry.getMessage().contains(SECRET));
		}
	}

	/** Declining and closing are two different decisions. */
	public void testDecline() throws Exception {
		assertEquals(ChatControl.STATUS_OK, answer(_window, anna, ElicitationRequest.DECLINED, null).get("status"));

		assertEquals(ElicitationRequest.DECLINED, _card.getElicitation().getResponse());
		assertNull(_card.getElicitation().getContent());
	}

	/** Closing the card cancels the question. */
	public void testCancel() throws Exception {
		assertEquals(ChatControl.STATUS_OK,
			answer(_window, anna, AccountRuns.ELICITATION_CANCELLED, null).get("status"));

		assertEquals(InteractionState.CANCELLED, _store.await(_card.getId(), Duration.ZERO).state());
		assertNull(_card.getElicitation().getResponse());
	}

	/** Values that do not fit the form are refused field by field, and the question stays open. */
	public void testInvalidValuesKeepTheQuestionOpen() throws Exception {
		Map<String, Object> reply =
			answer(_window, anna, ElicitationRequest.ACCEPTED, Map.of(FIELD, "x".repeat(21)));

		assertEquals(ChatControl.STATUS_REJECTED, reply.get("status"));
		assertTrue(String.valueOf(reply), String.valueOf(reply.get("problems")).contains(FIELD));
		assertOpen();
	}

	/** Another account does not answer, and learns nothing about the question. */
	public void testAnotherAccountIsIgnored() throws Exception {
		assertEquals(ChatControl.STATUS_IGNORED,
			answer(newWindow(ben), ben, ElicitationRequest.ACCEPTED, Map.of(FIELD, "x")).get("status"));

		assertOpen();
		assertFalse(AccountRuns.answerElicitation(ben, _card.getId(), ElicitationRequest.DECLINED, null).ended());
		assertOpen();
	}

	/** An agent or a script that operates the page does not answer. */
	public void testAnswerNotFromTheBrowserIsRefused() throws Exception {
		for (String response : List.of(ElicitationRequest.ACCEPTED, ElicitationRequest.DECLINED,
			AccountRuns.ELICITATION_CANCELLED)) {
			try {
				_window.commandNotFromBrowser(anna, ChatControl.CMD_ANSWER_ELICITATION,
					arguments(response, Map.of(FIELD, "x")));
				fail("Only the browser of the person answers.");
			} catch (TopLogicException ex) {
				assertEquals(I18NConstants.ERROR_ANSWER_ONLY_IN_BROWSER, ex.getDetails());
			}
			assertOpen();
		}
		assertFalse("The command carries what the person entered.",
			_window.control().isRecordable(ChatControl.CMD_ANSWER_ELICITATION));
		assertFalse(_window.control().scriptingCommands().contains(ChatControl.CMD_ANSWER_ELICITATION));
	}

	/** The answer to a question of the agent is no answer to a question of a server. */
	public void testRespondNeverAnswers() throws Exception {
		for (String response : List.of(ElicitationRequest.ACCEPTED, "APPROVED", "")) {
			assertEquals(ChatControl.STATUS_IGNORED,
				_window.command(anna, ChatControl.CMD_RESPOND, arguments(response, null)).get("status"));
			assertFalse(AccountRuns.respond(anna, _card.getId(), response, null, null, "agent"));
			assertOpen();
		}
	}

	/** The command answers questions of servers only. */
	public void testOtherQuestionIsIgnored() throws Exception {
		UserInteractionRequest question = _store.createRequest("Which year?", "Year", "text", List.of(), false);
		Map<String, Object> arguments = arguments(ElicitationRequest.ACCEPTED, Map.of());
		arguments.put(ChatControl.ARG_REQUEST_ID, question.getId());

		assertEquals(ChatControl.STATUS_IGNORED,
			_window.command(anna, ChatControl.CMD_ANSWER_ELICITATION, arguments).get("status"));

		assertTrue(_store.isPending(question.getId()));
	}

	/** The browser gets the text of the server as it is, never as HTML of the application. */
	public void testTextOfTheServerIsNotTurnedIntoHtml() {
		UserInteractionEvent event = DtoMapper.toUserInteractionEvent(_card, Locale.ENGLISH);

		assertEquals(_card.getElicitation().getMessage(), event.getQuestion());
		assertEquals("", event.getQuestionHtml());
		ElicitationDto card = event.getElicitation();
		assertEquals("Travel service", card.getLabel());
		assertEquals("", card.getUrl());
		assertEquals(FIELD, card.getFields().get(0).getName());
		assertEquals("20", card.getFields().get(0).getMax());
	}

	private void assertOpen() {
		assertTrue("The question stays open.", _store.isPending(_card.getId()));
		assertNull(_card.getElicitation().getResponse());
		assertNull(_card.getElicitation().getContent());
	}

	private Map<String, Object> answer(Window window, Person account, String response, Map<String, Object> values) {
		return window.command(account, ChatControl.CMD_ANSWER_ELICITATION, arguments(response, values));
	}

	private Map<String, Object> arguments(String response, Map<String, Object> values) {
		Map<String, Object> result = new HashMap<>();
		result.put(ChatControl.ARG_REQUEST_ID, _card.getId());
		result.put(ChatControl.ARG_RESPONSE, response);
		if (values != null) {
			result.put(ChatControl.ARG_VALUES, values);
		}
		return result;
	}

	private Window newWindow(Person account) throws Exception {
		Window window = new Window(account, UUID.randomUUID().toString());
		_windows.add(window);
		return window;
	}

	private static String chatId() {
		return annasChat.tHandle().getObjectName().toExternalForm();
	}

	/** The commands need the services of a chat window. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatElicitation.class),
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
