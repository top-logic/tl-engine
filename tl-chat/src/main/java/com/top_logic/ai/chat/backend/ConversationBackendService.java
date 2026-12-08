/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.backend;

import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;

/**
 * Decides which conversations of the chat are answered by a {@link ConversationBackend} rather
 * than by the framework's own agent.
 *
 * <p>
 * The {@link Config#getResolvers() resolvers} are asked in the order they are configured; the
 * first that names a backend wins. A conversation no resolver claims - and every conversation
 * while this service is not started - is answered by the framework's own agent.
 * </p>
 *
 * <p>
 * This module configures the service with no resolver. An application adds its own in its
 * configuration:
 * </p>
 *
 * <pre>
 * &lt;config service-class="com.top_logic.ai.chat.backend.ConversationBackendService"&gt;
 *     &lt;instance&gt;
 *         &lt;resolvers&gt;
 *             &lt;resolver class="my.app.WorkspaceBackendResolver"/&gt;
 *         &lt;/resolvers&gt;
 *     &lt;/instance&gt;
 * &lt;/config&gt;
 * </pre>
 */
public class ConversationBackendService extends ConfiguredManagedClass<ConversationBackendService.Config<?>> {

	/**
	 * Configuration of {@link ConversationBackendService}.
	 */
	public interface Config<I extends ConversationBackendService> extends ConfiguredManagedClass.Config<I> {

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
	}

	private static volatile ConversationBackendService _instance;

	private final List<ConversationBackendResolver> _resolvers;

	private final AttachmentPolicy _internalAttachments;

	/**
	 * Creates a {@link ConversationBackendService} from configuration.
	 */
	public ConversationBackendService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_resolvers = List.copyOf(TypedConfiguration.getInstanceList(context, config.getResolvers()));
		_internalAttachments = AttachmentPolicy.of(config.getInternalAttachments());
	}

	@Override
	protected void startUp() {
		super.startUp();
		_instance = this;
	}

	@Override
	protected void shutDown() {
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
		ConversationBackendService service = _instance;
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
		ConversationBackendService service = _instance;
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
		ConversationBackendService service = _instance;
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
	 * Singleton reference for {@link ConversationBackendService}.
	 */
	public static final class Module extends TypedRuntimeModule<ConversationBackendService> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<ConversationBackendService> getImplementation() {
			return ConversationBackendService.class;
		}
	}
}
