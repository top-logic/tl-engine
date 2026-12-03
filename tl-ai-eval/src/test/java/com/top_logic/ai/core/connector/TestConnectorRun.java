/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.connector;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.subagent.SubagentWorkers;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.WaitingRun;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.interaction.Answer;
import com.top_logic.ai.core.interaction.Interactions;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * A test connector drives {@link ConnectorRun} as an application does, without another system.
 *
 * <p>
 * The agent {@code Eval_Connector} runs on the scripted model of the eval. Its write tool
 * {@code changeData} needs an approval; the test answers through
 * {@link Interactions#answer(String, Person, Answer)}, as a connector does after it proved the person
 * for the answer. The runs that write have the administrator as their person, who may use the write
 * tool; the rules that an administrator would pass anyway (the stop by the owner, the agent policy,
 * the read check of the subject) are shown with accounts that are no administrators.
 * </p>
 */
public class TestConnectorRun extends BasicTestCase {

	private static final String CONNECTOR = "test-chat";

	private static final String AGENT = "Eval_Connector";

	/** An agent the application runs for a person, which no person may talk to. */
	private static final String INFRASTRUCTURE_AGENT = "TL_PromptImprover";

	private static Person ben;

	private Person _root;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_root = PersonManager.getManager().getRoot();
		if (ben == null) {
			ben = TestPerson.createPerson("connector-ben");
		}
	}

	/**
	 * The approval of a write reaches the listener as a stored request addressed to the person, and
	 * their answer lets the tool run. Another account cannot answer it.
	 */
	public void testTheApprovalOfThePersonLetsTheToolRun() throws Exception {
		String title = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(title, "The ticket is created."));
		RecordingListener listener = new RecordingListener();

		ConnectorRun.start(request(_root, "approve-" + title, "Create the ticket."), listener);

		ConnectorRun.WaitingRequest asked = listener.nextWaiting();
		assertEquals(InteractionType.APPROVAL, asked.type());
		assertTrue(asked.toolName(), asked.toolName().endsWith("changeData"));
		assertEquals("DATA_WRITE", asked.toolMode());
		assertTrue(asked.arguments(), asked.arguments().contains(title));
		assertTrue("The deadline is ahead.", asked.deadline().isAfter(Instant.now()));
		assertTrue("The request is stored for the person before the listener hears of it.",
			WaitingRun.isPendingFor(_root, asked.requestId()));

		assertFalse("Another account cannot answer the request.",
			Interactions.answer(asked.requestId(), ben, new Answer.Approve()));
		assertTrue(Interactions.answer(asked.requestId(), _root, new Answer.Approve()));

		assertEquals(new RecordingListener.Ended(asked.requestId(), InteractionState.RESOLVED, "APPROVED"),
			listener.nextEnded());
		ConnectorRun.Outcome outcome = listener.outcome();
		assertEquals(outcome.errorMessage(), ExecutionStatus.COMPLETE, outcome.status());
		assertEquals("The ticket is created.", outcome.answer());
		assertEquals("The text pieces make the answer.", outcome.answer(), listener.text());
		assertTrue("The approved call ran.", ticketExists(title));

		List<Object> calls = listener.calls();
		assertEquals("The end of the run is the last call.", outcome, calls.get(calls.size() - 1));
		assertTrue("The request comes before its end.",
			calls.indexOf(asked) < calls.indexOf(listener.calls().stream()
				.filter(RecordingListener.Ended.class::isInstance).findFirst().orElseThrow()));
	}

	/** A decline with a comment reaches the model, and the call does not run. */
	public void testADeclineReachesTheModel() throws Exception {
		String title = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(title, "I did not create it."));
		RecordingListener listener = new RecordingListener();

		ConnectorRun.start(request(_root, "decline-" + title, "Create the ticket."), listener);
		ConnectorRun.WaitingRequest asked = listener.nextWaiting();
		assertTrue(Interactions.answer(asked.requestId(), _root, new Answer.Decline("Not this one.")));

		assertEquals(new RecordingListener.Ended(asked.requestId(), InteractionState.RESOLVED,
			"REJECTED: Not this one."), listener.nextEnded());
		assertEquals(ExecutionStatus.COMPLETE, listener.outcome().status());
		assertFalse("A declined call does not run.", ticketExists(title));
		List<ProviderRequest> sent = ScriptedProvider.requests();
		assertTrue("The model reads the comment.",
			String.valueOf(sent.get(sent.size() - 1).messages()).contains("Not this one."));
	}

	/** A question of the run reaches the listener with its shape, and the reply of the person goes on. */
	public void testAQuestionReachesTheListener() throws Exception {
		ScriptedProvider.install((request, turn) -> {
			if (lastMessage(request) instanceof ToolResultMessage result) {
				return Reply.text("You chose " + (String.valueOf(result).contains("Alpha") ? "Alpha" : "?") + ".");
			}
			return Reply.of(new ToolCall("call-ask-" + UUID.randomUUID(), "askUser",
				"{\"question\": \"Which project?\", \"header\": \"Clarify\", \"type\": \"choice\","
					+ " \"options\": \"[\\\"Alpha\\\", \\\"Beta\\\"]\", \"multiSelect\": true}"));
		});
		RecordingListener listener = new RecordingListener();

		ConnectorRun.start(request(_root, "question-" + UUID.randomUUID(), "Open the project."), listener);

		ConnectorRun.WaitingRequest asked = listener.nextWaiting();
		assertEquals(InteractionType.CHOICE, asked.type());
		assertEquals("Clarify", asked.header());
		assertEquals("Which project?", asked.prompt());
		assertTrue(asked.options(), asked.options().contains("Alpha"));
		assertTrue(asked.multiSelect());
		assertNull(asked.toolName());
		assertTrue(WaitingRun.isPendingFor(_root, asked.requestId()));

		assertTrue(Interactions.answer(asked.requestId(), _root, new Answer.Reply("Alpha", null)));

		RecordingListener.Ended ended = listener.nextEnded();
		assertEquals(asked.requestId(), ended.requestId());
		assertEquals(InteractionState.RESOLVED, ended.state());
		assertTrue(ended.resolution(), ended.resolution().contains("Alpha"));
		ConnectorRun.Outcome outcome = listener.outcome();
		assertEquals(ExecutionStatus.COMPLETE, outcome.status());
		assertEquals("You chose Alpha.", outcome.answer());
	}

	/**
	 * The person stops their run while it waits for their answer, by the owner rule of the stop:
	 * the run ends as cancelled, and so does its request. Another account cannot stop it.
	 */
	public void testThePersonStopsTheirRun() throws Exception {
		Person anna = TestPerson.createPerson("connector-anna-" + UUID.randomUUID());
		ScriptedProvider.install(asks());
		RecordingListener listener = new RecordingListener();
		ConnectorRun run = ConnectorRun.start(request(anna, "stop-" + UUID.randomUUID(), "Open the project."), listener);
		ConnectorRun.WaitingRequest asked = listener.nextWaiting();

		assertFalse("Another account may not stop the run.", run.stop(ben));
		assertTrue(run.stop(anna));

		assertEquals(new RecordingListener.Ended(asked.requestId(), InteractionState.CANCELLED, null),
			listener.nextEnded());
		assertEquals(ExecutionStatus.CANCELLED, listener.outcome().status());
		assertEquals("The stored request ends with the run.", InteractionState.CANCELLED.name(),
			WaitingRun.rowById(asked.requestId()).getState().getName());
		assertFalse("A stopped run is not told to stop again.", run.stop(anna));
	}

	/** A stop ends a waiting approval as cancelled, and the call never runs. */
	public void testAStopEndsAWaitingApprovalAsCancelled() throws Exception {
		String title = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(title, "Done."));
		RecordingListener listener = new RecordingListener();
		ConnectorRun run = ConnectorRun.start(request(_root, "stop-" + title, "Create the ticket."), listener);
		ConnectorRun.WaitingRequest asked = listener.nextWaiting();

		assertTrue(run.stop(_root));

		assertEquals(new RecordingListener.Ended(asked.requestId(), InteractionState.CANCELLED, null),
			listener.nextEnded());
		assertEquals(ExecutionStatus.CANCELLED, listener.outcome().status());
		assertEquals("The stored request ends with the run.", InteractionState.CANCELLED.name(),
			WaitingRun.rowById(asked.requestId()).getState().getName());
		assertFalse("A stopped run never runs the call.", ticketExists(title));
	}

	/**
	 * A next message with the same key continues the conversation: the model reads the earlier
	 * message and answer. The same key of another person is another conversation.
	 */
	public void testTheSameKeyContinuesTheConversation() throws Exception {
		ScriptedProvider.install((request, turn) -> Reply.text("Answer " + (turn + 1) + "."));
		String key = "follow-" + UUID.randomUUID();

		RecordingListener first = new RecordingListener();
		ConnectorRun firstRun = ConnectorRun.start(request(_root, key, "First question."), first);
		assertEquals("Answer 1.", first.outcome().answer());

		RecordingListener second = new RecordingListener();
		ConnectorRun secondRun = ConnectorRun.start(request(_root, key, "Second question."), second);
		assertEquals("Answer 2.", second.outcome().answer());
		assertEquals("One conversation, one handle.", firstRun.handle(), secondRun.handle());
		List<ProviderRequest> sent = ScriptedProvider.requests();
		String conversation = String.valueOf(sent.get(sent.size() - 1).messages());
		assertTrue(conversation, conversation.contains("First question.") && conversation.contains("Answer 1."));

		RecordingListener other = new RecordingListener();
		ConnectorRun otherRun = ConnectorRun.start(request(ben, key, "Third question."), other);
		assertEquals("Answer 1.", other.outcome().answer());
		assertFalse(firstRun.handle().equals(otherRun.handle()));
	}

	/** A tool approved for the conversation is not asked again in its next run. */
	public void testAToolApprovedForTheConversationIsNotAskedAgain() throws Exception {
		String key = "for-conversation-" + UUID.randomUUID();
		String firstTitle = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(firstTitle, "Created."));
		RecordingListener first = new RecordingListener();
		ConnectorRun.start(request(_root, key, "Create the first ticket."), first);
		ConnectorRun.WaitingRequest asked = first.nextWaiting();
		assertTrue(Interactions.answer(asked.requestId(), _root, new Answer.ApproveForConversation()));
		assertEquals(new RecordingListener.Ended(asked.requestId(), InteractionState.RESOLVED,
			"APPROVED_FOR_SESSION"), first.nextEnded());
		assertEquals(ExecutionStatus.COMPLETE, first.outcome().status());

		String secondTitle = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(secondTitle, "Created again."));
		RecordingListener second = new RecordingListener();
		ConnectorRun.start(request(_root, key, "Create the second ticket."), second);
		assertEquals(ExecutionStatus.COMPLETE, second.outcome().status());
		assertTrue("The call ran without a question.", ticketExists(secondTitle));
		assertFalse("Nothing was asked: " + second.calls(),
			second.calls().stream().anyMatch(ConnectorRun.WaitingRequest.class::isInstance));
	}

	/**
	 * The listener cannot answer a request: it is called on a thread of the run, and a run answers
	 * nothing. The person answers through the connector.
	 */
	public void testTheListenerCannotAnswer() throws Exception {
		String title = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(title, "Created."));
		CompletableFuture<Boolean> answeredByListener = new CompletableFuture<>();
		RecordingListener listener = new RecordingListener() {
			@Override
			public void requestWaiting(ConnectorRun.WaitingRequest request) {
				answeredByListener.complete(
					Boolean.valueOf(Interactions.answer(request.requestId(), _root, new Answer.Approve())));
				super.requestWaiting(request);
			}
		};

		ConnectorRun.start(request(_root, "listener-" + title, "Create the ticket."), listener);
		ConnectorRun.WaitingRequest asked = listener.nextWaiting();

		assertEquals(Boolean.FALSE, answeredByListener.get(RecordingListener.WAIT_SECONDS, TimeUnit.SECONDS));
		assertTrue("The request still waits.", WaitingRun.isPendingFor(_root, asked.requestId()));
		assertTrue(Interactions.answer(asked.requestId(), _root, new Answer.Approve()));
		assertEquals(ExecutionStatus.COMPLETE, listener.outcome().status());
		assertTrue(ticketExists(title));
	}

	/**
	 * The listener cannot stop the run: it is called on a thread of the run, and code of a run stops
	 * no run. The person stops it through the connector, on a thread of the connector.
	 */
	public void testTheListenerCannotStop() throws Exception {
		Person anna = TestPerson.createPerson("connector-anna-" + UUID.randomUUID());
		ScriptedProvider.install(asks());
		CompletableFuture<ConnectorRun> started = new CompletableFuture<>();
		CompletableFuture<Boolean> stoppedByListener = new CompletableFuture<>();
		RecordingListener listener = new RecordingListener() {
			@Override
			public void requestWaiting(ConnectorRun.WaitingRequest request) {
				try {
					stoppedByListener.complete(Boolean.valueOf(
						started.get(RecordingListener.WAIT_SECONDS, TimeUnit.SECONDS).stop(anna)));
				} catch (Exception ex) {
					stoppedByListener.completeExceptionally(ex);
				}
				super.requestWaiting(request);
			}
		};

		ConnectorRun run =
			ConnectorRun.start(request(anna, "listener-stop-" + UUID.randomUUID(), "Open the project."), listener);
		started.complete(run);
		ConnectorRun.WaitingRequest asked = listener.nextWaiting();

		assertEquals(Boolean.FALSE, stoppedByListener.get(RecordingListener.WAIT_SECONDS, TimeUnit.SECONDS));
		assertTrue("The request still waits.", WaitingRun.isPendingFor(anna, asked.requestId()));
		assertTrue(run.stop(anna));
		assertEquals(ExecutionStatus.CANCELLED, listener.outcome().status());
	}

	/** A listener that fails does not stop the run, and the person still answers. */
	public void testAFailingListenerDoesNotDisturbTheRun() throws Exception {
		String title = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(title, "Created."));
		RecordingListener listener = new RecordingListener() {
			@Override
			public void text(String piece) {
				throw new IllegalStateException("The channel is down.");
			}

			@Override
			public void requestWaiting(ConnectorRun.WaitingRequest request) {
				super.requestWaiting(request);
				throw new IllegalStateException("The channel is down.");
			}
		};

		ConnectorRun.start(request(_root, "failing-" + title, "Create the ticket."), listener);
		ConnectorRun.WaitingRequest asked = listener.nextWaiting();
		assertTrue(Interactions.answer(asked.requestId(), _root, new Answer.Approve()));

		assertEquals(ExecutionStatus.COMPLETE, listener.outcome().status());
		assertTrue(ticketExists(title));
	}

	/** A second message of a conversation while its run works is refused with a reason. */
	public void testABusyConversationIsRefused() throws Exception {
		String title = uniqueTitle();
		ScriptedProvider.install(writesThenAnswers(title, "Done."));
		String key = "busy-" + title;
		RecordingListener listener = new RecordingListener();
		ConnectorRun run = ConnectorRun.start(request(_root, key, "Create the ticket."), listener);
		listener.nextWaiting();
		try {
			assertRefused(I18NConstants.ERROR_CONVERSATION_BUSY, request(_root, key, "And another one."));
		} finally {
			run.stop(_root);
			listener.outcome();
		}
	}

	/**
	 * A start whose thread does not start fails, frees the conversation again, and keeps no session:
	 * a next message of the conversation starts.
	 */
	public void testAStartThatCannotRunLeavesNothingBehind() throws Exception {
		Person anna = TestPerson.createPerson("connector-no-thread-" + UUID.randomUUID());
		String key = "no-thread-" + UUID.randomUUID();
		try {
			ConnectorRun.start(request(anna, key, "Hello."), new RecordingListener(), job -> {
				throw new RejectedExecutionException("No thread is free.");
			});
			fail("The start must fail when its thread does not start.");
		} catch (RejectedExecutionException expected) {
			// The connector is told.
		}
		HistoryUtils.updateSessionRevision();
		assertEquals("The failed start keeps no session.", List.of(),
			AgentExecutionStore.getInstance().sessionsForOwner(anna, SessionKind.BACKGROUND));

		ScriptedProvider.install((request, turn) -> Reply.text("Hello."));
		RecordingListener listener = new RecordingListener();
		ConnectorRun.start(request(anna, key, "Hello again."), listener);
		assertEquals("The conversation is free again.", ExecutionStatus.COMPLETE, listener.outcome().status());
	}

	/** Who and what a connector run cannot be started for, each with its reason. */
	public void testRefusals() throws Exception {
		assertRefused(I18NConstants.ERROR_NO_PERSON, request(null, "refused", "Hello."));
		assertRefused(I18NConstants.ERROR_NO_PERSON,
			request(PersonManager.getManager().getAnonymous(), "refused", "Hello."));
		assertRefused(I18NConstants.ERROR_NO_MESSAGE, request(_root, "refused", " "));
		assertRefused(I18NConstants.ERROR_NO_CONNECTOR,
			new ConnectorRun.Request(" ", _root, AGENT, null, "refused", "Hello."));
		assertRefused(I18NConstants.ERROR_UNKNOWN_AGENT__AGENT.fill("Eval_NoSuchAgent"),
			new ConnectorRun.Request(CONNECTOR, _root, "Eval_NoSuchAgent", null, "refused", "Hello."));

		Person agentAccount = TestPerson.createPerson("connector-agent-account-" + UUID.randomUUID());
		Person locked = TestPerson.createPerson("connector-locked-" + UUID.randomUUID());
		ThreadContext.inSystemContext(TestConnectorRun.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				agentAccount.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				locked.setLocked(true);
				tx.commit();
			}
		});
		assertRefused(I18NConstants.ERROR_AGENT_ACCOUNT__ACCOUNT.fill(agentAccount.getName()),
			request(agentAccount, "refused", "Hello."));
		assertRefused(I18NConstants.ERROR_ACCOUNT_LOCKED__ACCOUNT.fill(locked.getName()),
			request(locked, "refused", "Hello."));
	}

	/** An agent that the agent policy does not let the person run is refused with its reason. */
	public void testAnAgentThePolicyDeniesIsRefused() {
		Person anna = TestPerson.createPerson("connector-denied-" + UUID.randomUUID());
		assertRefused(com.top_logic.ai.core.security.I18NConstants.AGENT_NOT_A_PERSONA__AGENT.fill(INFRASTRUCTURE_AGENT),
			new ConnectorRun.Request(CONNECTOR, anna, INFRASTRUCTURE_AGENT, null, "denied", "Hello."));
	}

	/**
	 * The run has a subject only if the person may read it: a conversation of another account is
	 * dropped, one of their own is kept.
	 */
	public void testASubjectThePersonMayNotReadIsDropped() {
		Person anna = TestPerson.createPerson("connector-subject-" + UUID.randomUUID());
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession foreign = store.createSession(SessionKind.CHAT, _root, "foreign subject");
		AgentSession own = store.createSession(SessionKind.CHAT, anna, "own subject");
		HistoryUtils.updateSessionRevision();

		assertNull("The person may not read the subject.", subjectOf(anna, foreign));
		assertEquals(own, subjectOf(anna, own));
	}

	private static TLObject subjectOf(Person person, TLObject subject) {
		return ConnectorRun.toolContext(person, "conversation", subject, ApprovalCallback.AUTO_APPROVE,
			new CancellationToken(), Set.of()).security().principal().subject();
	}

	/**
	 * The run acts as the person, names the entry point {@link RunEntryPoint#CONNECTOR}, and is no
	 * background run: the person answers what it asks. The person is also the initiator, not the
	 * account of the thread that builds the run.
	 */
	public void testTheRunIsAnAttendedRunOfThePerson() {
		ToolContext context = TLContextManager.<ToolContext, RuntimeException, RuntimeException> inPersonContext(ben,
			() -> ConnectorRun.toolContext(_root, "conversation", null, ApprovalCallback.AUTO_APPROVE,
				new CancellationToken(), Set.of("changeData")));

		RunPrincipal principal = context.security().principal();
		assertEquals(_root, principal.account());
		assertEquals(RunEntryPoint.CONNECTOR, principal.entryPoint());
		assertEquals("person:" + _root.getName(), principal.initiator());
		assertFalse(principal.background());
		assertFalse(context.security().isBackgroundRun());
		assertTrue("The person answers what the run asks.", context.attended());
		assertEquals(Set.of("changeData"), context.sessionApprovedTools());
	}

	/**
	 * The recorded run names the person whom the connector proved as its initiator, also when the
	 * thread that starts it runs as another account.
	 */
	public void testTheRecordedRunNamesTheProvedPerson() throws Exception {
		Person anna = TestPerson.createPerson("connector-initiator-" + UUID.randomUUID());
		ScriptedProvider.install((request, turn) -> Reply.text("Hello."));
		RecordingListener listener = new RecordingListener();

		TLContextManager.<ConnectorRun, RuntimeException, RuntimeException> inPersonContext(ben,
			() -> ConnectorRun.start(request(anna, "initiator-" + UUID.randomUUID(), "Hello."), listener));
		assertEquals(ExecutionStatus.COMPLETE, listener.outcome().status());

		HistoryUtils.updateSessionRevision();
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		List<AgentSession> sessions = store.sessionsForOwner(anna, SessionKind.BACKGROUND);
		assertEquals(1, sessions.size());
		List<AgentExecution> runs = store.executionsOf(sessions.get(0));
		assertEquals(1, runs.size());
		assertEquals("person:" + anna.getName(), runs.get(0).getInitiator());
	}

	private static void assertRefused(Object expectedKey, ConnectorRun.Request request) {
		try {
			ConnectorRun.start(request, new RecordingListener());
			fail("Expected a refusal: " + expectedKey);
		} catch (TopLogicException expected) {
			assertEquals(expectedKey, expected.getErrorKey());
		}
	}

	/** The model asks the person a question and waits. */
	private static Script asks() {
		return (request, turn) -> {
			if (lastMessage(request) instanceof ToolResultMessage) {
				return Reply.text("Thanks.");
			}
			return Reply.of(new ToolCall("call-ask-" + UUID.randomUUID(), "askUser",
				"{\"question\": \"Which project?\", \"header\": \"Clarify\", \"type\": \"text\"}"));
		};
	}

	private static ConnectorRun.Request request(Person person, String conversation, String message) {
		return new ConnectorRun.Request(CONNECTOR, person, AGENT, null, conversation, message);
	}

	/** The model writes a ticket with the given title, and answers once the call ended. */
	private static Script writesThenAnswers(String title, String answer) {
		return (request, turn) -> {
			if (lastMessage(request) instanceof ToolResultMessage) {
				return Reply.text(answer);
			}
			String script = "new(`pm:Ticket`)..set(`pm:Ticket#title`, \"" + title + "\")";
			return Reply.of(new ToolCall("call-" + UUID.randomUUID(), "changeData",
				"{\"script\": \"" + script.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}"));
		};
	}

	private static Message lastMessage(ProviderRequest request) {
		List<Message> messages = request.messages();
		return messages.get(messages.size() - 1);
	}

	private static String uniqueTitle() {
		return "Connector ticket " + UUID.randomUUID();
	}

	/** Whether a ticket with the given title is stored, read at the newest state of the database. */
	private static boolean ticketExists(String title) {
		HistoryUtils.updateSessionRevision();
		TLClass type = (TLClass) TLModelUtil.findType("pm:Ticket");
		for (TLObject ticket : MetaElementUtil.getAllInstancesOf(type, TLObject.class)) {
			if (title.equals(ticket.tValueByName("title"))) {
				return true;
			}
		}
		return false;
	}

	/** The suite, on the services a run passes through and the model-based security of the runs. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestConnectorRun.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				SubagentWorkers.Module.INSTANCE));
	}
}
