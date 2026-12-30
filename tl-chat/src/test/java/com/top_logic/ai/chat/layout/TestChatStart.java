/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.ApprovalChoice;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.history.ChatScriptFunctions;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.tools.ToolExecutions;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link ChatStart}: a conversation started on the server is about its subject from the
 * start, so that the backend resolved from the subject answers its first message, and its run
 * belongs to the conversation; and of the TL-Script functions {@code chatNew} and {@code chatStart}.
 */
public class TestChatStart extends BasicTestCase {

	private static final long TIMEOUT_MILLIS = 60_000;

	private static final TokenUsage USAGE = new TokenUsage(10, 5, 0, 0, 0);

	/** The tool that runs a script with an effect in a run. */
	private static final String CHANGE_DATA = "script-exec.changeData";

	private Person _owner;

	private Person _previousPerson;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = PersonManager.getManager().getRoot();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previousPerson = subSession.getPerson();
		subSession.setPerson(_owner);
	}

	@Override
	protected void tearDown() throws Exception {
		ScriptedBackend.reset();
		TLContextManager.getSubSession().setPerson(_previousPerson);
		super.tearDown();
	}

	/**
	 * The first message of a conversation started about an object is answered by the backend that
	 * answers conversations about that object, in the conversation's runtime.
	 */
	public void testFirstMessageIsAnsweredByTheSubjectsBackend() throws Exception {
		TLObject subject = persistedObject("the object the order is about");
		AtomicReference<BackendTurn> received = new AtomicReference<>();
		ConversationBackend backend = backend(turn -> {
			received.set(turn);
			return "Done.";
		});
		ScriptedBackend.install(about -> about.equals(subject) ? backend : null);

		TLSubSessionContext window = TLContextManager.getSubSession();
		AgentSession session = ChatStart.start(window, _owner, subject, "  Do the work.  ");

		assertEquals(subject, session.getSubject());
		assertEquals("Do the work.", session.getTitle());
		ConversationRuntime runtime = ConversationRuntimes.of(session);
		awaitIdle(runtime);

		BackendTurn turn = received.get();
		assertNotNull("The first message was not answered by the subject's backend.", turn);
		assertEquals("Do the work.", turn.text());
		assertEquals(session, turn.session());
		List<String> texts =
			runtime.chatState(_owner).chat().getMessages().stream().map(ChatMessage::getText).toList();
		assertTrue("Messages: " + texts, texts.contains("Done."));
		List<AgentExecution> executions = AgentExecutionStore.getInstance().executionsOf(session);
		assertEquals("Executions: " + executions, 1, executions.size());
		assertEquals("test-start-backend", executions.get(0).getAgentName());
	}

	/**
	 * {@code chatNew(subject, text)} gives a new conversation whose composer holds the text for the
	 * account that asked, and for nobody else.
	 */
	public void testChatNewPutsTheTextIntoTheDraftOfTheAccount() throws Exception {
		TLObject subject = persistedObject("the object the question is about");

		TLObject created = ChatScriptFunctions.newChat(subject, "How is it going?");

		assertTrue("The conversation is new: its first message stores it.", created.tTransient());
		assertEquals(subject, created.tValueByName("subject"));
		ConversationRuntime runtime = ConversationRuntimes.of(created);
		assertEquals("How is it going?", runtime.draft(_owner));
		Person other = TestPerson.createPerson("chat-new-other");
		assertEquals("Another account has its own draft.", "", runtime.draft(other));

		TLObject empty = ChatScriptFunctions.newChat(null, null);
		assertEquals("", ConversationRuntimes.of(empty).draft(_owner));
	}

	/** {@code chatStart(subject, text)} stores the conversation and starts its run. */
	public void testChatStartStartsARun() throws Exception {
		ScriptedBackend.install(about -> backend(turn -> "Started."));
		TLObject subject = persistedObject("the object of the started chat");

		AgentSession session = ChatScriptFunctions.start(subject, "Begin.");

		assertEquals(subject, session.getSubject());
		ConversationRuntime runtime = ConversationRuntimes.of(session);
		awaitIdle(runtime);
		List<String> texts =
			runtime.chatState(_owner).chat().getMessages().stream().map(ChatMessage::getText).toList();
		assertTrue("Messages: " + texts, texts.contains("Started."));
	}

	/** A conversation started on the server starts with the person's last choice of the auto-approve switch. */
	public void testChatStartTakesThePersonsChoice() throws Exception {
		ScriptedBackend.install(about -> backend(turn -> "Started."));
		ApprovalChoice.save(ApprovalMode.AUTO_APPROVE);
		try {
			AgentSession session = ChatScriptFunctions.start(persistedObject("the object of the chosen mode"), "Begin.");

			ConversationRuntime runtime = ConversationRuntimes.of(session);
			awaitIdle(runtime);
			assertEquals(ApprovalMode.AUTO_APPROVE, runtime.chatState(_owner).approvalMode());
			assertEquals(ApprovalMode.AUTO_APPROVE, AgentExecutionStore.approvalModeOf(session));
		} finally {
			ApprovalChoice.save(ApprovalMode.MANUAL);
		}
	}

	/** An empty order starts nothing. */
	public void testEmptyMessageIsRefused() {
		try {
			ChatStart.start(TLContextManager.getSubSession(), _owner, null, "   ");
			fail("An empty message was accepted.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_EMPTY_MESSAGE, ex.getErrorKey());
		}
	}

	/**
	 * A tool of a background run cannot start a chat: the chat run would be attended, and the
	 * background allowlist would not bound it. The allowlist admits everything here, so the refusal is
	 * the one of the start.
	 */
	public void testRefusedInAToolOfABackgroundRun() throws Exception {
		int before = ChatHistoryService.getSessionsForUser(_owner).size();
		withEverythingOnTheBackgroundAllowlist(() -> inWindowOfTheOwner(() -> {
			SecurityContext background = RunSecurity.contextFor(new RunPrincipal(_owner, RunEntryPoint.MCP, true));
			try {
				ToolResult result = changeData(background, "chatStart(null, \"Do the work.\")");
				fail("A tool of a background run started a chat: " + result.text());
			} catch (RuntimeException ex) {
				assertTrue("The refusal must be the one of the start: " + ex,
					hasErrorKey(ex, I18NConstants.ERROR_STARTED_IN_BACKGROUND_RUN));
			}
		}));
		HistoryUtils.updateSessionRevision();
		assertEquals("No chat may be created.", before, ChatHistoryService.getSessionsForUser(_owner).size());
	}

	/** A tool of a run that a person can approve starts a chat as before. */
	public void testStartedInAToolOfAnAttendedRun() throws Exception {
		ScriptedBackend.install(session -> backend(turn -> "Ok."));
		List<TLObject> before = ChatHistoryService.getSessionsForUser(_owner);
		inWindowOfTheOwner(() -> {
			SecurityContext attended = RunSecurity.contextFor(new RunPrincipal(_owner, RunEntryPoint.CHAT, false));

			ToolResult result = changeData(attended, "chatStart(null, \"Hello\")");

			assertFalse(result.text(), result.failed());
		});
		HistoryUtils.updateSessionRevision();
		List<TLObject> after = new ArrayList<>(ChatHistoryService.getSessionsForUser(_owner));
		after.removeAll(before);
		assertEquals("The tool started one chat.", 1, after.size());
		awaitIdle(ConversationRuntimes.of(after.get(0)));
	}

	/**
	 * Runs the given test in a window of the owner with the access checks on, as a tool call of a
	 * run executes: {@code changeData} refuses a system context.
	 */
	private void inWindowOfTheOwner(TestBody test) throws InterruptedException {
		TLContextManager.<Void, InterruptedException, RuntimeException> inPersonContext(_owner, () -> {
			test.run();
			return null;
		});
	}

	/** A part of a test, which may wait for a run. */
	private interface TestBody {
		void run() throws InterruptedException;
	}

	/** Runs the given script with {@code changeData}, as a tool call of the run of the given context. */
	private static ToolResult changeData(SecurityContext security, String script) {
		Tool tool = ToolRegistryService.getInstance().getTool(CHANGE_DATA);
		assertNotNull("The tool '" + CHANGE_DATA + "' must be registered.", tool);
		Map<String, Object> args = new HashMap<>();
		args.put("script", script);
		args.put("dryRun", Boolean.FALSE);
		return ToolExecutions.execute(tool, args, new ToolContext(security, ApprovalCallback.AUTO_APPROVE));
	}

	/** Whether the given failure, or one of its causes, carries the given message key. */
	private static boolean hasErrorKey(Throwable failure, ResKey key) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof TopLogicException refusal && key.equals(refusal.getErrorKey())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Runs the given test with a background allowlist that admits every capability, so that a
	 * background run may execute a script with {@code changeData}.
	 */
	private static void withEverythingOnTheBackgroundAllowlist(TestBody test) throws Exception {
		// The saved policy, not the running one: a restart reads the saved one.
		ToolAccessPolicy policy = AiToolAccessService.savedPolicy();
		ToolAccessPolicy.BackgroundAllowlist before = policy.getBackgroundAllowlist();
		ToolAccessPolicy.BackgroundAllowlist everything =
			TypedConfiguration.newConfigItem(ToolAccessPolicy.BackgroundAllowlist.class);
		everything.setAll(true);
		policy.setBackgroundAllowlist(everything);
		ModuleUtil.INSTANCE.restart(AiToolAccessService.Module.INSTANCE, null);
		try {
			test.run();
		} finally {
			policy.setBackgroundAllowlist(before);
			ModuleUtil.INSTANCE.restart(AiToolAccessService.Module.INSTANCE, null);
		}
	}

	private static void awaitIdle(ConversationRuntime runtime) throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (runtime.isBusy()) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			TimeUnit.MILLISECONDS.sleep(20);
		}
		HistoryUtils.updateSessionRevision();
	}

	private static ConversationBackend backend(Answer answer) {
		return new ConversationBackend() {
			@Override
			public String agentName() {
				return "test-start-backend";
			}

			@Override
			public BackendFeatures features() {
				return BackendFeatures.NONE;
			}

			@Override
			public String send(BackendTurn turn, AgentEventListener sink,
					CancellationToken cancel) {
				String text = answer.answer(turn);
				String runId = "start-" + System.nanoTime();
				sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), "test-model"));
				sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
				sink.onEvent(new AgentEvent.TextDelta(runId, 1, Instant.now(), text));
				sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), USAGE,
					List.of(new TextContent(text))));
				sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, USAGE,
					new Money(0.001, Money.USD)));
				return text;
			}
		};
	}

	/** What the backend of a test answers to a message. */
	private interface Answer {
		String answer(BackendTurn turn);
	}

	/** Any persisted object will do as the host's own subject. */
	private TLObject persistedObject(String title) {
		TLObject object = ChatHistoryService.createSession(title, _owner);
		HistoryUtils.updateSessionRevision();
		return object;
	}

	/** The suite, on the services a chat run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatStart.class),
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
				ChatThreads.Module.INSTANCE));
	}
}
