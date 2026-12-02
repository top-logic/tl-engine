/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.sched;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.chat.run.HeadlessChatOutcome;
import com.top_logic.ai.chat.run.HeadlessChatRequest;
import com.top_logic.ai.chat.run.HeadlessChatRun;
import com.top_logic.ai.chat.run.SessionRecord;
import com.top_logic.ai.chat.view.ChatViewBinding;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.ai.core.agent.AgentAccounts;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunInitiator;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.sched.task.impl.StateHandlingTask;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * A scheduler task that puts one prompt to a named agent and records the run as a chat session.
 *
 * <p>
 * The point of running the agent <em>through the chat</em> rather than headlessly is the transcript:
 * a scheduled run appears in the chat history of the account it ran as and of the responsible person
 * of that account, and can be opened and read there. {@code AgentRunner} would execute the
 * same agent with less plumbing, but what it leaves behind is an execution row, not a sitting the
 * user can open. The run goes through {@link HeadlessChatRun}, the chat without a window.
 * </p>
 *
 * <p>
 * <b>Result.</b> A run that ends with a complete answer is a success. A run that ends at one of its
 * limits or without an answer has not done the job and is a {@link ResultType#FAILURE}, with a
 * message naming why it stopped; a run that failed is an {@link ResultType#ERROR}, a run that was
 * stopped is {@link ResultType#CANCELED}.
 * </p>
 *
 * <p>
 * Configured in the {@code Scheduler}'s service configuration like any other task:
 * </p>
 *
 * <pre>
 * &lt;task class="com.top_logic.ai.chat.sched.AgentTask"
 *     name="DailyInvoiceSummary"
 *     agent="Albert"
 * &gt;
 *     &lt;prompt&gt;Summarise the invoices recorded today.&lt;/prompt&gt;
 *     &lt;schedules&gt;
 *         &lt;daily time-of-day="18:00"/&gt;
 *     &lt;/schedules&gt;
 * &lt;/task&gt;
 * </pre>
 *
 * <p>
 * <b>The account of the run.</b> No person starts the run, so it acts as the agent account of its
 * agent, which an administrator links to the agent. The roles of that account decide which tools
 * and agents the run may use, and its model rights decide which objects the tools may touch. The
 * recorded session belongs to the agent account. A task whose agent has no usable agent account
 * does not start, and its result names the agent.
 * </p>
 *
 * <p>
 * <b>Nobody is there.</b> A scheduled run has no browser window, so it cannot be asked anything. In
 * the default {@link ApprovalMode#AUTO_APPROVE} mode the run is
 * {@link TaskProgressTracker#isUnattended() unattended}: it is bounded by the policy's
 * {@code <background-allowlist>} instead of by an approval prompt, and {@code askUser} answers the
 * model at once rather than parking the run until the interaction timeout. See the developer
 * article {@code ai/script-and-scheduled-runs}. The {@code prompt-expression} and the
 * {@code subject-expression} have nobody either, in every approval mode: a run that they start with
 * {@code aiCallTool}, {@code aiAgentChat} or {@code aiChat} is bounded by the allowlist, too.
 * </p>
 *
 * <p>
 * Not to be confused with {@code tl.ai.execution:AgentTask}, which is one entry of the plan an agent
 * writes while it works. This is a {@code com.top_logic.util.sched.task.Task} - a scheduled job.
 * </p>
 */
@InApp
public class AgentTask extends StateHandlingTask<AgentTask.Config> {

	/**
	 * Configuration options for {@link AgentTask}.
	 */
	public interface Config extends StateHandlingTask.Config<AgentTask> {

		/** @see #getAgent() */
		String AGENT = "agent";

		/** @see #getPrompt() */
		String PROMPT = "prompt";

		/** @see #getPromptExpression() */
		String PROMPT_EXPRESSION = "prompt-expression";

		/** @see #getSubjectExpression() */
		String SUBJECT_EXPRESSION = "subject-expression";

		/** @see #getRunAs() */
		String RUN_AS = "run-as";

		/** @see #getApprovalMode() */
		String APPROVAL_MODE = "approval-mode";

		/** @see #isRecordSession() */
		String RECORD_SESSION = "record-session";

		/** @see #getSessionTitle() */
		String SESSION_TITLE = "session-title";

		/**
		 * Name of the agent to run.
		 *
		 * <p>
		 * Leave empty to run the application's entry-point agent, which is what a chat message
		 * without an explicit choice runs. The run acts as the agent account of this agent, and this
		 * account must be allowed to run the agent, exactly as in the chat.
		 * </p>
		 */
		@Name(AGENT)
		@Nullable
		String getAgent();

		/**
		 * The message to put to the agent, as plain text.
		 *
		 * <p>
		 * Write it as an element, so a prompt of several lines stays readable:
		 * {@code <prompt>Summarise the invoices recorded today.</prompt>}. Use
		 * {@link #getPromptExpression()} instead when the message has to name application data.
		 * </p>
		 */
		@Name(PROMPT)
		@Nullable
		String getPrompt();

		/**
		 * TL-Script computing the message to put to the agent, evaluated at the start of every run.
		 *
		 * <p>
		 * The alternative to {@link #getPrompt()}, for a task whose message depends on what the
		 * application holds at that moment - "these are the invoices already summarised, take the
		 * rest". The expression takes no arguments and its result is used as text.
		 * </p>
		 *
		 * <p>
		 * Configure either this or {@link #getPrompt()}, not both and not neither.
		 * </p>
		 */
		@Name(PROMPT_EXPRESSION)
		@Nullable
		Expr getPromptExpression();

		/**
		 * TL-Script computing the object the run is about, evaluated at the start of every run.
		 *
		 * <p>
		 * For a task about one object - "summarise the week of this project". The agent reads the
		 * object in the environment block of its run, as the line {@code - Subject:} with the
		 * identity of the object. The object reaches the run only if the agent account of the run may
		 * read it. The recorded chat session gets no subject.
		 * </p>
		 *
		 * <p>
		 * The expression takes no arguments. Its result is one object, or nothing for a run without
		 * a subject. Any other result ends the run with an error, as an expression that fails does.
		 * </p>
		 */
		@Name(SUBJECT_EXPRESSION)
		@Nullable
		Expr getSubjectExpression();

		/**
		 * Removed: the run acts as the agent account of its agent.
		 *
		 * <p>
		 * A task that still sets this value does not start, and its result says to remove it. The
		 * value stays readable for one release, so that the migration of the agent accounts can read
		 * which account the task ran as.
		 * </p>
		 */
		@Name(RUN_AS)
		@Nullable
		@Hidden
		String getRunAs();

		/**
		 * How the tool calls of the run are approved.
		 *
		 * <p>
		 * {@link ApprovalMode#AUTO_APPROVE}, the default, is the only mode that runs unattended: the
		 * agent confirms its own calls and is bounded by the tool-access policy's
		 * {@code <background-allowlist>} instead. {@link ApprovalMode#MANUAL} declares that a person
		 * will answer: the responsible person of the agent account, from any of her windows. Every
		 * approval-needing call then waits for that answer, up to the interaction timeout of 30
		 * minutes. A task with this mode whose agent account has no responsible person, or a locked
		 * one, does not start.
		 * </p>
		 *
		 * <p>
		 * {@link ApprovalMode#MANUAL} needs a recorded session ({@link #isRecordSession()}): the
		 * responsible person answers the stored request of the run, and a run without a session
		 * stores no request. A task with this mode and without a recorded session is refused at boot.
		 * </p>
		 */
		@Name(APPROVAL_MODE)
		@FormattedDefault("AUTO_APPROVE")
		ApprovalMode getApprovalMode();

		/**
		 * Whether the run is recorded as a chat session of the agent account of the run.
		 *
		 * <p>
		 * On by default, and the reason this task goes through the chat at all: the sitting appears
		 * in the chat history of the responsible person of the agent account with the transcript of
		 * what the agent did. Switch it off for a task that is only wanted for its effects; the run
		 * then leaves no transcript behind, only what its tools wrote and what the log says. A task
		 * with the approval mode {@link ApprovalMode#MANUAL} needs it.
		 * </p>
		 */
		@Name(RECORD_SESSION)
		@BooleanDefault(true)
		boolean isRecordSession();

		/**
		 * Title of the recorded chat session.
		 *
		 * <p>
		 * Defaults to the name of the task. Every run creates its own session, so the title is what
		 * tells the runs of one task apart from the rest of the account's chats, not one run from
		 * another - the session's timestamp does that.
		 * </p>
		 */
		@Name(SESSION_TITLE)
		@Nullable
		String getSessionTitle();
	}

	/**
	 * Whether a run of this task is in flight.
	 *
	 * <p>
	 * The overlap guard: a run that takes longer than the interval must not have a second one
	 * started on top of it, writing into a second session with the same conversation's data. Per
	 * task instance, which is per configured task, so two differently configured tasks do not block
	 * each other.
	 * </p>
	 */
	private final AtomicBoolean _running = new AtomicBoolean(false);

	/** Stops the sitting in flight; <code>null</code> when none is. */
	private volatile StopToken _stop;

	/** The compiled {@link Config#getPromptExpression()}, or <code>null</code> if none is configured. */
	private final QueryExecutor _promptExpression;

	/** The compiled {@link Config#getSubjectExpression()}, or <code>null</code> if none is configured. */
	private final QueryExecutor _subjectExpression;

	/** Creates an {@link AgentTask} from configuration. */
	@CalledByReflection
	public AgentTask(InstantiationContext context, Config config) {
		super(context, config);

		if (config.getApprovalMode() == ApprovalMode.MANUAL && !config.isRecordSession()) {
			// Refused at boot: a run waits only on a stored request, and a run without a session stores
			// none. Each approval-needing call would be declined at once, and nobody would know why.
			// Reported, not thrown, like the check of the prompt below: the scheduler still gets the
			// task and reports the error with the others.
			context.error("Task '" + config.getName() + "' uses the approval mode " + ApprovalMode.MANUAL
				+ " and must record its session ('" + Config.RECORD_SESSION + "' is false): a manual approval"
				+ " needs a recorded session.",
				new ConfigurationError(
					I18NConstants.MANUAL_APPROVAL_NEEDS_RECORDED_SESSION__TASK.fill(config.getName())));
		}

		boolean hasText = !isEmpty(config.getPrompt());
		boolean hasExpression = config.getPromptExpression() != null;
		if (hasText == hasExpression) {
			// Refused here rather than at the first run: a task whose message is either undecidable
			// or absent has nothing to do, and a scheduled task says so at boot or not at all.
			context.error("Task '" + config.getName() + "' must configure exactly one of '"
				+ Config.PROMPT + "' and '" + Config.PROMPT_EXPRESSION + "', not "
				+ (hasText ? "both" : "neither") + ".");
			_promptExpression = null;
		} else {
			_promptExpression = hasExpression ? QueryExecutor.compile(config.getPromptExpression()) : null;
			if (_promptExpression != null) {
				// The prompt is computed by the task itself, like the script of a ScriptTask: backend
				// logic that names what the application holds, not a user's query. Evaluated secured it
				// would see only what the account the sitting runs as may discover - and nothing at all
				// where no account is set yet. What the agent then does with the data is governed by
				// the run's own security context.
				_promptExpression.disableSecurity();
			}
		}
		Expr subjectExpression = config.getSubjectExpression();
		_subjectExpression = subjectExpression == null ? null : QueryExecutor.compile(subjectExpression);
		if (_subjectExpression != null) {
			// Like the prompt, the subject is named by the task itself. Whether the run may read it
			// is decided where the run's security context is built, with the rights of the agent account.
			_subjectExpression.disableSecurity();
		}
	}

	/**
	 * Runs on one cluster node only.
	 *
	 * <p>
	 * An agent run has effects - it writes, it sends, it costs money - so running it once per node
	 * would do all of that as often as the cluster is wide.
	 * </p>
	 */
	@Override
	public boolean isNodeLocal() {
		return false;
	}

	@Override
	protected void runHook() {
		if (!_running.compareAndSet(false, true)) {
			Logger.info("Task '" + getName() + "' skipped: its previous run is still working.",
				AgentTask.class);
			getLog().taskEnded(ResultType.WARNING, I18NConstants.RUN_SKIPPED_STILL_RUNNING);
			return;
		}
		try {
			Person account = account();
			if (account == null) {
				return;
			}
			// The prompt and the subject are computed in the system context StateHandlingTask has
			// established; the run binds the account itself.
			runSitting(account);
		} finally {
			_running.set(false);
		}
	}

	@Override
	protected boolean signalStopHook() {
		StopToken stop = _stop;
		if (stop != null) {
			Logger.info("Task '" + getName() + "' was stopped; cancelling its agent run.", AgentTask.class);
			stop.cancel();
		}
		return super.signalStopHook();
	}

	/**
	 * Puts this task's prompt to its agent and waits for the answer.
	 *
	 * <p>
	 * One sitting: everything the overlap guard brackets and everything the stop signal has to end.
	 * A subclass that wants a different shape of sitting - several prompts, a step before and after
	 * - replaces this and keeps the guard, the account resolution and the scheduler's result
	 * handling. It reports the task's result itself.
	 * </p>
	 *
	 * @param account
	 *        The account the run acts as.
	 */
	protected void runSitting(Person account) {
		String prompt;
		try (RunSecurityBinding.Binding background = bindExpressionRun(account)) {
			prompt = prompt();
		} catch (RuntimeException ex) {
			Logger.error("Task '" + getName() + "': computing the prompt failed: " + ex.getMessage(), ex,
				AgentTask.class);
			getLog().taskEnded(ResultType.ERROR,
				I18NConstants.PROMPT_FAILED__MESSAGE.fill(ExceptionUtil.reasonKey(ex)), ex);
			return;
		}
		if (isEmpty(prompt)) {
			Logger.warn("Task '" + getName() + "' has an empty prompt; nothing was sent.", AgentTask.class);
			getLog().taskEnded(ResultType.FAILURE, I18NConstants.PROMPT_EMPTY);
			return;
		}
		Object computedSubject;
		try (RunSecurityBinding.Binding background = bindExpressionRun(account)) {
			computedSubject = computedSubject();
		} catch (RuntimeException ex) {
			Logger.error("Task '" + getName() + "': computing the subject failed: " + ex.getMessage(), ex,
				AgentTask.class);
			getLog().taskEnded(ResultType.ERROR,
				I18NConstants.SUBJECT_FAILED__MESSAGE.fill(ExceptionUtil.reasonKey(ex)), ex);
			return;
		}
		TLObject subject = ChatViewBinding.singleObject(computedSubject);
		if (subject == null && !isNothing(computedSubject)) {
			Logger.error("Task '" + getName() + "': the subject expression computed no single object.",
				AgentTask.class);
			getLog().taskEnded(ResultType.ERROR, I18NConstants.SUBJECT_NOT_ONE_OBJECT);
			return;
		}

		// The subject travels with the message and never goes onto the session: a task that records no
		// session has its subject too, and a role rule over the subject of a session would open the
		// transcript of a run that acts as the agent account to each reader of the object.
		SessionRecord session = getConfig().isRecordSession() ? new SessionRecord(sessionTitle(), null) : null;
		HeadlessChatRequest request = new HeadlessChatRequest(account, prompt,
			new ChatRunOptions(agentName(), null, false, List.of(), null, subject),
			getConfig().getApprovalMode(), session);

		StopToken stop = new StopToken();
		_stop = stop;
		HeadlessChatOutcome outcome;
		try {
			outcome = runChat(request, stop);
		} catch (TopLogicException ex) {
			Logger.error("Task '" + getName() + "': the agent run could not be started: " + ex.getMessage(), ex,
				AgentTask.class);
			getLog().taskEnded(ResultType.ERROR, ex.getErrorKey(), ex);
			return;
		} finally {
			_stop = null;
		}
		reportOutcome(outcome);
	}

	/**
	 * Runs the chat of one sitting and waits for its end.
	 *
	 * @param request
	 *        What {@link #runSitting(Person)} sends.
	 * @param stop
	 *        Cancelled when this task is asked to stop.
	 * @return How the run ended.
	 *
	 * @see HeadlessChatRun#run(HeadlessChatRequest, String, CancellationToken)
	 */
	protected HeadlessChatOutcome runChat(HeadlessChatRequest request, CancellationToken stop) {
		return HeadlessChatRun.run(request, initiator(), stop);
	}

	/** Reports how the run ended as this task's result. */
	private void reportOutcome(HeadlessChatOutcome outcome) {
		switch (outcome.status()) {
			case COMPLETED:
				Logger.info("Task '" + getName() + "' finished its agent run.", AgentTask.class);
				return;
			case INCOMPLETE:
				Logger.warn("Task '" + getName() + "': its agent run ended without a complete answer ("
					+ outcome.stopReason() + ").", AgentTask.class);
				getLog().taskEnded(ResultType.FAILURE,
					I18NConstants.RUN_INCOMPLETE__STOP_REASON.fill(ResKey.forEnum(outcome.stopReason())));
				return;
			case STOPPED:
				Logger.info("Task '" + getName() + "': its agent run was stopped.", AgentTask.class);
				getLog().taskEnded(ResultType.CANCELED, I18NConstants.RUN_STOPPED);
				return;
			case FAILED:
				Throwable error = outcome.error();
				Logger.error("Task '" + getName() + "': the agent run failed"
					+ (error == null ? "." : ": " + error.getMessage()), error, AgentTask.class);
				getLog().taskEnded(ResultType.ERROR, I18NConstants.RUN_FAILED__MESSAGE.fill(outcome.problem()),
					error);
				return;
		}
		throw new IllegalArgumentException("Unknown outcome: " + outcome.status());
	}

	/**
	 * The agent account the run acts as, or <code>null</code> if the task may not run. In that case
	 * the task's result has been set already, and it names the agent.
	 */
	private Person account() {
		String runAs = getConfig().getRunAs();
		if (!isEmpty(runAs)) {
			Logger.error("Task '" + getName() + "' does not start: it names the account '" + runAs
				+ "' in " + Config.RUN_AS + ", which is removed. Remove it: the task runs as the agent account"
				+ " of its agent.", AgentTask.class);
			getLog().taskEnded(ResultType.ERROR, I18NConstants.RUN_AS_REMOVED__LOGIN.fill(runAs));
			return null;
		}
		String agent = agentName();
		Person account;
		try {
			account = AgentAccounts.require(agent);
		} catch (TopLogicException ex) {
			Logger.error("Task '" + getName() + "' does not start: agent '" + agent + "' has no usable agent"
				+ " account: " + ex.getMessage(), AgentTask.class);
			getLog().taskEnded(ResultType.ERROR, ex.getErrorKey());
			return null;
		}
		if (getConfig().getApprovalMode() == ApprovalMode.MANUAL) {
			Object responsible = account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR);
			if (!(responsible instanceof Person person)) {
				Logger.error("Task '" + getName() + "' does not start: it waits for approvals, and the agent account '"
					+ account.getName() + "' of agent '" + agent + "' has no responsible person to answer them.",
					AgentTask.class);
				getLog().taskEnded(ResultType.ERROR,
					I18NConstants.NO_RESPONSIBLE_PERSON__AGENT_ACCOUNT.fill(agent, account.getName()));
				return null;
			}
			// A locked person signs in no more, so nobody would answer, and the run would wait for
			// the interaction timeout at each request.
			if (person.isLocked()) {
				Logger.error("Task '" + getName() + "' does not start: it waits for approvals, and the responsible"
					+ " person '" + person.getName() + "' of the agent account '" + account.getName() + "' of agent '"
					+ agent + "' is locked.", AgentTask.class);
				getLog().taskEnded(ResultType.ERROR, I18NConstants.RESPONSIBLE_PERSON_LOCKED__AGENT_ACCOUNT_PERSON
					.fill(agent, account.getName(), person.getName()));
				return null;
			}
		}
		return account;
	}

	/**
	 * The agent of the run: the configured one, or else the entry point of the application.
	 *
	 * <p>
	 * The run is told this name explicitly. Without a name, the chat would take the first agent that
	 * the account may run when it may not run the entry point, and that agent need not be the one
	 * whose agent account the run acts as.
	 * </p>
	 */
	private String agentName() {
		String configured = getConfig().getAgent();
		return isEmpty(configured) ? AgentRuntimeService.chatEntryPoint() : configured.trim();
	}

	/**
	 * The message to put to the agent: the configured text, or the result of the configured
	 * expression evaluated now.
	 *
	 * <p>
	 * Package-visible so a test can ask what a configuration produces without running an agent.
	 * </p>
	 */
	String prompt() {
		if (_promptExpression == null) {
			return getConfig().getPrompt();
		}
		Object computed = _promptExpression.execute();
		return computed == null ? null : computed.toString();
	}

	/**
	 * Binds the security context under which the task computes its prompt and its subject.
	 *
	 * <p>
	 * The scheduler computes both, and nobody approves what an expression does, whatever the approval
	 * mode of the run: a run that an expression starts has the limits of a background run of the
	 * account.
	 * </p>
	 */
	private RunSecurityBinding.Binding bindExpressionRun(Person account) {
		return RunSecurityBinding.bind(
			RunSecurity.contextFor(new RunPrincipal(account, RunEntryPoint.SCHEDULED, initiator(), true)));
	}

	/**
	 * Who starts the runs of this task: the task, by its name, whatever account the runs act as and
	 * whether the scheduler or an administrator by hand starts the task.
	 */
	private String initiator() {
		return RunInitiator.task(getName()).storedForm();
	}

	/**
	 * The result of the configured subject expression evaluated now, or <code>null</code> when none
	 * is configured.
	 */
	private Object computedSubject() {
		return _subjectExpression == null ? null : _subjectExpression.execute();
	}

	/** Whether a computed subject names no object at all, which is a run without a subject. */
	private static boolean isNothing(Object computed) {
		return computed == null || computed instanceof Collection<?> none && none.isEmpty();
	}

	/** The title the recorded session is created with. */
	private String sessionTitle() {
		String configured = getConfig().getSessionTitle();
		return isEmpty(configured) ? getName() : configured;
	}

	private static boolean isEmpty(String value) {
		return value == null || value.isBlank();
	}

	/**
	 * The token a sitting is stopped by: cancelled by {@link #signalStopHook()} for a stop on this
	 * cluster node, and cancelled as well when {@link #getShouldStop()} says so.
	 *
	 * <p>
	 * The task runs on one cluster node of several. A stop requested on another node reaches the
	 * node that runs the sitting only through {@link #getShouldStop()} - {@link #signalStopHook()}
	 * is not called there. {@link HeadlessChatRun} asks the token once per poll interval, so asking
	 * {@link #getShouldStop()} in {@link #isCancelled()} is what makes such a stop end the run.
	 * </p>
	 */
	private final class StopToken extends CancellationToken {

		@Override
		public boolean isCancelled() {
			return super.isCancelled() || getShouldStop();
		}
	}
}
