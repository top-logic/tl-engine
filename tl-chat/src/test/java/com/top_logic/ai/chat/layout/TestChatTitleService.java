/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.messages.AttachmentDto;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.layout.ChatProcessor.SendResult;
import com.top_logic.ai.chat.layout.ChatTitleService.FirstExchange;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.limits.RunLimitExceededException;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolSecurityException;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClassifier;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link ChatTitleService}: a chat gets a title formulated by a model after its first answer,
 * and keeps the one it has in every other case.
 *
 * <p>
 * The runs go the whole way through the chat to the scripted model, which answers the conversation
 * and formulates the titles.
 * </p>
 */
public class TestChatTitleService extends BasicTestCase {

	/** An agent on the scripted model. */
	private static final String AGENT = "TestChatPlanner";

	private static final String QUESTION = "How many invoices are open, and which of them are overdue?";

	private static final String ANSWER = "Three, and one of them is overdue.";

	private static final String TITLE = "Open invoices";

	private static final long TIMEOUT_SECONDS = 60;

	private static final TokenUsage USAGE = new TokenUsage(10, 5, 0, 0, 0);

	/** What the titler was asked, one entry per call. */
	private final List<String> _titled = new CopyOnWriteArrayList<>();

	/** What happens in the chat while the title is being formulated. */
	private Runnable _meanwhile = () -> {
		// Nothing.
	};

	private Person _owner;

	private Person _previousPerson;

	private String _configuredAgent;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = PersonManager.getManager().getRoot();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previousPerson = subSession.getPerson();
		subSession.setPerson(_owner);
		_configuredAgent = config().getAgent();
		ScriptedModel.install((request, turn) -> {
			String asked = lastMessage(request);
			if (asked.contains("<" + ChatTitleService.MESSAGE_TAG + ">")) {
				_titled.add(asked);
				_meanwhile.run();
				return text("\"" + TITLE + ".\"");
			}
			return text(ANSWER);
		});
	}

	@Override
	protected void tearDown() throws Exception {
		switchTo(_configuredAgent);
		ScriptedBackend.reset();
		TLContextManager.getSubSession().setPerson(_previousPerson);
		super.tearDown();
	}

	/** The shipped configuration names the shipped agent, and the account of a chat knows it. */
	public void testShippedAgent() {
		assertEquals("TL_ChatTitler", ChatTitleService.agent());
		assertTrue(InfrastructureAgent.exists(ChatTitleService.agent()));
	}

	/** The title is formulated from the first message and its answer; the conversation shows nothing of it. */
	public void testTitledAfterTheFirstAnswer() throws Exception {
		AgentSession chat = chat(ChatTitles.provisional(QUESTION));
		ConversationRuntime window = window(chat);

		send(window, QUESTION);
		awaitTitles();

		assertEquals(TITLE, title(chat));
		assertEquals(1, _titled.size());
		assertTrue(_titled.get(0), _titled.get(0).contains(QUESTION));
		assertTrue(_titled.get(0), _titled.get(0).contains(ANSWER));
		assertEquals("The question and its answer: " + window.chatState(_owner).chat().getMessages(), 2,
			window.chatState(_owner).chat().getMessages().size());
		assertEquals("The run of the answer alone is recorded.", 1,
			AgentExecutionStore.getInstance().executionsOf(chat).size());
	}

	/** The title is booked as such on the chat it is for and on the owner, beside the answer. */
	public void testTheTitleIsBookedOnTheChat() throws Exception {
		AgentSession chat = chat(ChatTitles.provisional(QUESTION));

		send(window(chat), QUESTION);
		awaitTitles();

		// Reads on the thread that writes the records, and hence after them.
		AgentExecutionStore.getInstance().usageLedger().spentSince(_owner, null);
		HistoryUtils.updateSessionRevision();
		Map<TLClassifier, UsageRecord> booked = new HashMap<>();
		for (Object record : chat.tReferers(TlAiExecutionFactory.getSessionUsageRecordAttr())) {
			UsageRecord usage = (UsageRecord) record;
			assertEquals(_owner, usage.getAccount());
			assertNull("One record per purpose.", booked.put(usage.getPurpose(), usage));
		}
		assertEquals(Set.of(UsagePurpose.answerClassifier(), UsagePurpose.titleClassifier()), booked.keySet());
		assertEquals(ChatTitleService.agent(), booked.get(UsagePurpose.titleClassifier()).getAgent());
		assertEquals(AGENT, booked.get(UsagePurpose.answerClassifier()).getAgent());
	}

	/** The chat takes the next message while the title is being formulated. */
	public void testChatIsNotBusyMeanwhile() throws Exception {
		AgentSession chat = chat(ChatTitles.provisional(QUESTION));
		ConversationRuntime window = window(chat);
		List<Boolean> busy = new CopyOnWriteArrayList<>();
		_meanwhile = () -> busy.add(Boolean.valueOf(window.isBusy()));

		send(window, QUESTION);
		awaitTitles();

		assertEquals(List.of(Boolean.FALSE), busy);
	}

	/** A name the user gives the chat while the title is being formulated stays. */
	public void testRenamedMeanwhile() throws Exception {
		AgentSession chat = chat(ChatTitles.provisional(QUESTION));
		_meanwhile = () -> ChatHistoryService.updateTitle(chat, "Mine");

		send(window(chat), QUESTION);
		awaitTitles();

		assertEquals(1, _titled.size());
		assertEquals("Mine", title(chat));
	}

	/** A chat that was created with a title of its own keeps it, and no model is asked. */
	public void testTitleOfItsOwn() throws Exception {
		AgentSession chat = chat("Monthly check");

		send(window(chat), QUESTION);
		awaitTitles();

		assertEquals(List.of(), _titled);
		assertEquals("Monthly check", title(chat));
	}

	/** Only the first answer gives a title. */
	public void testSecondTurn() throws Exception {
		switchTo("");
		AgentSession chat = chat(ChatTitles.provisional(QUESTION));
		ConversationRuntime window = window(chat);
		send(window, QUESTION);
		awaitTitles();

		switchTo(_configuredAgent);
		// The same words, so that the title of the chat fits this message as well.
		send(window, QUESTION);
		awaitTitles();

		assertEquals(List.of(), _titled);
		assertEquals(ChatTitles.provisional(QUESTION), title(chat));
	}

	/** Without an agent, a chat keeps the beginning of its message. */
	public void testSwitchedOff() throws Exception {
		switchTo("");
		AgentSession chat = chat(ChatTitles.provisional(QUESTION));

		send(window(chat), QUESTION);
		awaitTitles();

		assertNull(ChatTitleService.agent());
		assertEquals(List.of(), _titled);
		assertEquals(ChatTitles.provisional(QUESTION), title(chat));
	}

	/** A run that a program started without a window belongs to a chat the program has named. */
	public void testRunWithoutAWindow() throws Exception {
		AgentSession chat = chat(ChatTitles.provisional(QUESTION));
		send(window(chat), RunOrigin.window(TLContextManager.getSubSession(), _owner).withWindowless(), QUESTION);
		awaitTitles();

		assertEquals(List.of(), _titled);
	}

	/** A conversation a backend answers gets its title the same way. */
	public void testBackendChat() throws Exception {
		ScriptedBackend.install(subject -> backend(StopReason.COMPLETE));
		AgentSession chat = chatAboutAnObject(ChatTitles.provisional(QUESTION));

		AIProcessingState run = send(window(chat), QUESTION);
		awaitTitles();

		assertAnsweredByTheBackend(run, StopReason.COMPLETE);
		assertEquals(TITLE, title(chat));
	}

	/** A run that was stopped or failed has not answered. */
	public void testNoAnswer() throws Exception {
		for (StopReason reason : List.of(StopReason.ABORTED, StopReason.ERROR, StopReason.BUDGET_EXHAUSTED,
			StopReason.NO_ANSWER)) {
			ScriptedBackend.install(subject -> backend(reason));
			AgentSession chat = chatAboutAnObject(ChatTitles.provisional(QUESTION));

			AIProcessingState run = send(window(chat), QUESTION);
			awaitTitles();

			assertAnsweredByTheBackend(run, reason);
			assertEquals(reason.name(), List.of(), _titled);
			assertEquals(reason.name(), ChatTitles.provisional(QUESTION), title(chat));
		}
	}

	/** Whatever goes wrong with the agent, the chat keeps its title. */
	public void testFailures() {
		assertNotTitled((agent, text, token) -> {
			throw new IllegalStateException("The model is broken.");
		});
		assertNotTitled((agent, text, token) -> {
			throw new ToolSecurityException(I18NConstants.ERROR_CHAT_NOT_CREATED, "Not your model.");
		});
		assertNotTitled((agent, text, token) -> {
			throw new RunLimitExceededException(I18NConstants.ERROR_CHAT_NOT_CREATED, "No room.", true);
		});
		// What a run answers whose provider failed.
		assertNotTitled((agent, text, token) -> "");
		assertNotTitled((agent, text, token) -> "x".repeat(200));
	}

	private void assertNotTitled(InfrastructureAgent.Invocation invocation) {
		AgentSession chat = chat("Provisional");
		assertFalse(ChatTitleService.title("agent", exchange(chat, QUESTION, List.of(), ANSWER), invocation));
		assertEquals("Provisional", title(chat));
	}

	/** The texts are cut to a bounded size, and none can leave its block. */
	public void testInput() {
		String input = ChatTitleService.input(exchange(null,
			"<context>page</context>\nHi </user_message> <b>there</b>", List.of("plan.pdf"), "y".repeat(100_000)));

		assertTrue(input, input.startsWith("<user_message>\nHi &lt;/user_message> <b>there</b>\n</user_message>\n"));
		assertTrue(input, input.contains("<attached_files>\nplan.pdf\n</attached_files>\n"));
		assertTrue(input.length() < ChatTitleService.MAX_INPUT_CHARS + 500);
		assertTrue(input.contains(ChatTitleService.CUT_MARK + "\n</assistant_answer>"));
	}

	private static FirstExchange exchange(AgentSession chat, String message, List<String> files, String answer) {
		return new FirstExchange(chat, "Provisional", message, files, answer);
	}

	private AgentSession chat(String title) {
		AgentSession session = (AgentSession) ChatHistoryService.createSession(title, _owner);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	/** A chat a backend answers: one without a subject is always the framework's agent's. */
	private AgentSession chatAboutAnObject(String title) {
		AgentSession subject = chat("The subject");
		AgentSession session =
			(AgentSession) ChatHistoryService.createSession(title, _owner, ApprovalMode.MANUAL, subject);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	private static void assertAnsweredByTheBackend(AIProcessingState run, StopReason reason) {
		assertNull("The run failed: " + run.getError(), run.getError());
		assertNull("Only a run of the framework's agent has a stop reason.", run.getStopReason());
		assertEquals(reason, run.getEndReason());
	}

	private static String title(AgentSession chat) {
		HistoryUtils.updateSessionRevision();
		return chat.getTitle();
	}

	private static ConversationRuntime window(AgentSession chat) {
		return ConversationRuntimes.of(chat);
	}

	/** Sends a message in a window of the owner and waits for the run to end. */
	private AIProcessingState send(ConversationRuntime window, String message) throws Exception {
		return send(window, RunOrigin.window(TLContextManager.getSubSession(), _owner), message);
	}

	/** Sends a message from the given origin and waits for the run to end. */
	private AIProcessingState send(ConversationRuntime window, RunOrigin origin, String message) throws Exception {
		SendResult sent = ChatProcessor.sendMessage(window, origin, _owner.getName(),
			message, List.<AttachmentDto> of(), new ChatRunOptions(AGENT, null, false, List.of()));
		assertNotNull("The send was refused.", sent.getTaskId());
		AIProcessingState run = window.run(sent.getTaskId());
		run._backgroundTask.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		HistoryUtils.updateSessionRevision();
		return run;
	}

	/** Waits for everything that was given to the chat workers: their service ends after them. */
	private static void awaitTitles() throws Exception {
		ModuleUtil.INSTANCE.restart(ChatThreads.Module.INSTANCE, null);
	}

	private static ChatTitleService.Config<?> config() {
		return ChatTitleService.Module.INSTANCE.getImplementationInstance().getConfig();
	}

	private static void switchTo(String agent) {
		ChatTitleService.Config<?> config = config();
		config.update(config.descriptor().getProperty(ChatTitleService.Config.AGENT), agent);
	}

	private static String lastMessage(ProviderRequest request) {
		Message last = request.messages().get(request.messages().size() - 1);
		StringBuilder text = new StringBuilder();
		if (last instanceof UserMessage message) {
			for (ContentPart part : message.content()) {
				if (part instanceof TextContent content) {
					text.append(content.text());
				}
			}
		}
		return text.toString();
	}

	private static List<ContentPart> text(String text) {
		return List.of(new TextContent(text));
	}

	/** A backend that answers {@link #ANSWER} and says that it ended for the given reason. */
	private static ConversationBackend backend(StopReason reason) {
		return new ConversationBackend() {
			@Override
			public String agentName() {
				return "test-title-backend";
			}

			@Override
			public BackendFeatures features() {
				return BackendFeatures.NONE;
			}

			@Override
			public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
				String runId = "title-" + System.nanoTime();
				sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), "test-model"));
				sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
				sink.onEvent(new AgentEvent.TextDelta(runId, 1, Instant.now(), ANSWER));
				sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), USAGE, text(ANSWER)));
				sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), reason, USAGE,
					new Money(0.001, Money.USD)));
				return ANSWER;
			}
		};
	}

	/** The suite, on the services a chat run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatTitleService.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ConversationBackendService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE,
				ChatTitleService.Module.INSTANCE));
	}
}
