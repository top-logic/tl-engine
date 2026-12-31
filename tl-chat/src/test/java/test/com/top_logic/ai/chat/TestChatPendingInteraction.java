/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.ai.chat.TestChatCancelOwnership.Window;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.AccountRuns;
import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.chat.api.messages.ChatStatusReply;
import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatWindowsInteractionListener;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.ChatRuns;
import com.top_logic.ai.chat.layout.ChatState;
import com.top_logic.ai.chat.view.ChatCommandDriver;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.approval.InteractionAsker;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * That a pending approval or question belongs to the account, not to the browser window whose run
 * asked it (issue #393).
 *
 * <p>
 * A run parks its thread on a future in the {@link UserInteractionStore} of one
 * {@link AIProcessingState}. An answer that looked the request up among the runs of the window it
 * arrived from would leave a second tab - or a reloaded page, which is a new window - seeing the
 * pending request in its {@code run_state} frame without being able to answer it: the answer would
 * be dropped, and the run would stay parked until its timeout. The request is therefore found among
 * the runs of the account.
 * </p>
 *
 * <p>
 * Each test here gives window A a run with a pending approval, then answers from a
 * <em>different</em> conversation - which is what a second tab, a reload and a new login all are to
 * the server - and asserts against the future the agent thread would be parked on. Ownership is the
 * other half: an answer from another account must leave that future exactly as it was.
 * </p>
 *
 * <p>
 * The answer is the {@link ChatControl#CMD_RESPOND} command, run as the browser sends it
 * ({@link ChatCommandDriver}). The run is set up the way {@code ChatProcessor} sets one up - a
 * state, a store, and the registration that names the responder - because starting a real agent
 * would need a provider, a model and a tool catalog to ask about something the command decides on
 * its own. The store tells the windows of the account as {@code ChatProcessor} has it do
 * ({@link ChatWindowsInteractionListener}).
 * </p>
 */
public class TestChatPendingInteraction extends BasicTestCase {

	private static Person anna;

	private static Person ben;

	private static TLObject annasChat;

	/** The windows of the test, each a conversation the commands are sent from. */
	private final List<Window> _windows = new ArrayList<>();

	/** The window the run was started in. */
	private Window _windowA;

	/** The run of window A, as {@code ChatProcessor} would have left it while it waits. */
	private AIProcessingState _run;

	/** The future the agent thread is parked on. */
	private UserInteractionStore _store;

	/** The id of the approval the run is waiting for. */
	private String _requestId;

	/** The run's task id, the key it is registered under. */
	private String _taskId;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-who-approves");
			ben = TestPerson.createPerson("ben-who-may-not");
			annasChat = ChatHistoryService.createSession("Annas Chat", anna);
		}

		_windowA = newWindow(anna);

		_store = new UserInteractionStore();
		_store.addListener(new ChatWindowsInteractionListener(anna, ConversationRuntimes.of(chatId())));
		_run = new AIProcessingState();
		_taskId = UUID.randomUUID().toString();
		_run.setCurrentTaskId(_taskId);
		_run.setSessionId(chatId());
		_run.setUserInteractionStore(_store);
		ChatRuns.add(ConversationRuntimes.of(chatId()), _run);

		_requestId = UUID.randomUUID().toString();
		_store.registerApproval(new ApprovalRequest(_requestId, "createObject",
			"call-1", Map.of(), ToolMode.DATA_WRITE, "Creates a contract.", Duration.ofMinutes(30)));

		PendingInteractionRegistry.register(_taskId, anna, ConversationRuntimes.of(_run.getSessionId()), _run);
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

	/** The window that started the run can still answer it - the fix takes nothing away. */
	public void testTheRunsOwnWindowAnswers() throws Exception {
		assertEquals(ChatControl.STATUS_OK, respond(_windowA, anna, "APPROVED"));

		assertEquals("APPROVED", answer().response());
	}

	/**
	 * A second tab of the same login answers what the first tab's run is waiting for.
	 *
	 * <p>
	 * The bug of #393: a lookup that started from the window the answer arrived from found no store
	 * and dropped the answer.
	 * </p>
	 */
	public void testASecondWindowAnswers() throws Exception {
		assertEquals(ChatControl.STATUS_OK, respond(newWindow(anna), anna, "APPROVED"));

		assertEquals("The run must have been unparked by the other window's answer.",
			"APPROVED", answer().response());
	}

	/**
	 * A reloaded page answers what the run before the reload is waiting for.
	 *
	 * <p>
	 * A reload that lands in a new window is the same thing to this servlet as a second tab, with
	 * one difference worth pinning: the window the run belongs to is gone, so nothing but the
	 * account can lead back to the parked run.
	 * </p>
	 */
	public void testAReloadedPageAnswers() throws Exception {
		Window afterReload = newWindow(anna);

		assertEquals(ChatControl.STATUS_OK, respond(afterReload, anna, "REJECTED"));

		assertEquals("REJECTED", answer().response());
	}

	/** A rejection comment reaches the run from another window as it does from its own. */
	public void testAnotherWindowsRejectionCarriesItsComment() throws Exception {
		Map<String, Object> arguments = answering(_requestId, "REJECTED");
		arguments.put(ChatControl.ARG_COMMENT, "Falscher Vertrag.");

		assertEquals(ChatControl.STATUS_OK, status(newWindow(anna).command(anna, ChatControl.CMD_RESPOND, arguments)));

		InteractionAnswer answer = answer();
		assertEquals("REJECTED", answer.response());
		assertEquals("Falscher Vertrag.", answer.comment());
	}

	/** Another account may not answer - not from its own window, and not by naming the id. */
	public void testAnotherAccountMayNotAnswer() throws Exception {
		assertEquals(ChatControl.STATUS_IGNORED, respond(newWindow(ben), ben, "APPROVED"));

		assertTrue("Ben's answer must not have unparked Anna's run, the request must still be hers to answer.",
			_run.getUserInteractionStore().isPending(_requestId));
	}

	/** What another account is told is what anyone is told about a request that is not pending. */
	public void testAForeignAnswerLooksLikeALateOne() throws Exception {
		Map<String, Object> foreign =
			newWindow(ben).command(ben, ChatControl.CMD_RESPOND, answering(_requestId, "APPROVED"));

		runEnded();
		Map<String, Object> late =
			_windowA.command(anna, ChatControl.CMD_RESPOND, answering(_requestId, "APPROVED"));

		assertEquals("Telling the two apart would say which request ids exist.", late, foreign);
	}

	/** An answer to a run that has since ended is a no-op, not a failure. */
	public void testALateAnswerIsIgnored() throws Exception {
		runEnded();

		assertEquals(ChatControl.STATUS_IGNORED, respond(_windowA, anna, "APPROVED"));

		assertTrue("The late answer must not have ended the request.", _store.isPending(_requestId));
	}

	/**
	 * "Approve for this session" is remembered in the run's own chat, whatever window answers.
	 *
	 * <p>
	 * The set the chat's next runs are given is the one of the chat the run was sent in, which every
	 * window showing the chat shares.
	 * </p>
	 */
	public void testSessionApprovalIsRememberedInTheRunsChat() throws Exception {
		// What a send gives its run: the state of the chat the window showed.
		HistoryUtils.updateSessionRevision();
		_run.setChatState(chat());
		Window windowB = newWindow(anna);
		Map<String, Object> arguments = answering(_requestId, "APPROVED_FOR_SESSION");

		assertEquals(ChatControl.STATUS_OK, status(windowB.command(anna, ChatControl.CMD_RESPOND, arguments)));

		assertTrue("The run's own chat holds the set its next runs are given.",
			chat().approvedTools().contains("createObject"));
	}

	/**
	 * The same answer for a tool that asks at every call approves the one call and is remembered
	 * nowhere: a window that still sends it - an old page, another way of the application - opens no
	 * way past the question.
	 */
	public void testSessionApprovalOfAToolThatAsksAtEveryCallHoldsForTheCall() throws Exception {
		HistoryUtils.updateSessionRevision();
		_run.setChatState(chat());
		String requestId = UUID.randomUUID().toString();
		_store.registerApproval(new ApprovalRequest(requestId, "sendReport", "call-2", Map.of(), ToolMode.EXTERNAL,
			"Sends a report.", null, Duration.ofMinutes(30), true));

		assertEquals(ChatControl.STATUS_OK, status(
			_windowA.command(anna, ChatControl.CMD_RESPOND, answering(requestId, "APPROVED_FOR_SESSION"))));

		assertEquals("APPROVED", _store.await(requestId, Duration.ZERO).response());
		assertFalse("The next run must ask again.", chat().approvedTools().contains("sendReport"));
	}

	/** The answer of the chat window reaches the run with the way it came. */
	public void testTheChatWindowNamesItsWay() throws Exception {
		assertEquals(ChatControl.STATUS_OK, respond(newWindow(anna), anna, "APPROVED"));

		assertEquals(AccountRuns.ANSWERED_IN_CHAT, answer().answeredVia());
	}

	/**
	 * Only the first answer ends the request; every later one, and one of another account before it,
	 * gets the same <code>false</code>.
	 */
	public void testOnlyTheFirstAnswerEndsTheRequest() {
		assertFalse(AccountRuns.respond(ben, _requestId, "APPROVED", null, null, AccountRuns.ANSWERED_IN_CHAT));
		assertTrue(_store.isPending(_requestId));

		assertTrue(AccountRuns.respond(anna, _requestId, "REJECTED", "Nein.", null, "messenger"));
		assertFalse(AccountRuns.respond(anna, _requestId, "APPROVED", null, null, AccountRuns.ANSWERED_IN_CHAT));

		InteractionAnswer answer = answer();
		assertEquals("REJECTED", answer.response());
		assertEquals("Nein.", answer.comment());
		assertEquals("messenger", answer.answeredVia());
	}

	/** An answer that is no decision on an approval is refused, and the approval stays open. */
	public void testAnUnfittingDecisionIsRefused() {
		for (String unfitting : new String[] { "Nordics", "REJECTED:Zu teuer.", "approved", "", null }) {
			try {
				AccountRuns.respond(anna, _requestId, unfitting, null, null, AccountRuns.ANSWERED_IN_CHAT);
				fail("Not a decision on an approval: " + unfitting);
			} catch (IllegalArgumentException expected) {
				assertTrue("A refused answer must leave the request open: " + unfitting,
					_store.isPending(_requestId));
			}
		}

		assertTrue(AccountRuns.respond(anna, _requestId, "APPROVED", null, null, AccountRuns.ANSWERED_IN_CHAT));
	}

	/** An answer that does not say how it came is refused, and the request stays open. */
	public void testAnAnswerNamesItsWay() {
		for (String way : new String[] { null, "", " " }) {
			try {
				AccountRuns.respond(anna, _requestId, "APPROVED", null, null, way);
				fail("An answer without a way must be refused: '" + way + "'");
			} catch (IllegalArgumentException expected) {
				assertTrue(_store.isPending(_requestId));
			}
		}
	}

	/** A question takes any text, and refuses none at all. */
	public void testAQuestionTakesAnyTextButNotNone() {
		UserInteractionRequest question = _store.createRequest("Which region?", "Clarify", "text", List.of(), false);
		try {
			AccountRuns.respond(anna, question.getId(), null, null, null, AccountRuns.ANSWERED_IN_CHAT);
			fail("A question needs an answer.");
		} catch (IllegalArgumentException expected) {
			assertTrue(_store.isPending(question.getId()));
		}

		assertTrue(AccountRuns.respond(anna, question.getId(), "APPROVED", null, null, AccountRuns.ANSWERED_IN_CHAT));
		assertEquals("APPROVED", _store.await(question.getId(), Duration.ZERO).response());
	}

	/**
	 * Of two answers at the same time, the one that loses does not approve its tool for the chat,
	 * and the request ends once.
	 *
	 * <p>
	 * The second answer comes while the first one ends the request: after the store took the request,
	 * before it let the run go.
	 * </p>
	 */
	public void testTheLosingAnswerApprovesNothing() throws Exception {
		Racing race = race("REJECTED", "APPROVED_FOR_SESSION");

		assertFalse("The second answer must not count.", race.secondAnswered());
		assertEquals("REJECTED", answer().response());
		assertFalse("The loser's approval for this chat must not take effect.",
			chat().approvedTools().contains("createObject"));
		assertEquals("The request ended once.", 1, race.ends());
	}

	/** The winner's approval for this chat takes effect, whatever the loser answered. */
	public void testTheWinningAnswerApprovesItsTool() throws Exception {
		Racing race = race("APPROVED_FOR_SESSION", "REJECTED");

		assertFalse(race.secondAnswered());
		assertEquals("APPROVED_FOR_SESSION", answer().response());
		assertTrue(chat().approvedTools().contains("createObject"));
		assertEquals(1, race.ends());
	}

	/**
	 * Gives the second of two answers at the same time: while the store ends the request with the
	 * first one.
	 */
	private static final class Racing implements InteractionListener {

		private final String _second;

		private int _ends;

		private boolean _secondAnswered;

		Racing(String second) {
			_second = second;
		}

		@Override
		public void ended(String requestId, InteractionAnswer answer) {
			_ends++;
			if (_ends == 1) {
				_secondAnswered =
					AccountRuns.respond(anna, requestId, _second, null, null, AccountRuns.ANSWERED_IN_CHAT);
			}
		}

		/** How often the store ended the request. */
		int ends() {
			return _ends;
		}

		/** Whether the second answer ended the request. */
		boolean secondAnswered() {
			return _secondAnswered;
		}
	}

	/** Answers the run's approval with the first response, and with the second while the first ends it. */
	private Racing race(String first, String second) throws Exception {
		HistoryUtils.updateSessionRevision();
		_run.setChatState(chat());
		Racing racing = new Racing(second);
		_store.addListener(racing);

		assertTrue(AccountRuns.respond(anna, _requestId, first, null, null, AccountRuns.ANSWERED_IN_CHAT));
		return racing;
	}

	/**
	 * Every window of the account showing the chat is told that the approval was answered, the run's own window too,
	 * and a window opened after the approval was asked.
	 */
	public void testEveryWindowIsToldOfAnAnswer() throws Exception {
		Watching watching = watch(anna);
		Watching runsOwnWindow = watch(anna);
		try {
			assertEquals(ChatControl.STATUS_OK, respond(newWindow(anna), anna, "APPROVED_FOR_SESSION"));

			assertEquals(List.of(_requestId + " APPROVED_FOR_SESSION"), watching.resolved());
			assertEquals(List.of(_requestId + " APPROVED_FOR_SESSION"), runsOwnWindow.resolved());
		} finally {
			watching.close();
			runsOwnWindow.close();
		}
	}

	/** Every window of the account showing the chat is told that nobody answered the approval in time. */
	public void testEveryWindowIsToldOfATimeout() throws Exception {
		Watching watching = watch(anna);
		Watching runsOwnWindow = watch(anna);
		try {
			assertEquals(InteractionState.TIMED_OUT, _store.await(_requestId, Duration.ofMillis(1)).state());

			assertEquals(List.of(_requestId + " TIMED_OUT"), watching.resolved());
			assertEquals(List.of(_requestId + " TIMED_OUT"), runsOwnWindow.resolved());
		} finally {
			watching.close();
			runsOwnWindow.close();
		}
	}

	/** Every window of the account showing the chat is told that the run was stopped while the approval was open. */
	public void testEveryWindowIsToldOfAStop() throws Exception {
		Watching watching = watch(anna);
		Watching runsOwnWindow = watch(anna);
		try {
			assertEquals(InteractionState.CANCELLED, stopped(_store, _requestId).state());

			assertEquals(List.of(_requestId + " CANCELLED"), watching.resolved());
			assertEquals(List.of(_requestId + " CANCELLED"), runsOwnWindow.resolved());
		} finally {
			watching.close();
			runsOwnWindow.close();
		}
	}

	/** Every window is told how a question ended, but not what the answer was. */
	public void testEveryWindowIsToldTheEndOfAQuestion() throws Exception {
		Watching watching = watch(anna);
		Watching runsOwnWindow = watch(anna);
		try {
			String answered = _store.createRequest("Which region?", "Clarify", "text", List.of(), false).getId();
			String late = _store.createRequest("Which year?", "Clarify", "text", List.of(), false).getId();
			String stopped = _store.createRequest("Which team?", "Clarify", "text", List.of(), false).getId();

			assertEquals(ChatControl.STATUS_OK,
				status(newWindow(anna).command(anna, ChatControl.CMD_RESPOND, answering(answered, "Nordics"))));
			_store.await(late, Duration.ofMillis(1));
			stopped(_store, stopped);

			List<String> expected = List.of(answered + " RESOLVED", late + " TIMED_OUT", stopped + " CANCELLED");
			assertEquals(expected, watching.resolved());
			assertEquals(expected, runsOwnWindow.resolved());
		} finally {
			watching.close();
			runsOwnWindow.close();
		}
	}

	/**
	 * The windows are told the end of a background subagent's request, once, also when several windows
	 * of the account listen to its registry.
	 */
	public void testEveryWindowIsToldTheEndOfASubagentsRequest() throws Exception {
		runEnded();
		SubagentJob job = new SubagentJob("sa-4", "researcher", "find X", new CancellationToken());
		SubagentJobRegistry.Listener windowA =
			PendingInteractionRegistry.subagentListener(anna, ConversationRuntimes.of(chatId()), chatId());
		SubagentJobRegistry.Listener windowB =
			PendingInteractionRegistry.subagentListener(anna, ConversationRuntimes.of(chatId()), chatId());
		windowA.started(job);
		windowB.started(job);
		Watching watching = watch(anna);
		try {
			UserInteractionRequest question =
				job.interactionStore().createRequest("Which region?", "Clarify", "text", List.of(), false);
			ApprovalRequest approval = new ApprovalRequest(UUID.randomUUID().toString(), "createObject",
				"call-2", Map.of(), ToolMode.DATA_WRITE, "Creates a contract.", Duration.ofMinutes(30));
			job.interactionStore().registerApproval(approval);

			assertTrue(AccountRuns.respond(anna, question.getId(), "Nordics", null, null, "messenger"));
			stopped(job.interactionStore(), approval.approvalRequestId());

			assertEquals(List.of(question.getId() + " RESOLVED", approval.approvalRequestId() + " CANCELLED"),
				watching.resolved());
		} finally {
			watching.close();
			windowA.finished(job);
			windowB.finished(job);
		}
	}

	/**
	 * Another account's window is told how an approval ended, which its transcript shows, and
	 * nothing of a question, which it does not show.
	 */
	public void testAnotherAccountsWindowIsToldTheEndOfAnApprovalOnly() throws Exception {
		Watching bens = watch(ben);
		try {
			String question = _store.createRequest("Which region?", "Clarify", "text", List.of(), false).getId();
			assertEquals("Ben cannot decide.", ChatControl.STATUS_IGNORED, respond(newWindow(ben), ben, "APPROVED"));
			assertTrue(_store.isPending(_requestId));

			assertTrue(AccountRuns.respond(anna, question, "Nordics", null, null, "messenger"));
			assertEquals(ChatControl.STATUS_OK, respond(newWindow(anna), anna, "APPROVED"));

			assertEquals(List.of(_requestId + " APPROVED"), bens.resolved());
		} finally {
			bens.close();
		}
	}

	/**
	 * A background subagent's question, asked after the turn that started it has ended, is answered
	 * from any window of the account (issue #695).
	 *
	 * <p>
	 * The run is gone from the register by then, and its store with it; the question waits in the
	 * job's own store, which {@link PendingInteractionRegistry#subagentListener} registered when the
	 * job started.
	 * </p>
	 */
	public void testASubagentsQuestionAfterTheTurnEndedIsAnswered() throws Exception {
		runEnded();
		SubagentJob job = new SubagentJob("sa-1", "researcher", "find X", new CancellationToken());
		SubagentJobRegistry.Listener listener =
			PendingInteractionRegistry.subagentListener(anna, ConversationRuntimes.of(chatId()), chatId());
		listener.started(job);
		try {
			UserInteractionRequest question =
				job.interactionStore().createRequest("Which region?", "Clarify", "text", List.of(), false);
			assertEquals("The question names the subagent that asks.",
				new InteractionAsker("sa-1", "researcher"), question.getAskedBy());
			assertEquals("The chat lists the subagent's store for its conversation.",
				List.of(job.interactionStore()), PendingInteractionRegistry.subagentStores(anna, chatId()));

			assertEquals(ChatControl.STATUS_OK, status(newWindow(anna).command(anna, ChatControl.CMD_RESPOND,
				answering(question.getId(), "Nordics"))));

			assertEquals("The subagent must have been unparked by the answer.", "Nordics",
				job.interactionStore().await(question.getId(), Duration.ZERO).response());
		} finally {
			listener.finished(job);
		}
	}

	/** Another account may not answer a subagent's question, and does not see its store. */
	public void testAnotherAccountMayNotAnswerASubagent() throws Exception {
		SubagentJob job = new SubagentJob("sa-2", "researcher", "find X", new CancellationToken());
		SubagentJobRegistry.Listener listener =
			PendingInteractionRegistry.subagentListener(anna, ConversationRuntimes.of(chatId()), chatId());
		listener.started(job);
		try {
			UserInteractionRequest question =
				job.interactionStore().createRequest("Which region?", "Clarify", "text", List.of(), false);

			assertEquals(List.of(), PendingInteractionRegistry.subagentStores(ben, chatId()));
			assertEquals(ChatControl.STATUS_IGNORED, status(newWindow(ben).command(ben, ChatControl.CMD_RESPOND,
				answering(question.getId(), "Nordics"))));

			assertTrue("Ben's answer must not have unparked Anna's subagent.",
				job.interactionStore().isPending(question.getId()));
		} finally {
			listener.finished(job);
		}
	}

	/** A subagent that has finished is no longer registered; its leftovers are not answered. */
	public void testAFinishedSubagentIsForgotten() throws Exception {
		SubagentJob job = new SubagentJob("sa-3", "researcher", "find X", new CancellationToken());
		SubagentJobRegistry.Listener listener =
			PendingInteractionRegistry.subagentListener(anna, ConversationRuntimes.of(chatId()), chatId());
		int before = PendingInteractionRegistry.subagentCount();
		listener.started(job);
		UserInteractionRequest question =
			job.interactionStore().createRequest("Which region?", "Clarify", "text", List.of(), false);
		listener.finished(job);

		assertEquals(before, PendingInteractionRegistry.subagentCount());
		assertEquals(ChatControl.STATUS_IGNORED, status(_windowA.command(anna, ChatControl.CMD_RESPOND,
			answering(question.getId(), "Nordics"))));
		assertTrue(job.interactionStore().isPending(question.getId()));
	}

	/**
	 * A subagent that ends after the window that registered it stopped listening is dropped all the
	 * same: the window's listener is gone by then, and nothing sweeps the register on a poll any more.
	 */
	public void testASubagentEndingAfterItsWindowLeftIsForgotten() throws Exception {
		SubagentJobRegistry registry = new SubagentJobRegistry(1);
		try {
			PendingInteractionRegistry.forgetEndedOf(registry);
			SubagentJobRegistry.Listener window =
				PendingInteractionRegistry.subagentListener(anna, ConversationRuntimes.of(chatId()), chatId());
			registry.addListener(window);
			int before = PendingInteractionRegistry.subagentCount();

			CompletableFuture<Void> release = new CompletableFuture<>();
			SubagentJob job = registry.register("researcher", "find X", new CancellationToken());
			registry.spawn(job, j -> {
				release.get(5, TimeUnit.SECONDS);
				return null;
			});
			awaitCount(before + 1);
			assertEquals(List.of(job.interactionStore()),
				PendingInteractionRegistry.subagentStores(anna, chatId()));

			// The window leaves while the subagent works on.
			registry.removeListener(window);
			release.complete(null);

			awaitCount(before);
			assertEquals(List.of(), PendingInteractionRegistry.subagentStores(anna, chatId()));
		} finally {
			registry.cancelAll();
			registry.shutdown();
		}
	}

	private static void awaitCount(int expected) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 5_000;
		while (PendingInteractionRegistry.subagentCount() != expected && System.currentTimeMillis() < deadline) {
			Thread.sleep(10);
		}
		assertEquals(expected, PendingInteractionRegistry.subagentCount());
	}

	/** Registers a recording chat UI of the given account observing Anna's chat. */
	static Watching watch(Person account) {
		return watch(account, chatId());
	}

	/** Registers a recording chat UI of the given account observing the given chat. */
	static Watching watch(Person account, String chat) {
		Watching watching = new Watching(account);
		Observers.register(ConversationRuntimes.of(chat), watching);
		return watching;
	}

	/** The state of Anna's chat, which every window showing it shares. */
	private static ChatState chat() {
		return ConversationRuntimes.of(chatId()).chatState(anna);
	}

	/** A chat UI that records nothing but which requests it was told ended, and how. */
	static final class Watching implements ChatEventHandler, AutoCloseable {

		private final Person _account;

		private final List<String> _resolved = new ArrayList<>();

		Watching(Person account) {
			_account = account;
		}

		@Override
		public Person getAccount() {
			return _account;
		}

		@Override
		public boolean isActive() {
			return true;
		}

		@Override
		public void onEvent(AgentEvent event) {
			// Not what this test asks about.
		}

		@Override
		public void sendMessageComplete(MessageCompleteEvent event) {
			// Not what this test asks about.
		}

		@Override
		public void sendProviderError(ProviderErrorEvent event) {
			// Not what this test asks about.
		}

		@Override
		public void sendInteractionResolved(InteractionResolvedEvent event) {
			_resolved.add(event.getRequestId() + " " + event.getOutcome());
		}

		List<String> resolved() {
			return _resolved;
		}

		@Override
		public void close() {
			Observers.unregister(this);
		}
	}

	/** Tears the run down the way {@code ChatProcessor} tears a finished one down. */
	private void runEnded() {
		PendingInteractionRegistry.unregister(_taskId);
		_run.setLogListener(null);
		_run.setUserInteractionStore(null);
	}

	/** Waits for the given request the way a run does that is stopped meanwhile. */
	private static InteractionAnswer stopped(UserInteractionStore store, String requestId) {
		CancellationToken token = new CancellationToken();
		token.cancel();
		try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(token)) {
			return store.await(requestId, Duration.ofMinutes(30));
		}
	}

	/** The answer the agent thread would have received, or a failure when it received none. */
	private InteractionAnswer answer() {
		assertFalse("The run is still parked; the answer never reached it.", _store.isPending(_requestId));
		return _store.await(_requestId, Duration.ZERO);
	}

	/**
	 * A fresh window of the given account, as a second tab or a reloaded page brings one: a
	 * conversation control of its own.
	 */
	private Window newWindow(Person account) throws Exception {
		Window window = new Window(account, "respond-" + getName() + "-" + _windows.size());
		_windows.add(window);
		return window;
	}

	/** The status the given account's answer to the run's approval, sent from the given window, got. */
	private String respond(Window window, Person caller, String response) {
		return status(window.command(caller, ChatControl.CMD_RESPOND, answering(_requestId, response)));
	}

	/** The arguments of an answer to the given request. */
	private static Map<String, Object> answering(String requestId, String response) {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(ChatControl.ARG_REQUEST_ID, requestId);
		arguments.put(ChatControl.ARG_RESPONSE, response);
		return arguments;
	}

	private static String status(Map<String, Object> reply) {
		return (String) reply.get(ChatStatusReply.STATUS__PROP);
	}

	static String chatId() {
		return annasChat.tHandle().getObjectName().toExternalForm();
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatPendingInteraction.class),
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
