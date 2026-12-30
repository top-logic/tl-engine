/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ExecutorShutdown;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.citation.PageArchive;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.document.DocumentContent;
import com.top_logic.ai.core.document.GeneratedDocuments;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.execution.model.ArchivedPage;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.screenshots.ScreenshotService;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.session.ConversationFiles;
import com.top_logic.ai.core.session.AttachedFiles;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.InterruptedTranscript;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * Service that persists and retrieves the <code>tl.ai.execution</code> model:
 * {@link AgentSession}, {@link AgentExecution}, {@link Turn}, {@link InteractionRequest},
 * {@link AgentTask} and {@link UserMemory}. What the runs consumed is kept by its
 * {@link #usageLedger() usage ledger}.
 *
 * <p>
 * This is the single write path for agent-run persistence. Any entry point that runs an agent
 * (chat, TL-Script, delegation, background jobs) records its run through this service, so all
 * executions are uniformly queryable regardless of how they were started.
 * </p>
 *
 * <p>
 * All mutating methods run on a dedicated writer thread inside a fresh system interaction with
 * their own {@link Transaction}. Callers therefore need neither a transaction nor a committable
 * KB context — recording works from any caller context, including read-only ones such as
 * TL-Script evaluation during rendering (whose {@code ImmutableDBContext} cannot commit).
 * Queries run on the calling thread and require a bound TopLogic context.
 * </p>
 *
 * <p>
 * <b>Invariant:</b> nothing reachable from a {@code KnowledgeBase} {@code UpdateListener} (or any other
 * synchronous commit hook) may call a mutating method of this service — the caller blocks on the
 * single writer thread, whose commit synchronously notifies those listeners, so such a call
 * closes a deadlock cycle.
 * </p>
 *
 * <p>
 * Callers do <em>not</em> automatically see their own writes: writer commits happen in a
 * separate session, and a subsession's stable view only advances at sanctioned points. The chat
 * servlet advances the session revision at request begin, which covers all HTTP read-back paths,
 * and the agent loop before the calls of each turn (Gitea #647), which covers what the next turn of
 * a run reads - not the rest of the turn that wrote.
 * </p>
 */
@ServiceDependencies({
	ModelService.Module.class,
	SchedulerService.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class AgentExecutionStore extends ConfiguredManagedClass<AgentExecutionStore.Config<?>> {

	/**
	 * How an {@link AgentSession} was started. Mirrors the <code>tl.ai.execution:SessionKind</code>
	 * enumeration.
	 */
	public enum SessionKind {
		/**
		 * Conversation in the chat history of its owner. The runs a scheduled task starts for an
		 * account are chats of this account, too.
		 */
		CHAT,
		/**
		 * Detached run that the caller asks for its result, started by the TL-Script function
		 * <code>aiAgentChatAsync</code> or by another application through A2A.
		 */
		BACKGROUND,
		/** Recorded call of an agent from TL-Script that waits for the answer. */
		SCRIPT;
	}

	/**
	 * Lifecycle state of an {@link AgentExecution}. Mirrors the
	 * <code>tl.ai.execution:ExecutionStatus</code> enumeration.
	 */
	public enum ExecutionStatus {
		/** The agent loop is currently running (or crashed without reaching a terminal state). */
		RUNNING,
		/** The run finished normally. */
		COMPLETE,
		/** The run failed. */
		ERROR,
		/** The run was cancelled/aborted. */
		CANCELLED,
		/**
		 * The run did not deliver its answer without having failed: a limit refused it or ended it, or
		 * its answer was refused.
		 */
		REJECTED,
		/**
		 * The message is on record, and the run waits for a free worker.
		 *
		 * @see AgentExecutionStore#recordWaitingRun(AgentSession, String, WaitingMessage)
		 */
		WAITING;
	}

	/**
	 * Kind of human-in-the-loop request. Mirrors the <code>tl.ai.execution:InteractionType</code>
	 * enumeration.
	 */
	/**
	 * What kind of thing an agent kept about a user.
	 *
	 * @see com.top_logic.ai.core.execution.model.UserMemory
	 */
	public enum MemoryKind {
		/** How the user wants to be served. */
		PREFERENCE,

		/** Something that is the case about the user or their work. */
		FACT,

		/** A judgement the user passed on the work, to be honoured next time. */
		FEEDBACK;

		/**
		 * The kind named by the given string, case-insensitively, or {@code null} when the string
		 * names none.
		 *
		 * <p>
		 * The argument comes from a model, so it is matched leniently rather than parsed: an
		 * unrecognised word is answered with {@code null} and refused by the caller with a message
		 * naming the three, not with an exception the model cannot read.
		 * </p>
		 */
		public static MemoryKind byName(String name) {
			if (name == null) {
				return null;
			}
			String normalized = name.trim().toUpperCase(java.util.Locale.ROOT);
			for (MemoryKind kind : values()) {
				if (kind.name().equals(normalized)) {
					return kind;
				}
			}
			return null;
		}
	}

	/**
	 * What a run asked a human for. Mirrors the
	 * <code>tl.ai.execution:InteractionType</code> enumeration.
	 */
	public enum InteractionType {
		/** Tool-call approval. */
		APPROVAL,
		/** Free-text question. */
		QUESTION,
		/** Selection from options. */
		CHOICE,
		/** Sign-in of the person at an MCP server. */
		@Label("Sign-in")
		SIGN_IN;
	}

	/**
	 * Lifecycle state of an {@link InteractionRequest}. Mirrors the
	 * <code>tl.ai.execution:InteractionState</code> enumeration.
	 */
	public enum InteractionState {
		/** Waiting for a response. */
		PENDING,
		/** Answered by the responder. */
		RESOLVED,
		/** No response within the allowed time. */
		TIMED_OUT,
		/** Withdrawn, e.g. because the run was aborted. */
		CANCELLED;
	}

	/**
	 * What the user thought of the answer of a {@link Turn}. Mirrors the
	 * <code>tl.ai.execution:TurnRating</code> enumeration.
	 */
	public enum TurnRating {
		/** The answer helped. */
		UP,
		/** The answer did not help. */
		DOWN;
	}

	/**
	 * Configuration interface for {@link AgentExecutionStore}.
	 */
	public interface Config<I extends AgentExecutionStore> extends ConfiguredManagedClass.Config<I> {

		/** Configuration property name for {@link #getUsageRetentionDays()}. */
		String USAGE_RETENTION_DAYS = "usage-retention-days";

		/**
		 * How many days the record of what an account consumed of the models is kept.
		 *
		 * <p>
		 * Older usage records are deleted once a day. A record that a token or money budget still
		 * counts is kept in any case. With {@code 0}, usage records are never deleted.
		 * </p>
		 */
		@Name(USAGE_RETENTION_DAYS)
		@Label("Retention of usage records (days)")
		@IntDefault(365)
		int getUsageRetentionDays();

		/** Configuration property name for {@link #getRunRetentionDays()}. */
		String RUN_RETENTION_DAYS = "run-retention-days";

		/**
		 * How many days the session of a background run or of a run started by a script is kept after
		 * its last activity.
		 *
		 * <p>
		 * Older sessions are deleted once a day, with their runs, questions, tasks, screenshots and
		 * documents. A session with a run that has not ended or with an open question is kept. The
		 * chats of the users are never deleted automatically. The usage records of a deleted session
		 * are kept. With {@code 0}, no session is deleted.
		 * </p>
		 */
		@Name(RUN_RETENTION_DAYS)
		@Label("Retention of background and script runs (days)")
		@IntDefault(0)
		int getRunRetentionDays();
	}

	/**
	 * Notified after the writer thread committed a change to the recorded agent data.
	 *
	 * <p>
	 * The seam a live user interface needs: a run writes from a background thread, so nothing in a
	 * browser window learns of the change by itself. A listener is called on the thread that asked
	 * for the write, once the writer thread has committed it, so it must return quickly and must
	 * not write through this service in turn - it hands the work to its own scheduler.
	 * </p>
	 */
	public interface ChangeListener {

		/**
		 * Called after a committed change.
		 *
		 * @param owner
		 *        The account whose data changed, or <code>null</code> when the change belongs to no
		 *        particular account.
		 */
		void onAgentDataChanged(Person owner);

		/**
		 * Called after a session and everything recorded under it was deleted.
		 *
		 * <p>
		 * Separate from {@link #onAgentDataChanged(Person)} because a deletion is the one change a
		 * listener cannot answer by re-reading: whoever still holds the session - an open window's
		 * in-memory chat state, a cache - has to be told <em>which</em> one is gone, and the object
		 * itself no longer exists to be asked. The id is the one the browser and the chat's commands
		 * use, read before the delete.
		 * </p>
		 *
		 * <p>
		 * Called on the thread that asked for the delete, once the writer thread committed it, and
		 * immediately before the matching {@link #onAgentDataChanged(Person)}. A session that was not
		 * deleted through {@link AgentExecutionStore#deleteSession(AgentSession)} is reported when a run
		 * of it finds it deleted, on the thread of that run, and maybe by several runs. Same contract:
		 * return quickly, and do not write through this service in turn.
		 * </p>
		 *
		 * @param owner
		 *        The account the deleted session belonged to, or <code>null</code> when it had
		 *        none or is not known any more.
		 * @param sessionId
		 *        The deleted session's id, never empty.
		 */
		default void onSessionDeleted(Person owner, String sessionId) {
			// Most listeners only care that something changed; see onAgentDataChanged.
		}

		/**
		 * Called after the stop of a run was requested with its cancel marker, see
		 * {@link AgentExecutionStore#requestCancel(AgentExecution)}.
		 *
		 * <p>
		 * For whoever holds the run in this process, so that the stop does not wait until the marker is
		 * read. Called on the thread that asked for the stop, once the marker is committed. Same
		 * contract as {@link #onSessionDeleted(Person, String)}.
		 * </p>
		 *
		 * @param execution
		 *        The record of the run.
		 */
		default void onCancelRequested(AgentExecution execution) {
			// Most listeners hold no run.
		}
	}

	/**
	 * Maximum seconds a caller waits for its write; recording is best-effort, so a stalled
	 * commit degrades the caller instead of hanging it (and everything serialized behind it).
	 */
	private static final long WRITE_TIMEOUT_SECONDS = 30;

	/** Queue depth above which a warning is logged — a growing queue means a stalled commit. */
	private static final int QUEUE_WARN_THRESHOLD = 25;

	/**
	 * What {@link #failOrphanedRunningExecutions(Date)} records as the error of a run it swept.
	 *
	 * <p>
	 * Read by an administrator in the run monitor, so it says what happened instead of naming a
	 * code.
	 * </p>
	 */
	static final String ORPHANED_RUN_ERROR =
		"The process ended before this run finished; no agent loop survives a restart.";

	/**
	 * How long after the start expired usage records and sessions are deleted for the first time: late
	 * enough for the service that configures the budgets, whose window extends the retention time of
	 * the usage records, to run.
	 */
	private static final long CLEANUP_DELAY_HOURS = 1;

	private static final long CLEANUP_PERIOD_HOURS = 24;

	/**
	 * The id of a session as {@link TLID#toString()} writes it, around its
	 * {@link TLID#toExternalForm() external form}.
	 */
	private static final Pattern SESSION_ID = Pattern.compile("ID\\((\\d{1,19})\\)");

	private final UsageLedger _usageLedger;

	private final SessionRetention _sessionRetention;

	/** The periodic deletions of what has expired. */
	private final List<ScheduledFuture<?>> _cleanups = new ArrayList<>();

	private ThreadPoolExecutor _writer;

	private volatile Thread _writerThread;

	private final CopyOnWriteArrayList<ChangeListener> _changeListeners = new CopyOnWriteArrayList<>();

	/**
	 * Creates an {@link AgentExecutionStore}.
	 */
	public AgentExecutionStore(InstantiationContext context, Config<?> config) {
		super(context, config);
		_usageLedger = new UsageLedger(this, config.getUsageRetentionDays());
		_sessionRetention = new SessionRetention(this, config.getRunRetentionDays());
	}

	/**
	 * What the accounts consumed, kept independently of the recorded runs.
	 */
	public UsageLedger usageLedger() {
		return _usageLedger;
	}

	@Override
	protected void startUp() {
		super.startUp();
		// Before the writer exists: no run of this process can have been recorded yet, which is
		// what makes this instant a safe cut-off for the orphan sweep below.
		Date bootTime = new Date();
		_writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
			new LinkedBlockingQueue<>(), runnable -> {
				Thread thread = new Thread(runnable, "agent-execution-store");
				thread.setDaemon(true);
				_writerThread = thread;
				return thread;
			});
		cancelOrphanedPendingInteractions();
		failOrphanedRunningExecutions(bootTime);
		scheduleCleanup(_usageLedger::deleteExpiredQuietly);
		scheduleCleanup(_sessionRetention::deleteExpiredQuietly);
	}

	private void scheduleCleanup(Runnable cleanup) {
		_cleanups.add(SchedulerService.getInstance().scheduleWithFixedDelay(cleanup, CLEANUP_DELAY_HOURS,
			CLEANUP_PERIOD_HOURS, TimeUnit.HOURS));
	}

	/**
	 * Cancels every interaction request still marked {@link InteractionState#PENDING} at startup.
	 *
	 * <p>
	 * No agent run survives a process restart, so a request left pending — e.g. the server was
	 * stopped or the provider service was reconfigured while a user approval was open — is
	 * orphaned: nothing will ever answer it. Left in place it would be re-surfaced to the user on
	 * every visit to that chat and block the composer. Best-effort: a failure here must never
	 * prevent startup.
	 * </p>
	 */
	private void cancelOrphanedPendingInteractions() {
		try {
			int cancelled = write(() -> {
				try (Transaction tx = beginTx("Cancel orphaned pending interaction requests")) {
					TLClassifier cancelledState = interactionStateClassifier(InteractionState.CANCELLED);
					Date now = new Date();
					int count = 0;
					for (InteractionRequest request : pendingInteractions()) {
						request.setState(cancelledState);
						request.setResolvedAt(now);
						count++;
					}
					tx.commit();
					return count;
				}
			});
			if (cancelled > 0) {
				Logger.info("Cancelled " + cancelled
					+ " orphaned pending interaction request(s) left by a previous run at startup.",
					AgentExecutionStore.class);
			}
		} catch (RuntimeException ex) {
			Logger.warn("Could not cancel orphaned pending interaction requests at startup: "
				+ ex.getMessage(), ex, AgentExecutionStore.class);
		}
	}

	/**
	 * Fails every {@link AgentExecution} that an earlier process left in
	 * {@link ExecutionStatus#RUNNING} without an end date.
	 *
	 * <p>
	 * No agent loop survives a process restart, and neither does the queue of the runs that wait for a
	 * worker ({@link ExecutionStatus#WAITING}), so such a row is a ghost: nothing will ever finish
	 * it, the operator view keeps counting it among the runs in flight, and every restart adds
	 * more. It is failed rather than cancelled - {@link ExecutionStatus#CANCELLED} says somebody
	 * asked the run to stop, while this one was cut off - and it gets the end date it never wrote,
	 * so that its displayed duration stops growing. Best-effort: a failure here must never prevent
	 * startup.
	 * </p>
	 *
	 * <p>
	 * Only rows started <em>before</em> {@code bootTime} are swept. A run of this process cannot
	 * have started earlier, because recording a run needs this service, so the cut-off keeps the
	 * sweep off every run that is genuinely alive - including one that starts while the remaining
	 * services are still coming up. A row without a start date was never written completely and is
	 * swept as well.
	 * </p>
	 *
	 * <p>
	 * Single-node assumption: with several nodes on one database, a booting node cannot tell a
	 * ghost from a run another node is serving right now, and would end the latter's row too.
	 * </p>
	 *
	 * @param bootTime
	 *        The instant this service started; every run this process records is younger.
	 * @return How many rows were failed, {@code 0} also when the sweep itself failed.
	 */
	int failOrphanedRunningExecutions(Date bootTime) {
		try {
			int failed = write(() -> {
				try (Transaction tx = beginTx("Fail orphaned running agent executions")) {
					TLClassifier error = statusClassifier(ExecutionStatus.ERROR);
					Date now = new Date();
					int count = 0;
					for (AgentExecution execution : unfinishedExecutions()) {
						if (execution.getEndedAt() != null) {
							continue;
						}
						Date startedAt = execution.getStartedAt();
						if (startedAt != null && !startedAt.before(bootTime)) {
							continue;
						}
						endedUnstarted(execution, now);
						execution.setStatus(error);
						execution.setStopReason(StopReason.ERROR.name());
						execution.setErrorMessage(ORPHANED_RUN_ERROR);
						execution.setEndedAt(now);
						closeInterruptedTurns(execution);
						count++;
					}
					tx.commit();
					return count;
				}
			});
			if (failed > 0) {
				Logger.info("Failed " + failed
					+ " agent execution(s) left running by a previous process at startup.",
					AgentExecutionStore.class);
			}
			return failed;
		} catch (RuntimeException ex) {
			Logger.warn("Could not fail orphaned running agent executions at startup: "
				+ ex.getMessage(), ex, AgentExecutionStore.class);
			return 0;
		}
	}

	/**
	 * Rewrites the checkpointed turns of a swept run as turns that ended (#598).
	 *
	 * <p>
	 * The checkpoint is what the chat shows of the run - the user's message and everything the
	 * agent did before the process ended - but it was written while the run was still waiting or
	 * working. See {@link InterruptedTranscript}. Turns of which one cannot be read are left as they
	 * are: the row is still failed, and a damaged turn is no reason to lose the rest of the sweep.
	 * Runs inside the caller's transaction.
	 * </p>
	 */
	private void closeInterruptedTurns(AgentExecution execution) {
		List<Turn> rows = turnsOf(execution);
		if (rows.isEmpty()) {
			return;
		}
		try {
			List<PersistedTurn> turns = new ArrayList<>(rows.size());
			for (Turn row : rows) {
				turns.add(TurnRecords.read(row));
			}
			InterruptedTranscript.close(turns);
			for (int i = 0; i < rows.size(); i++) {
				TurnRecords.apply(rows.get(i), turns.get(i));
			}
		} catch (IOException | RuntimeException ex) {
			Logger.warn("Could not close the turns of interrupted run " + execution.getRunId()
				+ ": " + ex.getMessage(), ex, AgentExecutionStore.class);
		}
	}

	/**
	 * Writes the turns a running run has recorded so far, so that a process ending in the middle of
	 * it does not take the turn with it (#598).
	 *
	 * <p>
	 * The final turns are written by
	 * {@link #finishExecution(AgentExecution, ExecutionStatus, StopReason, String, TokenUsage, List, String)
	 * finishExecution}, which a run cut off by a restart never reaches - and the one moment a run is
	 * most likely to be cut off is while it waits for a person, which can take the rest of the
	 * day. Without a checkpoint the conversation came back from a restart without the user's own
	 * message.
	 * </p>
	 *
	 * <p>
	 * Does not wait: the agent thread calls this at every message boundary and must not be slowed
	 * by a commit. The write is queued on the writer thread, behind whatever the run wrote before
	 * and ahead of its {@code finishExecution}, so a checkpoint can never overwrite the final
	 * turns; a row that has ended anyway (the sweep, a second finish) is left alone. The
	 * {@code turns} supplier is asked on the writer thread, when the write is carried out, so that a
	 * caller can coalesce: while one checkpoint is queued, a further boundary need not queue
	 * another, the queued one will write the later state. Best-effort: a failure is logged and the
	 * run goes on.
	 * </p>
	 *
	 * @param execution
	 *        The running execution.
	 * @param turns
	 *        All turns of the run at the moment the write is carried out; returning
	 *        <code>null</code> writes nothing.
	 * @return Whether the write was queued; {@code false} when the store is not running, in which
	 *         case {@code turns} is never asked.
	 */
	public boolean checkpointTurns(AgentExecution execution, Supplier<List<PersistedTurn>> turns) {
		return enqueue(() -> {
			try {
				List<PersistedTurn> current = turns.get();
				if (current == null) {
					return;
				}
				unlessDeleted(execution, () -> {
					if (execution.getEndedAt() != null) {
						return null;
					}
					try (Transaction tx = beginTx("Checkpoint agent execution " + execution.getRunId())) {
						if (syncTurns(execution, current)) {
							tx.commit();
						}
					}
					return null;
				});
			} catch (RuntimeException ex) {
				Logger.warn("Failed to checkpoint the turns of an agent run: " + ex.getMessage(), ex,
					AgentExecutionStore.class);
			}
		});
	}

	/**
	 * Runs {@code work} on the dedicated writer thread inside a fresh system interaction, behind
	 * everything queued there before, without waiting for it.
	 *
	 * @param work
	 *        What to do; handles its failures itself.
	 * @return Whether the work was queued; {@code false} when the store is not running, in which case
	 *         {@code work} is never run.
	 *
	 * @see #onWriterThread(Supplier)
	 */
	boolean enqueue(Runnable work) {
		ThreadPoolExecutor writer = _writer;
		if (writer == null) {
			return false;
		}
		try {
			writer.execute(() -> ThreadContext.inSystemContext(AgentExecutionStore.class, work::run));
			return true;
		} catch (RejectedExecutionException ex) {
			// The store is shutting down; the run is about to be cut off anyway.
			return false;
		}
	}

	/**
	 * Writes a part of a run's turns anew, after that run has written them.
	 *
	 * <p>
	 * A background subagent ends long after the lead's turn that started it, and the lead's run
	 * writes its turns when it ends, holding the subagent's part as it was then: running. The part's
	 * end has to reach the database as well, or every window that reads the conversation from there -
	 * another window of the account, the same window once it has dropped the chat from its cache -
	 * shows the subagent at work for ever. Waits for the commit, so that whoever is told about the
	 * end next reads it from the database.
	 * </p>
	 *
	 * <p>
	 * A run that has not ended yet is left alone, without reading its turns: its final turns are
	 * taken from the conversation when they are written, behind this on the writer thread, so they
	 * carry the part's current form anyway. Rewriting its checkpoint would parse and store the
	 * lead's turns once per status change of every subagent it waits for - the lead of a research run
	 * waits for all of them. Should the process end before the run does, the startup sweep closes the
	 * checkpoint as interrupted, and a subagent part still at work in it with it
	 * ({@link InterruptedTranscript}). Turns that do not hold the part are left alone too.
	 * Best-effort: a failure is logged.
	 * </p>
	 *
	 * @param execution
	 *        The run whose turns hold the part.
	 * @param part
	 *        The part's new form; matched by its id.
	 */
	public void replaceTurnPart(AgentExecution execution, Part part) {
		try {
			record(execution, () -> {
				if (execution.getEndedAt() == null) {
					return null;
				}
				for (Turn row : turnsOf(execution)) {
					PersistedTurn turn;
					try {
						turn = TurnRecords.read(row);
					} catch (IOException ex) {
						Logger.warn("Cannot look for part " + part.id() + " in the unreadable turn "
							+ row.getTurnId() + " of run " + execution.getRunId() + ": " + ex.getMessage(),
							AgentExecutionStore.class);
						continue;
					}
					if (!ConversationLogSerializer.replacePart(turn, part)) {
						continue;
					}
					try (Transaction tx = beginTx("Update turn of agent execution " + execution.getRunId())) {
						TurnRecords.apply(row, turn);
						tx.commit();
					}
					break;
				}
				return null;
			});
		} catch (RuntimeException ex) {
			Logger.warn("Failed to update part " + part.id() + " in the turns of an agent run: " + ex.getMessage(),
				ex, AgentExecutionStore.class);
		}
	}

	@Override
	protected void shutDown() {
		for (ScheduledFuture<?> cleanup : _cleanups) {
			cleanup.cancel(false);
		}
		_cleanups.clear();
		if (_writer != null) {
			ExecutorShutdown.stop(_writer, "agent data");
			_writer = null;
			_writerThread = null;
		}
		super.shutDown();
	}

	/**
	 * Runs the given mutation on the dedicated writer thread inside a fresh system interaction.
	 *
	 * <p>
	 * A fresh interaction always carries a committable KB context, so writes succeed regardless
	 * of the caller's context — including read-only ones (e.g. TL-Script evaluation during
	 * rendering) where a transaction begun on the calling thread could never commit. It also
	 * keeps run recording independent of any business transaction the caller may have open:
	 * a rolled-back caller transaction cannot take the recording down with it.
	 * </p>
	 *
	 * <p>
	 * Cancelling an agent run does not end this wait: a cancellation interrupts no thread (see
	 * {@link RunCancellationBinding}), and a write takes milliseconds. An interrupt from elsewhere
	 * ends it with a {@link RuntimeException}; the mutation is already queued then and still commits
	 * on the writer thread - only the wait for its result is given up.
	 * </p>
	 */
	private <T> T write(Supplier<T> mutation) {
		return onWriterThread(mutation);
	}

	/**
	 * {@link #write(Supplier) Writes} what a run records into its session or its own record, unless
	 * that was deleted: a run goes on for a moment after its conversation was deleted, and what it
	 * records then belongs to nothing.
	 *
	 * @param whole
	 *        The {@link AgentSession} or {@link AgentExecution} the record belongs to; <code>null</code>
	 *        for a run that got no record, because its session was deleted when it began.
	 * @return What {@code mutation} returned; <code>null</code> when there is no {@code whole} (any more).
	 */
	private <T> T record(TLObject whole, Supplier<T> mutation) {
		return write(() -> unlessDeleted(whole, mutation));
	}

	/**
	 * Does what {@link #record(TLObject, Supplier)} describes; must run on the writer thread.
	 *
	 * <p>
	 * The object can also be deleted by another thread while {@code mutation} runs, which then fails to
	 * commit. That is the same case.
	 * </p>
	 */
	private static <T> T unlessDeleted(TLObject whole, Supplier<T> mutation) {
		if (whole == null || !whole.tValid()) {
			return null;
		}
		try {
			return mutation.get();
		} catch (RuntimeException ex) {
			HistoryUtils.updateSessionRevision();
			if (!whole.tValid()) {
				return null;
			}
			throw ex;
		}
	}

	/**
	 * Runs {@code work} on the dedicated writer thread inside a fresh system interaction, and waits
	 * for its result.
	 *
	 * <p>
	 * {@link #write} is this for a mutation; {@link #sessionOf} is this for a <em>read</em> of a row
	 * the calling thread's revision cannot see. Same thread, same fresh interaction, same waiting
	 * and cancellation behaviour - see {@link #write}.
	 * </p>
	 */
	<T> T onWriterThread(Supplier<T> work) {
		if (Thread.currentThread() == _writerThread) {
			// A mutation that calls another one: running it directly avoids a self-submit
			// deadlock (single writer thread waiting on its own queue).
			return work.get();
		}
		ThreadPoolExecutor writer = _writer;
		if (writer == null) {
			throw new IllegalStateException("AgentExecutionStore is not started.");
		}
		int queued = writer.getQueue().size();
		if (queued > QUEUE_WARN_THRESHOLD) {
			Logger.warn("Agent-data writer queue depth is " + queued
				+ " — a commit is stalled or writes outpace the writer.", AgentExecutionStore.class);
		}
		try {
			return writer.submit(
				() -> ThreadContext.inSystemContext(AgentExecutionStore.class, work::get))
				.get(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (InterruptedException ex) {
			// Restore the flag before leaving: the interrupt belongs to whoever set it, and code
			// further up the stack (the agent loop's abort checks, later blocking calls) still has
			// to see it.
			Thread.currentThread().interrupt();
			throw new RuntimeException("Interrupted while writing agent execution data.", ex);
		} catch (TimeoutException ex) {
			throw new RuntimeException("Timed out after " + WRITE_TIMEOUT_SECONDS
				+ "s waiting for the agent-data writer; the write may still complete.", ex);
		} catch (ExecutionException ex) {
			Throwable cause = ex.getCause();
			if (cause instanceof RuntimeException runtime) {
				throw runtime;
			}
			throw new RuntimeException("Failed to write agent execution data: " + cause.getMessage(), cause);
		}
	}

	/** Whether this service accepts writes; <code>false</code> as soon as it shuts down. */
	boolean isAcceptingWrites() {
		ThreadPoolExecutor writer = _writer;
		return writer != null && !writer.isShutdown();
	}

	/**
	 * Registers a listener that is told about every committed change.
	 *
	 * @see ChangeListener
	 */
	public void addChangeListener(ChangeListener listener) {
		if (listener != null) {
			_changeListeners.addIfAbsent(listener);
		}
	}

	/**
	 * Removes a listener registered with {@link #addChangeListener(ChangeListener)}.
	 */
	public void removeChangeListener(ChangeListener listener) {
		_changeListeners.remove(listener);
	}

	/**
	 * Tells the registered listeners that data of {@code owner} changed. Best-effort: a failing
	 * listener is logged and never disturbs the write that caused the notification.
	 */
	private void notifyChanged(Person owner) {
		for (ChangeListener listener : _changeListeners) {
			try {
				listener.onAgentDataChanged(owner);
			} catch (RuntimeException ex) {
				Logger.warn("Agent-data change listener failed: " + ex.getMessage(), ex,
					AgentExecutionStore.class);
			}
		}
	}

	/**
	 * Tells the registered listeners that the named session is gone. Best-effort, like
	 * {@link #notifyChanged(Person)}.
	 */
	private void notifySessionDeleted(Person owner, String sessionId) {
		if (sessionId == null || sessionId.isEmpty()) {
			return;
		}
		for (ChangeListener listener : _changeListeners) {
			try {
				listener.onSessionDeleted(owner, sessionId);
			} catch (RuntimeException ex) {
				Logger.warn("Session-deletion listener failed: " + ex.getMessage(), ex,
					AgentExecutionStore.class);
			}
		}
	}

	/** Tells the registered listeners of a requested stop. Best-effort, like {@link #notifyChanged(Person)}. */
	private void notifyCancelRequested(AgentExecution execution) {
		for (ChangeListener listener : _changeListeners) {
			try {
				listener.onCancelRequested(execution);
			} catch (RuntimeException ex) {
				Logger.warn("Stop listener failed: " + ex.getMessage(), ex, AgentExecutionStore.class);
			}
		}
	}

	/**
	 * The singleton service instance.
	 */
	public static AgentExecutionStore getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	// ---- AgentSession ----

	/**
	 * Creates a new {@link AgentSession} that runs with {@link ApprovalMode#MANUAL}.
	 *
	 * @param kind
	 *        How the session was started; must not be <code>null</code>.
	 * @param owner
	 *        The owning person; may be <code>null</code> for system-initiated sessions.
	 * @param title
	 *        Display title; may be <code>null</code>.
	 *
	 * @see #createSession(SessionKind, Person, String, ApprovalMode)
	 */
	public AgentSession createSession(SessionKind kind, Person owner, String title) {
		return createSession(kind, owner, title, ApprovalMode.MANUAL);
	}

	/**
	 * Creates a new {@link AgentSession} that runs with the given approval mode.
	 *
	 * <p>
	 * The mode is stored in the transaction that creates the session, so that the session states
	 * from the start whether its tool calls ask for approval.
	 * </p>
	 *
	 * @param kind
	 *        How the session was started; must not be <code>null</code>.
	 * @param owner
	 *        The owning person; may be <code>null</code> for system-initiated sessions.
	 * @param title
	 *        Display title; may be <code>null</code>.
	 * @param mode
	 *        Whether the tool calls of the session ask for approval; <code>null</code> for
	 *        {@link ApprovalMode#MANUAL}.
	 */
	public AgentSession createSession(SessionKind kind, Person owner, String title, ApprovalMode mode) {
		ApprovalMode initialMode = mode == null ? ApprovalMode.MANUAL : mode;
		AgentSession created = write(() -> {
		try (Transaction tx = beginTx("Create agent session")) {
			AgentSession session = TlAiExecutionFactory.getInstance().createAgentSession();
			session.setKind(kindClassifier(kind));
			session.setApprovalMode(approvalModeClassifier(initialMode));
			if (owner != null) {
				session.setOwner(owner);
			}
			session.setTitle(title);
			Date now = new Date();
			session.setCreatedAt(now);
			session.setLastUpdated(now);
			tx.commit();
			return session;
		}
		});
		// The owner as the caller named it, never read back from the new wrapper: this thread's view
		// of the database predates the row the writer thread just created.
		notifyChanged(owner);
		return created;
	}

	/**
	 * Changes data that another module keeps about a session, in one transaction on the writer
	 * thread, and tells the listeners about a change of data of the session's owner.
	 *
	 * <p>
	 * For a module with objects of its own that hang off a session, e.g. the contexts of an A2A
	 * conversation: their changes commit in the same order as the session's own, and they commit
	 * also from a thread whose context could not commit. Leaves {@link AgentSession#getLastUpdated()}
	 * alone.
	 * </p>
	 *
	 * <p>
	 * The calling thread sees the change after {@link HistoryUtils#updateSessionRevision()}.
	 * </p>
	 *
	 * @param session
	 *        The session the changed data belongs to.
	 * @param message
	 *        What the change does, for the commit message.
	 * @param change
	 *        Changes the data and returns a result. Runs on the writer thread inside the
	 *        transaction and must not wait for anything.
	 * @return The result of the change.
	 */
	public <T> T changeSessionData(AgentSession session, String message, Supplier<T> change) {
		Object[] owner = new Object[1];
		T result = write(() -> {
			try (Transaction tx = beginTx(message)) {
				T changed = change.get();
				tx.commit();
				owner[0] = session.getOwner();
				return changed;
			}
		});
		notifyChanged((Person) owner[0]);
		return result;
	}

	// ---- Session settings ----

	/**
	 * Whether the tool calls of a conversation ask for the user's approval.
	 *
	 * <p>
	 * Every session stores its mode from its creation on; a session without one, e.g. one whose
	 * value was cleared by hand, runs {@link ApprovalMode#MANUAL}.
	 * </p>
	 */
	public static ApprovalMode approvalModeOf(AgentSession session) {
		TLClassifier mode = session.getApprovalMode();
		return mode == null ? ApprovalMode.MANUAL : ApprovalMode.valueOf(mode.getName());
	}

	/**
	 * Stores whether the tool calls of a conversation ask for the user's approval.
	 *
	 * <p>
	 * Writes nothing when the session already stores this mode.
	 * </p>
	 *
	 * @return Whether anything was written.
	 */
	public boolean setApprovalMode(AgentSession session, ApprovalMode mode) {
		return updateSession(session, "Set agent session approval mode", s -> {
			TLClassifier newMode = approvalModeClassifier(mode);
			if (newMode.equals(s.getApprovalMode())) {
				return false;
			}
			s.setApprovalMode(newMode);
			return true;
		});
	}

	/**
	 * The settings of a conversation a window writes back: the effort chosen last, the tools approved
	 * for the rest of the conversation, and the skills loaded into it.
	 *
	 * <p>
	 * The approval mode is not among them: only the switch changes it, see
	 * {@link AgentExecutionStore#setApprovalMode(AgentSession, ApprovalMode)}.
	 * </p>
	 *
	 * @param effort
	 *        The effort chosen last, <code>null</code> for the agent's default.
	 * @param approvedTools
	 *        The tools approved for the rest of the conversation; their order carries no meaning.
	 * @param loadedSkills
	 *        The skills loaded into the conversation, in load order.
	 */
	public record SessionSettings(String effort, Set<String> approvedTools, List<String> loadedSkills) {
		// A transport record; see the type comment.
	}

	/**
	 * The settings the given session stores.
	 */
	public static SessionSettings settingsOf(AgentSession session) {
		return new SessionSettings(session.getLastEffort(), new LinkedHashSet<>(session.getApprovedTools()),
			List.copyOf(session.getLoadedSkills()));
	}

	/**
	 * Stores the settings of a conversation, each one only when it differs from the stored value.
	 *
	 * <p>
	 * Nothing is written when nothing changed. Leaves {@link AgentSession#getLastUpdated()} alone:
	 * a window saves the settings whenever it leaves a conversation, and that is not activity in it
	 * (Issue #557).
	 * </p>
	 *
	 * @return Whether anything was written.
	 */
	public boolean saveSettings(AgentSession session, SessionSettings settings) {
		return updateSession(session, "Save agent session settings", s -> {
			boolean changed = false;
			String effort = settings.effort();
			if (!Objects.equals(s.getLastEffort(), effort)) {
				s.setLastEffort(effort);
				changed = true;
			}
			Set<String> tools = settings.approvedTools();
			if (!new LinkedHashSet<>(s.getApprovedTools()).equals(tools)) {
				s.setApprovedTools(tools.stream().sorted().toList());
				changed = true;
			}
			List<String> skills = settings.loadedSkills();
			if (!s.getLoadedSkills().equals(skills)) {
				s.setLoadedSkills(List.copyOf(skills));
				changed = true;
			}
			return changed;
		});
	}

	/**
	 * Notes that the owner has seen what the background subagents of a conversation finished.
	 *
	 * <p>
	 * Writes {@link AgentSession#getNewsSeen()} only when a subagent run of the conversation ended
	 * after the stored value: showing a conversation without news writes nothing.
	 * </p>
	 *
	 * @return Whether anything was written.
	 */
	public boolean markNewsSeen(AgentSession session) {
		return updateSession(session, "Mark agent session news seen", s -> {
			Date seen = s.getNewsSeen();
			for (AgentExecution execution : s.getExecutions()) {
				Date ended = execution.getEndedAt();
				if (execution.getParentExecution() != null && ended != null
					&& (seen == null || ended.after(seen))) {
					Date now = new Date();
					s.setNewsSeen(now.after(ended) ? now : ended);
					return true;
				}
			}
			return false;
		});
	}

	/**
	 * What the recorded runs of a conversation consumed together.
	 *
	 * <p>
	 * Counts the runs the conversation consists of, not the runs of the subagents they started.
	 * </p>
	 */
	public TokenUsage conversationUsage(AgentSession session) {
		TokenUsage total = TokenUsage.EMPTY;
		for (AgentExecution execution : session.getExecutions()) {
			if (execution.getParentExecution() == null) {
				total = total.add(usageOf(execution));
			}
		}
		return total;
	}

	/**
	 * Changes a session in a transaction of its own, which is committed only when
	 * {@code change} answers that it changed something. A deleted session is not changed.
	 */
	private boolean updateSession(AgentSession session, String message, Predicate<AgentSession> change) {
		if (session == null) {
			return false;
		}
		Person[] owner = { null };
		boolean changed = Boolean.TRUE.equals(record(session, () -> {
			try (Transaction tx = beginTx(message)) {
				if (!change.test(session)) {
					// Nothing to say: committing an empty transaction would only burn a revision.
					return Boolean.FALSE;
				}
				owner[0] = session.getOwner();
				tx.commit();
				return Boolean.TRUE;
			}
		}));
		if (changed) {
			notifyChanged(owner[0]);
		}
		return changed;
	}

	/**
	 * Records what the conversation is about (Issue #508).
	 *
	 * <p>
	 * Written once, by whoever started the conversation with an object in hand - the chat element
	 * whose {@code subject} channel held one. Any model object may be the subject: which object a
	 * conversation belongs to is the host's question, not this module's.
	 * </p>
	 *
	 * <p>
	 * Does nothing when the session already has a subject: a conversation is about the object it was
	 * started from, and re-opening it beside another object does not move it there.
	 * </p>
	 *
	 * <p>
	 * Deleting the subject clears the reference and leaves the conversation, which is the default
	 * deletion policy and is what this feature wants - a conversation outlives the object it was
	 * about.
	 * </p>
	 *
	 * @param session
	 *        The session to stamp; must not be <code>null</code>.
	 * @param subject
	 *        The object the conversation is about. <code>null</code> stamps nothing.
	 * @return Whether the subject was written.
	 */
	public boolean setSubject(AgentSession session, TLObject subject) {
		if (subject == null) {
			return false;
		}
		// Both the check and the owner are read on the writer thread, like every other write here:
		// the calling thread's view of the database may predate the session it is stamping.
		boolean[] written = new boolean[1];
		Person owner = write(() -> {
			if (session.getSubject() != null) {
				return null;
			}
			try (Transaction tx = beginTx("Set agent session subject")) {
				session.setSubject(subject);
				tx.commit();
			}
			written[0] = true;
			return session.getOwner();
		});
		if (!written[0]) {
			return false;
		}
		notifyChanged(owner);
		return true;
	}

	/**
	 * Updates the session title.
	 *
	 * @see #replaceTitle(AgentSession, String, String)
	 */
	public void updateTitle(AgentSession session, String title) {
		updateSession(session, "Update agent session title", s -> setTitle(s, title));
	}

	/**
	 * Updates the session title, but only while the session carries the expected one.
	 *
	 * <p>
	 * For a title that was derived and gives way to a better one, and must not overwrite a title
	 * somebody gave the session in the meantime. The comparison and the write happen in one
	 * transaction, on the thread that makes every other change of a title.
	 * </p>
	 *
	 * @param session
	 *        The session to rename. A session deleted in the meantime is left alone.
	 * @param expectedTitle
	 *        The title the session must still carry.
	 * @param newTitle
	 *        The title it gets.
	 * @return Whether the title was written.
	 */
	public boolean replaceTitle(AgentSession session, String expectedTitle, String newTitle) {
		return updateSession(session, "Replace agent session title",
			s -> Objects.equals(expectedTitle, s.getTitle()) && setTitle(s, newTitle));
	}

	/** Writes the title; always a change, because it moves the session up in the list. */
	private static boolean setTitle(AgentSession session, String title) {
		session.setTitle(title);
		session.setLastUpdated(new Date());
		return true;
	}

	/**
	 * Looks up an {@link AgentSession} by its persistent object id (as produced by
	 * {@link KBUtils#getWrappedObjectName(TLObject)}), or <code>null</code> if none matches.
	 *
	 * <p>
	 * Used to resolve the string handle returned by an async run
	 * ({@code aiAgentChatAsync}) back to its session on a later polling request.
	 * </p>
	 */
	public AgentSession findSessionById(String sessionId) {
		return sessionById(sessionId);
	}

	/** Implementation of {@link #findSessionById(String)}. */
	static AgentSession sessionById(String sessionId) {
		Matcher id = SESSION_ID.matcher(StringServices.nonNull(sessionId));
		if (!id.matches()) {
			return null;
		}
		TLID sessionName;
		try {
			sessionName = IdentifierUtil.fromExternalForm(id.group(1));
		} catch (NumberFormatException ex) {
			// Beyond the range of an id, so no session has it.
			return null;
		}
		return sessionByName(sessionName);
	}

	private static AgentSession sessionByName(TLID sessionName) {
		KnowledgeObject session = PersistencyLayer.getKnowledgeBase().getKnowledgeObject(
			TLAnnotations.getTable(TlAiExecutionFactory.getAgentSessionType()), sessionName);
		return session == null ? null : session.getWrapper();
	}

	/**
	 * All sessions of the given kind owned by the given person, newest first.
	 *
	 * @param kind
	 *        Filter by session kind; <code>null</code> for all kinds.
	 */
	public List<AgentSession> sessionsForOwner(Person owner, SessionKind kind) {
		List<AgentSession> result = new ArrayList<>();
		if (owner == null) {
			return result;
		}
		TLClassifier kindFilter = kind != null ? kindClassifier(kind) : null;
		for (TLObject obj : owner.tReferers(TlAiExecutionFactory.getOwnerAgentSessionAttr())) {
			AgentSession session = (AgentSession) obj;
			if (kindFilter != null && !kindFilter.equals(session.getKind())) {
				continue;
			}
			result.add(session);
		}
		result.sort(Comparator.comparing(AgentSession::getLastUpdated,
			Comparator.nullsLast(Comparator.reverseOrder())));
		return result;
	}

	// ---- AgentExecution ----

	/**
	 * Records the start of an agent-loop invocation with status {@link ExecutionStatus#RUNNING}.
	 *
	 * <p>
	 * A row that stays {@link ExecutionStatus#RUNNING} without an end date marks a run that
	 * crashed mid-flight.
	 * </p>
	 *
	 * @param session
	 *        The session this run belongs to; must not be <code>null</code>.
	 * @param runId
	 *        The agent loop's run id; must not be <code>null</code>.
	 * @param agentName
	 *        Name of the agent handling the run; must not be <code>null</code>.
	 * @param model
	 *        The LLM model name; may be <code>null</code>.
	 * @param provider
	 *        The LLM provider id; may be <code>null</code>.
	 * @param parent
	 *        The delegating execution for sub-agent runs; <code>null</code> for top-level runs.
	 * @return The record of the run; <code>null</code> when the session or the delegating execution is
	 *         deleted, so that there is nothing the run could be a part of.
	 */
	public AgentExecution beginExecution(AgentSession session, String runId, String agentName,
			String model, String provider, AgentExecution parent) {
		return record(session, () -> {
		if (parent != null && !parent.tValid()) {
			return null;
		}
		try (Transaction tx = beginTx("Begin agent execution " + runId)) {
			AgentExecution execution = createExecution(session, runId, agentName, ExecutionStatus.RUNNING);
			execution.setModel(model);
			execution.setProvider(provider);
			if (parent != null) {
				execution.setParentExecution(parent);
			}
			tx.commit();
			return execution;
		}
		});
	}

	/**
	 * A message that is put on record before its run starts.
	 *
	 * @param owner
	 *        Who sends the message, the {@link AgentFile#getOwner() owner} of its files.
	 * @param files
	 *        The files to store with the message, each with its name and media type. They do not
	 *        expire: they are deleted with their message or with the session.
	 * @param turn
	 *        Creates the turn that holds the message, from the entries of the stored {@code files}
	 *        in their order. Called in the transaction that writes the message.
	 * @param keepTurns
	 *        How many turns of the conversation stay, counted from its start; the others are removed as
	 *        {@link #truncateConversation(AgentSession, int, Set)} does, because the message takes
	 *        their place. {@link #KEEP_ALL} for a message that follows the conversation.
	 * @param keepFiles
	 *        The {@link Part.FilePart#fileId() identifiers} of the files of removed turns that
	 *        the message takes over.
	 */
	public record WaitingMessage(Person owner, List<BinaryData> files,
			Function<List<Part.FilePart>, PersistedTurn> turn, int keepTurns, Set<String> keepFiles) {

		/** Value of {@link #keepTurns()} for a message that replaces nothing. */
		public static final int KEEP_ALL = -1;
	}

	/**
	 * Puts a message on record whose run waits for a worker, with status
	 * {@link ExecutionStatus#WAITING}.
	 *
	 * <p>
	 * One transaction removes what the message replaces and writes its files, its run and its turn: the
	 * message is on record completely, or nothing has changed. The run continues this record when it
	 * starts ({@link #startWaitingRun(AgentExecution, String, String, String, String)}); one that ends
	 * without having started ends it with {@link #endWaitingRun(AgentExecution, ExecutionStatus,
	 * StopReason, String, PersistedTurn)}. A record that still waits when the process ends is closed as
	 * interrupted at the next startup, like one of a run at work.
	 * </p>
	 *
	 * <p>
	 * Until the run starts, {@link AgentExecution#getStartedAt()} is the time of this call.
	 * </p>
	 *
	 * @param session
	 *        The session of the conversation; must not be <code>null</code>.
	 * @param agentName
	 *        The agent that is to answer; must not be <code>null</code>.
	 * @param message
	 *        The message.
	 * @return The record of the run.
	 */
	public AgentExecution recordWaitingRun(AgentSession session, String agentName, WaitingMessage message) {
		return write(() -> {
			try (Transaction tx = beginTx("Record a message")) {
				if (message.keepTurns() != WaitingMessage.KEEP_ALL) {
					truncate(session, message.keepTurns(), message.keepFiles());
				}
				List<Part.FilePart> parts = createFiles(session, message.owner(), message.files());
				AgentExecution execution = createExecution(session, UUID.randomUUID().toString(), agentName,
					ExecutionStatus.WAITING);
				syncTurns(execution, List.of(message.turn().apply(parts)));
				tx.commit();
				return execution;
			}
		});
	}

	/**
	 * Records that a run starts whose message is on record already: the record of
	 * {@link #recordWaitingRun(AgentSession, String, WaitingMessage)} becomes that of the run, with status
	 * {@link ExecutionStatus#RUNNING} and the current time as its start.
	 *
	 * @param execution
	 *        The record of the waiting run.
	 * @param runId
	 *        See {@link #beginExecution(AgentSession, String, String, String, String, AgentExecution)}.
	 * @param agentName
	 *        See {@link #beginExecution(AgentSession, String, String, String, String, AgentExecution)}.
	 * @param model
	 *        See {@link #beginExecution(AgentSession, String, String, String, String, AgentExecution)}.
	 * @param provider
	 *        See {@link #beginExecution(AgentSession, String, String, String, String, AgentExecution)}.
	 * @throws IllegalStateException
	 *         If the run does not wait any more. A deleted run is no error, and nothing is recorded.
	 */
	public void startWaitingRun(AgentExecution execution, String runId, String agentName, String model,
			String provider) {
		record(execution, () -> {
			if (!isWaiting(execution)) {
				throw new IllegalStateException("The record of run " + runId + " does not wait for its start.");
			}
			try (Transaction tx = beginTx("Begin agent execution " + runId)) {
				execution.setRunId(runId);
				execution.setAgentName(agentName);
				execution.setModel(model);
				execution.setProvider(provider);
				execution.setStatus(statusClassifier(ExecutionStatus.RUNNING));
				Date now = new Date();
				execution.setStartedAt(now);
				execution.getSession().setLastUpdated(now);
				tx.commit();
			}
			return null;
		});
	}

	/**
	 * Whether the given run still waits for a worker, read at the current revision; <code>false</code>
	 * for a deleted one.
	 */
	public boolean isWaiting(AgentExecution execution) {
		return write(() -> Boolean.valueOf(execution.tValid() && waits(execution))).booleanValue();
	}

	/**
	 * Ends the record of a run that did not start - it was refused, or failed while it was prepared -, so
	 * that the message of the user stays in the conversation with what they were told. Does nothing for a
	 * run that started, has ended or is deleted.
	 *
	 * @param execution
	 *        The record of the waiting run.
	 * @param status
	 *        The terminal status.
	 * @param stopReason
	 *        Why there is no answer; <code>null</code> if no reason of an agent loop applies.
	 * @param message
	 *        What went wrong.
	 * @param turn
	 *        The turn with the message and what the user was told instead of an answer.
	 * @return Whether the run was ended now.
	 */
	public boolean endWaitingRun(AgentExecution execution, ExecutionStatus status, StopReason stopReason,
			String message, PersistedTurn turn) {
		return write(() -> {
			if (!isWaiting(execution)) {
				return Boolean.FALSE;
			}
			finishExecution(execution, status, stopReason, message, TokenUsage.EMPTY, List.of(turn), null);
			return Boolean.TRUE;
		}).booleanValue();
	}

	/** Creates the record of a run in the given state, inside the caller's transaction. */
	private AgentExecution createExecution(AgentSession session, String runId, String agentName,
			ExecutionStatus status) {
		AgentExecution execution = TlAiExecutionFactory.getInstance().createAgentExecution();
		session.addExecution(execution);
		execution.setRunId(runId);
		execution.setAgentName(agentName);
		execution.setStatus(statusClassifier(status));
		Date now = new Date();
		execution.setStartedAt(now);
		session.setLastUpdated(now);
		return execution;
	}

	/**
	 * Stores what a run told the model about the situation it happens in.
	 *
	 * <p>
	 * Written as the run starts rather than with the rest of the record at the end, so that the
	 * block is visible while the run is still going and survives a run that never finishes - the two
	 * cases in which an administrator most wants to read it. Nothing is stored for a deleted run.
	 * </p>
	 */
	public void saveEnvironment(AgentExecution execution, String environment) {
		record(execution, () -> {
			try (Transaction tx = beginTx("Save agent run environment")) {
				execution.setEnvironment(environment);
				tx.commit();
			}
			return null;
		});
	}

	/**
	 * The stored system prompt of a conversation, as
	 * {@link com.top_logic.ai.core.agent.environment.ConversationPrompt#read(String)} reads it.
	 *
	 * <p>
	 * Read on the writer thread, because the run that stored it can have ended after the revision the
	 * calling thread reads at.
	 * </p>
	 *
	 * @return The stored value; <code>null</code> for a conversation without one, and for a deleted one.
	 */
	public String conversationPromptOf(AgentSession session) {
		return onWriterThread(() -> session.tValid() ? session.getConversationPrompt() : null);
	}

	/**
	 * Stores the system prompt of a conversation, which every later run of it sends. Nothing is stored
	 * for a deleted conversation.
	 *
	 * @param prompt
	 *        The value of
	 *        {@link com.top_logic.ai.core.agent.environment.ConversationPrompt#toJson()}.
	 */
	public void saveConversationPrompt(AgentSession session, String prompt) {
		record(session, () -> {
			try (Transaction tx = beginTx("Save conversation prompt")) {
				session.setConversationPrompt(prompt);
				tx.commit();
			}
			return null;
		});
	}

	/**
	 * Stores the model that is actually answering this run.
	 *
	 * <p>
	 * Written when a run fails over to another model (Gitea #344), so that the model column of the
	 * run monitor names what produced the answer rather than what was configured. Which models the
	 * run passed over, and why, is in its turns. Nothing is stored for a deleted run.
	 * </p>
	 *
	 * @param model
	 *        The model now serving the run.
	 * @param provider
	 *        Its catalog provider ID; may be <code>null</code>.
	 */
	public void saveModel(AgentExecution execution, String model, String provider) {
		record(execution, () -> {
			try (Transaction tx = beginTx("Save agent run model")) {
				execution.setModel(model);
				execution.setProvider(provider);
				tx.commit();
			}
			return null;
		});
	}

	/**
	 * Records the terminal state of an agent-loop invocation without a final answer.
	 *
	 * @see #finishExecution(AgentExecution, ExecutionStatus, StopReason, String, TokenUsage,
	 *      List, String)
	 */
	public void finishExecution(AgentExecution execution, ExecutionStatus status,
			StopReason stopReason, String errorMessage, TokenUsage usage, List<PersistedTurn> turns) {
		finishExecution(execution, status, stopReason, errorMessage, usage, turns, null);
	}

	/**
	 * Records the terminal state of an agent-loop invocation.
	 *
	 * @param status
	 *        Terminal status; must not be <code>null</code>.
	 * @param stopReason
	 *        Why the loop stopped; may be <code>null</code> if unknown.
	 * @param errorMessage
	 *        Failure details for {@link ExecutionStatus#ERROR} runs; may be <code>null</code>.
	 * @param usage
	 *        Total token usage of this run (excluding child executions); may be
	 *        <code>null</code>.
	 * @param turns
	 *        All turns of this run, written as its {@link Turn} objects; <code>null</code> leaves the
	 *        recorded turns as they are.
	 * @param response
	 *        The agent's final answer text (the same value the synchronous entry points return);
	 *        may be <code>null</code> when the run produced no answer (e.g. it failed).
	 *
	 * <p>
	 * Interaction requests of this execution still pending at run end (e.g. an approval nobody
	 * answered before the run was cancelled) are marked {@link InteractionState#CANCELLED}. The end of a
	 * deleted run is not recorded, which is no error.
	 * </p>
	 */
	public void finishExecution(AgentExecution execution, ExecutionStatus status,
			StopReason stopReason, String errorMessage, TokenUsage usage, List<PersistedTurn> turns,
			String response) {
		finishExecutionWithLatestTurns(execution, status, stopReason, errorMessage, usage, null,
			() -> turns, response);
	}

	/**
	 * Records the terminal state of an agent-loop invocation, with the turns taken when they are
	 * written.
	 *
	 * <p>
	 * A part of the run can change after the loop returned - a background subagent the run started
	 * ends - and {@link #replaceTurnPart(AgentExecution, Part)} writes that change into the turns
	 * this has written. Taking the turns only on the writer thread closes the gap in between: a
	 * change made before this write is in the turns, a change made after it is written on top of
	 * them.
	 * </p>
	 *
	 * @param cost
	 *        What this run cost (excluding child executions), in the currency it was recorded in;
	 *        may be <code>null</code> when nobody computed a cost, which leaves the row's cost
	 *        empty.
	 * @param turns
	 *        All turns of the run, asked on the writer thread; may answer <code>null</code>, which
	 *        leaves the recorded turns as they are.
	 *
	 * @see #finishExecution(AgentExecution, ExecutionStatus, StopReason, String, TokenUsage, List,
	 *      String)
	 */
	public void finishExecutionWithLatestTurns(AgentExecution execution, ExecutionStatus status,
			StopReason stopReason, String errorMessage, TokenUsage usage, Money cost,
			Supplier<List<PersistedTurn>> turns, String response) {
		record(execution, () -> {
		try (Transaction tx = beginTx("Finish agent execution " + execution.getRunId())) {
			cancelPendingInteractions(execution);
			Date now = new Date();
			endedUnstarted(execution, now);
			execution.setStatus(statusClassifier(status));
			execution.setStopReason(stopReason != null ? stopReason.name() : null);
			execution.setErrorMessage(errorMessage);
			if (usage != null) {
				execution.setInputTokens((long) usage.inputTokens());
				execution.setOutputTokens((long) usage.outputTokens());
				execution.setThinkingTokens((long) usage.thinkingTokens());
				execution.setCacheReadTokens((long) usage.cacheReadTokens());
				execution.setCacheWriteTokens((long) usage.cacheWriteTokens());
			}
			if (cost != null) {
				execution.setCost(Double.valueOf(usd(cost, "Run " + execution.getRunId())));
			}
			List<PersistedTurn> finalTurns = turns.get();
			if (finalTurns != null) {
				syncTurns(execution, finalTurns);
			}
			execution.setResponse(response);
			execution.setEndedAt(now);
			AgentSession session = execution.getSession();
			session.setLastUpdated(now);
			tx.commit();
		}
		return null;
		});
	}

	/**
	 * Requests cancellation of a running or waiting agent execution by setting and committing its persisted
	 * {@link AgentExecution#getCancelRequested() cancel marker}.
	 *
	 * <p>
	 * This is the cluster-safe half of async cancellation: the request is a normal KB write, so it
	 * works from any node - the node that receives the cancel need not be the node running the job.
	 * The node actually running the job observes the committed marker at HEAD (see
	 * {@link #isCancelRequested(AgentExecution)}) and cancels its in-memory
	 * {@link com.top_logic.ai.tool.api.CancellationToken}, which the agent loop already honors.
	 * </p>
	 *
	 * <p>
	 * A no-op for a run that has already reached a terminal state: there is nothing left to cancel.
	 * The current status is (re-)read at HEAD on the writer thread so a concurrently finishing run
	 * is seen correctly regardless of the caller's pinned revision. A run that waits for a worker ends
	 * without having started. The {@link ChangeListener}s of this node are told of the request.
	 * </p>
	 *
	 * <p>
	 * Each newly signalled run is logged at <code>INFO</code> with the account that asked for the
	 * stop. Each stop that sets the cancel marker comes through here (TL-Script, the command of
	 * the agent activity, an A2A cancel), so the log names the account for each of them. The stop
	 * button of the chat does not set the marker: it cancels the run through the window that runs it
	 * and writes no such line.
	 * </p>
	 *
	 * @param execution
	 *        The execution to cancel; must not be <code>null</code>.
	 * @return <code>true</code> if a running or waiting execution was newly signalled to cancel;
	 *         <code>false</code> if it was already terminal (or already signalled), or if it is
	 *         deleted, such as with its session.
	 */
	public boolean requestCancel(AgentExecution execution) {
		// Read on the calling thread: the write runs in a system context, which has no account.
		Person account = TLContext.currentUser();
		String actor = account == null ? "(none)" : account.getName();
		boolean requested = write(() -> {
			if (!execution.tValid() || isTerminal(execution) || execution.getCancelRequested()) {
				return Boolean.FALSE;
			}
			try (Transaction tx = beginTx("Request cancel of agent execution " + execution.getRunId())) {
				execution.setCancelRequested(true);
				tx.commit();
			}
			Logger.info("Run stop requested: run=" + execution.getRunId() + " user=" + actor,
				AgentExecutionStore.class);
			return Boolean.TRUE;
		}).booleanValue();
		if (requested) {
			notifyCancelRequested(execution);
		}
		return requested;
	}

	/**
	 * Whether the given execution's persisted cancel marker is set, read at KB HEAD. The run of a
	 * deleted execution is to stop as well: its conversation is gone.
	 *
	 * <p>
	 * Read on the writer thread inside a fresh system interaction so the marker committed by a
	 * (possibly remote) {@link #requestCancel(AgentExecution)} is visible even though the caller -
	 * typically the agent-loop thread - reads at an older pinned request revision.
	 * </p>
	 */
	public boolean isCancelRequested(AgentExecution execution) {
		return write(() -> Boolean.valueOf(readCancelRequested(execution))).booleanValue();
	}

	private static boolean readCancelRequested(AgentExecution execution) {
		return !execution.tValid() || execution.getCancelRequested();
	}

	/** What a run finds when it looks whether it is to go on. */
	enum StopSignal {

		/** The run goes on. */
		NONE,

		/** The stop of the run was requested, or its record is deleted. */
		STOP,

		/** The session of the run is deleted, and with it everything recorded of the conversation. */
		SESSION_DELETED

	}

	/**
	 * Reads whether a run is to stop, on the writer thread like
	 * {@link #isCancelRequested(AgentExecution)}, and waits for the read.
	 *
	 * @param execution
	 *        The record of the run; <code>null</code> when it has none (yet).
	 * @param session
	 *        The session of the run; <code>null</code> when it is not known.
	 */
	StopSignal stopSignal(AgentExecution execution, AgentSession session) {
		return onWriterThread(() -> readStopSignal(execution, session));
	}

	/**
	 * Queues the read of {@link #stopSignal(AgentExecution, AgentSession)} on the writer thread and
	 * returns at once.
	 *
	 * <p>
	 * Internal to the timer of {@link CancelSignalObserver}, which runs on the few threads that the
	 * {@link com.top_logic.basic.sched.SchedulerService} shares with the whole application. Such a
	 * thread must not wait for the writer, which can be busy with commits for seconds.
	 * </p>
	 *
	 * @return The read; a failed read fails it.
	 * @throws IllegalStateException
	 *         When this store is not started.
	 * @throws RejectedExecutionException
	 *         When this store is shutting down.
	 */
	Future<StopSignal> queueStopSignal(AgentExecution execution, AgentSession session) {
		ThreadPoolExecutor writer = _writer;
		if (writer == null) {
			throw new IllegalStateException("AgentExecutionStore is not started.");
		}
		Supplier<StopSignal> read = () -> readStopSignal(execution, session);
		return writer.submit(() -> ThreadContext.inSystemContext(AgentExecutionStore.class, read::get));
	}

	private static StopSignal readStopSignal(AgentExecution execution, AgentSession session) {
		if (session != null && !session.tValid()) {
			return StopSignal.SESSION_DELETED;
		}
		return execution != null && readCancelRequested(execution) ? StopSignal.STOP : StopSignal.NONE;
	}

	/**
	 * Whether the execution's status (read in the current interaction) is a terminal one.
	 */
	private boolean isTerminal(AgentExecution execution) {
		TLClassifier status = execution.getStatus();
		return status != null && !ExecutionStatus.RUNNING.name().equals(status.getName()) && !waits(execution);
	}

	/** Whether the run of the given execution waits for a worker (read in the current interaction). */
	private static boolean waits(AgentExecution execution) {
		TLClassifier status = execution.getStatus();
		return status != null && ExecutionStatus.WAITING.name().equals(status.getName());
	}

	/**
	 * Moves the start of a run that ends while it waits to its end, so that the time it waited does not
	 * count as its duration. Does nothing for a run that started. Must be called in the transaction that
	 * ends the run, before its status changes.
	 */
	private static void endedUnstarted(AgentExecution execution, Date end) {
		if (waits(execution)) {
			execution.setStartedAt(end);
		}
	}

	/**
	 * The session an execution belongs to, resolved where that row is visible.
	 *
	 * <p>
	 * This is the sanctioned way for an <em>agent</em> thread to get from the run's
	 * {@link AgentExecution} to its {@link AgentSession}: the resolution happens on the writer
	 * thread, in a fresh interaction that reads at the current revision, because the calling
	 * thread's view need not include the row and dereferencing it there then throws "created after
	 * access revision N" (Gitea #405). The returned wrapper is, for the caller,
	 * another opaque token - hand it back to this service (as {@link #beginExecution}'s
	 * {@code session}), do not read attributes off it.
	 * </p>
	 *
	 * <p>
	 * Best-effort: a failure is logged and answered with <code>null</code>, which its callers treat
	 * as "record nothing", never as a reason to fail the run.
	 * </p>
	 *
	 * @param execution
	 *        The execution whose session is wanted; <code>null</code> and a deleted one yield
	 *        <code>null</code>.
	 */
	public AgentSession sessionOf(AgentExecution execution) {
		if (execution == null) {
			return null;
		}
		try {
			return onWriterThread(() -> execution.tValid() ? execution.getSession() : null);
		} catch (RuntimeException ex) {
			Logger.warn("Could not resolve the session of an agent execution: " + ex.getMessage(),
				ex, AgentExecutionStore.class);
			return null;
		}
	}

	/**
	 * The given cost as the US dollars that are recorded.
	 *
	 * <p>
	 * Every request is priced in US dollars ({@code RunCosts}), so another currency here is a
	 * caller's mistake; it is recorded as nothing rather than as a wrong amount.
	 * </p>
	 *
	 * @param cost
	 *        The cost to record.
	 * @param origin
	 *        What reported the cost, as the subject of the sentence in the log.
	 */
	static double usd(Money cost, String origin) {
		if (Money.USD.equals(cost.currency())) {
			return cost.amount();
		}
		Logger.error(origin + " reported its cost in " + cost.currency() + ", not in USD; it is recorded as"
			+ " costing nothing.", AgentExecutionStore.class);
		return 0;
	}

	/**
	 * Looks up an execution by its run id, or <code>null</code> if none exists.
	 */
	public AgentExecution findExecutionByRunId(String runId) {
		if (runId == null || runId.isEmpty()) {
			return null;
		}
		return CollectionUtil.getFirst(AttributeOperations.instancesWithValue(
			TlAiExecutionFactory.getAgentExecutionType(), AgentExecution.RUN_ID_ATTR, runId, AgentExecution.class));
	}

	/**
	 * All executions of the given session, oldest first.
	 */
	public List<AgentExecution> executionsOf(AgentSession session) {
		List<AgentExecution> result = new ArrayList<>(session.getExecutions());
		result.sort(Comparator.comparing(AgentExecution::getStartedAt,
			Comparator.nullsLast(Comparator.naturalOrder())));
		return result;
	}

	/**
	 * Drops the tail of a session's recorded conversation.
	 *
	 * <p>
	 * Used when the user regenerates an answer or edits an earlier message: what followed was said
	 * in reply to a turn that is going away, so it cannot stay. Runs are walked in start order and
	 * their {@link Turn turns} beyond {@code keepTurns} are deleted, with their ratings; a run left
	 * without a turn is deleted outright, together with everything recorded under it, so nothing
	 * dangles.
	 * </p>
	 *
	 * <p>
	 * A conversation of which no turn is kept starts anew, and its next run composes the system
	 * prompt again.
	 * </p>
	 *
	 * <p>
	 * The files of the removed messages are deleted, see
	 * {@link #truncateConversation(AgentSession, int, Set)} for keeping some of them.
	 * </p>
	 *
	 * @param session
	 *        the session to truncate; {@code null} is a no-op
	 * @param keepTurns
	 *        how many turns to keep, counted from the start of the session
	 * @return how many turns were removed
	 */
	public int truncateConversation(AgentSession session, int keepTurns) {
		return truncateConversation(session, keepTurns, Set.of());
	}

	/**
	 * Drops the tail of a session's recorded conversation as
	 * {@link #truncateConversation(AgentSession, int)} does, but keeps some files of the removed
	 * messages.
	 *
	 * @param session
	 *        the session to truncate; {@code null} is a no-op
	 * @param keepTurns
	 *        how many turns to keep, counted from the start of the session
	 * @param keepFiles
	 *        the {@link Part.FilePart#fileId() identifiers} of the files
	 *        that are not deleted, because the message that takes the place of a removed one has them
	 * @return how many turns were removed
	 */
	public int truncateConversation(AgentSession session, int keepTurns, Set<String> keepFiles) {
		if (session == null || keepTurns < 0) {
			return 0;
		}
		return write(() -> {
			try (Transaction tx = beginTx("Truncate agent session")) {
				int removed = truncate(session, keepTurns, keepFiles);
				tx.commit();
				return Integer.valueOf(removed);
			}
		}).intValue();
	}

	/**
	 * Does what {@link #truncateConversation(AgentSession, int, Set)} describes, inside the caller's
	 * transaction.
	 */
	private int truncate(AgentSession session, int keepTurns, Set<String> keepFiles) {
		int seen = 0;
		int removed = 0;
		List<AgentExecution> doomed = new ArrayList<>();
		List<Turn> dropped = new ArrayList<>();
		for (AgentExecution execution : executionsOf(session)) {
			if (execution.getParentExecution() != null) {
				// A sub-agent run is not part of the chat stream; it goes with its parent.
				continue;
			}
			List<Turn> rows = turnsOf(execution);
			int count = rows.size();
			if (count == 0) {
				continue;
			}
			int keepHere = Math.max(0, Math.min(count, keepTurns - seen));
			seen += count;
			if (keepHere == count) {
				continue;
			}
			removed += count - keepHere;
			dropped.addAll(rows.subList(keepHere, count));
			if (keepHere == 0) {
				doomed.add(execution);
			}
		}
		deleteFiles(session, dropped, keepFiles);
		for (Turn row : dropped) {
			row.tDelete();
		}
		for (AgentExecution execution : doomed) {
			// Takes the runs of the sub-agents along.
			execution.tDelete();
		}
		if (keepTurns == 0) {
			session.setConversationPrompt(null);
		}
		if (removed > 0) {
			session.setLastUpdated(new Date());
		}
		return removed;
	}

	/**
	 * The identifiers of the files that belong to the messages of the given turns.
	 *
	 * <p>
	 * A turn whose content cannot be read is skipped and logged. Its files stay until the session is
	 * deleted.
	 * </p>
	 */
	private static Set<String> fileIdsOf(List<Turn> rows) {
		Set<String> result = new LinkedHashSet<>();
		for (Turn row : rows) {
			try {
				result.addAll(ConversationLogSerializer.fileIds(TurnRecords.read(row)));
			} catch (IOException | RuntimeException ex) {
				Logger.warn("Cannot look for files in the unreadable turn " + row.getTurnId() + ": "
					+ ex.getMessage(), AgentExecutionStore.class);
			}
		}
		return result;
	}

	/**
	 * Deletes the files of the given turns inside the caller's transaction, before the turns are deleted
	 * themselves. A file that another turn of the conversation has as well stays.
	 *
	 * @param session
	 *        The session of the turns.
	 * @param dropped
	 *        The turns that are about to be deleted.
	 * @param keepFiles
	 *        The identifiers of the files that stay although no remaining turn has them.
	 */
	private void deleteFiles(AgentSession session, List<Turn> dropped, Set<String> keepFiles) {
		Set<String> obsolete = fileIdsOf(dropped);
		obsolete.removeAll(keepFiles);
		if (obsolete.isEmpty()) {
			return;
		}
		List<Turn> remaining = new ArrayList<>(conversationTurns(session));
		remaining.removeAll(dropped);
		obsolete.removeAll(fileIdsOf(remaining));
		for (AgentFile file : List.copyOf(session.getFiles())) {
			if (obsolete.contains(ReadFilter.idOf(file))) {
				file.tDelete();
			}
		}
	}

	/**
	 * Stores the files of a message in the session of its conversation, inside the caller's transaction.
	 *
	 * @return The entries for the message in the conversation log, in the order of the files.
	 */
	private static List<Part.FilePart> createFiles(AgentSession session, Person owner, List<BinaryData> files) {
		List<Part.FilePart> result = new ArrayList<>(files.size());
		for (BinaryData file : files) {
			AgentFile created = AgentFile.create(owner, file.getName(), file, null);
			session.addFile(created);
			result.add(AttachedFiles.part(created));
		}
		return result;
	}

	/**
	 * The files that belong to the given session, for the replay of its conversation.
	 *
	 * <p>
	 * They are read by the application, not with the rights of the current account. An identifier of a
	 * file that does not belong to the session yields nothing.
	 * </p>
	 *
	 * @param session
	 *        The session; must not be <code>null</code>.
	 */
	public static ConversationFiles filesOf(AgentSession session) {
		return fileId -> getInstance().onWriterThread(() -> {
			if (!session.tValid()) {
				return null;
			}
			for (AgentFile file : session.getFiles()) {
				if (fileId.equals(ReadFilter.idOf(file))) {
					BinaryDataSource content = file.isExpired() ? null : file.getFile();
					return content == null ? null : content.toData();
				}
			}
			return null;
		});
	}

	/**
	 * Deletes the given session. Its parts are deleted with it: its {@link AgentSession#getExecutions()
	 * runs} with their requests and turns, its {@link AgentSession#getTasks() tasks},
	 * {@link AgentSession#getScreenshots() screenshots}, {@link AgentSession#getDocuments() documents}
	 * and {@link AgentSession#getFiles() files}. The {@link AgentSession#getArchivedPages() archived
	 * pages} it read stay.
	 *
	 * <p>
	 * Afterwards, the background subagents of the conversation are stopped, and the windows that show it
	 * are notified. A run that is still live finds its record deleted when it looks for a cancel request
	 * (see {@link #isCancelRequested(AgentExecution)}) and stops. When the session is deleted without
	 * this method, that run does the rest, see {@link #forgetDeletedSession(AgentSession)}.
	 * </p>
	 *
	 * <p>
	 * A session that is deleted already, also by another node of the cluster at the same time, is no
	 * error.
	 * </p>
	 */
	public void deleteSession(AgentSession session) {
		if (session != null) {
			deleteSession(session, current -> true);
		}
	}

	/**
	 * {@link #deleteSession(AgentSession) Deletes} the given session if it fulfills a condition.
	 *
	 * @param session
	 *        The session; must not be <code>null</code>.
	 * @param condition
	 *        Decides on the session at the current revision, on the writer thread directly before the
	 *        deletion, so that no run of this process records anything in between.
	 * @return Whether the session was deleted; <code>false</code> if it did not fulfill the condition or
	 *         was deleted already before this call.
	 */
	boolean deleteSession(AgentSession session, Predicate<AgentSession> condition) {
		// Read before the delete: afterwards the wrapper has no id to report any more, and a
		// listener that still holds this session needs to hear which one it was. The external form
		// is the id the browser and the chat's commands use, which is what such a listener keys its state on.
		TLID deletedId = session.tHandle().getObjectName();
		SessionDeletion deletion = record(session, () -> {
			if (!condition.test(session)) {
				return new SessionDeletion(false, null);
			}
			try (Transaction tx = beginTx("Delete agent session")) {
				// Read before the delete: afterwards the wrapper has no owner to report any more.
				Person owner = session.getOwner();
				session.tDelete();
				tx.commit();
				return new SessionDeletion(true, owner);
			}
		});
		if (deletion == null) {
			// Deleted by somebody else, who may have done so without telling this process.
			forgetSession(null, deletedId);
			return false;
		}
		if (!deletion.done()) {
			return false;
		}
		forgetSession(deletion.owner(), deletedId);
		notifyChanged(deletion.owner());
		return true;
	}

	/**
	 * The outcome of {@link #deleteSession(AgentSession, Predicate)} for a session that existed.
	 *
	 * @param done
	 *        Whether the session fulfilled the condition and was deleted.
	 * @param owner
	 *        The owner of the deleted session, may be <code>null</code>.
	 */
	private record SessionDeletion(boolean done, Person owner) {
		// Pure data.
	}

	/**
	 * Whether something still happens in the given session: one of its runs waits or works, or one of
	 * their requests waits for a person (read in the current interaction).
	 */
	boolean isInUse(AgentSession session) {
		for (AgentExecution execution : session.getExecutions()) {
			if (!isTerminal(execution) || execution.getInteractions().stream().anyMatch(AgentExecutionStore::isPending)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the given request waits for an answer (read in the current interaction). */
	private static boolean isPending(InteractionRequest request) {
		return interactionStateClassifier(InteractionState.PENDING).equals(request.getState());
	}

	/**
	 * Lets go of what this process holds in memory of a session that was deleted without
	 * {@link #deleteSession(AgentSession)}, e.g. with TL-Script: tells the {@link ChangeListener}s and
	 * stops the background subagents of the conversation.
	 *
	 * <p>
	 * Called by a run that finds its session deleted. Calling it again changes nothing.
	 * </p>
	 *
	 * @param session
	 *        The deleted session. Nothing but its identity is read.
	 */
	void forgetDeletedSession(AgentSession session) {
		forgetSession(null, session.tHandle().getObjectName());
	}

	/**
	 * {@link #forgetDeletedSession(AgentSession) Lets go} of the session with the given id if it is
	 * deleted, read at the current revision.
	 *
	 * @param sessionId
	 *        The id of a stored session, as the browser and the chat's commands use it.
	 * @return Whether the session is deleted; <code>false</code> for <code>null</code> and for a text
	 *         that is no id of a session.
	 */
	public boolean forgetIfDeleted(String sessionId) {
		TLID id;
		try {
			id = StringServices.isEmpty(sessionId) ? null : IdentifierUtil.fromExternalForm(sessionId);
		} catch (NumberFormatException ex) {
			return false;
		}
		if (id == null || onWriterThread(() -> Boolean.valueOf(sessionByName(id) != null)).booleanValue()) {
			return false;
		}
		forgetSession(null, id);
		return true;
	}

	/**
	 * The listeners first: a chat that is let go of starts no turn for a subagent that ends now.
	 */
	private void forgetSession(Person owner, TLID sessionId) {
		notifySessionDeleted(owner, sessionId.toExternalForm());
		stopSubagents(sessionId.toExternalForm(), sessionId.toString());
	}

	/**
	 * Stops the background subagents of a conversation that is being deleted: those of every window
	 * that showed it - also one that dropped it from its cache or was closed - and those of a run
	 * without a window. There is no conversation left to report to.
	 *
	 * @param ids
	 *        The ids the conversation's registries may be keyed with: the chat uses the external form
	 *        of the session's id, a run without a window the one its recorder derives.
	 */
	private static void stopSubagents(String... ids) {
		int cancelled = 0;
		for (String id : new LinkedHashSet<>(Arrays.asList(ids))) {
			if (id != null) {
				cancelled += SubagentRegistries.removeConversation(id);
			}
		}
		if (cancelled > 0) {
			Logger.info("Cancelled " + cancelled + " subagent(s) of deleted conversation " + ids[0] + ".",
				AgentExecutionStore.class);
		}
	}

	// ---- Turn ----

	/**
	 * Makes the recorded {@link Turn turns} of a run say exactly what {@code turns} says, in one
	 * transaction.
	 *
	 * <p>
	 * A turn is matched by its ID: a missing one is created, a differing one updated, and a recorded
	 * turn that {@code turns} no longer holds is deleted. The rating of a turn that stays is kept:
	 * it is the user's, not the run's. The files of the message of a deleted turn are deleted with it.
	 * Writing the same turns again writes nothing, and neither does writing the turns of a deleted run.
	 * </p>
	 *
	 * @param execution
	 *        The run whose turns these are; must not be <code>null</code>.
	 * @param turns
	 *        All turns of the run, in their order.
	 */
	public void writeTurns(AgentExecution execution, List<PersistedTurn> turns) {
		record(execution, () -> {
			try (Transaction tx = beginTx("Write turns of agent execution " + execution.getRunId())) {
				if (syncTurns(execution, turns)) {
					tx.commit();
				}
			}
			return null;
		});
	}

	/**
	 * Writes the difference between the run's recorded turns and {@code turns} inside the caller's
	 * transaction; answers whether anything changed.
	 */
	private boolean syncTurns(AgentExecution execution, List<PersistedTurn> turns) {
		Map<String, Turn> existing = new LinkedHashMap<>();
		List<Turn> obsolete = new ArrayList<>();
		for (Turn row : turnsOf(execution)) {
			if (existing.putIfAbsent(row.getTurnId(), row) != null) {
				obsolete.add(row);
			}
		}
		boolean changed = false;
		for (PersistedTurn turn : turns) {
			Turn row = existing.remove(turn.getId());
			if (row == null) {
				row = TlAiExecutionFactory.getInstance().createTurn();
				execution.addTurn(row);
				changed = true;
			}
			changed |= TurnRecords.apply(row, turn);
		}
		obsolete.addAll(existing.values());
		if (!obsolete.isEmpty()) {
			deleteFiles(execution.getSession(), obsolete, Set.of());
			for (Turn row : obsolete) {
				row.tDelete();
			}
			changed = true;
		}
		return changed;
	}

	/**
	 * The recorded turns of a run, in their order.
	 */
	public List<Turn> turnsOf(AgentExecution execution) {
		List<Turn> result = new ArrayList<>(execution.getTurns());
		result.sort(Comparator.comparing(Turn::getTurnNumber, Comparator.nullsLast(Comparator.naturalOrder()))
			.thenComparing(Turn::getStartedAt, Comparator.nullsLast(Comparator.naturalOrder())));
		return result;
	}

	/**
	 * The turns of a session's conversation, in the order the user saw them: the turns of its
	 * top-level runs, in the order the runs started.
	 *
	 * <p>
	 * A sub-agent's run is not part of the conversation, and its turns are not among these.
	 * </p>
	 */
	public List<Turn> conversationTurns(AgentSession session) {
		List<Turn> result = new ArrayList<>();
		for (AgentExecution execution : executionsOf(session)) {
			if (execution.getParentExecution() == null) {
				result.addAll(turnsOf(execution));
			}
		}
		return result;
	}

	/**
	 * The recorded turns of a run as the conversation reads them, in their order.
	 *
	 * <p>
	 * A turn whose content cannot be read is skipped and logged.
	 * </p>
	 */
	public List<PersistedTurn> readTurns(AgentExecution execution) {
		List<PersistedTurn> result = new ArrayList<>();
		for (Turn row : turnsOf(execution)) {
			try {
				result.add(TurnRecords.read(row));
			} catch (IOException | RuntimeException ex) {
				Logger.warn("Skipping unreadable turn " + row.getTurnId() + " of run " + execution.getRunId()
					+ ": " + ex.getMessage(), AgentExecutionStore.class);
			}
		}
		return result;
	}

	/**
	 * Records what the user thought of the answer of a turn.
	 *
	 * <p>
	 * Sets the {@link Turn#getRating() rating}, the {@link Turn#getRatingNote() note} and the
	 * {@link Turn#getRatedAt() time} of the rating together; withdrawing a rating clears all three.
	 * Nothing else of the turn changes.
	 * </p>
	 *
	 * @param turn
	 *        The rated turn; must not be <code>null</code>.
	 * @param rating
	 *        The rating; <code>null</code> withdraws it.
	 * @param note
	 *        What the user wrote with the rating; <code>null</code> or empty for nothing.
	 */
	public void rateTurn(Turn turn, TurnRating rating, String note) {
		notifyChanged(write(() -> {
			try (Transaction tx = beginTx("Rate turn " + turn.getTurnId())) {
				if (rating == null) {
					turn.setRating(null);
					turn.setRatingNote(null);
					turn.setRatedAt(null);
				} else {
					turn.setRating(turnRatingClassifier(rating));
					turn.setRatingNote(note == null || note.isEmpty() ? null : note);
					turn.setRatedAt(new Date());
				}
				tx.commit();
			}
			return turn.getExecution().getSession().getOwner();
		}));
	}

	/**
	 * The rating of a turn; <code>null</code> when the user did not rate it.
	 */
	public static TurnRating ratingOf(Turn turn) {
		TLClassifier rating = turn.getRating();
		return rating == null ? null : TurnRating.valueOf(rating.getName());
	}

	// ---- InteractionRequest ----

	/**
	 * Records a pending human-in-the-loop request.
	 *
	 * @param execution
	 *        The execution waiting for the response; must not be <code>null</code>.
	 * @param type
	 *        The interaction kind; must not be <code>null</code>.
	 * @param requestId
	 *        Correlation id used by the surface presenting the request; must not be
	 *        <code>null</code>.
	 * @param header
	 *        Short label (e.g. "Approval"); may be <code>null</code>.
	 * @param prompt
	 *        The question or approval text presented to the responder; may be <code>null</code>.
	 * @param payload
	 *        Structured request data, e.g. the tool name and the actual argument JSON of an
	 *        approval; may be <code>null</code>.
	 * @return The recorded request; <code>null</code> when the execution is deleted.
	 */
	public InteractionRequest createInteraction(AgentExecution execution, InteractionType type,
			String requestId, String header, String prompt, String payload) {
		return record(execution, () -> {
		try (Transaction tx = beginTx("Create interaction request " + requestId)) {
			InteractionRequest request = TlAiExecutionFactory.getInstance().createInteractionRequest();
			execution.addInteraction(request);
			request.setType(interactionTypeClassifier(type));
			request.setState(interactionStateClassifier(InteractionState.PENDING));
			request.setRequestId(requestId);
			request.setHeader(header);
			request.setPrompt(prompt);
			request.setPayload(payload);
			// The session owner is the person expected to respond (for chat sessions the
			// chatting user); a session without an owner leaves the request open to any user.
			// Resolved here on the writer thread, whose fresh system interaction sees KB HEAD and
			// thus the just-recorded execution/session — unlike the calling agent thread, whose
			// view of the database need not include them.
			AgentSession session = execution.getSession();
			Person responder = session == null ? null : session.getOwner();
			if (responder != null) {
				request.setResponder(responder);
			}
			request.setCreatedAt(new Date());
			tx.commit();
			return request;
		}
		});
	}

	/**
	 * Records the outcome of a human-in-the-loop request, located by its {@code requestId}.
	 *
	 * <p>
	 * The row is looked up and updated entirely on the writer thread, whose fresh system
	 * interaction sees KB HEAD. Callers therefore pass the stable {@code requestId} string
	 * (captured when the request was created) rather than a persistent {@link InteractionRequest}
	 * wrapper: the calling agent/tool thread's KB view is pinned to a revision that predates the
	 * row's creation, so dereferencing such a wrapper on that thread throws "created after access
	 * revision N". A request id that matches no persisted row (best-effort recording never
	 * committed it, or it was already removed) is a silent no-op.
	 * </p>
	 *
	 * @param requestId
	 *        Correlation id of the request to resolve; must not be <code>null</code>.
	 * @param state
	 *        Terminal state; must not be {@link InteractionState#PENDING}.
	 * @param resolution
	 *        The response data (decision, answer text, selected options); may be
	 *        <code>null</code>.
	 */
	public void resolveInteraction(String requestId, InteractionState state, String resolution) {
		if (state == InteractionState.PENDING) {
			throw new IllegalArgumentException("Resolution state must be terminal, not PENDING.");
		}
		write(() -> {
			InteractionRequest request = findInteractionByRequestId(requestId);
			if (request == null) {
				// Row was never persisted (best-effort) or is already gone: nothing to resolve.
				return null;
			}
			try (Transaction tx = beginTx("Resolve interaction request " + requestId)) {
				request.setState(interactionStateClassifier(state));
				request.setResolution(resolution);
				request.setResolvedAt(new Date());
				tx.commit();
			}
			return null;
		});
	}

	/**
	 * Finds the pending/resolved interaction row with the given correlation id, or
	 * <code>null</code> if none exists. Must run on the writer thread (KB HEAD) so a row committed
	 * after the caller's pinned revision is still found.
	 */
	private InteractionRequest findInteractionByRequestId(String requestId) {
		if (requestId == null) {
			return null;
		}
		return CollectionUtil.getFirst(AttributeOperations.instancesWithValue(
			TlAiExecutionFactory.getInteractionRequestType(), InteractionRequest.REQUEST_ID_ATTR, requestId,
			InteractionRequest.class));
	}

	/** All requests nobody answered yet. A copy, which a change of their state does not affect. */
	private static List<InteractionRequest> pendingInteractions() {
		return withClassifier(interactionStateClassifier(InteractionState.PENDING),
			TlAiExecutionFactory.getStateInteractionRequestAttr(), InteractionRequest.class);
	}

	/** All runs that did not end yet. A copy, which a change of their status does not affect. */
	private static List<AgentExecution> unfinishedExecutions() {
		TLReference status = TlAiExecutionFactory.getStatusAgentExecutionAttr();
		List<AgentExecution> result = new ArrayList<>();
		for (ExecutionStatus unfinished : List.of(ExecutionStatus.RUNNING, ExecutionStatus.WAITING)) {
			result.addAll(withClassifier(statusClassifier(unfinished), status, AgentExecution.class));
		}
		return result;
	}

	private static <T> List<T> withClassifier(TLClassifier value, TLReference reference, Class<T> type) {
		return value.tReferers(reference).stream().map(type::cast).toList();
	}

	/**
	 * All pending interaction requests addressed to the given person, oldest first.
	 *
	 * <p>
	 * Includes requests without a dedicated responder (any user may respond to those).
	 * </p>
	 */
	public List<InteractionRequest> pendingInteractionsFor(Person responder) {
		List<InteractionRequest> result = new ArrayList<>();
		for (InteractionRequest request : pendingInteractions()) {
			Person requestResponder = request.getResponder();
			if (requestResponder == null || requestResponder.equals(responder)) {
				result.add(request);
			}
		}
		result.sort(Comparator.comparing(InteractionRequest::getCreatedAt,
			Comparator.nullsLast(Comparator.naturalOrder())));
		return result;
	}

	// ---- AgentTask ----

	/**
	 * The wanted state of one task of a session's todo plan - what a
	 * {@link #syncTasks(AgentSession, List, int, AgentExecution) sync} makes the model say.
	 *
	 * <p>
	 * Plain data, so the caller can build it on an agent thread without touching the
	 * {@link com.top_logic.knowledge.service.KnowledgeBase}: the whole reconciliation - reading the
	 * existing rows and writing the difference - happens on the writer thread, which sees HEAD.
	 * </p>
	 *
	 * @param taskId
	 *        The identity of the task within its session; the key the sync matches rows on.
	 * @param subject
	 *        Brief title, or <code>null</code>.
	 * @param content
	 *        The detailed description, or <code>null</code>.
	 * @param activeForm
	 *        The task as the agent words it while working on it, or <code>null</code>.
	 * @param status
	 *        The task's status word, or <code>null</code>.
	 * @param owner
	 *        The agent that works on the task, <code>null</code> for the agent of the conversation.
	 * @param blockedBy
	 *        The IDs of the tasks of the same plan that must be completed before this one can start;
	 *        an ID that names no task of the plan is ignored.
	 * @param ordinal
	 *        The task's one-based position in the plan.
	 */
	public record TaskState(String taskId, String subject, String content, String activeForm, String status,
			String owner, List<String> blockedBy, int ordinal) {
		// A transport record; see the type comment.
	}

	/**
	 * Makes the session's persistent todo plan say exactly what {@code desired} says: missing tasks
	 * are created, differing ones updated, and tasks that are no longer wanted deleted - all in one
	 * transaction.
	 *
	 * <p>
	 * The caller passes plain {@link TaskState} data rather than persistent wrappers: rows are looked
	 * up, compared and written on the writer thread, so no wrapper is ever dereferenced on the
	 * (revision-pinned) agent thread that asked for the sync. Matching is by
	 * {@link TaskState#taskId()} within the session, which makes the call idempotent - repeating it
	 * writes nothing. The dependencies are set after every task exists, so a task may depend on one
	 * created by the same call.
	 * </p>
	 *
	 * @param session
	 *        The session whose plan is synchronized; <code>null</code> is a no-op.
	 * @param desired
	 *        The tasks the plan should consist of, in plan order; empty clears it.
	 * @param lastTaskId
	 *        The highest ID a task of the plan was given, deleted tasks included; stored in
	 *        {@link AgentSession#getLastTaskId()} when it is higher than the stored value.
	 * @param touchedBy
	 *        The execution to attribute created and changed rows to; may be <code>null</code>.
	 * @return Whether anything was actually written; nothing is for a deleted session.
	 */
	public boolean syncTasks(AgentSession session, List<TaskState> desired, int lastTaskId,
			AgentExecution touchedBy) {
		if (session == null) {
			return false;
		}
		List<TaskState> wanted = desired == null ? List.of() : desired;
		// Read on the writer thread with the rest: the caller may be an agent thread whose view of
		// the database predates the session row.
		Person[] owner = { null };
		boolean changed = Boolean.TRUE.equals(record(session, () -> {
			AgentExecution run = touchedBy == null || !touchedBy.tValid() ? null : touchedBy;
			try (Transaction tx = beginTx("Sync agent tasks")) {
				boolean grown = raiseLastTaskId(session, lastTaskId);
				if (!reconcileTasks(session, wanted, run) && !grown) {
					// Nothing to say: committing an empty transaction would only burn a revision.
					return Boolean.FALSE;
				}
				owner[0] = session.getOwner();
				tx.commit();
				return Boolean.TRUE;
			}
		}));
		if (changed) {
			notifyChanged(owner[0]);
		}
		return changed;
	}

	/** Stores the given task ID as the session's last one if it is higher; answers whether it was. */
	private static boolean raiseLastTaskId(AgentSession session, int lastTaskId) {
		Integer stored = session.getLastTaskId();
		if (stored != null && stored.intValue() >= lastTaskId) {
			return false;
		}
		if (stored == null && lastTaskId <= 0) {
			return false;
		}
		session.setLastTaskId(Integer.valueOf(lastTaskId));
		return true;
	}

	/**
	 * Writes the difference between the session's existing task rows and {@code desired} inside the
	 * caller's transaction; answers whether anything changed.
	 */
	private boolean reconcileTasks(AgentSession session, List<TaskState> desired,
			AgentExecution touchedBy) {
		Map<String, AgentTask> existing = new LinkedHashMap<>();
		List<AgentTask> obsolete = new ArrayList<>();
		for (AgentTask row : tasksOf(session)) {
			if (existing.putIfAbsent(row.getTaskId(), row) != null) {
				// One row per task id is the invariant; a duplicate is a leftover and goes.
				obsolete.add(row);
			}
		}

		boolean changed = false;
		Map<String, AgentTask> rows = new LinkedHashMap<>();
		for (TaskState state : desired) {
			AgentTask row = existing.remove(state.taskId());
			if (row == null) {
				row = TlAiExecutionFactory.getInstance().createAgentTask();
				session.addTask(row);
				row.setTaskId(state.taskId());
				row.setSubject(state.subject());
				row.setContent(state.content());
				row.setActiveForm(state.activeForm());
				row.setStatus(state.status());
				row.setOwner(state.owner());
				row.setOrdinal(Integer.valueOf(state.ordinal()));
				row.setLastTouchedByExecution(touchedBy);
				changed = true;
			} else {
				changed |= applyTaskState(row, state, touchedBy);
			}
			rows.put(state.taskId(), row);
		}

		// Only now that every wanted task has its row can a dependency name one created above.
		for (TaskState state : desired) {
			AgentTask row = rows.get(state.taskId());
			List<AgentTask> blockedBy = new ArrayList<>();
			for (String blockerId : state.blockedBy()) {
				AgentTask blocker = rows.get(blockerId);
				if (blocker != null && blocker != row && !blockedBy.contains(blocker)) {
					blockedBy.add(blocker);
				}
			}
			if (!blockedBy.equals(row.getBlockedBy())) {
				row.setBlockedBy(blockedBy);
				changed = true;
			}
		}

		obsolete.addAll(existing.values());
		for (AgentTask row : obsolete) {
			row.tDelete();
			changed = true;
		}
		return changed;
	}

	/** Applies {@code state} to an existing row, answering whether it changed anything. */
	private static boolean applyTaskState(AgentTask row, TaskState state, AgentExecution touchedBy) {
		boolean changed = false;
		if (!Objects.equals(row.getSubject(), state.subject())) {
			row.setSubject(state.subject());
			changed = true;
		}
		if (!Objects.equals(row.getContent(), state.content())) {
			row.setContent(state.content());
			changed = true;
		}
		if (!Objects.equals(row.getActiveForm(), state.activeForm())) {
			row.setActiveForm(state.activeForm());
			changed = true;
		}
		if (!Objects.equals(row.getStatus(), state.status())) {
			row.setStatus(state.status());
			changed = true;
		}
		if (!Objects.equals(row.getOwner(), state.owner())) {
			row.setOwner(state.owner());
			changed = true;
		}
		Integer ordinal = Integer.valueOf(state.ordinal());
		if (!ordinal.equals(row.getOrdinal())) {
			row.setOrdinal(ordinal);
			changed = true;
		}
		if (touchedBy != null && changed && !touchedBy.equals(row.getLastTouchedByExecution())) {
			row.setLastTouchedByExecution(touchedBy);
		}
		return changed;
	}

	/**
	 * All tasks of the given session, in plan order.
	 */
	public List<AgentTask> tasksOf(AgentSession session) {
		List<AgentTask> result = new ArrayList<>(session.getTasks());
		result.sort(Comparator.comparing(AgentTask::getOrdinal,
			Comparator.nullsLast(Comparator.naturalOrder())));
		return result;
	}

	// ---- Helpers ----

	/**
	 * Marks all still-pending interaction requests of the given execution as cancelled. Runs
	 * inside the caller's transaction.
	 */
	private void cancelPendingInteractions(AgentExecution execution) {
		Date now = new Date();
		for (InteractionRequest request : execution.getInteractions()) {
			if (isPending(request)) {
				request.setState(interactionStateClassifier(InteractionState.CANCELLED));
				request.setResolvedAt(now);
			}
		}
	}

	// ---- Screenshot ----

	/**
	 * Stores a screenshot as a part of the session the given run belongs to.
	 *
	 * <p>
	 * Written on the writer thread, in a transaction of its own, which commits before this method
	 * returns: the run's execution and session rows are this store's, and the calling agent thread's
	 * view of the database need not include them (Gitea #405). The screenshot therefore does not
	 * take part in the transaction of the agent's turn and is not rolled back with it.
	 * </p>
	 *
	 * @param origin
	 *        The run the screenshot was taken in; must not be <code>null</code>. <b>Read on the
	 *        writer thread</b>, not here - see {@link ExecutionHandle#get()}.
	 * @param name
	 *        Human-readable filename/label; must not be blank.
	 * @param image
	 *        The PNG payload; must not be empty.
	 * @param sourceUrl
	 *        The URL the page was captured from; may be <code>null</code>.
	 * @return What identifies the stored screenshot, as plain data the caller can read on any
	 *         thread.
	 * @see ScreenshotService#createScreenshot(AgentSession, String, byte[], String)
	 */
	public ScreenshotService.Saved createScreenshot(AgentExecution origin, String name, byte[] image,
			String sourceUrl) {
		Objects.requireNonNull(origin, "A screenshot is stored in the session of its run.");
		ScreenshotService screenshots = ScreenshotService.getInstance();
		return write(() -> {
			try (Transaction tx = beginTx("Store screenshot")) {
				Screenshot screenshot =
					screenshots.createScreenshot(origin.getSession(), name, image, sourceUrl);
				tx.commit();
				return new ScreenshotService.Saved(screenshot.getId(), screenshot.tId().asString());
			}
		});
	}

	// ---- ArchivedPage ----

	/**
	 * Records that the page with the given archived copy was read in the given conversation, so that
	 * whoever may read the conversation may read the copy.
	 *
	 * <p>
	 * Written on the writer thread, in a transaction of its own, like
	 * {@link #createScreenshot(AgentExecution, String, byte[], String) a screenshot}. A copy the
	 * conversation has already is not written again.
	 * </p>
	 *
	 * @param conversationId
	 *        The conversation of the run that read the page, see
	 *        {@link com.top_logic.ai.tool.api.RunInfo#conversationId()}. Without a recorded session of
	 *        that id, nothing is written.
	 * @param handle
	 *        The {@link ArchivedPage#getHandle() handle} of the copy.
	 */
	public void addArchivedPage(String conversationId, String handle) {
		if (conversationId == null) {
			return;
		}
		write(() -> {
			AgentSession session = sessionById(conversationId);
			ArchivedPage page = PageArchive.find(handle).orElse(null);
			if (session == null || page == null || session.getArchivedPages().contains(page)) {
				return null;
			}
			try (Transaction tx = beginTx("Add archived web page to agent session")) {
				session.addArchivedPage(page);
				tx.commit();
			}
			return null;
		});
	}

	// ---- GeneratedDocument ----

	/**
	 * Stores a document an agent created as a part of the session the given run belongs to.
	 *
	 * <p>
	 * Written on the writer thread, in a transaction of its own, like
	 * {@link #createScreenshot(AgentExecution, String, byte[], String) a screenshot}: the document
	 * does not take part in the transaction of the agent's turn and is not rolled back with it.
	 * </p>
	 *
	 * @param origin
	 *        The run the document was created in; must not be <code>null</code>. <b>Read on the
	 *        writer thread</b>, not here - see {@link ExecutionHandle#get()}.
	 * @param title
	 *        The title of the document.
	 * @param kind
	 *        Its kind, a classifier of {@link com.top_logic.ai.core.execution.model.DocumentKind}.
	 * @param content
	 *        Its source and the file made of it, prepared on the thread of the writer, whose rights
	 *        a script of the source is run with ({@link GeneratedDocuments#prepare(TLClassifier, String)}).
	 * @return The external form of the identifier of the stored document, which the caller resolves
	 *         on its own thread.
	 * @see GeneratedDocument#create(AgentSession, String, TLClassifier, DocumentContent)
	 */
	public String createDocument(AgentExecution origin, String title, TLClassifier kind, DocumentContent content) {
		Objects.requireNonNull(origin, "A document is stored in the session of its run.");
		return write(() -> {
			try (Transaction tx = beginTx("Store document")) {
				GeneratedDocument document = GeneratedDocument.create(origin.getSession(), title, kind, content);
				tx.commit();
				return document.tId().asString();
			}
		});
	}

	/**
	 * Gives a stored document a new title and content, in its own transaction on the writer thread
	 * like {@link #createDocument(AgentExecution, String, TLClassifier, DocumentContent)}.
	 *
	 * @param document
	 *        The document; its kind stays as it is.
	 * @param title
	 *        Its new title.
	 * @param content
	 *        Its new source and the file made of it, prepared for its kind.
	 * @return Whether the document was changed; <code>false</code> when it was deleted meanwhile.
	 */
	public boolean replaceDocument(GeneratedDocument document, String title, DocumentContent content) {
		Objects.requireNonNull(document, "No document to replace.");
		return write(() -> {
			if (!document.tValid()) {
				return Boolean.FALSE;
			}
			try (Transaction tx = beginTx("Replace document")) {
				document.setTitle(title);
				GeneratedDocuments.store(document, content);
				tx.commit();
				return Boolean.TRUE;
			}
		}).booleanValue();
	}

	/**
	 * Deletes one document.
	 *
	 * <p>
	 * Says nothing about who may do it - the caller has already established that, see
	 * {@code AIScriptFunctions.documentDelete}.
	 * </p>
	 */
	public void deleteDocument(GeneratedDocument document) {
		if (document == null) {
			return;
		}
		write(() -> {
			try (Transaction tx = beginTx("Delete document")) {
				document.tDelete();
				tx.commit();
				return null;
			}
		});
	}

	// ---- UserMemory ----

	/**
	 * Keeps one memory about the given account.
	 *
	 * <p>
	 * Written on the writer thread like every other row of this module, so a tool may write one
	 * from a read-only context and a rolled-back turn cannot take the memory down with it. The
	 * owner is told to the listeners afterwards, which is what makes the user's memory list follow
	 * at once instead of at the next heartbeat.
	 * </p>
	 *
	 * @param owner
	 *        The account the memory is about; must not be <code>null</code>.
	 * @param kind
	 *        What kind of thing is kept; must not be <code>null</code>.
	 * @param text
	 *        What is kept; must not be blank.
	 * @param origin
	 *        The run it came out of, which is also how it finds its conversation; may be
	 *        <code>null</code> for a run that is not recorded, and the memory then records no
	 *        origin. <b>Read on the writer thread</b>, not here: the caller is usually an agent
	 *        thread whose view of the database need not include the execution row the writer
	 *        created, and dereferencing it there then fails with "created after access revision".
	 * @return The created row.
	 */
	public UserMemory createMemory(Person owner, MemoryKind kind, String text,
			AgentExecution origin) {
		Objects.requireNonNull(owner, "A memory needs an owner.");
		Objects.requireNonNull(kind, "A memory needs a kind.");
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("A memory needs a text.");
		}
		UserMemory created = write(() -> {
		try (Transaction tx = beginTx("Create user memory")) {
			UserMemory memory = TlAiExecutionFactory.getInstance().createUserMemory();
			memory.setOwner(owner);
			memory.setKind(memoryKindClassifier(kind));
			memory.setText(text.strip());
			if (origin != null) {
				// Here, inside the writer's fresh system interaction, which sees HEAD.
				memory.setSession(origin.getSession());
				memory.setRunId(origin.getRunId());
			}
			memory.setCreatedAt(new Date());
			tx.commit();
			return memory;
		}
		});
		// The owner as the caller named it, never read back from the new wrapper: this thread's view
		// of the database predates the row the writer thread just created.
		notifyChanged(owner);
		return created;
	}

	/**
	 * The memories of the given account, newest first.
	 *
	 * <p>
	 * The owner filter is the privacy guard, and it is applied here rather than left to the caller:
	 * every reader of this type - the environment block, the recall tool, a view - goes through
	 * this method, so no reader can forget it.
	 * </p>
	 *
	 * @param owner
	 *        The account to read for; <code>null</code> yields an empty list.
	 * @param limit
	 *        At most this many rows; a value of {@code 0} or less means all of them.
	 */
	public List<UserMemory> memoriesOf(Person owner, int limit) {
		if (owner == null) {
			return List.of();
		}
		List<UserMemory> result = new ArrayList<>();
		for (TLObject obj : owner.tReferers(TlAiExecutionFactory.getOwnerUserMemoryAttr())) {
			result.add((UserMemory) obj);
		}
		result.sort(Comparator.comparing(UserMemory::getCreatedAt,
			Comparator.nullsLast(Comparator.reverseOrder())));
		if (limit > 0 && result.size() > limit) {
			return List.copyOf(result.subList(0, limit));
		}
		return result;
	}

	/**
	 * Deletes one memory.
	 *
	 * <p>
	 * Says nothing about who may do it - the caller has already established that. See
	 * {@code AIScriptFunctions.memoryDelete}, which is the one path a user's click takes and which
	 * refuses a row of somebody else.
	 * </p>
	 */
	public void deleteMemory(UserMemory memory) {
		if (memory == null) {
			return;
		}
		Person deletedOwner = write(() -> {
		try (Transaction tx = beginTx("Delete user memory")) {
			// Read before the delete: afterwards the wrapper has no owner to report any more.
			Person owner = memory.getOwner();
			memory.tDelete();
			tx.commit();
			return owner;
		}
		});
		notifyChanged(deletedOwner);
	}

	private static TLClassifier memoryKindClassifier(MemoryKind kind) {
		switch (kind) {
			case PREFERENCE:
				return TlAiExecutionFactory.getPREFERENCEMemoryKindClassifier();
			case FACT:
				return TlAiExecutionFactory.getFACTMemoryKindClassifier();
			case FEEDBACK:
				return TlAiExecutionFactory.getFEEDBACKMemoryKindClassifier();
		}
		throw new IllegalArgumentException("Unknown memory kind: " + kind);
	}

	/**
	 * The {@link MemoryKind} the given row carries, or <code>null</code> when it carries none.
	 */
	public static MemoryKind memoryKindOf(UserMemory memory) {
		TLClassifier classifier = memory == null ? null : memory.getKind();
		return classifier == null ? null : MemoryKind.byName(classifier.getName());
	}

	static Transaction beginTx(String message) {
		return PersistencyLayer.getKnowledgeBase().beginTransaction(ResKey.text(message));
	}

	/**
	 * What one recorded run consumed, as its execution row says; 0 for a count not recorded.
	 */
	public static TokenUsage usageOf(AgentExecution execution) {
		return new TokenUsage(
			intValue(execution.getInputTokens()),
			intValue(execution.getOutputTokens()),
			intValue(execution.getThinkingTokens()),
			intValue(execution.getCacheReadTokens()),
			intValue(execution.getCacheWriteTokens()));
	}

	private static int intValue(Long value) {
		return value != null ? value.intValue() : 0;
	}

	static TLClassifier kindClassifier(SessionKind kind) {
		switch (kind) {
			case CHAT:
				return TlAiExecutionFactory.getCHATSessionKindClassifier();
			case BACKGROUND:
				return TlAiExecutionFactory.getBACKGROUNDSessionKindClassifier();
			case SCRIPT:
				return TlAiExecutionFactory.getSCRIPTSessionKindClassifier();
		}
		throw new IllegalArgumentException("Unknown session kind: " + kind);
	}

	private static TLClassifier approvalModeClassifier(ApprovalMode mode) {
		switch (mode) {
			case MANUAL:
				return TlAiExecutionFactory.getMANUALApprovalModeClassifier();
			case AUTO_APPROVE:
				return TlAiExecutionFactory.getAUTOAPPROVEApprovalModeClassifier();
		}
		throw new IllegalArgumentException("Unknown approval mode: " + mode);
	}

	private static TLClassifier statusClassifier(ExecutionStatus status) {
		switch (status) {
			case RUNNING:
				return TlAiExecutionFactory.getRUNNINGExecutionStatusClassifier();
			case COMPLETE:
				return TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier();
			case ERROR:
				return TlAiExecutionFactory.getERRORExecutionStatusClassifier();
			case CANCELLED:
				return TlAiExecutionFactory.getCANCELLEDExecutionStatusClassifier();
			case REJECTED:
				return TlAiExecutionFactory.getREJECTEDExecutionStatusClassifier();
			case WAITING:
				return com.top_logic.ai.core.execution.model.ExecutionStatus.waitingClassifier();
		}
		throw new IllegalArgumentException("Unknown execution status: " + status);
	}

	private static TLClassifier interactionTypeClassifier(InteractionType type) {
		switch (type) {
			case APPROVAL:
				return TlAiExecutionFactory.getAPPROVALInteractionTypeClassifier();
			case QUESTION:
				return TlAiExecutionFactory.getQUESTIONInteractionTypeClassifier();
			case CHOICE:
				return TlAiExecutionFactory.getCHOICEInteractionTypeClassifier();
			case SIGN_IN:
				return TlAiExecutionFactory.getSIGNINInteractionTypeClassifier();
		}
		throw new IllegalArgumentException("Unknown interaction type: " + type);
	}

	private static TLClassifier turnRatingClassifier(TurnRating rating) {
		switch (rating) {
			case UP:
				return TlAiExecutionFactory.getUPTurnRatingClassifier();
			case DOWN:
				return TlAiExecutionFactory.getDOWNTurnRatingClassifier();
		}
		throw new IllegalArgumentException("Unknown turn rating: " + rating);
	}

	private static TLClassifier interactionStateClassifier(InteractionState state) {
		switch (state) {
			case PENDING:
				return TlAiExecutionFactory.getPENDINGInteractionStateClassifier();
			case RESOLVED:
				return TlAiExecutionFactory.getRESOLVEDInteractionStateClassifier();
			case TIMED_OUT:
				return TlAiExecutionFactory.getTIMEDOUTInteractionStateClassifier();
			case CANCELLED:
				return TlAiExecutionFactory.getCANCELLEDInteractionStateClassifier();
		}
		throw new IllegalArgumentException("Unknown interaction state: " + state);
	}

	/**
	 * Module for {@link AgentExecutionStore}.
	 */
	public static final class Module extends TypedRuntimeModule<AgentExecutionStore> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<AgentExecutionStore> getImplementation() {
			return AgentExecutionStore.class;
		}
	}
}
