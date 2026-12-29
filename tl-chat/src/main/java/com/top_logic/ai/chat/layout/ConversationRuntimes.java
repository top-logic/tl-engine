/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;

/**
 * The {@link ConversationRuntime}s of the process, one per stored conversation in use.
 *
 * <p>
 * <b>Lifetime.</b> A runtime is in use while a chat UI observes it, a run of it is in progress or a
 * subagent of it works. One that is idle stays for a while, so that a window coming back to the
 * conversation does not read it from the database again; of the idle ones, at most
 * {@link Config#getMaxIdle()} are kept, the least recently used one goes first. A runtime that goes
 * stops listening to its subagents; the next use of its conversation reads it afresh. The runtime
 * of a deleted conversation goes at once.
 * </p>
 *
 * <p>
 * The runtimes belong to the {@link AgentExecutionStore} their conversations are stored in: the
 * service depends on it, so a restart of the store stops this service, which lets all its runtimes
 * go.
 * </p>
 */
@ServiceDependencies({
	AgentExecutionStore.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class ConversationRuntimes extends ConfiguredManagedClass<ConversationRuntimes.Config<?>>
		implements AgentExecutionStore.ChangeListener {

	/**
	 * Configuration of {@link ConversationRuntimes}.
	 */
	public interface Config<I extends ConversationRuntimes> extends ConfiguredManagedClass.Config<I> {

		/**
		 * Configuration property name of {@link #getMaxIdle()}.
		 */
		String MAX_IDLE = "max-idle";

		/**
		 * Default value of {@link #getMaxIdle()}.
		 */
		int DEFAULT_MAX_IDLE = 32;

		/**
		 * How many conversations nobody uses at the moment are kept in memory.
		 *
		 * <p>
		 * A conversation kept in memory is shown again without reading it from the database. A
		 * larger value costs memory for the chat state of every kept conversation; a smaller one
		 * reads a conversation afresh more often when users switch between many chats.
		 * Conversations in use - shown in a window, with a run in progress or a working subagent -
		 * are kept regardless of this limit.
		 * </p>
		 */
		@Name(MAX_IDLE)
		@IntDefault(DEFAULT_MAX_IDLE)
		int getMaxIdle();
	}

	/**
	 * The runtimes by session id, in the order of their last use; <code>null</code> while the
	 * service is not started. Guarded by <code>this</code>.
	 */
	private Map<String, ConversationRuntime> _runtimes;

	/** The runtimes of the transient sessions in use, by identity of the session object. */
	private final Map<TLObject, ConversationRuntime> _transient = new WeakHashMap<>();

	/**
	 * Creates a {@link ConversationRuntimes} from configuration.
	 */
	public ConversationRuntimes(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * The running service.
	 */
	public static ConversationRuntimes getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	@Override
	protected void startUp() {
		super.startUp();
		synchronized (this) {
			_runtimes = new LinkedHashMap<>(16, 0.75f, true);
		}
		AgentExecutionStore.getInstance().addChangeListener(this);
	}

	@Override
	protected void shutDown() {
		if (AgentExecutionStore.Module.INSTANCE.isActive()) {
			AgentExecutionStore.getInstance().removeChangeListener(this);
		}
		List<ConversationRuntime> all;
		synchronized (this) {
			all = new ArrayList<>(_runtimes.values());
			_runtimes = null;
		}
		for (ConversationRuntime runtime : all) {
			runtime.close();
		}
		super.shutDown();
	}

	/**
	 * How many idle runtimes are kept.
	 *
	 * @see Config#getMaxIdle()
	 */
	public int maxIdle() {
		return getConfig().getMaxIdle();
	}

	/**
	 * The runtime of the given stored conversation, created on first use.
	 *
	 * <p>
	 * Asks nothing about the caller's rights: the caller has made sure that its account may read the
	 * conversation.
	 * </p>
	 *
	 * @param sessionId
	 *        The id of the conversation; <code>null</code> gives a {@link #detached()} runtime.
	 */
	public static ConversationRuntime of(String sessionId) {
		if (sessionId == null) {
			return detached();
		}
		return getInstance().runtime(sessionId);
	}

	/** The runtime of the given conversation if it is in memory, else <code>null</code>. */
	public static ConversationRuntime find(String sessionId) {
		if (sessionId == null) {
			return null;
		}
		return getInstance().existing(sessionId);
	}

	/**
	 * A runtime for a run that belongs to no stored conversation; nobody else finds it.
	 */
	public static ConversationRuntime detached() {
		return new ConversationRuntime(null);
	}

	/**
	 * The runtime of the conversation the given session is, created on first use.
	 *
	 * <p>
	 * A stored session is found by its id ({@link #of(String)}). A {@link TLObject#tTransient()
	 * transient} one - a new conversation that its first message stores - has a runtime of its own as
	 * long as the session object is in use: every view element showing that object shows the same
	 * conversation, with its drafts and settings.
	 * </p>
	 *
	 * <p>
	 * Asks nothing about the caller's rights, like {@link #of(String)}.
	 * </p>
	 *
	 * @param session
	 *        The session; <code>null</code> gives <code>null</code>.
	 */
	public static ConversationRuntime of(TLObject session) {
		if (session == null) {
			return null;
		}
		if (session.tTransient()) {
			return getInstance().transientRuntime(session);
		}
		return of(session.tHandle().getObjectName().toExternalForm());
	}

	/**
	 * Hands what the runtime of a new conversation holds to the stored session its first message
	 * created: the drafts and files of every account and the settings of the conversation.
	 *
	 * <p>
	 * The transient session keeps its runtime, now empty, as long as it is in use.
	 * </p>
	 *
	 * @param draft
	 *        The runtime of the transient session.
	 * @param stored
	 *        The runtime of the stored session.
	 * @param account
	 *        The account whose first message stored the session.
	 */
	public static void promote(ConversationRuntime draft, ConversationRuntime stored, Person account) {
		if (draft == null || stored == null || draft == stored) {
			return;
		}
		draft.handOverTo(stored, account);
	}

	/**
	 * Drops the runtime of a conversation that was deleted.
	 *
	 * @param sessionId
	 *        The id of the deleted conversation; an unknown id is a no-op.
	 */
	public static void deleted(String sessionId) {
		getInstance().drop(sessionId);
	}

	/**
	 * Lets the runtime of a deleted conversation go.
	 */
	@Override
	public void onSessionDeleted(Person owner, String sessionId) {
		drop(sessionId);
	}

	@Override
	public void onAgentDataChanged(Person owner) {
		// A runtime is told of what a run of it changes by the run itself.
	}

	/** Stops the run of the given record at once, also while it waits for a worker. */
	@Override
	public void onCancelRequested(AgentExecution execution) {
		List<ConversationRuntime> all;
		synchronized (this) {
			all = _runtimes == null ? List.of() : new ArrayList<>(_runtimes.values());
		}
		for (ConversationRuntime runtime : all) {
			for (ChatProcessor.AIProcessingState run : runtime.runs()) {
				if (execution.equals(run.getWaitingRun()) && run.isProcessing()) {
					run.getCancellationToken().cancel();
				}
			}
		}
	}

	/** How many runtimes are in memory. For tests and diagnostics. */
	public static int size() {
		ConversationRuntimes service = getInstance();
		synchronized (service) {
			return service._runtimes.size();
		}
	}

	private ConversationRuntime runtime(String sessionId) {
		List<ConversationRuntime> evicted = List.of();
		ConversationRuntime result;
		synchronized (this) {
			result = runtimes().get(sessionId);
			if (result == null) {
				result = new ConversationRuntime(sessionId);
				_runtimes.put(sessionId, result);
				evicted = evictIdle();
			}
		}
		for (ConversationRuntime runtime : evicted) {
			runtime.close();
		}
		return result;
	}

	private ConversationRuntime transientRuntime(TLObject session) {
		synchronized (_transient) {
			return _transient.computeIfAbsent(session, key -> new ConversationRuntime(null));
		}
	}

	private synchronized ConversationRuntime existing(String sessionId) {
		return runtimes().get(sessionId);
	}

	private void drop(String sessionId) {
		if (sessionId == null) {
			return;
		}
		ConversationRuntime removed;
		synchronized (this) {
			removed = _runtimes == null ? null : _runtimes.remove(sessionId);
		}
		if (removed != null) {
			removed.close();
		}
	}

	/** The map of runtimes; must be called under the lock of <code>this</code>. */
	private Map<String, ConversationRuntime> runtimes() {
		if (_runtimes == null) {
			throw new IllegalStateException("The service " + ConversationRuntimes.class.getName()
				+ " is not started.");
		}
		return _runtimes;
	}

	/**
	 * Takes the idle runtimes beyond {@link #maxIdle()} out of the map, the least recently used
	 * first. Must be called under the lock of <code>this</code>.
	 *
	 * @return The runtimes taken out, to be closed outside the lock.
	 */
	private List<ConversationRuntime> evictIdle() {
		List<ConversationRuntime> idle = new ArrayList<>();
		for (ConversationRuntime runtime : _runtimes.values()) {
			if (runtime.isIdle()) {
				idle.add(runtime);
			}
		}
		int excess = idle.size() - maxIdle();
		List<ConversationRuntime> evicted = new ArrayList<>();
		for (Iterator<ConversationRuntime> it = idle.iterator(); evicted.size() < excess;) {
			ConversationRuntime runtime = it.next();
			_runtimes.remove(runtime.sessionId());
			evicted.add(runtime);
		}
		return evicted;
	}

	/**
	 * {@link TypedRuntimeModule} for {@link ConversationRuntimes}.
	 */
	public static final class Module extends TypedRuntimeModule<ConversationRuntimes> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<ConversationRuntimes> getImplementation() {
			return ConversationRuntimes.class;
		}
	}
}
