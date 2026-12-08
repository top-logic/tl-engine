/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.function.Consumer;

import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendResolver;
import com.top_logic.ai.chat.layout.ChatSessionRegistry;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.scripting.ReactWindowReplay;
import com.top_logic.layout.react.scripting.WindowAccess;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.ai.core.agent.RunWindow;
import com.top_logic.ai.core.execution.AgentExecutionStore;

/**
 * The chat of the application: who answers a conversation, which files a message may carry, and the
 * connection of agent runs to the browser windows the chat is displayed in.
 *
 * <p>
 * <b>Who answers.</b> The {@link Config#getResolvers() resolvers} are asked in the order they are
 * configured; the first that names a {@link ConversationBackend} wins. A conversation no resolver
 * claims - and every conversation while this service is not started - is answered by the
 * framework's own agent. This module configures no resolver. An application adds its own in its
 * configuration:
 * </p>
 *
 * <pre>
 * &lt;config service-class="com.top_logic.ai.chat.view.ChatService"&gt;
 *     &lt;instance&gt;
 *         &lt;resolvers&gt;
 *             &lt;resolver class="my.app.WorkspaceBackendResolver"/&gt;
 *         &lt;/resolvers&gt;
 *     &lt;/instance&gt;
 * &lt;/config&gt;
 * </pre>
 *
 * <p>
 * <b>The windows.</b> An agent tool of a run writes into the browser window the run belongs to, for
 * example to show objects on a channel of the page; such a write waits at most
 * {@link Config#getWriteTimeoutMillis()} for a browser command in progress. A chat that is deleted
 * is dropped out of every open window of its owner. The model-bound elements of a window follow
 * what a run commits without this service: the engine delivers commits of other threads to every
 * affected window by itself.
 * </p>
 *
 * @see RunWindow
 * @see #backendFor(TLObject)
 * @see #inWindow(TLSubSessionContext, Runnable)
 * @see #onSessionDeleted(Person, String)
 */
@ServiceDependencies({
	AgentExecutionStore.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class ChatService extends ConfiguredManagedClass<ChatService.Config<?>>
		implements AgentExecutionStore.ChangeListener {

	/**
	 * Configuration of {@link ChatService}.
	 */
	public interface Config<I extends ChatService> extends ConfiguredManagedClass.Config<I> {

		/**
		 * Configuration property name for {@link #getResolvers()}.
		 */
		String RESOLVERS = "resolvers";

		/**
		 * Tag of an entry of {@link #getResolvers()}.
		 */
		String RESOLVER = "resolver";

		/**
		 * What decides which conversations an external backend answers.
		 *
		 * <p>
		 * Asked in this order before every run of a conversation; the first resolver that names a
		 * backend wins. Empty, every conversation is answered by the framework's own agent.
		 * </p>
		 *
		 * @see #RESOLVERS
		 */
		@Name(RESOLVERS)
		@EntryTag(RESOLVER)
		@Label("Conversation backend resolvers")
		List<PolymorphicConfiguration<? extends ConversationBackendResolver>> getResolvers();

		/**
		 * Configuration property name for {@link #getInternalAttachments()}.
		 */
		String INTERNAL_ATTACHMENTS = "internal-attachments";

		/**
		 * Which files a message may carry in a conversation the framework's own agent answers.
		 *
		 * <p>
		 * By default the images the language model reads and PDF. A conversation a
		 * {@link ConversationBackend} answers takes the files that backend allows instead.
		 * </p>
		 *
		 * @see #INTERNAL_ATTACHMENTS
		 * @see AttachmentPolicy#MODEL_READABLE
		 * @see BackendFeatures#attachments()
		 */
		@Name(INTERNAL_ATTACHMENTS)
		@ItemDefault
		@Label("Attachments of the application's agent")
		AttachmentPolicy.Config getInternalAttachments();

		/**
		 * Configuration property name for the write timeout.
		 *
		 * @see #getWriteTimeoutMillis()
		 */
		String WRITE_TIMEOUT_MILLIS = "write-timeout-millis";

		/**
		 * Default value of {@link #getWriteTimeoutMillis()}.
		 */
		int DEFAULT_WRITE_TIMEOUT_MILLIS = 5000;

		/**
		 * How long a write into a window waits for that window's interaction, in milliseconds.
		 *
		 * <p>
		 * The interaction is held while the window runs a browser command. A write that gives up
		 * tells the model that the page could not be reached, and the model may try again.
		 * </p>
		 *
		 * @see #WRITE_TIMEOUT_MILLIS
		 * @see ChatService#inWindow(TLSubSessionContext, Runnable)
		 */
		@Name(WRITE_TIMEOUT_MILLIS)
		@IntDefault(DEFAULT_WRITE_TIMEOUT_MILLIS)
		int getWriteTimeoutMillis();
	}

	private static volatile ChatService _instance;

	private final List<ConversationBackendResolver> _resolvers;

	private final AttachmentPolicy _internalAttachments;

	/**
	 * Creates a {@link ChatService} from configuration.
	 */
	public ChatService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_resolvers = List.copyOf(TypedConfiguration.getInstanceList(context, config.getResolvers()));
		_internalAttachments = AttachmentPolicy.of(config.getInternalAttachments());
	}

	/**
	 * The running instance, or <code>null</code> when the service is not started.
	 */
	public static ChatService getInstance() {
		return _instance;
	}

	@Override
	protected void startUp() {
		super.startUp();
		_instance = this;
		AgentExecutionStore.getInstance().addChangeListener(this);
		RunWindow.install(ChatService::inWindowNow);
	}

	@Override
	protected void shutDown() {
		RunWindow.install(null);
		if (AgentExecutionStore.Module.INSTANCE.isActive()) {
			AgentExecutionStore.getInstance().removeChangeListener(this);
		}
		_instance = null;
		super.shutDown();
	}

	/**
	 * The backend that answers a conversation about the given subject, or <code>null</code> when
	 * the framework's own agent answers it.
	 *
	 * @param subject
	 *        What the conversation is about; <code>null</code> (a conversation about nothing) is
	 *        answered by the framework's own agent without asking a resolver.
	 * @see ConversationBackendResolver#backendFor(TLObject)
	 */
	public static ConversationBackend backendFor(TLObject subject) {
		ChatService service = _instance;
		if (service == null || subject == null) {
			return null;
		}
		for (ConversationBackendResolver resolver : service._resolvers) {
			ConversationBackend backend = resolver.backendFor(subject);
			if (backend != null) {
				return backend;
			}
		}
		return null;
	}

	/**
	 * What the framework's own agent offers in a conversation: {@link BackendFeatures#INTERNAL} with
	 * the files of the configured {@link Config#getInternalAttachments()}, and
	 * {@link AttachmentPolicy#MODEL_READABLE} while this service is not started.
	 */
	public static BackendFeatures internalFeatures() {
		ChatService service = _instance;
		return service == null ? BackendFeatures.INTERNAL
			: BackendFeatures.INTERNAL.withAttachments(service._internalAttachments);
	}

	/**
	 * Which files a message may carry in a conversation the given backend answers.
	 *
	 * @param backend
	 *        The backend answering the conversation, <code>null</code> for the framework's own agent.
	 * @see #attachmentPolicy(BackendFeatures)
	 */
	public static AttachmentPolicy attachmentPolicy(ConversationBackend backend) {
		return attachmentPolicy(backend == null ? null : backend.features());
	}

	/**
	 * Which files a message may carry in a conversation with the given features.
	 *
	 * @param features
	 *        What the backend answering the conversation offers, <code>null</code> for the
	 *        framework's own agent.
	 * @return The backend's {@link BackendFeatures#attachments()}, for the framework's own agent
	 *         those of {@link #internalFeatures()}.
	 */
	public static AttachmentPolicy attachmentPolicy(BackendFeatures features) {
		return (features == null ? internalFeatures() : features).attachments();
	}

	/**
	 * What a conversation about a subject of the given type offers.
	 *
	 * @param subjectType
	 *        The type of the subject; <code>null</code> (a conversation about nothing) is answered
	 *        by the framework's own agent.
	 * @return The features the first resolver answering subjects of this type names, or the
	 *         {@link #internalFeatures()} of the framework's own agent when no resolver answers them.
	 * @see #backendFeaturesFor(TLStructuredType)
	 */
	public static BackendFeatures featuresFor(TLStructuredType subjectType) {
		BackendFeatures features = backendFeaturesFor(subjectType);
		return features == null ? internalFeatures() : features;
	}

	/**
	 * What a conversation about a subject of the given type offers, when a backend answers it.
	 *
	 * @param subjectType
	 *        The type of the subject; <code>null</code> for a conversation about nothing.
	 * @return The features the first resolver answering subjects of this type names, or
	 *         <code>null</code> when no resolver answers them and the framework's own agent does.
	 * @see ConversationBackendResolver#featuresFor(TLStructuredType)
	 */
	public static BackendFeatures backendFeaturesFor(TLStructuredType subjectType) {
		ChatService service = _instance;
		if (service == null || subjectType == null) {
			return null;
		}
		for (ConversationBackendResolver resolver : service._resolvers) {
			BackendFeatures features = resolver.featuresFor(subjectType);
			if (features != null) {
				return features;
			}
		}
		return null;
	}

	/**
	 * Whether a live browser window displays {@code subSession}.
	 *
	 * <p>
	 * The question a tool asks before it explains itself: a run with no window is a headless, a
	 * scripted or a scheduled one, and telling its model that a channel name is not on the allow
	 * list would blame the application for something that is a fact about the run.
	 * </p>
	 *
	 * @param subSession
	 *        The run's sub-session. May be <code>null</code>.
	 * @return Whether {@link #inWindow(TLSubSessionContext, Runnable)} has a window to reach.
	 */
	public static boolean hasWindow(TLSubSessionContext subSession) {
		return ReactWindowRegistry.registryDisplaying(subSession) != null;
	}

	/**
	 * Runs {@code action} in the browser window of {@code subSession}, waiting for a browser
	 * command in progress at most {@link Config#getWriteTimeoutMillis()}.
	 *
	 * <p>
	 * What lets an agent tool put a value onto a view channel of the window the run belongs to: the
	 * action runs in the window's sub-session within the interaction of its session, after the
	 * window's pending model events were synthesized, so that the window knows the objects the run
	 * has committed.
	 * </p>
	 *
	 * @param subSession
	 *        The window's sub-session; on the agent thread that is the bound one. May be
	 *        <code>null</code>, which is {@link WindowAccess#NO_WINDOW}.
	 * @param action
	 *        What to do in the window. Runs on the calling thread; an exception it throws is thrown
	 *        here. A caller that already holds the interaction - an agent run synchronously from a
	 *        button, on the request thread - acts within it at once.
	 * @return What became of it; never <code>null</code>.
	 *
	 * @see ReactWindowReplay#inWindow(TLSubSessionContext, long, Consumer)
	 */
	public static WindowAccess inWindow(TLSubSessionContext subSession, Runnable action) {
		ChatService service = getInstance();
		long timeout = service == null ? Config.DEFAULT_WRITE_TIMEOUT_MILLIS : service.getConfig().getWriteTimeoutMillis();
		return ReactWindowReplay.inWindow(subSession, timeout, root -> action.run());
	}

	/**
	 * The {@link RunWindow} of a run: enters the window of the run's sub-session on the calling
	 * thread and waits for a browser command in progress to finish.
	 */
	private static boolean inWindowNow(TLSubSessionContext subSession, Consumer<Object> action) {
		return ReactWindowReplay.inWindow(subSession, action) == WindowAccess.DONE;
	}

	@Override
	public void onAgentDataChanged(Person owner) {
		// The engine delivers the commit to the windows it affects.
	}

	/**
	 * Drops the deleted chat out of the in-memory state of every live window of its owner, and the
	 * files attached in it out of every live window.
	 *
	 * <p>
	 * Done inline: a window whose active session was just deleted must not accept another message
	 * into it, and the caller is the request that deleted it. The account of a window is the person
	 * of its sub-session, which is a field of the sub-session and needs no context to be read.
	 * </p>
	 */
	@Override
	public void onSessionDeleted(Person owner, String sessionId) {
		for (TLSubSessionContext subSession : ReactWindowRegistry.windowSubSessions()) {
			// The files attached in the deleted chat go in every window, also in one of another
			// account that was writing in it.
			ChatViewBinding.dropAttachments(subSession, sessionId);
			if (owner != null && !owner.equals(subSession.getPerson())) {
				continue;
			}
			// Every conversation of the window, not only one of them: a chat that was deleted is
			// gone for the page's chat and for the dock's alike.
			for (TaskProgressTracker tracker : ChatSessionRegistry.trackers(subSession)) {
				try {
					if (tracker.getSessionManager().forgetSession(sessionId)) {
						Logger.info("Dropped deleted chat session " + sessionId + " from a window.",
							ChatService.class);
					}
				} catch (RuntimeException ex) {
					Logger.warn("Could not drop deleted chat session " + sessionId + " from a window: "
						+ ex.getMessage(), ex, ChatService.class);
				}
			}
		}
	}

	/**
	 * {@link TypedRuntimeModule} for {@link ChatService}.
	 */
	public static final class Module extends TypedRuntimeModule<ChatService> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<ChatService> getImplementation() {
			return ChatService.class;
		}
	}
}
