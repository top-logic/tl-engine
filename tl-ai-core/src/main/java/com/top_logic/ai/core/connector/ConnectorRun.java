/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.connector;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentResult;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.InteractionTimeoutService;
import com.top_logic.ai.core.agent.approval.StoredApprovalCallback;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.agent.event.CompositeAgentEventListener;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.ExecutionRecorder;
import com.top_logic.ai.core.execution.InteractionRecorder;
import com.top_logic.ai.core.execution.RunStops;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.limits.RunLimitExceededException;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.RoleAccessPolicy.Decision;
import com.top_logic.ai.core.security.RunAuthorization;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunInitiator;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.json.JsonTree;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.util.ActingPerson;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * One run that a connector of the application starts for a person, and the way the connector
 * follows it.
 *
 * <p>
 * A connector is code of the application that takes a message from a channel - a view of the
 * application, or another chat system - proves the person for this message, and starts a run for
 * them. The engine trusts that proof: the run acts as the person, with their rights, and asks
 * them before each tool call that needs an approval, as the chat with manual approval does. It is
 * no background run, because the person approves, so the {@code <background-allowlist>} does not
 * bound it. The entry point of the run is {@link RunEntryPoint#CONNECTOR}. The person is the
 * {@link ActingPerson} of the run and of its detached subagents, so their personal credentials
 * apply in it as in their browser window.
 * </p>
 *
 * <p>
 * The connector proves the person for each message, and never takes an identity from the text of a
 * message: a wrong proof lets a message that is not from the person use their rights.
 * </p>
 *
 * <p>
 * The connector receives what the run asks ({@link Listener#requestWaiting}), the text of the answer
 * while the model writes it ({@link Listener#text}), and the end of the run
 * ({@link Listener#ended}). It shows a request in its channel and gives the answer of the person
 * with {@link com.top_logic.ai.core.interaction.Interactions#answer}, after it proved the person for
 * that answer. A request is stored before the listener hears of it, so that every channel and every
 * node can answer it.
 * </p>
 *
 * <p>
 * The conversation of a connector is one {@link AgentSession} for each connector, conversation key
 * and person. A next message with the same key continues it: each run replays the recorded runs of
 * the session, so it continues also on another node and after a restart. The session has no
 * subject: a role rule over the subject of a session would open the transcripts to each reader of
 * the object. Each run states the subject again, and {@link RunSecurity} keeps it only if the
 * person may read it.
 * </p>
 *
 * <p>
 * One run of a conversation works at a time. A node refuses a next message of a conversation while
 * a run of it works, on this node or, once that run is recorded, on another node. Limit: two messages
 * of one conversation that reach two nodes at the same moment, before the first run is recorded,
 * can both start, in one session or in two sessions of the key. A connector that serves a
 * conversation from several nodes sends its messages to one node.
 * </p>
 */
public final class ConnectorRun {

	/**
	 * What a connector states for one message.
	 *
	 * @param connector
	 *        The name of the connector, for example the chat system. Part of the key of the
	 *        conversation, because a key is unique only in its channel. Must not be empty.
	 * @param person
	 *        The person whom the connector proved for this message. Never an agent account, the
	 *        anonymous account or a locked account.
	 * @param agent
	 *        The name of the agent, or <code>null</code> for the entry point agent that the person
	 *        may run.
	 * @param subject
	 *        The object the conversation is about, or <code>null</code> for none. The run has it only
	 *        if the person may read it.
	 * @param conversation
	 *        The key of the conversation in the channel, or <code>null</code> for a conversation of
	 *        its own, which no later message continues.
	 * @param message
	 *        The text of the person. Must not be empty.
	 */
	public record Request(String connector, Person person, String agent, TLObject subject,
			String conversation, String message) {
		// Plain data.
	}

	/**
	 * What a connector hears of its run.
	 *
	 * <p>
	 * Called one at a time and in order, on a thread of the run: its own thread, or the thread of a
	 * tool call that runs in parallel to others. A method must return quickly, because the run waits
	 * for it. An exception or error of the listener is logged, and the run goes on.
	 * </p>
	 *
	 * <p>
	 * The listener hears of the requests of the agent of the run and of the agents it delegates to
	 * synchronously. A request of a background subagent of the run reaches the list of the waiting
	 * requests of the person only, also while the run works: such a subagent asks on a thread of its
	 * own and through a store of its own.
	 * </p>
	 *
	 * <p>
	 * The listener gets plain data, never a persistent object: the thread of the run reads the
	 * database at a revision that predates what the run stores.
	 * </p>
	 *
	 * <p>
	 * The listener does not answer a request and does not stop the run. An answer and a stop come
	 * from the person, on a thread of the connector that received them, never from a thread of the
	 * run: there {@link com.top_logic.ai.core.interaction.Interactions#answer} takes no answer and
	 * {@link ConnectorRun#stop(Person)} stops nothing.
	 * </p>
	 */
	public interface Listener {

		/**
		 * A piece of the text of the answer, while the model writes it.
		 *
		 * <p>
		 * The text of the agent of the run, not of the agents it delegates to.
		 * </p>
		 */
		void text(String piece);

		/**
		 * A request of the run is stored and waits for the person.
		 *
		 * <p>
		 * The requests of the agent of the run and of the agents it delegates to synchronously. A
		 * request of a background subagent of the run reaches the list of the waiting requests of the
		 * person only.
		 * </p>
		 */
		void requestWaiting(WaitingRequest request);

		/**
		 * A request that {@link #requestWaiting(WaitingRequest)} announced waits no more.
		 *
		 * @param requestId
		 *        The id of the request.
		 * @param state
		 *        How it ended: {@link InteractionState#RESOLVED} with an answer,
		 *        {@link InteractionState#TIMED_OUT} at its deadline,
		 *        {@link InteractionState#CANCELLED} with the stop of the run.
		 * @param resolution
		 *        The answer as the stored request holds it, or <code>null</code>.
		 */
		void requestEnded(String requestId, InteractionState state, String resolution);

		/**
		 * The run ended. The last call of the listener.
		 */
		void ended(Outcome outcome);
	}

	/**
	 * Plain data of a stored request: what a card in the channel shows.
	 *
	 * @param requestId
	 *        The id to answer the request with.
	 * @param type
	 *        An approval of a tool call, a question, or a choice.
	 * @param header
	 *        A short label: the tool of an approval, the label of a question.
	 * @param prompt
	 *        Why the call needs an approval, or the question.
	 * @param toolName
	 *        The tool of an approval; <code>null</code> for a question.
	 * @param toolMode
	 *        The name of the {@link com.top_logic.ai.tool.api.ToolMode} of the call of an approval;
	 *        <code>null</code> for a question.
	 * @param arguments
	 *        The argument JSON of the call of an approval; <code>null</code> for a question.
	 * @param options
	 *        The options JSON of a choice; <code>null</code> otherwise.
	 * @param multiSelect
	 *        Whether a choice takes several answers.
	 * @param deadline
	 *        When the request ends without an answer.
	 */
	public record WaitingRequest(String requestId, InteractionType type, String header, String prompt,
			String toolName, String toolMode, String arguments, String options, boolean multiSelect,
			Instant deadline) {
		// Plain data.
	}

	/**
	 * The end of the run.
	 *
	 * @param status
	 *        How the run ended, as its execution row says.
	 * @param answer
	 *        The answer of the agent; <code>null</code> or empty when it gave none.
	 * @param errorMessage
	 *        Why the run did not reach an answer, or <code>null</code>.
	 */
	public record Outcome(ExecutionStatus status, String answer, String errorMessage) {
		// Plain data.
	}

	/** The object of the session metadata that holds what the conversation of a connector keeps. */
	private static final String METADATA_KEY = "connector";

	private static final String NAME = "name";

	private static final String CONVERSATION = "conversation";

	private static final String APPROVED_TOOLS = "approvedTools";

	/**
	 * The threads of the connector runs of this node.
	 *
	 * <p>
	 * Without a bound of its own, as the runs of A2A: the cap of the runs of an account
	 * ({@code concurrent-runs-per-account}) bounds them, over every entry point.
	 * </p>
	 */
	private static final ExecutorService RUNS = Executors.newCachedThreadPool(job -> {
		Thread thread = new Thread(job, "connector-run");
		thread.setDaemon(true);
		return thread;
	});

	/**
	 * The runs of this node that work, by the key of their conversation; a plain object while its
	 * run is being started.
	 */
	private static final Map<String, Object> WORKING = new ConcurrentHashMap<>();

	private final Request _request;

	private final Listener _listener;

	private final String _agent;

	private final AgentSession _session;

	private final String _handle;

	private final String _key;

	private final CancellationToken _token = new CancellationToken();

	/** The context of the run, once its thread built it. */
	private volatile ToolContext _context;

	/** Whether this start created the session, which a failed start then deletes. */
	private final boolean _newSession;

	/** Lets one call of the listener happen at a time; guards the set below and the writes of the flag. */
	private final Object _lock = new Object();

	/** The requests announced to the listener that have not ended. */
	private final Set<String> _waiting = new LinkedHashSet<>();

	/**
	 * Whether {@link Listener#ended} was called. Read without the lock, so that a stop does not wait
	 * for a listener that is slow to return.
	 */
	private volatile boolean _ended;

	private ConnectorRun(Request request, Listener listener, String agent, AgentSession session, String key,
			boolean newSession) {
		_request = request;
		_listener = listener;
		_agent = agent;
		_session = session;
		_handle = KBUtils.getWrappedObjectName(session).toString();
		_key = key;
		_newSession = newSession;
	}

	/**
	 * Starts the run and returns at once.
	 *
	 * <p>
	 * The run works on a thread of its own. The listener hears of it from there.
	 * </p>
	 *
	 * @param request
	 *        What the connector states for this message.
	 * @param listener
	 *        What hears of the run.
	 * @return The run.
	 * @throws TopLogicException
	 *         With a reason that the connector can tell the person: the request names no person, an
	 *         agent account, the anonymous or a locked account; the message is empty; the agent does
	 *         not exist, or the person may not run it; a run of the conversation still works.
	 */
	public static ConnectorRun start(Request request, Listener listener) {
		return start(request, listener, RUNS);
	}

	/**
	 * {@link #start(Request, Listener)} on the given threads.
	 *
	 * <p>
	 * Package-visible so that a test can let the threads refuse the run; it has one production
	 * caller, {@link #start(Request, Listener)}.
	 * </p>
	 */
	static ConnectorRun start(Request request, Listener listener, Executor runs) {
		if (request == null || listener == null) {
			throw new IllegalArgumentException("A connector run needs a request and a listener.");
		}
		if (isBlank(request.connector())) {
			throw new TopLogicException(I18NConstants.ERROR_NO_CONNECTOR);
		}
		checkPerson(request.person());
		if (isBlank(request.message())) {
			throw new TopLogicException(I18NConstants.ERROR_NO_MESSAGE);
		}
		if (!AgentExecutionStore.Module.INSTANCE.isActive()) {
			throw new IllegalStateException("A connector run is recorded, but the "
				+ AgentExecutionStore.class.getSimpleName() + " is not running.");
		}
		String agent = agentOf(request.person(), request.agent());

		String key = isBlank(request.conversation()) ? null : key(request);
		ConnectorRun run;
		if (key == null) {
			run = new ConnectorRun(request, listener, agent, createSession(request), null, true);
		} else {
			run = reserve(request, listener, agent, key);
		}
		// The run acts for the person on the word of the connector, with their personal
		// credentials: each start is named in the log, without the text of the message, before the
		// first line of the run itself.
		Logger.info("Connector run started: connector=" + request.connector() + " user="
			+ request.person().getName() + " agent=" + agent + " session=" + run._handle, ConnectorRun.class);
		try {
			runs.execute(run::work);
		} catch (RuntimeException ex) {
			run.abandon(ex);
			throw ex;
		}
		return run;
	}

	/**
	 * Forgets a run whose thread did not start: the conversation is free again, and a session that
	 * this start created is deleted, because no run of it was recorded.
	 */
	private void abandon(RuntimeException reason) {
		Logger.info("Connector run did not start: session=" + _handle + " reason=" + reason.getMessage(),
			ConnectorRun.class);
		if (_key != null) {
			WORKING.remove(_key, this);
		}
		if (_newSession) {
			try {
				AgentExecutionStore.getInstance().deleteSession(_session);
			} catch (RuntimeException ex) {
				Logger.warn("Could not delete the session " + _handle + " of a connector run that did not start: "
					+ ex.getMessage(), ex, ConnectorRun.class);
			}
		}
	}

	/**
	 * The handle of the run: the id of its session, as {@code aiAgentChatAsync} returns one.
	 *
	 * <p>
	 * The TL-Script functions {@code aiAgentRunStatus}, {@code aiAgentRunResult} and
	 * {@code aiAgentRunCancel} take it. For a conversation of several messages, it names the newest
	 * run of the conversation.
	 * </p>
	 */
	public String handle() {
		return _handle;
	}

	/**
	 * Stops the run, if the given account may stop it.
	 *
	 * <p>
	 * The account may by the rule of every recorded run ({@link RunStops#mayStop}): with the shipped
	 * access policy, the person of the run and an administrator. The stop sets the cancel marker of
	 * the run, as {@code aiAgentRunCancel} does, which ends its waits: the run ends as
	 * {@link ExecutionStatus#CANCELLED}, and its waiting requests end as
	 * {@link InteractionState#CANCELLED}. Before the run has recorded its execution, its session
	 * decides by the same rule ({@link RunStops#mayStop(Person, AgentSession)}), and the run is
	 * stopped before it starts. The rule stops nothing from a thread of a run, such as from the
	 * listener: the connector calls this method on its own thread, when the person asked for the
	 * stop.
	 * </p>
	 *
	 * <p>
	 * Limit: a background subagent of the run that still works after the run ended is not stopped
	 * here, because the run has ended. It ends by itself, or with {@code aiAgentRunCancel} and the
	 * run id of its own execution; until then it acts for the person.
	 * </p>
	 *
	 * @param actor
	 *        The account that asks to stop the run, as the channel proved it.
	 * @return Whether the run was told to stop. <code>false</code> when the account may not stop it,
	 *         and when the run has ended or was told before.
	 */
	public boolean stop(Person actor) {
		if (actor == null) {
			return false;
		}
		ToolContext context = _context;
		AgentExecution execution = context == null ? null : context.executionHandle().get();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		// At the newest revision: the run and its session were written after the revision that the
		// thread of the caller may read.
		long newest = kb.getHistoryManager().getLastRevision();
		if (execution == null) {
			boolean allowed =
				kb.inRevision(newest, () -> Boolean.valueOf(RunStops.mayStop(actor, _session))).booleanValue();
			if (!allowed || isEnded() || _token.isCancelled()) {
				return false;
			}
			Logger.info("Connector run stop requested before it started: session=" + _handle + " user="
				+ actor.getName(), ConnectorRun.class);
			_token.cancel();
			return true;
		}
		boolean allowed =
			kb.inRevision(newest, () -> Boolean.valueOf(RunStops.mayStop(actor, execution))).booleanValue();
		if (!allowed) {
			return false;
		}
		Logger.info("Connector run stop: session=" + _handle + " user=" + actor.getName(), ConnectorRun.class);
		return AgentExecutionStore.getInstance().requestCancel(execution);
	}

	private static void checkPerson(Person person) {
		if (person == null || !person.tValid()
			|| (PersonManager.Module.INSTANCE.isActive() && PersonManager.getManager().isAnonymous(person))) {
			throw new TopLogicException(I18NConstants.ERROR_NO_PERSON);
		}
		if (person.isAgentAccount()) {
			throw new TopLogicException(I18NConstants.ERROR_AGENT_ACCOUNT__ACCOUNT.fill(person.getName()));
		}
		if (person.isLocked()) {
			throw new TopLogicException(I18NConstants.ERROR_ACCOUNT_LOCKED__ACCOUNT.fill(person.getName()));
		}
	}

	/**
	 * The agent of the run: the named one, or the entry point agent the person may run.
	 *
	 * <p>
	 * The same check as the chat makes before a message: the person knows the agent, and the agent
	 * policy lets the person run it with what it uses. The run checks it again when it starts.
	 * </p>
	 */
	private static String agentOf(Person person, String named) {
		ModelSecurity reader = ModelSecurity.forAccount(person);
		boolean policy = AiToolAccessService.Module.INSTANCE.isActive();
		RunAuthorization access = policy ? AiToolAccessService.effectiveRunAccessFor(person) : null;
		String agent;
		if (!isBlank(named)) {
			agent = named.trim();
		} else {
			agent = access != null ? AgentFactory.defaultAgentFor(access, reader)
				: AgentFactory.getInstance().getEntryPointAgentName();
			if (agent == null) {
				throw new TopLogicException(com.top_logic.ai.core.security.I18NConstants.NO_AGENT_AVAILABLE);
			}
		}
		if (AgentDefinitionQuery.getInstance().findAgentByName(agent, reader) == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_AGENT__AGENT.fill(agent));
		}
		if (access != null) {
			Decision.Denied denied = AgentFactory.runRefusal(access, reader, agent, AgentFactory.RunOverrides.NONE);
			if (denied != null) {
				throw new TopLogicException(denied.reason());
			}
		}
		return agent;
	}

	/**
	 * Takes the conversation of the request for a new run, or refuses when a run of it still works.
	 */
	private static ConnectorRun reserve(Request request, Listener listener, String agent, String key) {
		// The node keeps one run of a conversation at a time. Until the run exists, the entry stands
		// for the run that is being started.
		Object placeholder = new Object();
		if (WORKING.putIfAbsent(key, placeholder) != null) {
			throw new TopLogicException(I18NConstants.ERROR_CONVERSATION_BUSY);
		}
		try {
			AgentSession session = findSession(request);
			if (session != null && worksElsewhere(session)) {
				throw new TopLogicException(I18NConstants.ERROR_CONVERSATION_BUSY);
			}
			ConnectorRun run = session != null
				? new ConnectorRun(request, listener, agent, session, key, false)
				: new ConnectorRun(request, listener, agent, createSession(request), key, true);
			WORKING.replace(key, placeholder, run);
			return run;
		} catch (RuntimeException ex) {
			WORKING.remove(key, placeholder);
			throw ex;
		}
	}

	/**
	 * The session of the conversation of the request, or <code>null</code> for a new conversation.
	 *
	 * <p>
	 * Read at the newest revision: the previous message may have been answered after the revision
	 * that the thread of the caller reads.
	 * </p>
	 */
	private static AgentSession findSession(Request request) {
		Person person = request.person();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		return kb.inRevision(kb.getHistoryManager().getLastRevision(), () -> {
			for (AgentSession session : AgentExecutionStore.getInstance().sessionsForOwner(person,
				SessionKind.BACKGROUND)) {
				Map<String, Object> keys = connectorMetadata(session.getMetadata());
				if (keys != null && request.connector().equals(keys.get(NAME))
					&& request.conversation().equals(keys.get(CONVERSATION))) {
					return session;
				}
			}
			return null;
		});
	}

	/** Whether a run of the given session works, on any node, as the database says at HEAD. */
	private static boolean worksElsewhere(AgentSession session) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		return kb.inRevision(kb.getHistoryManager().getLastRevision(), () -> {
			for (AgentExecution execution : AgentExecutionStore.getInstance().executionsOf(session)) {
				if (execution.getParentExecution() == null && execution.getEndedAt() == null
					&& execution.getStatus() != null
					&& ExecutionStatus.RUNNING.name().equals(execution.getStatus().getName())) {
					return Boolean.TRUE;
				}
			}
			return Boolean.FALSE;
		}).booleanValue();
	}

	private static AgentSession createSession(Request request) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.BACKGROUND, request.person(),
			"Connector " + request.connector().strip() + ": " + firstLine(request.message()));
		Map<String, Object> keys = new LinkedHashMap<>();
		keys.put(NAME, request.connector());
		if (!isBlank(request.conversation())) {
			keys.put(CONVERSATION, request.conversation());
		}
		store.saveMetadata(session, writeJson(Map.of(METADATA_KEY, keys)));
		return session;
	}

	/** The run on its own thread. */
	private void work() {
		Outcome outcome;
		try {
			outcome = TLContextManager.<Outcome, RuntimeException, RuntimeException> inPersonContext(
				_request.person(), this::run);
		} catch (RunLimitExceededException ex) {
			outcome = new Outcome(ExecutionStatus.REJECTED, null,
				Resources.getInstance().getString(ex.reason()));
		} catch (Throwable ex) {
			Logger.error("Connector run of session " + _handle + " failed: " + ex.getMessage(), ex,
				ConnectorRun.class);
			outcome = new Outcome(ExecutionStatus.ERROR, null, ExceptionUtil.reason(ex));
		}
		if (_key != null) {
			// Before the listener hears of the end: it may start the next run of the conversation.
			WORKING.remove(_key, this);
		}
		end(outcome);
	}

	private Outcome run() {
		Person person = _request.person();
		// This thread reads the session, its runs and its metadata, which were written after its
		// revision.
		HistoryUtils.updateSessionRevision();
		Conversation conversation = new Conversation();
		AgentRunner.replayRecordedRuns(_session, conversation);
		String text = _request.message();
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.<ContentPart> of(new TextContent(text))));
		ConversationLog log = new ConversationLog();
		log.startTurn().setUserParts(List.<Part> of(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), text)));
		ConversationLogListener logListener = new ConversationLogListener(log);

		QuestionStore questions = new QuestionStore();
		ToolContext context = toolContext(person, ExecutionRecorder.conversationIdOf(_session), _request.subject(),
			new Approval(new StoredApprovalCallback(questions)), _token, approvedTools());
		_context = context;
		// The connector proved the person for this message, so the run acts for them in other
		// systems (their personal credentials), as a run that they started in their window does.
		// The contract binds them and no connector does: the binding is for the entry points of the
		// engine, and a connector that bound a person itself could bind another one than the
		// person of the run.
		try (ThreadLocalBinding<Person>.Handle acting = ActingPerson.bind(person);
				AgentEnvironment env = AgentEnvironment.open(logListener, new TaskStore(), questions,
					Collections.synchronizedSet(new LinkedHashSet<>()), _token)) {
			AgentRunner.RecordedRun run = AgentRunner.run(_agent, conversation, null, context,
				new CompositeAgentEventListener(logListener, new Events()), null, log, _session, null);
			AgentResult result = run.result();
			return new Outcome(ExecutionRecorder.statusFor(result == null ? null : result.stopReason(), null),
				run.response(), result == null ? null : result.errorMessage());
		} finally {
			context.transaction().close();
			HistoryUtils.updateSessionRevision();
		}
	}

	/**
	 * The tool context of a connector run for the given person.
	 *
	 * <p>
	 * The person approves, so the run is no background run. The run states the given subject;
	 * {@link RunSecurity} keeps it only if the person may read it. It names the person as its
	 * initiator, as a run that they start in the chat does.
	 * </p>
	 *
	 * <p>
	 * Package-visible so that a test can ask what a connector run is given; it has one production
	 * caller, {@link #run()}.
	 * </p>
	 */
	static ToolContext toolContext(Person person, String conversationId, TLObject subject,
			ApprovalCallback approval, CancellationToken token, Set<String> approvedTools) {
		SecurityContext security = RunSecurity.contextFor(
			new RunPrincipal(person, RunEntryPoint.CONNECTOR, RunInitiator.person(person).storedForm(), false,
				conversationId, subject));
		return new ToolContext(security, approval, new TransactionScope(token), approvedTools, token);
	}

	/** The tools that the person approved for this conversation in its earlier runs. */
	private Set<String> approvedTools() {
		Set<String> result = new LinkedHashSet<>();
		Map<String, Object> keys = connectorMetadata(_session.getMetadata());
		if (keys != null && keys.get(APPROVED_TOOLS) instanceof List<?> tools) {
			for (Object tool : tools) {
				if (tool instanceof String name) {
					result.add(name);
				}
			}
		}
		return result;
	}

	/** Keeps a tool that the person approved for this conversation for its next runs. */
	private void rememberApprovedTool(String tool) {
		try {
			AgentExecutionStore.getInstance().updateMetadata(_session, stored -> {
				Map<String, Object> bag = parseJson(stored);
				Map<String, Object> keys = new LinkedHashMap<>();
				if (bag.get(METADATA_KEY) instanceof Map<?, ?> found) {
					found.forEach((name, value) -> keys.put(String.valueOf(name), value));
				}
				List<Object> tools = new ArrayList<>();
				if (keys.get(APPROVED_TOOLS) instanceof List<?> found) {
					tools.addAll(found);
				}
				if (!tools.contains(tool)) {
					tools.add(tool);
				}
				keys.put(APPROVED_TOOLS, tools);
				Map<String, Object> result = new LinkedHashMap<>(bag);
				result.put(METADATA_KEY, keys);
				return writeJson(result);
			});
		} catch (RuntimeException ex) {
			// The approval holds for this run anyway; the next run asks again.
			Logger.warn("Could not keep the tool " + tool + " approved for connector session " + _handle + ": "
				+ ex.getMessage(), ex, ConnectorRun.class);
		}
	}

	/** Tells the listener that the run ended, after the end of the requests that still wait. */
	private void end(Outcome outcome) {
		synchronized (_lock) {
			if (_ended) {
				return;
			}
			for (String requestId : new ArrayList<>(_waiting)) {
				// The end of the run cancels what still waits.
				tell(listener -> listener.requestEnded(requestId, InteractionState.CANCELLED, null));
			}
			_waiting.clear();
			tell(listener -> listener.ended(outcome));
			_ended = true;
		}
	}

	private boolean isEnded() {
		return _ended;
	}

	private void requestWaiting(WaitingRequest request) {
		synchronized (_lock) {
			if (!_ended && _waiting.add(request.requestId())) {
				tell(listener -> listener.requestWaiting(request));
			}
		}
	}

	private void requestEnded(String requestId, InteractionState state, String resolution) {
		synchronized (_lock) {
			if (_waiting.remove(requestId)) {
				tell(listener -> listener.requestEnded(requestId, state, resolution));
			}
		}
	}

	private void text(String piece) {
		synchronized (_lock) {
			if (!_ended) {
				tell(listener -> listener.text(piece));
			}
		}
	}

	private boolean isAnnounced(String requestId) {
		synchronized (_lock) {
			return _waiting.contains(requestId);
		}
	}

	/**
	 * Calls the listener; a failure of it is logged and does not disturb the run.
	 *
	 * <p>
	 * Also an {@link Error} of the listener, for example a failed assertion of a test listener: it
	 * would otherwise go into the event chain of the run and end it. Only an error of the virtual
	 * machine goes on.
	 * </p>
	 */
	private void tell(Consumer<Listener> call) {
		try {
			call.accept(_listener);
		} catch (VirtualMachineError ex) {
			throw ex;
		} catch (Throwable ex) {
			Logger.error("The listener of connector run " + _handle + " failed: " + ex.getMessage(), ex,
				ConnectorRun.class);
		}
	}

	/**
	 * The events of the run that the listener hears of: the text of the agent of the run, and each
	 * approval of the run or of a delegate, once it is stored.
	 */
	private final class Events implements AgentEventListener {

		@Override
		public void onEvent(AgentEvent event) {
			if (event instanceof AgentEvent.TextDelta delta) {
				text(delta.text());
				return;
			}
			AgentEvent asked = ownEvent(event);
			if (asked instanceof AgentEvent.ApprovalRequired approval) {
				// The agent loop announces an approval only after its request is stored.
				requestWaiting(new WaitingRequest(approval.approvalRequestId(), InteractionType.APPROVAL,
					approval.toolName(), approval.displayReason(), approval.toolName(),
					approval.toolMode() == null ? null : approval.toolMode().name(), approval.argsJson(), null,
					false, approval.timestamp().plus(approval.timeout())));
			}
		}

		/**
		 * The event of the run or of a synchronous delegate, or <code>null</code> for an event of a
		 * background subagent.
		 */
		private AgentEvent ownEvent(AgentEvent event) {
			AgentEvent current = event;
			while (current instanceof AgentEvent.DelegatedEvent delegated) {
				if (!isBlank(delegated.subagentId())) {
					return null;
				}
				current = delegated.childEvent();
			}
			return current;
		}
	}

	/**
	 * The approval of the run: the wait of every channel, which tells the listener how it ended, and
	 * keeps a tool approved for this conversation for the next runs.
	 */
	private final class Approval implements ApprovalCallback {

		private final StoredApprovalCallback _stored;

		Approval(StoredApprovalCallback stored) {
			_stored = stored;
		}

		@Override
		public ApprovalResult requestApproval(ApprovalRequest request) {
			try (ApprovalWait wait = open(request)) {
				return wait.await();
			}
		}

		@Override
		public ApprovalWait open(ApprovalRequest request) {
			ApprovalWait stored = _stored.open(request);
			return new ApprovalWait() {
				@Override
				public ApprovalResult await() {
					ApprovalResult result = stored.await();
					if (result instanceof ApprovalResult.ApprovedForSession) {
						rememberApprovedTool(request.toolName());
					}
					// A background subagent asks through a store of its own; its requests are not
					// announced.
					if (isAnnounced(request.approvalRequestId())) {
						requestEnded(request.approvalRequestId(), stateOf(result), resolutionOf(result));
					}
					return result;
				}

				@Override
				public void close() {
					stored.close();
				}
			};
		}

		private InteractionState stateOf(ApprovalResult result) {
			if (result instanceof ApprovalResult.TimedOut) {
				return _token.isCancelled() ? InteractionState.CANCELLED : InteractionState.TIMED_OUT;
			}
			return InteractionState.RESOLVED;
		}

		private String resolutionOf(ApprovalResult result) {
			if (result instanceof ApprovalResult.Approved) {
				return ApprovalOutcome.APPROVED.name();
			}
			if (result instanceof ApprovalResult.ApprovedForSession) {
				return ApprovalOutcome.APPROVED_FOR_SESSION.name();
			}
			if (result instanceof ApprovalResult.Rejected rejected) {
				return StoredApprovalCallback.rejection(rejected.userComment());
			}
			return null;
		}
	}

	/**
	 * The store through which the run and its synchronous delegates ask their questions: it tells
	 * the listener of each question, once it is stored, and of its end, as the stored request says.
	 */
	private final class QuestionStore extends UserInteractionStore {

		@Override
		public UserInteractionRequest createRequest(String requestId, String question, String header, String type,
				String options, boolean multiSelect) {
			UserInteractionRequest request = super.createRequest(requestId, question, header, type, options,
				multiSelect);
			// askUser stores the request before it creates the wait here.
			requestWaiting(new WaitingRequest(requestId,
				"choice".equals(type) ? InteractionType.CHOICE : InteractionType.QUESTION, header, question, null,
				null, null, "choice".equals(type) ? options : null, multiSelect,
				Instant.ofEpochMilli(request.getCreatedAt()).plus(InteractionTimeoutService.questionTimeout())));
			return request;
		}

		@Override
		public void discardRequest(String requestId) {
			super.discardRequest(requestId);
			if (!isAnnounced(requestId)) {
				return;
			}
			// askUser discards its wait when it has recorded the end of the question, and at the
			// deadline once before: the stored request still waits then, and its end comes with
			// the second discard. Should askUser discard only before it records the end, the
			// listener hears of the end with the end of the run, as CANCELLED.
			InteractionRecorder.End end = InteractionRecorder.endOf(requestId);
			if (end != null) {
				requestEnded(requestId, end.state(), end.resolution());
			}
		}
	}

	private static String key(Request request) {
		return request.connector() + '\u0000' + request.conversation() + '\u0000'
			+ KBUtils.getWrappedObjectName(request.person());
	}

	private static Map<String, Object> connectorMetadata(String metadata) {
		if (metadata == null || !metadata.contains('"' + METADATA_KEY + '"')) {
			return null;
		}
		Map<String, Object> bag = parseJson(metadata);
		@SuppressWarnings("unchecked")
		Map<String, Object> keys = bag.get(METADATA_KEY) instanceof Map<?, ?> found ? (Map<String, Object>) found : null;
		return keys;
	}

	private static Map<String, Object> parseJson(String json) {
		if (json == null || json.isBlank()) {
			return new LinkedHashMap<>();
		}
		try {
			return JsonTree.parseObject(json);
		} catch (IOException | RuntimeException ex) {
			Logger.warn("Ignored unreadable session metadata of a connector conversation: " + ex.getMessage(),
				ConnectorRun.class);
			return new LinkedHashMap<>();
		}
	}

	private static String writeJson(Object value) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			JsonUtil.writeJsonValue(json, value);
		} catch (IOException ex) {
			throw new IllegalStateException("Cannot write the metadata of a connector conversation.", ex);
		}
		return buffer.toString();
	}

	private static String firstLine(String text) {
		String line = text.strip().lines().findFirst().orElse("");
		return line.length() <= 80 ? line : line.substring(0, 79) + "…";
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
