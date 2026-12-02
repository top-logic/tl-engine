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
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.AgentAccounts;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.approval.InteractionAsker;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UserMemory;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.screenshots.ScreenshotService;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.InterruptedTranscript;
import com.top_logic.ai.core.session.persist.messages.PersistedConversationV2;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * Service that persists and retrieves the <code>tl.ai.execution</code> model:
 * {@link AgentSession}, {@link AgentExecution}, {@link InteractionRequest}, {@link AgentTask} and
 * {@link UserMemory}.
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
})
@ServiceCategory.Of(AICategory.class)
public class AgentExecutionStore extends ConfiguredManagedClass<AgentExecutionStore.Config<?>> {

	/**
	 * How an {@link AgentSession} was started. Mirrors the <code>tl.ai.execution:SessionKind</code>
	 * enumeration.
	 */
	public enum SessionKind {
		/** Interactive chat with a person as owner. */
		CHAT,
		/** Background job without an interactive surface. */
		BACKGROUND,
		/** Run triggered by a scheduler. */
		SCHEDULED,
		/** Run started from a TL-Script function. */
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
		/** The run was rejected by an approval decision. */
		REJECTED;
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
		CHOICE;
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
	 * Who answers an {@link InteractionRequest}. Mirrors the
	 * <code>tl.ai.execution:InteractionResponderKind</code> enumeration.
	 */
	public enum InteractionResponderKind {
		/** A person who signs in: the responder of the request. */
		PERSON,
		/** The agent that called the run over A2A, never a person through a channel. */
		@Label("A2A caller")
		A2A_CALLER;
	}

	/**
	 * What a run stores of a request it waits on: all that a channel shows of it.
	 *
	 * @param type
	 *        The interaction kind; must not be <code>null</code>.
	 * @param requestId
	 *        Correlation id used by the surface presenting the request; must not be
	 *        <code>null</code>.
	 * @param header
	 *        Short label (e.g. the tool name of an approval); may be <code>null</code>.
	 * @param prompt
	 *        The question or approval text presented to the responder; may be <code>null</code>.
	 * @param payload
	 *        Structured request data: the argument JSON of an approval, the options JSON of a
	 *        choice; may be <code>null</code>.
	 * @param toolMode
	 *        What the call of an approval changes; <code>null</code> for a question.
	 * @param multiSelect
	 *        Whether a choice takes several answers.
	 * @param responderKind
	 *        Who answers; <code>null</code> is {@link InteractionResponderKind#PERSON}.
	 * @param asker
	 *        The background subagent that asks, or <code>null</code> when the run itself asks.
	 */
	public record NewInteraction(InteractionType type, String requestId, String header, String prompt,
			String payload, ToolMode toolMode, boolean multiSelect, InteractionResponderKind responderKind,
			InteractionAsker asker) {
		// Plain data.
	}

	/**
	 * Configuration interface for {@link AgentExecutionStore}.
	 */
	public interface Config<I extends AgentExecutionStore> extends ConfiguredManagedClass.Config<I> {
		// No configurable properties for v1.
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
		 * immediately before the matching {@link #onAgentDataChanged(Person)}. Same contract: return
		 * quickly, and do not write through this service in turn.
		 * </p>
		 *
		 * @param owner
		 *        The account the deleted session belonged to, or <code>null</code> when it had
		 *        none.
		 * @param sessionId
		 *        The deleted session's id, never empty.
		 */
		default void onSessionDeleted(Person owner, String sessionId) {
			// Most listeners only care that something changed; see onAgentDataChanged.
		}

		/**
		 * Called after a stored request stopped waiting, so that each channel takes it away.
		 *
		 * <p>
		 * Fires for each change of one request from {@link InteractionState#PENDING} through this
		 * service: an answer, the end of the wait without an answer (timeout), a cancel of the wait,
		 * and the run's own record of a call that its approval callback approved on the calling
		 * thread (automatic approval).
		 * It does not fire for the requests that the end of a run cancels in bulk
		 * nor for those that the start of the service cancels because no run survives a
		 * restart: a channel learns of these through the end of the run or through its next read.
		 * </p>
		 *
		 * <p>
		 * Called on the thread that asked for the change, once the writer thread committed it. Same
		 * contract as {@link #onAgentDataChanged(Person)}: return quickly, and do not write through
		 * this service in turn.
		 * </p>
		 *
		 * @param responder
		 *        The account the request is addressed to; never <code>null</code>.
		 * @param requestId
		 *        The id of the request.
		 * @param outcome
		 *        The stored resolution, or the name of the new {@link InteractionState} when the
		 *        request has no resolution.
		 */
		default void onInteractionResolved(Person responder, String requestId, String outcome) {
			// Most listeners do not show requests.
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

	private ThreadPoolExecutor _writer;

	private volatile Thread _writerThread;

	private final CopyOnWriteArrayList<ChangeListener> _changeListeners = new CopyOnWriteArrayList<>();

	/**
	 * Creates an {@link AgentExecutionStore}.
	 */
	public AgentExecutionStore(InstantiationContext context, Config<?> config) {
		super(context, config);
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
	}

	/**
	 * Cancels at startup each interaction request still marked {@link InteractionState#PENDING}
	 * whose run does not run any more.
	 *
	 * <p>
	 * Such a request - for example, the run ended without the cancel of its requests - is
	 * orphaned: nothing will ever answer it. Left in place it would be re-surfaced to the user on
	 * every visit to that chat and block the composer. Best-effort: a failure here must never
	 * prevent startup.
	 * </p>
	 *
	 * <p>
	 * A request of a run that is still {@link ExecutionStatus#RUNNING} is left to the sweep of the
	 * runs ({@link #failOrphanedRunningExecutions(Date)}), which ends it together with its run, so
	 * that a request and its run end in one rule. That sweep has the single-node assumption: in a
	 * cluster it also ends the runs that another node serves, and their requests with them.
	 * </p>
	 *
	 * @return How many requests were cancelled, {@code 0} also when the sweep itself failed.
	 */
	int cancelOrphanedPendingInteractions() {
		try {
			int cancelled = write(() -> {
				try (Transaction tx = beginTx("Cancel orphaned pending interaction requests")) {
					TLClassifier pending = interactionStateClassifier(InteractionState.PENDING);
					TLClassifier cancelledState = interactionStateClassifier(InteractionState.CANCELLED);
					Date now = new Date();
					int count = 0;
					for (TLObject obj : allInstances(TlAiExecutionFactory.getInteractionRequestType())) {
						InteractionRequest request = (InteractionRequest) obj;
						AgentExecution execution = request.getExecution();
						if (pending.equals(request.getState())
							&& (execution == null || isTerminal(execution))) {
							request.setState(cancelledState);
							request.setResolvedAt(now);
							count++;
						}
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
			return cancelled;
		} catch (RuntimeException ex) {
			Logger.warn("Could not cancel orphaned pending interaction requests at startup: "
				+ ex.getMessage(), ex, AgentExecutionStore.class);
			return 0;
		}
	}

	/**
	 * Fails every {@link AgentExecution} that an earlier process left in
	 * {@link ExecutionStatus#RUNNING} without an end date.
	 *
	 * <p>
	 * No agent loop survives a process restart, so such a row is a ghost: nothing will ever finish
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
	 * The pending requests of each failed run are cancelled with it: nothing answers them any more.
	 * </p>
	 *
	 * <p>
	 * Single-node assumption: with several nodes on one database, a booting node cannot tell a
	 * ghost from a run another node is serving right now, and would end the latter's row too, and
	 * the requests that the person of that run could still answer.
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
					TLClassifier running = statusClassifier(ExecutionStatus.RUNNING);
					TLClassifier error = statusClassifier(ExecutionStatus.ERROR);
					Date now = new Date();
					int count = 0;
					for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentExecutionType())) {
						AgentExecution execution = (AgentExecution) obj;
						if (!running.equals(execution.getStatus()) || execution.getEndedAt() != null) {
							continue;
						}
						Date startedAt = execution.getStartedAt();
						if (startedAt != null && !startedAt.before(bootTime)) {
							continue;
						}
						execution.setStatus(error);
						execution.setStopReason(StopReason.ERROR.name());
						execution.setErrorMessage(ORPHANED_RUN_ERROR);
						execution.setEndedAt(now);
						closeInterruptedTranscript(execution);
						cancelPendingInteractions(execution);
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
	 * Rewrites the checkpointed transcript of a swept run as a turn that ended (#598).
	 *
	 * <p>
	 * The checkpoint is what the chat shows of the run - the user's message and everything the
	 * agent did before the process ended - but it was written while the run was still waiting or
	 * working. See {@link InterruptedTranscript}. A transcript that cannot be read is left as it is:
	 * the row is still failed, and a damaged transcript is no reason to lose the rest of the sweep.
	 * </p>
	 */
	private static void closeInterruptedTranscript(AgentExecution execution) {
		String transcript = execution.getTranscript();
		if (transcript == null || transcript.isEmpty()) {
			return;
		}
		try {
			execution.setTranscript(InterruptedTranscript.close(transcript));
		} catch (IOException | RuntimeException ex) {
			Logger.warn("Could not close the transcript of interrupted run " + execution.getRunId()
				+ ": " + ex.getMessage(), ex, AgentExecutionStore.class);
		}
	}

	/**
	 * Writes what a running run has recorded so far, so that a process ending in the middle of it
	 * does not take the turn with it (#598).
	 *
	 * <p>
	 * The final transcript is written by
	 * {@link #finishExecution(AgentExecution, ExecutionStatus, StopReason, String, TokenUsage, String, String)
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
	 * transcript; a row that has ended anyway (the sweep, a second finish) is left alone. The
	 * {@code transcript} supplier is asked on the writer thread, when the write is carried out, so
	 * that a caller can coalesce: while one checkpoint is queued, a further boundary need not queue
	 * another, the queued one will write the later state. Best-effort: a failure is logged and the
	 * run goes on.
	 * </p>
	 *
	 * @param execution
	 *        The running execution.
	 * @param transcript
	 *        The run's transcript at the moment the write is carried out; returning
	 *        <code>null</code> writes nothing.
	 * @return Whether the write was queued; {@code false} when the store is not running, in which
	 *         case {@code transcript} is never asked.
	 */
	public boolean checkpointTranscript(AgentExecution execution, Supplier<String> transcript) {
		ThreadPoolExecutor writer = _writer;
		if (writer == null) {
			return false;
		}
		try {
			writer.execute(() -> ThreadContext.inSystemContext(AgentExecutionStore.class, () -> {
				try {
					String json = transcript.get();
					if (json == null || execution.getEndedAt() != null) {
						return;
					}
					try (Transaction tx = beginTx("Checkpoint agent execution " + execution.getRunId())) {
						execution.setTranscript(json);
						tx.commit();
					}
				} catch (RuntimeException ex) {
					Logger.warn("Failed to checkpoint the transcript of agent run " + execution.getRunId()
						+ ": " + ex.getMessage(), ex, AgentExecutionStore.class);
				}
			}));
			return true;
		} catch (RejectedExecutionException ex) {
			// The store is shutting down; the run is about to be cut off anyway.
			return false;
		}
	}

	/**
	 * Writes a part of a run's transcript anew, after that run has written it.
	 *
	 * <p>
	 * A background subagent ends long after the lead's turn that started it, and the lead's run
	 * writes its transcript when it ends, holding the subagent's part as it was then: running. The
	 * part's end has to reach the database as well, or every window that reads the conversation from
	 * there - another window of the account, the same window once it has dropped the chat from its
	 * cache - shows the subagent at work for ever. Waits for the commit, so that whoever is told
	 * about the end next reads it from the database.
	 * </p>
	 *
	 * <p>
	 * A run that has not ended yet is left alone, without reading its transcript: its final
	 * transcript is taken from the conversation when it is written, behind this on the writer thread,
	 * so it carries the part's current form anyway. Rewriting its checkpoint would parse and store
	 * the lead's whole transcript once per status change of every subagent it waits for - the lead of
	 * a research run waits for all of them. Should the process end before the run does, the startup
	 * sweep closes the checkpoint as interrupted, and a subagent part still at work in it with it
	 * ({@link InterruptedTranscript}). A transcript that does not hold the part is left alone too.
	 * Best-effort: a failure is logged.
	 * </p>
	 *
	 * @param execution
	 *        The run whose transcript holds the part.
	 * @param part
	 *        The part's new form; matched by its id.
	 */
	public void replaceTranscriptPart(AgentExecution execution, Part part) {
		try {
			write(() -> {
				if (execution.getEndedAt() == null) {
					return null;
				}
				String transcript = execution.getTranscript();
				String rewritten;
				try {
					rewritten = ConversationLogSerializer.replacePart(transcript, part);
				} catch (IOException ex) {
					Logger.warn("Cannot update part " + part.id() + " in the unreadable transcript of run "
						+ execution.getRunId() + ": " + ex.getMessage(), AgentExecutionStore.class);
					return null;
				}
				if (rewritten == null) {
					return null;
				}
				try (Transaction tx = beginTx("Update transcript of agent execution " + execution.getRunId())) {
					execution.setTranscript(rewritten);
					tx.commit();
				}
				return null;
			});
		} catch (RuntimeException ex) {
			Logger.warn("Failed to update part " + part.id() + " in the transcript of run "
				+ execution.getRunId() + ": " + ex.getMessage(), ex, AgentExecutionStore.class);
		}
	}

	@Override
	protected void shutDown() {
		if (_writer != null) {
			WriterShutdown.stop(_writer, "agent-data");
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
	 * Runs {@code work} on the dedicated writer thread inside a fresh system interaction, and waits
	 * for its result.
	 *
	 * <p>
	 * {@link #write} is this for a mutation; {@link #sessionOf} is this for a <em>read</em> of a row
	 * the calling thread's revision cannot see. Same thread, same fresh interaction, same waiting
	 * and cancellation behaviour - see {@link #write}.
	 * </p>
	 */
	private <T> T onWriterThread(Supplier<T> work) {
		if (Thread.currentThread() == _writerThread) {
			// Defensive: no mutation currently calls another mutator, so this branch is
			// unreachable. If future code makes it reachable, running directly avoids a
			// self-submit deadlock (single writer thread waiting on its own queue).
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
	 * Tells the registered listeners that a stored request stopped waiting. Best-effort, like
	 * {@link #notifyChanged(Person)}.
	 */
	private void notifyInteractionResolved(Resolved resolved) {
		if (resolved == null || resolved.responder() == null) {
			return;
		}
		for (ChangeListener listener : _changeListeners) {
			try {
				listener.onInteractionResolved(resolved.responder(), resolved.requestId(), resolved.outcome());
			} catch (RuntimeException ex) {
				Logger.warn("Interaction listener failed: " + ex.getMessage(), ex, AgentExecutionStore.class);
			}
		}
	}

	/** A request that stopped waiting, as the writer thread read it for the listeners. */
	private record Resolved(Person responder, String requestId, String outcome) {
		// Plain data.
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

	/**
	 * The singleton service instance.
	 */
	public static AgentExecutionStore getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	// ---- AgentSession ----

	/**
	 * Creates a new {@link AgentSession}.
	 *
	 * @param kind
	 *        How the session was started; must not be <code>null</code>.
	 * @param owner
	 *        The owning person; may be <code>null</code> for system-initiated sessions.
	 * @param title
	 *        Display title; may be <code>null</code>.
	 */
	public AgentSession createSession(SessionKind kind, Person owner, String title) {
		AgentSession created = write(() -> {
		try (Transaction tx = beginTx("Create agent session")) {
			AgentSession session = TlAiExecutionFactory.getInstance().createAgentSession();
			session.setKind(kindClassifier(kind));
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
	 * Stores the session metadata bag (approved tools, approval mode, loaded skills, ...).
	 *
	 * <p>
	 * Leaves {@link AgentSession#getLastUpdated()} alone: the chat saves this bag whenever a
	 * conversation is opened or switched to, and opening a conversation is not activity in it. A
	 * list grouped by that date would otherwise move every conversation somebody looked at under
	 * "today" (Issue #557).
	 * </p>
	 */
	public void saveMetadata(AgentSession session, String metadataJson) {
		updateMetadata(session, stored -> metadataJson);
	}

	/**
	 * Changes the session metadata bag in one step: reads the stored bag and stores what
	 * {@code change} makes of it, in one transaction on the writer thread.
	 *
	 * <p>
	 * For a caller that keeps part of the stored bag - a value that only one action may change, while
	 * every window writes the rest of the bag whole. A read on the caller's thread and a later
	 * {@link #saveMetadata(AgentSession, String) save} could lose a change committed in between; this
	 * cannot, because the writer thread commits one write after the other.
	 * </p>
	 *
	 * <p>
	 * Leaves {@link AgentSession#getLastUpdated()} alone, as {@link #saveMetadata(AgentSession, String)}
	 * does.
	 * </p>
	 *
	 * @param session
	 *        The session whose bag changes.
	 * @param change
	 *        Receives the stored bag ({@code null} when none was stored yet) and returns the bag to
	 *        store. Runs on the writer thread and must not wait for anything.
	 */
	public void updateMetadata(AgentSession session, UnaryOperator<String> change) {
		notifyChanged(write(() -> {
			try (Transaction tx = beginTx("Save agent session metadata")) {
				session.setMetadata(change.apply(session.getMetadata()));
				tx.commit();
			}
			return session.getOwner();
		}));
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
	 */
	public void updateTitle(AgentSession session, String title) {
		notifyChanged(write(() -> {
			try (Transaction tx = beginTx("Update agent session title")) {
				session.setTitle(title);
				session.setLastUpdated(new Date());
				tx.commit();
			}
			return session.getOwner();
		}));
	}

	/**
	 * Looks up an {@link AgentSession} by its persistent object id (as produced by
	 * {@link KBUtils#getWrappedObjectName(TLObject)}), or <code>null</code> if none matches.
	 *
	 * <p>
	 * Used to resolve the string handle returned by an async run
	 * ({@code aiAgentChatAsync}) back to its session on a later polling request. Scans the session
	 * instances; polling is infrequent, so a linear scan is acceptable and avoids assumptions about
	 * the id's type-key encoding.
	 * </p>
	 */
	public AgentSession findSessionById(String sessionId) {
		if (sessionId == null || sessionId.isEmpty()) {
			return null;
		}
		for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentSessionType())) {
			AgentSession session = (AgentSession) obj;
			if (sessionId.equals(KBUtils.getWrappedObjectName(session).toString())) {
				return session;
			}
		}
		return null;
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
		for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentSessionType())) {
			AgentSession session = (AgentSession) obj;
			if (!owner.equals(session.getOwner())) {
				continue;
			}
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
	 * @see #beginExecution(AgentSession, String, String, String, String, AgentExecution, String)
	 */
	public AgentExecution beginExecution(AgentSession session, String runId, String agentName,
			String model, String provider, AgentExecution parent) {
		return beginExecution(session, runId, agentName, model, provider, parent, null);
	}

	/**
	 * Records the start of an agent-loop invocation with status {@link ExecutionStatus#RUNNING}, and
	 * who or what started it.
	 *
	 * @param initiator
	 *        Who or what started the run, as its entry point stated it in the
	 *        {@link com.top_logic.ai.core.security.RunPrincipal#initiator()}; <code>null</code> for a
	 *        run whose entry point states none, for example in a test.
	 * @see #beginExecution(AgentSession, String, String, String, String, AgentExecution)
	 */
	@FrameworkInternal
	public AgentExecution beginExecution(AgentSession session, String runId, String agentName,
			String model, String provider, AgentExecution parent, String initiator) {
		return write(() -> {
		try (Transaction tx = beginTx("Begin agent execution " + runId)) {
			AgentExecution execution = TlAiExecutionFactory.getInstance().createAgentExecution();
			execution.setSession(session);
			execution.setRunId(runId);
			execution.setAgentName(agentName);
			execution.setModel(model);
			execution.setProvider(provider);
			if (initiator != null) {
				execution.setInitiator(initiator);
			}
			execution.setStatus(statusClassifier(ExecutionStatus.RUNNING));
			execution.setStartedAt(new Date());
			if (parent != null) {
				execution.setParentExecution(parent);
			}
			session.setLastUpdated(new Date());
			tx.commit();
			return execution;
		}
		});
	}

	/**
	 * Stores what a run told the model about the situation it happens in.
	 *
	 * <p>
	 * Written as the run starts rather than with the rest of the record at the end, so that the
	 * block is visible while the run is still going and survives a run that never finishes - the two
	 * cases in which an administrator most wants to read it.
	 * </p>
	 */
	public void saveEnvironment(AgentExecution execution, String environment) {
		write(() -> {
			try (Transaction tx = beginTx("Save agent run environment")) {
				execution.setEnvironment(environment);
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
	 * run passed over, and why, is in its transcript.
	 * </p>
	 *
	 * @param model
	 *        The model now serving the run.
	 * @param provider
	 *        Its catalog provider ID; may be <code>null</code>.
	 */
	public void saveModel(AgentExecution execution, String model, String provider) {
		write(() -> {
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
	 *      String, String)
	 */
	public void finishExecution(AgentExecution execution, ExecutionStatus status,
			StopReason stopReason, String errorMessage, TokenUsage usage, String transcript) {
		finishExecution(execution, status, stopReason, errorMessage, usage, transcript, null);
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
	 * @param transcript
	 *        The serialized per-run conversation-log transcript; may be <code>null</code>.
	 * @param response
	 *        The agent's final answer text (the same value the synchronous entry points return);
	 *        may be <code>null</code> when the run produced no answer (e.g. it failed).
	 *
	 * <p>
	 * Interaction requests of this execution still pending at run end (e.g. an approval nobody
	 * answered before the run was cancelled) are marked {@link InteractionState#CANCELLED}.
	 * </p>
	 */
	public void finishExecution(AgentExecution execution, ExecutionStatus status,
			StopReason stopReason, String errorMessage, TokenUsage usage, String transcript,
			String response) {
		finishExecutionWithLatestTranscript(execution, status, stopReason, errorMessage, usage, null,
			() -> transcript, response);
	}

	/**
	 * Records the terminal state of an agent-loop invocation, with the transcript taken when it is
	 * written.
	 *
	 * <p>
	 * A part of the run can change after the loop returned - a background subagent the run started
	 * ends - and {@link #replaceTranscriptPart(AgentExecution, Part)}
	 * writes that change into the transcript this has written. Taking the transcript only on the
	 * writer thread closes the gap in between: a change made before this write is in the transcript,
	 * a change made after it is written on top of it.
	 * </p>
	 *
	 * @param cost
	 *        What this run cost (excluding child executions), in the currency it was recorded in;
	 *        may be <code>null</code> when nobody computed a cost, which leaves the row's cost
	 *        empty.
	 * @param transcript
	 *        The run's transcript, asked on the writer thread; may answer <code>null</code>.
	 *
	 * @see #finishExecution(AgentExecution, ExecutionStatus, StopReason, String, TokenUsage, String,
	 *      String)
	 */
	public void finishExecutionWithLatestTranscript(AgentExecution execution, ExecutionStatus status,
			StopReason stopReason, String errorMessage, TokenUsage usage, Money cost,
			Supplier<String> transcript, String response) {
		write(() -> {
		try (Transaction tx = beginTx("Finish agent execution " + execution.getRunId())) {
			cancelPendingInteractions(execution);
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
				execution.setCost(Double.valueOf(usd(cost, execution.getRunId())));
			}
			execution.setTranscript(transcript.get());
			execution.setResponse(response);
			execution.setEndedAt(new Date());
			AgentSession session = execution.getSession();
			session.setLastUpdated(new Date());
			tx.commit();
		}
		return null;
		});
	}

	/**
	 * Requests cancellation of a running agent execution by setting and committing its persisted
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
	 * is seen correctly regardless of the caller's pinned revision.
	 * </p>
	 *
	 * <p>
	 * Each newly signalled run is logged at <code>INFO</code> with the account that asked for the
	 * stop. Each stop that sets the cancel marker comes through here (TL-Script, the command of
	 * the agent activity, an A2A cancel, the stop of a connector run, the delete of a session), so
	 * the log names the account for each of them. This method checks no right: where an account
	 * stops a run, the caller asks {@link RunStops#mayStop} first. The stop button of the chat does
	 * not set the marker: it cancels the run through the window that runs it and writes no such
	 * line.
	 * </p>
	 *
	 * @param execution
	 *        The execution to cancel; must not be <code>null</code>.
	 * @return <code>true</code> if a still-running execution was newly signalled to cancel;
	 *         <code>false</code> if it was already terminal (or already signalled).
	 */
	public boolean requestCancel(AgentExecution execution) {
		// Read on the calling thread: the write runs in a system context, which has no account.
		Person account = TLContext.currentUser();
		String actor = account == null ? "(none)" : account.getName();
		return write(() -> {
			if (isTerminal(execution) || execution.getCancelRequested()) {
				return Boolean.FALSE;
			}
			try (Transaction tx = beginTx("Request cancel of agent execution " + execution.getRunId())) {
				execution.setCancelRequested(true);
				tx.commit();
			}
			Logger.info("Run stop requested: run=" + execution.getRunId() + " user=" + actor,
				AgentExecutionStore.class);
			return Boolean.TRUE;
		});
	}

	/**
	 * Whether the given execution's persisted cancel marker is set, read at KB HEAD.
	 *
	 * <p>
	 * Read on the writer thread inside a fresh system interaction so the marker committed by a
	 * (possibly remote) {@link #requestCancel(AgentExecution)} is visible even though the caller -
	 * typically the agent-loop thread - reads at an older pinned request revision.
	 * </p>
	 */
	public boolean isCancelRequested(AgentExecution execution) {
		return write(() -> Boolean.valueOf(execution.getCancelRequested())).booleanValue();
	}

	/**
	 * Queues the read of {@link #isCancelRequested(AgentExecution)} and of the answers stored for the
	 * requests of the run that wait in this process on the writer thread, and returns at once.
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
	Future<RunSignals> readRunSignals(AgentExecution execution) {
		ThreadPoolExecutor writer = _writer;
		if (writer == null) {
			throw new IllegalStateException("AgentExecutionStore is not started.");
		}
		Supplier<RunSignals> read =
			() -> new RunSignals(execution.getCancelRequested(), answersWaitedFor(execution));
		return writer.submit(() -> ThreadContext.inSystemContext(AgentExecutionStore.class, read::get));
	}

	/**
	 * Whether the execution's status (read in the current interaction) is a terminal one.
	 */
	private boolean isTerminal(AgentExecution execution) {
		TLClassifier status = execution.getStatus();
		return status != null && !ExecutionStatus.RUNNING.name().equals(status.getName());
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
	 *        The execution whose session is wanted; <code>null</code> yields <code>null</code>.
	 */
	public AgentSession sessionOf(AgentExecution execution) {
		if (execution == null) {
			return null;
		}
		try {
			return onWriterThread(() -> execution.getSession());
		} catch (RuntimeException ex) {
			Logger.warn("Could not resolve the session of an agent execution: " + ex.getMessage(),
				ex, AgentExecutionStore.class);
			return null;
		}
	}

	/**
	 * The given cost as the US dollars a run records.
	 *
	 * <p>
	 * A run prices every request in US dollars ({@code RunCosts}), so another currency here is a
	 * caller's mistake; it is recorded as nothing rather than as a wrong amount.
	 * </p>
	 */
	private static double usd(Money cost, String runId) {
		if (Money.USD.equals(cost.currency())) {
			return cost.amount();
		}
		Logger.error("Run " + runId + " reported its cost in " + cost.currency() + ", not in USD; it is recorded as"
			+ " costing nothing.", AgentExecutionStore.class);
		return 0;
	}

	/**
	 * What the given account's runs consumed since the given point in time: tokens, and what they
	 * cost in the engine's system currency.
	 *
	 * <p>
	 * The figures the budgets are enforced against: everything the provider was asked to read and
	 * write - prompt including its cached part, and output including reasoning - and the recorded
	 * cost of it, summed over every recorded run of that account which <em>started</em> within the
	 * window. A run records its cost in US dollars; it is converted at the rate that was valid on
	 * the day the run started ({@link CostConversion#usdRate(Date)}). A run with a cost and no rate
	 * for its day adds its tokens and not its cost, and makes the sum {@link AccountSpend#complete()
	 * incomplete}.
	 * </p>
	 *
	 * <p>
	 * Every execution row counts once, including the rows of delegated sub-agents. They carry their
	 * own usage and belong to the same session as the run that delegated them, so summing the rows
	 * is the account's true spend; a sum that walked one tree and added each parent's children to
	 * the parent would count them twice here.
	 * </p>
	 *
	 * <p>
	 * Only the account's own rows are read: its sessions through their owner reference, and their
	 * runs through the session reference - lookups the knowledge base answers from the association
	 * index, so the cost grows with what this account recorded and not with every run of the
	 * installation (#835). A session that was last updated before the window cannot hold a run that
	 * started within it, so its runs are not read at all; and the currencies the cost is converted
	 * with are {@link CostConversion#usdRates() looked up once} for the whole sum.
	 * </p>
	 *
	 * <p>
	 * Read {@link #onWriterThread(Supplier) on the writer thread}, in a fresh interaction at the
	 * current revision: the caller is a run that is about to start, whose own thread reads at the
	 * revision its interaction was opened with, and the rows that matter are the newest ones
	 * (Gitea #405).
	 * </p>
	 *
	 * @param owner
	 *        The account whose runs are counted; <code>null</code> yields nothing spent.
	 * @param since
	 *        The start of the window; <code>null</code> counts every recorded run.
	 * @return What was spent; never <code>null</code>.
	 */
	public AccountSpend spentSince(Person owner, Date since) {
		if (owner == null) {
			return new AccountSpend(0, 0, true);
		}
		return onWriterThread(() -> {
			long tokens = 0;
			double cost = 0;
			boolean complete = true;
			CostConversion.Rates rates = CostConversion.usdRates();
			for (TLObject obj : owner.tReferers(TlAiExecutionFactory.getOwnerAgentSessionAttr())) {
				AgentSession session = (AgentSession) obj;
				if (since != null && quietSince(session, since)) {
					continue;
				}
				for (TLObject run : session.tReferers(TlAiExecutionFactory.getSessionAgentExecutionAttr())) {
					AgentExecution execution = (AgentExecution) run;
					Date started = execution.getStartedAt();
					if (since != null && (started == null || started.before(since))) {
						continue;
					}
					tokens += usageOf(execution).totalTokens();
					Double runCost = execution.getCost();
					if (runCost != null && runCost.doubleValue() > 0) {
						OptionalDouble rate = rates.usdRate(started);
						if (rate.isPresent()) {
							cost += runCost.doubleValue() * rate.getAsDouble();
						} else {
							complete = false;
						}
					}
				}
			}
			return new AccountSpend(tokens, cost, complete);
		});
	}

	/**
	 * Whether no run of the given session can have started at or after the given point in time.
	 *
	 * <p>
	 * {@link #beginExecution} stamps the session's {@link AgentSession#getLastUpdated() last update}
	 * after the run's start, and nothing moves that stamp back, so a session last updated before
	 * {@code since} started all its runs before it too. Skipping it spares the budget check the
	 * runs of every conversation the account has not touched in the window - which, for an account
	 * with a long history, is nearly all of them. A session without the stamp is not skipped.
	 * </p>
	 */
	private static boolean quietSince(AgentSession session, Date since) {
		Date lastUpdated = session.getLastUpdated();
		return lastUpdated != null && lastUpdated.before(since);
	}

	/**
	 * What an account's runs consumed in a window.
	 *
	 * @param tokens
	 *        The tokens, never negative.
	 * @param cost
	 *        What they cost, in the system currency; never negative.
	 * @param complete
	 *        Whether {@code cost} counts every run: {@code false} when a run that cost something had
	 *        no exchange rate for its day.
	 *
	 * @see AgentExecutionStore#spentSince(Person, Date)
	 */
	public record AccountSpend(long tokens, double cost, boolean complete) {
		// Pure data.
	}

	/**
	 * Looks up an execution by its run id, or <code>null</code> if none exists.
	 */
	public AgentExecution findExecutionByRunId(String runId) {
		if (runId == null || runId.isEmpty()) {
			return null;
		}
		for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentExecutionType())) {
			AgentExecution execution = (AgentExecution) obj;
			if (runId.equals(execution.getRunId())) {
				return execution;
			}
		}
		return null;
	}

	/**
	 * All executions of the given session, oldest first.
	 */
	public List<AgentExecution> executionsOf(AgentSession session) {
		List<AgentExecution> result = new ArrayList<>();
		for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentExecutionType())) {
			AgentExecution execution = (AgentExecution) obj;
			if (session.equals(execution.getSession())) {
				result.add(execution);
			}
		}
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
	 * their transcripts rewritten to the turns that still fit within {@code keepTurns}; a run left
	 * with nothing is deleted outright, together with the interaction requests recorded under it,
	 * so nothing dangles.
	 * </p>
	 *
	 * @param session
	 *        the session to truncate; {@code null} is a no-op
	 * @param keepTurns
	 *        how many turns to keep, counted from the start of the session
	 * @return how many turns were removed
	 */
	public int truncateConversation(AgentSession session, int keepTurns) {
		if (session == null || keepTurns < 0) {
			return 0;
		}
		return write(() -> {
		try (Transaction tx = beginTx("Truncate agent session")) {
			int seen = 0;
			int removed = 0;
			List<AgentExecution> doomed = new ArrayList<>();
			for (AgentExecution execution : executionsOf(session)) {
				if (execution.getParentExecution() != null) {
					// A sub-agent run is not part of the chat stream; it goes with its parent.
					continue;
				}
				String transcript = execution.getTranscript();
				if (transcript == null || transcript.isEmpty()) {
					continue;
				}
				PersistedConversationV2 conversation;
				try {
					conversation = PersistedConversationV2
						.readPersistedConversationV2(new JsonReader(new StringR(transcript)));
				} catch (IOException | RuntimeException ex) {
					Logger.warn("Skipping unreadable transcript of run " + execution.getRunId()
						+ " while truncating: " + ex.getMessage(), AgentExecutionStore.class);
					continue;
				}
				List<PersistedTurn> turns = conversation.getTurns();
				int keepHere = Math.max(0, Math.min(turns.size(), keepTurns - seen));
				seen += turns.size();
				if (keepHere == turns.size()) {
					continue;
				}
				removed += turns.size() - keepHere;
				if (keepHere == 0) {
					doomed.add(execution);
					continue;
				}
				execution.setTranscript(writeTurns(turns.subList(0, keepHere)));
			}
			if (!doomed.isEmpty()) {
				deleteExecutions(doomed);
			}
			if (removed > 0) {
				session.setLastUpdated(new Date());
			}
			tx.commit();
			return Integer.valueOf(removed);
		}
		}).intValue();
	}

	/** Deletes runs together with everything recorded under them. */
	private void deleteExecutions(List<AgentExecution> executions) {
		Set<AgentExecution> family = new LinkedHashSet<>(executions);
		for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentExecutionType())) {
			AgentExecution child = (AgentExecution) obj;
			if (family.contains(child.getParentExecution())) {
				family.add(child);
			}
		}
		for (TLObject obj : allInstances(TlAiExecutionFactory.getInteractionRequestType())) {
			InteractionRequest request = (InteractionRequest) obj;
			if (family.contains(request.getExecution())) {
				request.tDelete();
			}
		}
		for (AgentExecution execution : family) {
			execution.tDelete();
		}
	}

	private static String writeTurns(List<PersistedTurn> turns) {
		PersistedConversationV2 kept = PersistedConversationV2.create();
		for (PersistedTurn turn : turns) {
			kept.addTurn(turn);
		}
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			kept.writeTo(json);
		} catch (IOException ex) {
			throw new RuntimeException("Cannot serialize the kept turns.", ex);
		}
		return buffer.toString();
	}

	/**
	 * Requests cancellation of every execution of the given session that is still
	 * {@link ExecutionStatus#RUNNING}.
	 *
	 * @param session
	 *        The session whose runs to stop; <code>null</code> is a no-op.
	 * @return How many executions were newly signalled to cancel.
	 * @see #requestCancel(AgentExecution)
	 */
	public int cancelRunningExecutions(AgentSession session) {
		if (session == null) {
			return 0;
		}
		int cancelled = 0;
		for (AgentExecution execution : executionsOf(session)) {
			if (!isTerminal(execution) && requestCancel(execution)) {
				cancelled++;
			}
		}
		return cancelled;
	}

	/**
	 * Deletes the given session with everything recorded under it: tasks, the interaction
	 * requests of its executions, the executions themselves, and finally the session. Its
	 * {@link AgentSession#getScreenshots() screenshots} are parts of the session and are deleted with
	 * it.
	 *
	 * <p>
	 * A run that is still live is asked to stop first. Cancellation is asynchronous - the loop
	 * observes the marker at its next turn, by which time its execution row may already be gone -
	 * so this narrows the window rather than closing it; it is what keeps a run from carrying on
	 * writing into a session the user has thrown away. Every delete path goes through here, so the
	 * chat controls' {@code deleteSession} command is covered by the same guard.
	 * </p>
	 */
	public void deleteSession(AgentSession session) {
		if (session == null) {
			return;
		}
		cancelRunningExecutions(session);
		// Read before the delete: afterwards the wrapper has no id to report any more, and a
		// listener that still holds this session needs to hear which one it was. The external form
		// is the id the browser and the chat's commands use, which is what such a listener keys its state on.
		String deletedId = session.tHandle().getObjectName().toExternalForm();
		stopSubagents(deletedId, ExecutionRecorder.conversationIdOf(session));
		Person deletedOwner = write(() -> {
		try (Transaction tx = beginTx("Delete agent session")) {
			// Read before the delete: afterwards the wrapper has no owner to report any more.
			Person owner = session.getOwner();
			List<AgentExecution> executions = executionsOf(session);
			for (TLObject obj : allInstances(TlAiExecutionFactory.getInteractionRequestType())) {
				InteractionRequest request = (InteractionRequest) obj;
				if (executions.contains(request.getExecution())) {
					request.tDelete();
				}
			}
			for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentTaskType())) {
				AgentTask task = (AgentTask) obj;
				if (session.equals(task.getSession())) {
					task.tDelete();
				}
			}
			for (AgentExecution execution : executions) {
				execution.tDelete();
			}
			session.tDelete();
			tx.commit();
			return owner;
		}
		});
		notifySessionDeleted(deletedOwner, deletedId);
		notifyChanged(deletedOwner);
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

	// ---- InteractionRequest ----

	/**
	 * Stores a pending human-in-the-loop request, addressed to the account that answers it.
	 *
	 * <p>
	 * The responder is decided here, once, and every channel reads it from the row: the owner of the
	 * run's session, and for an agent account, which nobody signs in as, its responsible person. A
	 * session without an owner, or an agent account without a responsible person, has nobody to
	 * ask: nothing is stored, and the run must not wait.
	 * </p>
	 *
	 * <p>
	 * The row is written on the writer thread, whose fresh system interaction sees KB HEAD and thus
	 * the just-recorded execution and session, unlike the calling agent thread. The call returns
	 * after the commit.
	 * </p>
	 *
	 * @param execution
	 *        The execution waiting for the response; must not be <code>null</code>.
	 * @param interaction
	 *        What the run asks; must not be <code>null</code>.
	 * @return The stored request, or <code>null</code> when nobody can be asked. Do not read the
	 *         returned row on a thread whose view of the database predates it.
	 */
	public InteractionRequest createInteraction(AgentExecution execution, NewInteraction interaction) {
		String requestId = interaction.requestId();
		return write(() -> {
			AgentSession session = execution.getSession();
			Person responder = session == null ? null : AgentAccounts.responderOf(session.getOwner());
			if (responder == null) {
				return null;
			}
			try (Transaction tx = beginTx("Create interaction request " + requestId)) {
				InteractionRequest request = TlAiExecutionFactory.getInstance().createInteractionRequest();
				request.setExecution(execution);
				request.setType(interactionTypeClassifier(interaction.type()));
				request.setState(interactionStateClassifier(InteractionState.PENDING));
				request.setRequestId(requestId);
				request.setHeader(interaction.header());
				request.setPrompt(interaction.prompt());
				request.setPayload(interaction.payload());
				if (interaction.toolMode() != null) {
					request.setToolMode(interaction.toolMode().name());
				}
				request.setMultiSelect(interaction.multiSelect());
				request.setResponder(responder);
				request.setResponderKind(responderKindClassifier(interaction.responderKind()));
				InteractionAsker asker = interaction.asker();
				if (asker != null) {
					request.setAskedBySubagent(asker.subagentId());
					request.setAskedByAgent(asker.agentName());
				}
				request.setCreatedAt(new Date());
				tx.commit();
				return request;
			}
		});
	}

	/**
	 * Records the end of the wait for a human-in-the-loop request, located by its
	 * {@code requestId}.
	 *
	 * <p>
	 * The run's own record of how its wait ended, never an answer: the one way to answer is
	 * {@link com.top_logic.ai.core.interaction.Interactions}. Only {@link InteractionRecorder} calls
	 * it, after the wait has ended.
	 * </p>
	 *
	 * <p>
	 * Changes only a {@link InteractionState#PENDING} row: the first end counts. An answer that was
	 * stored first stays, and a later timeout or cancel of the wait leaves it as it is.
	 * </p>
	 *
	 * <p>
	 * The row is looked up and updated entirely on the writer thread, whose fresh system
	 * interaction sees KB HEAD. Callers therefore pass the stable {@code requestId} string
	 * (captured when the request was created) rather than a persistent {@link InteractionRequest}
	 * wrapper: the calling agent/tool thread's KB view is pinned to a revision that predates the
	 * row's creation, so dereferencing such a wrapper on that thread throws "created after access
	 * revision N". A request id that matches no persisted row is a silent no-op.
	 * </p>
	 *
	 * @param requestId
	 *        Correlation id of the request to resolve; must not be <code>null</code>.
	 * @param state
	 *        Terminal state; must not be {@link InteractionState#PENDING}.
	 * @param resolution
	 *        The response data (decision, answer text, selected options); may be
	 *        <code>null</code>.
	 * @return Whether the row was pending and is changed now.
	 * @see ChangeListener#onInteractionResolved(Person, String, String)
	 */
	boolean resolveInteraction(String requestId, InteractionState state, String resolution) {
		if (state == InteractionState.PENDING) {
			throw new IllegalArgumentException("Resolution state must be terminal, not PENDING.");
		}
		EndOfWait end = write(() -> {
			InteractionRequest request = findInteractionByRequestId(requestId);
			if (request == null || !isPending(request)) {
				return EndOfWait.NOT_PENDING;
			}
			return endWait(request, state, resolution);
		});
		if (end.failure() != null && isStillPending(requestId)) {
			throw end.failure();
		}
		notifyInteractionResolved(end.resolved());
		return end.resolved() != null;
	}

	/**
	 * Ends the wait for a request at its deadline, with the same compare and set as an answer.
	 *
	 * <p>
	 * Internal to the engine: the run calls it when its wait ends at the deadline. The stored request
	 * is the one truth. A pending request is timed out now, and nobody can answer it any more. A
	 * request that took an answer before keeps it, and the run acts on that answer, as if it had
	 * reached the wait in time: the answer can be stored a moment before the deadline and reach the
	 * wait after it, for example from another node. When another node stores its answer at the same
	 * moment, the knowledge base refuses the second commit, and this method reads the row again:
	 * the row decides.
	 * </p>
	 *
	 * @param requestId
	 *        The id of the request.
	 * @return The resolution of the answer that the request took before the deadline;
	 *         <code>null</code> when the request is timed out now, or no answer is stored for it.
	 */
	@FrameworkInternal
	public String timeOutUnlessAnswered(String requestId) {
		if (requestId == null) {
			return null;
		}
		Deadline deadline = write(() -> {
			InteractionRequest request = findInteractionByRequestId(requestId);
			if (request == null) {
				return new Deadline(EndOfWait.NOT_PENDING, null);
			}
			if (isPending(request)) {
				return new Deadline(endWait(request, InteractionState.TIMED_OUT, null), null);
			}
			return new Deadline(EndOfWait.NOT_PENDING, answerOf(request));
		});
		EndOfWait end = deadline.end();
		if (end.resolved() != null) {
			notifyInteractionResolved(end.resolved());
			return null;
		}
		if (end.failure() == null) {
			return deadline.answer();
		}
		// Another node changed the row first: the row decides.
		return write(() -> {
			InteractionRequest request = findInteractionByRequestId(requestId);
			if (request != null && isPending(request)) {
				throw end.failure();
			}
			return request == null ? null : answerOf(request);
		});
	}

	/**
	 * What {@link #timeOutUnlessAnswered(String)} found on the writer thread.
	 *
	 * @param end
	 *        The timeout of a pending request.
	 * @param answer
	 *        The resolution of the answer that the request took before, or <code>null</code>.
	 */
	private record Deadline(EndOfWait end, String answer) {
		// Plain data.
	}

	/** The resolution of the answer the given row took, or <code>null</code> when it took none. */
	private static String answerOf(InteractionRequest request) {
		return interactionStateClassifier(InteractionState.RESOLVED).equals(request.getState())
			? request.getResolution() : null;
	}

	/**
	 * Stores the answer of a person to a request, if the request takes it.
	 *
	 * <p>
	 * Internal to the engine: the one way to answer is
	 * {@link com.top_logic.ai.core.interaction.Interactions}, which completes the wait after this
	 * call.
	 * </p>
	 *
	 * <p>
	 * A compare and set on the writer thread: the request takes the answer only if it is pending, is
	 * addressed to the given person, the account of the person exists and is not locked, it is
	 * answered by a {@link InteractionResponderKind#PERSON}, its run is still
	 * {@link ExecutionStatus#RUNNING}, and the answer fits the kind of the request. The first answer
	 * counts. The account is read at HEAD: a channel that proves the person by a link of another
	 * system knows nothing of a lock, so the engine checks it here. On several nodes, the knowledge
	 * base refuses the second of two commits that change the same row at the same time; the answer
	 * of the refused commit does not count, and this method returns <code>false</code> for it, as
	 * for every other refusal.
	 * </p>
	 *
	 * @param requestId
	 *        The id of the request.
	 * @param responder
	 *        The person who answers.
	 * @param resolutionOf
	 *        What is stored as the resolution for a request of the given kind; <code>null</code>
	 *        when the answer does not fit the kind.
	 * @param whenTaken
	 *        Called once the answer is stored, before the {@link ChangeListener}s are told, so that
	 *        the waiting run goes on without waiting for the channels.
	 * @return Whether the request took the answer. The same <code>false</code> for every refusal,
	 *         so that an answer tells nobody which requests exist.
	 */
	@FrameworkInternal
	public boolean answerInteraction(String requestId, Person responder,
			Function<InteractionType, String> resolutionOf, Runnable whenTaken) {
		if (requestId == null || responder == null) {
			return false;
		}
		EndOfWait end = write(() -> {
			InteractionRequest request = findInteractionByRequestId(requestId);
			if (request == null || !isPending(request) || !responder.equals(request.getResponder())
				|| !responder.tValid() || responder.isLocked()
				|| responderKindOf(request) != InteractionResponderKind.PERSON) {
				return EndOfWait.NOT_PENDING;
			}
			AgentExecution execution = request.getExecution();
			if (execution == null || isTerminal(execution)) {
				return EndOfWait.NOT_PENDING;
			}
			String resolution = resolutionOf.apply(interactionTypeOf(request));
			if (resolution == null) {
				return EndOfWait.NOT_PENDING;
			}
			return endWait(request, InteractionState.RESOLVED, resolution);
		});
		if (end.resolved() == null) {
			if (end.failure() != null && isStillPending(requestId)) {
				throw end.failure();
			}
			return false;
		}
		whenTaken.run();
		notifyInteractionResolved(end.resolved());
		return true;
	}

	/**
	 * The answers that were stored for the requests of the given run that a store of this process
	 * waits for.
	 *
	 * <p>
	 * Internal to {@link CancelSignalObserver}: an answer given on another node is stored there, and
	 * the node of the run finds it here. Must run on the writer thread.
	 * </p>
	 */
	private List<StoredAnswer> answersWaitedFor(AgentExecution execution) {
		if (!UserInteractionStore.hasWaits()) {
			return List.of();
		}
		TLClassifier resolved = interactionStateClassifier(InteractionState.RESOLVED);
		List<StoredAnswer> result = new ArrayList<>();
		for (TLObject obj : execution.tReferers(TlAiExecutionFactory.getExecutionInteractionRequestAttr())) {
			InteractionRequest request = (InteractionRequest) obj;
			// Only what a person answered: the other ends of a wait are the run's own record.
			if (resolved.equals(request.getState())
				&& responderKindOf(request) == InteractionResponderKind.PERSON
				&& UserInteractionStore.isWaiting(request.getRequestId())) {
				result.add(new StoredAnswer(request.getRequestId(), request.getResolution()));
			}
		}
		return result;
	}

	/**
	 * An answer that was stored for a request a store of this process waits for.
	 *
	 * @param requestId
	 *        The id of the request.
	 * @param resolution
	 *        The stored resolution, which the waiting thread receives.
	 */
	record StoredAnswer(String requestId, String resolution) {
		// Plain data.
	}

	/**
	 * What {@link CancelSignalObserver} reads at HEAD on each tick of a run.
	 *
	 * @param cancelRequested
	 *        Whether the cancel marker of the run is set.
	 * @param answers
	 *        The answers stored for requests of the run that wait in this process.
	 */
	record RunSignals(boolean cancelRequested, List<StoredAnswer> answers) {
		// Plain data.
	}

	/**
	 * Sets a pending row to its end state. Runs on the writer thread.
	 *
	 * <p>
	 * The caller read the row as pending. When another node committed a change of the same row in
	 * the meantime, the knowledge base refuses this commit: the change of the other node is the one
	 * truth, and the caller reads the row again ({@link EndOfWait#failure()}).
	 * </p>
	 */
	private EndOfWait endWait(InteractionRequest request, InteractionState state, String resolution) {
		try (Transaction tx = beginTx("Resolve interaction request " + request.getRequestId())) {
			request.setState(interactionStateClassifier(state));
			request.setResolution(resolution);
			request.setResolvedAt(new Date());
			tx.commit();
		} catch (RuntimeException ex) {
			Logger.info("Interaction request " + request.getRequestId() + " not changed: " + ex.getMessage(),
				AgentExecutionStore.class);
			return new EndOfWait(null, ex);
		}
		return new EndOfWait(new Resolved(request.getResponder(), request.getRequestId(),
			resolution != null ? resolution : state.name()), null);
	}

	/**
	 * What a compare and set on a row found on the writer thread.
	 *
	 * @param resolved
	 *        The request that stopped waiting now, or <code>null</code>.
	 * @param failure
	 *        Why the commit failed, or <code>null</code>. A failed commit whose row is no longer
	 *        pending lost against the commit of another node; else it is a failure of its own.
	 */
	private record EndOfWait(Resolved resolved, RuntimeException failure) {

		/** The row was not pending, or did not take the change: nothing was written. */
		static final EndOfWait NOT_PENDING = new EndOfWait(null, null);
	}

	/** Whether the given request is still pending, read in a fresh interaction at HEAD. */
	private boolean isStillPending(String requestId) {
		return write(() -> {
			InteractionRequest request = findInteractionByRequestId(requestId);
			return Boolean.valueOf(request != null && isPending(request));
		}).booleanValue();
	}

	private static boolean isPending(InteractionRequest request) {
		return interactionStateClassifier(InteractionState.PENDING).equals(request.getState());
	}

	/**
	 * How the wait for the given request ended, read in a fresh interaction at HEAD, or
	 * <code>null</code> while it waits or when no such request is stored.
	 *
	 * <p>
	 * Only {@link InteractionRecorder#endOf(String)} calls it.
	 * </p>
	 */
	InteractionRecorder.End interactionEnd(String requestId) {
		return write(() -> {
			InteractionRequest request = findInteractionByRequestId(requestId);
			if (request == null || isPending(request) || request.getState() == null) {
				return null;
			}
			return new InteractionRecorder.End(InteractionState.valueOf(request.getState().getName()),
				request.getResolution());
		});
	}

	/** The responder kind of the given row; an empty value is {@link InteractionResponderKind#PERSON}. */
	private static InteractionResponderKind responderKindOf(InteractionRequest request) {
		TLClassifier kind = request.getResponderKind();
		return kind == null ? InteractionResponderKind.PERSON : InteractionResponderKind.valueOf(kind.getName());
	}

	private static InteractionType interactionTypeOf(InteractionRequest request) {
		TLClassifier type = request.getType();
		return type == null ? null : InteractionType.valueOf(type.getName());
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
		for (TLObject obj : allInstances(TlAiExecutionFactory.getInteractionRequestType())) {
			InteractionRequest request = (InteractionRequest) obj;
			if (requestId.equals(request.getRequestId())) {
				return request;
			}
		}
		return null;
	}

	/**
	 * All pending interaction requests addressed to the given person, oldest first.
	 *
	 * <p>
	 * A request without a responder waits for nobody and is never listed.
	 * </p>
	 */
	public List<InteractionRequest> pendingInteractionsFor(Person responder) {
		if (responder == null) {
			return List.of();
		}
		TLClassifier pending = interactionStateClassifier(InteractionState.PENDING);
		List<InteractionRequest> result = new ArrayList<>();
		for (TLObject obj : responder.tReferers(TlAiExecutionFactory.getResponderInteractionRequestAttr())) {
			InteractionRequest request = (InteractionRequest) obj;
			if (pending.equals(request.getState())) {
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
	 * {@link #syncTasks(AgentSession, List, AgentExecution) sync} makes the model say.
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
	 * @param status
	 *        The task's status word, or <code>null</code>.
	 * @param ordinal
	 *        The task's one-based position in the plan.
	 */
	public record TaskState(String taskId, String subject, String content, String status, int ordinal) {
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
	 * writes nothing.
	 * </p>
	 *
	 * @param session
	 *        The session whose plan is synchronized; <code>null</code> is a no-op.
	 * @param desired
	 *        The tasks the plan should consist of, in plan order; empty clears it.
	 * @param touchedBy
	 *        The execution to attribute created and changed rows to; may be <code>null</code>.
	 * @return Whether anything was actually written.
	 */
	public boolean syncTasks(AgentSession session, List<TaskState> desired, AgentExecution touchedBy) {
		if (session == null) {
			return false;
		}
		List<TaskState> wanted = desired == null ? List.of() : desired;
		// Read on the writer thread with the rest: the caller may be an agent thread whose view of
		// the database predates the session row.
		Person[] owner = { null };
		boolean changed = write(() -> {
			try (Transaction tx = beginTx("Sync agent tasks")) {
				if (!reconcileTasks(session, wanted, touchedBy)) {
					// Nothing to say: committing an empty transaction would only burn a revision.
					return Boolean.FALSE;
				}
				owner[0] = session.getOwner();
				tx.commit();
				return Boolean.TRUE;
			}
		}).booleanValue();
		if (changed) {
			notifyChanged(owner[0]);
		}
		return changed;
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
		for (TaskState state : desired) {
			AgentTask row = existing.remove(state.taskId());
			if (row == null) {
				row = TlAiExecutionFactory.getInstance().createAgentTask();
				row.setSession(session);
				row.setTaskId(state.taskId());
				row.setSubject(state.subject());
				row.setContent(state.content());
				row.setStatus(state.status());
				row.setOrdinal(Integer.valueOf(state.ordinal()));
				row.setLastTouchedByExecution(touchedBy);
				changed = true;
				continue;
			}
			changed |= applyTaskState(row, state, touchedBy);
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
		if (!Objects.equals(row.getStatus(), state.status())) {
			row.setStatus(state.status());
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
		List<AgentTask> result = new ArrayList<>();
		for (TLObject obj : allInstances(TlAiExecutionFactory.getAgentTaskType())) {
			AgentTask task = (AgentTask) obj;
			if (session.equals(task.getSession())) {
				result.add(task);
			}
		}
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
		TLClassifier pending = interactionStateClassifier(InteractionState.PENDING);
		Date now = new Date();
		for (TLObject obj : execution.tReferers(TlAiExecutionFactory.getExecutionInteractionRequestAttr())) {
			InteractionRequest request = (InteractionRequest) obj;
			if (pending.equals(request.getState())) {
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
		for (TLObject obj : allInstances(TlAiExecutionFactory.getUserMemoryType())) {
			UserMemory memory = (UserMemory) obj;
			if (owner.equals(memory.getOwner())) {
				result.add(memory);
			}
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

	private static Transaction beginTx(String message) {
		return PersistencyLayer.getKnowledgeBase().beginTransaction(ResKey.text(message));
	}

	private static List<TLObject> allInstances(com.top_logic.model.TLClass type) {
		return MetaElementUtil.getAllInstancesOf(type, TLObject.class);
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

	private static TLClassifier kindClassifier(SessionKind kind) {
		switch (kind) {
			case CHAT:
				return TlAiExecutionFactory.getCHATSessionKindClassifier();
			case BACKGROUND:
				return TlAiExecutionFactory.getBACKGROUNDSessionKindClassifier();
			case SCHEDULED:
				return TlAiExecutionFactory.getSCHEDULEDSessionKindClassifier();
			case SCRIPT:
				return TlAiExecutionFactory.getSCRIPTSessionKindClassifier();
		}
		throw new IllegalArgumentException("Unknown session kind: " + kind);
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
		}
		throw new IllegalArgumentException("Unknown interaction type: " + type);
	}

	private static TLClassifier responderKindClassifier(InteractionResponderKind kind) {
		if (kind == null) {
			return TlAiExecutionFactory.getPERSONInteractionResponderKindClassifier();
		}
		switch (kind) {
			case PERSON:
				return TlAiExecutionFactory.getPERSONInteractionResponderKindClassifier();
			case A2A_CALLER:
				return TlAiExecutionFactory.getA2ACALLERInteractionResponderKindClassifier();
		}
		throw new IllegalArgumentException("Unknown responder kind: " + kind);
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
