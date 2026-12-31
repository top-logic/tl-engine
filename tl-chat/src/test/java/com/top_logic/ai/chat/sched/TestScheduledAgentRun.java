/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.sched;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.chat.run.HeadlessChatOutcome;
import com.top_logic.ai.chat.run.HeadlessChatOutcome.Status;
import com.top_logic.ai.chat.run.HeadlessChatRequest;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.log.TransientTaskLog;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * What a scheduled {@link AgentTask} sitting is, apart from the model call in the middle of it
 * (issue #384).
 *
 * <p>
 * What the task contributes is everything <em>around</em> the model call: it resolves the account to
 * act as, computes the prompt, asks for the chat session the sitting is recorded in, passes its
 * approval mode, hands the run a token its stop cancels, and reports how the run ended. Each of those
 * is asserted here. Running the chat itself is {@link com.top_logic.ai.chat.run.HeadlessChatRun}'s
 * business.
 * </p>
 *
 * <p>
 * The request of a sitting is reached through {@link AgentTask#runChat}: a {@link ProbeTask} notes
 * the request it is handed and lets the real run go.
 * </p>
 */
public class TestScheduledAgentRun extends BasicTestCase {

	/** In {@code agent.meta}, which no background allowlist of this application holds. */
	private static final String AGENT_META_TOOL = "framework-wiring.listFrameworkAgents";

	private static Person account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = TestPerson.createPerson("scheduler-account");
		}
	}

	/** The sitting is a chat session of the {@code run-as} account, titled after the task. */
	public void testSittingIsRecordedAsATitledSession() throws Exception {
		int before = ChatHistoryService.getSessionsForUser(account).size();

		ProbeTask task = task("<task %s name='NightlySummary' run-as='" + account.getName() + "'>"
			+ "<prompt>Summarise today.</prompt></task>");
		task.drive();

		List<TLObject> sessions = ChatHistoryService.getSessionsForUser(account);
		assertEquals("The run gets a session of its own.", before + 1, sessions.size());
		assertEquals("NightlySummary", title(sessions.get(0)));
		assertEquals("The sitting is recorded against the account it ran as.",
			account, sessions.get(0).tValueByName("owner"));
	}

	/** A task that names its own title uses it instead of the task name. */
	public void testConfiguredSessionTitleWins() throws Exception {
		ProbeTask task = task("<task %s name='NightlySummary' run-as='" + account.getName() + "'"
			+ " session-title='Tageszusammenfassung'><prompt>Summarise today.</prompt></task>");
		task.drive();

		assertEquals("Tageszusammenfassung", title(ChatHistoryService.getSessionsForUser(account).get(0)));
	}

	/** The prompt is the message of the run. */
	public void testThePromptIsWhatIsSent() throws Exception {
		ProbeTask task = task("<task %s name='Nightly' run-as='" + account.getName() + "'>"
			+ "<prompt>Summarise the invoices recorded today.</prompt></task>");
		task.drive();

		assertEquals("Summarise the invoices recorded today.", request(task).message());
		assertEquals(account, request(task).account());
	}

	/**
	 * A TL-Script prompt is evaluated when the task runs, not when it is configured.
	 *
	 * <p>
	 * The reason the property exists: a scheduled prompt that has to name what the application
	 * currently holds - "these are the ones already done, take the rest" - is only right if it is
	 * computed at that moment. Asserted by changing the data between two evaluations.
	 * </p>
	 */
	public void testPromptExpressionFollowsTheData() throws Exception {
		ProbeTask task = task("<task %s name='Nightly'><prompt-expression>"
			+ "\"Sessions: \" + all(`tl.ai.execution:AgentSession`).size()"
			+ "</prompt-expression></task>");

		String before = task.prompt();
		ChatHistoryService.createSession("one more", account);
		// The row was written in a transaction of its own; this thread's read view has to be moved
		// past it before the expression can see it - the same step the task itself takes after
		// creating the session it records into.
		HistoryUtils.updateSessionRevision();

		assertFalse("The expression must be evaluated per run, not compiled into a fixed text: "
			+ before, before.equals(task.prompt()));
	}

	/**
	 * A stop of the task ends the expression that computes its prompt or its subject: the task is
	 * canceled then. Without a stop, the end of the expression is an error.
	 */
	public void testStopWhileAnExpressionIsComputed() throws Exception {
		String wait = "sleep(30000)";
		String prompt = "<prompt-expression>" + wait + "</prompt-expression>";
		String subject = "<prompt>Work on it.</prompt><subject-expression>" + wait + "</subject-expression>";
		for (String expression : List.of(prompt, subject)) {
			for (boolean stop : new boolean[] { true, false }) {
				ProbeTask task = task("<task %s name='Nightly'>" + expression + "</task>");
				if (stop) {
					task.stop();
				}
				CancelScope scope = new CancelScope();
				scope.cancel();
				try (ThreadLocalBinding<CancelScope>.Handle handle = CancelScope.bind(scope)) {
					task.drive();
				}

				assertEquals(expression, stop ? ResultType.CANCELED : ResultType.ERROR, resultType(task));
				assertNull("No run was started.", task.request());
			}
		}
	}

	/**
	 * The scheduler computes the prompt with nobody to approve anything: a nested call of the
	 * expression is bounded by the background allowlist, also for an account whose roles bound
	 * nothing.
	 */
	public void testThePromptExpressionIsBoundedByTheAllowlist() throws Exception {
		Person root = PersonManager.getManager().getRoot();
		ProbeTask task = task("<task %s name='Nightly' run-as='" + root.getName() + "'><prompt-expression>"
			+ "aiCallTool(\"" + AGENT_META_TOOL + "\", null)"
			+ "</prompt-expression></task>");
		task.drive();

		String prompt = request(task).message();
		assertTrue("The nested call must be refused: " + prompt,
			prompt.contains("Error invoking tool '" + AGENT_META_TOOL + "'"));
		assertTrue("The refusal must name the allowlist: " + prompt, prompt.contains("background allowlist"));
	}

	/**
	 * The scheduler computes the subject with nobody to approve anything, as the prompt: a nested
	 * call of the expression is bounded by the background allowlist.
	 *
	 * <p>
	 * The expression computes no subject only if the allowlist refuses its nested call. Any other
	 * answer is a text, which is not one object and ends the task before the prompt is sent.
	 * </p>
	 */
	public void testTheSubjectExpressionIsBoundedByTheAllowlist() throws Exception {
		Person root = PersonManager.getManager().getRoot();
		ProbeTask task = task("<task %s name='Nightly' run-as='" + root.getName() + "'>"
			+ "<prompt>Summarise today.</prompt><subject-expression>"
			+ "if(aiCallTool(\"" + AGENT_META_TOOL + "\", null).stringContains(\"background allowlist\"),"
			+ " null, \"escaped\")"
			+ "</subject-expression></task>");
		task.drive();

		assertNotNull("The nested call of the subject expression must be refused by the allowlist, result: "
			+ resultType(task), task.request());
		assertEquals("Summarise today.", request(task).message());
	}

	/**
	 * A run started while the previous one is still working is skipped, and says so.
	 *
	 * <p>
	 * An agent sitting can take longer than the interval it is scheduled at. Without the guard the
	 * second run would open a second session and drive the same conversation state from two
	 * threads.
	 * </p>
	 */
	public void testOverlappingRunIsSkipped() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		BlockingTask task = new BlockingTask(instantiationContext(),
			config("<task %s name='Nightly' run-as='" + account.getName() + "'>"
				+ "<prompt>Summarise today.</prompt></task>"),
			started, release);

		// The sitting resolves an account and reads the knowledge base, so the thread that drives it
		// needs a TopLogic context - the scheduler gives its task one.
		Thread first = new Thread(
			() -> ThreadContext.inSystemContext(TestScheduledAgentRun.class, task::drive),
			"TestScheduledAgentRun-first");
		first.setDaemon(true);
		first.start();
		try {
			assertTrue("The first run did not reach its sitting.", started.await(10, TimeUnit.SECONDS));

			task.drive();

			assertEquals("The second run must be skipped, not queued and not run.",
				ResultType.WARNING, resultType(task));
			assertEquals(1, task.sittings());
		} finally {
			release.countDown();
			first.join(TimeUnit.SECONDS.toMillis(10));
		}
	}

	/**
	 * In the default approval mode the run is unattended: {@link ApprovalMode#AUTO_APPROVE} is what
	 * declares that it has nobody to ask.
	 */
	public void testAutoApproveRunIsUnattended() throws Exception {
		ProbeTask task = task("<task %s name='Nightly' run-as='" + account.getName() + "'>"
			+ "<prompt>Summarise today.</prompt></task>");
		task.drive();

		assertEquals(ApprovalMode.AUTO_APPROVE, request(task).approvalMode());
	}

	/**
	 * A task configured for manual approval is an attended run.
	 *
	 * <p>
	 * It declares that a person will answer, and since #393 any window of the {@code run-as}
	 * account can. Such a run keeps the approval prompt as its bound and is therefore not given the
	 * background ceiling, and {@code askUser} still works in it.
	 * </p>
	 */
	public void testManualApprovalRunIsAttended() throws Exception {
		ProbeTask task = task("<task %s name='Nightly' run-as='" + account.getName()
			+ "' approval-mode='MANUAL'><prompt>Summarise today.</prompt></task>");
		task.drive();

		assertEquals(ApprovalMode.MANUAL, request(task).approvalMode());
	}

	/**
	 * A task with {@code record-session='false'} runs, and leaves no session behind.
	 *
	 * <p>
	 * The run still happens, but nothing of it is kept: there is no transcript to open afterwards.
	 * That is the whole of what switching the option off costs, and the reason it is on by default.
	 * </p>
	 */
	public void testUnrecordedRunCreatesNoSession() throws Exception {
		int before = ChatHistoryService.getSessionsForUser(account).size();

		ProbeTask task = task("<task %s name='Nightly' run-as='" + account.getName()
			+ "' record-session='false'><prompt>Summarise today.</prompt></task>");
		task.drive();

		assertNull("No session is asked for.", request(task).session());
		assertNotNull("The run still happens.", task.outcome());
		assertNull(task.outcome().session());
		assertEquals(before, ChatHistoryService.getSessionsForUser(account).size());
	}

	/** A task naming an account that does not exist fails, and names it. */
	public void testUnknownAccountFails() throws Exception {
		ProbeTask task = task("<task %s name='Nightly' run-as='nobody-by-that-name'>"
			+ "<prompt>Summarise today.</prompt></task>");
		task.drive();

		assertEquals(ResultType.ERROR, resultType(task));
		assertNull("Nothing may be started for an account that does not exist.", task.request());
	}

	/**
	 * A run that ends at its limit of turns has not done its job: the task fails, and says why.
	 */
	public void testTurnLimitFails() throws Exception {
		ScriptedModel.install((request, turn) -> turn == 0
			? List.<ContentPart> of(new ToolCall("call-skill", "loadSkill", "{\"skillId\": \"tl-task-management\"}"))
			: List.<ContentPart> of(new TextContent("Done.")));
		ProbeTask task = task("<task %s name='Limited' agent='TestTurnLimitedAgent' run-as='" + account.getName()
			+ "'><prompt>Work on it.</prompt></task>");
		task.drive();

		assertEquals(Status.INCOMPLETE, task.outcome().status());
		assertEquals(ResultType.FAILURE, resultType(task));
	}

	/**
	 * Being stopped on this cluster node cancels the token of the sitting in flight, and the task
	 * reports the run as cancelled.
	 */
	public void testLocalStopCancelsTheRun() throws Exception {
		StoppableTask task = new StoppableTask(instantiationContext(),
			config("<task %s name='Nightly'><prompt>Summarise today.</prompt></task>"), false);
		Thread sitting = new Thread(
			() -> ThreadContext.inSystemContext(TestScheduledAgentRun.class, task::drive),
			"TestScheduledAgentRun-sitting");
		sitting.setDaemon(true);
		sitting.start();
		try {
			assertTrue("The sitting did not start its run.", task.started().await(10, TimeUnit.SECONDS));
			task.signalStopHook();
		} finally {
			sitting.join(TimeUnit.SECONDS.toMillis(10));
		}
		assertFalse("The run did not end when the task was stopped.", sitting.isAlive());
		assertEquals(ResultType.CANCELED, resultType(task));
	}

	/**
	 * A stop requested on another cluster node reaches the token of the sitting through
	 * {@link AgentTask#getShouldStop()}.
	 */
	public void testStopOfAnotherNodeCancelsTheRun() throws Exception {
		StoppableTask task = new StoppableTask(instantiationContext(),
			config("<task %s name='Nightly'><prompt>Summarise today.</prompt></task>"), true);
		task.drive();

		assertEquals(ResultType.CANCELED, resultType(task));
	}

	/** The request the sitting that just ran sent. */
	private static HeadlessChatRequest request(ProbeTask task) {
		HeadlessChatRequest request = task.request();
		assertNotNull("No sitting ran.", request);
		return request;
	}

	private static String title(TLObject session) {
		return (String) session.tValueByName("title");
	}

	/** The result the task reported last. */
	static ResultType resultType(ProbeTask task) {
		TaskResult result = task.getLog().getLastResult();
		assertNotNull("The task reported no result.", result);
		return result.getResultType();
	}

	private static ProbeTask task(String xml) throws ConfigurationException {
		return new ProbeTask(instantiationContext(), config(xml));
	}

	private static InstantiationContext instantiationContext() {
		return new DefaultInstantiationContext(TestScheduledAgentRun.class);
	}

	private static AgentTask.Config config(String xml) throws ConfigurationException {
		String attributes = "xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + AgentTask.Config.class.getName() + "'";
		return (AgentTask.Config) TypedConfiguration.parse(
			CharacterContents.newContent(String.format(xml, attributes)));
	}

	/**
	 * An {@link AgentTask} with the two things the scheduler would otherwise supply: a task log to
	 * report into, and an answer to "were you asked to stop?".
	 */
	static class ProbeTask extends AgentTask {

		private final TaskLog _log = new TransientTaskLog(this);

		private volatile boolean _stop;

		private volatile HeadlessChatRequest _request;

		private volatile HeadlessChatOutcome _outcome;

		ProbeTask(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		protected HeadlessChatOutcome runChat(HeadlessChatRequest request, CancellationToken stop) {
			_request = request;
			HeadlessChatOutcome outcome = super.runChat(request, stop);
			_outcome = outcome;
			return outcome;
		}

		/** The request of the last sitting, or <code>null</code> if none ran. */
		HeadlessChatRequest request() {
			return _request;
		}

		/** How the last sitting ended, or <code>null</code> if none ran. */
		HeadlessChatOutcome outcome() {
			return _outcome;
		}

		@Override
		public TaskLog getLog() {
			return _log;
		}

		@Override
		protected synchronized boolean getShouldStop() {
			return _stop;
		}

		/** Asks this task to stop, as {@code Scheduler.stopTask} does. */
		void stop() {
			_stop = true;
		}

		/**
		 * Runs the task the way {@code StateHandlingTask} runs it: the log is opened before and,
		 * when the run reported no result of its own, closed as a success afterwards.
		 */
		void drive() {
			_log.taskStarted();
			runHook();
			TaskResult current = _log.getCurrentResult();
			if (current != null && current.getResultType() == ResultType.NOT_FINISHED) {
				_log.taskEnded(ResultType.SUCCESS, ResultType.SUCCESS.getMessageI18N());
			}
		}
	}

	/** A {@link ProbeTask} whose sitting stays in flight until it is released. */
	static class BlockingTask extends ProbeTask {

		private final CountDownLatch _started;

		private final CountDownLatch _release;

		private volatile int _sittings;

		BlockingTask(InstantiationContext context, Config config, CountDownLatch started,
				CountDownLatch release) {
			super(context, config);
			_started = started;
			_release = release;
		}

		@Override
		protected void runSitting(Person runAs) {
			_sittings++;
			_started.countDown();
			try {
				_release.await(30, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		}

		/** How often the guarded sitting was entered. */
		int sittings() {
			return _sittings;
		}
	}

	/**
	 * A {@link ProbeTask} whose run waits for its stop token instead of running a chat.
	 */
	static class StoppableTask extends ProbeTask {

		private final CountDownLatch _started = new CountDownLatch(1);

		private final boolean _stoppedElsewhere;

		/**
		 * @param stoppedElsewhere
		 *        Whether the task is asked to stop from another cluster node from the start, which
		 *        it learns only through {@link #getShouldStop()}.
		 */
		StoppableTask(InstantiationContext context, Config config, boolean stoppedElsewhere) {
			super(context, config);
			_stoppedElsewhere = stoppedElsewhere;
		}

		@Override
		protected HeadlessChatOutcome runChat(HeadlessChatRequest request, CancellationToken stop) {
			if (_stoppedElsewhere) {
				stop();
			}
			_started.countDown();
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
			while (!stop.isCancelled() && System.nanoTime() < deadline) {
				try {
					Thread.sleep(10);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					break;
				}
			}
			return new HeadlessChatOutcome(stop.isCancelled() ? Status.STOPPED : Status.COMPLETED, null, null,
				null, null, null, null);
		}

		/** Counted down when the sitting has started its run. */
		CountDownLatch started() {
			return _started;
		}
	}

	/** */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestScheduledAgentRun.class),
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
				ChatThreads.Module.INSTANCE));
	}
}
