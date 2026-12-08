/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.ai.core.agent.environment.EnvironmentConfig;
import com.top_logic.ai.core.agent.environment.SubjectTypeConfig;
import com.top_logic.ai.core.agent.environment.SubjectTypes;
import com.top_logic.ai.core.citation.CitationMarkerSyntax;
import com.top_logic.ai.core.citation.LinkMarkers;
import com.top_logic.ai.core.tools.model.ObjectIdConfig;

/**
 * What an agent knows about this application: what it is called, how the environment block is
 * worded, which identifiers its users speak, the standing instructions every run is given - the
 * application context of {@code tl-init} among them - and what a run about an object is told about
 * that object.
 *
 * <p>
 * Development material: it belongs in the application's source and is written by the developers who
 * build the application, not changed in production. A change takes effect when this service is
 * restarted; nothing else restarts with it.
 * </p>
 *
 * <p>
 * Part of the split of the former {@code LLMService} (Gitea #691).
 * </p>
 */
@Label("Agent application knowledge")
@ServiceDependencies({})
@ServiceCategory.Of(AICategory.class)
public class AgentApplicationService extends ConfiguredManagedClass<AgentApplicationService.Config<?>> {

	/**
	 * Configuration interface for {@link AgentApplicationService}.
	 */
	@DisplayOrder({
		Config.PROMPT_CONTRIBUTORS,
		Config.SUBJECT_TYPES,
		Config.ENVIRONMENT,
		Config.OBJECT_IDS,
		Config.CITATION_MARKER_SYNTAXES,
	})
	public interface Config<I extends AgentApplicationService> extends ConfiguredManagedClass.Config<I> {

		/** Configuration property name for {@link #getPromptContributors()}. */
		String PROMPT_CONTRIBUTORS = "prompt-contributors";

		/** Configuration property name for {@link #getSubjectTypes()}. */
		String SUBJECT_TYPES = "subject-types";

		/** Configuration property name for {@link #getEnvironment()}. */
		String ENVIRONMENT = "environment";

		/** Configuration property name for {@link #getObjectIds()}. */
		String OBJECT_IDS = "object-ids";

		/** Configuration property name for {@link #getCitationMarkerSyntaxes()}. */
		String CITATION_MARKER_SYNTAXES = "citation-marker-syntaxes";

		/**
		 * Standing instructions this application adds to the system prompt of every agent run.
		 *
		 * <p>
		 * For house rules that belong to the application rather than to one agent, so that they do
		 * not have to be written into every agent and do not have to be repeated on every turn. Each
		 * entry is asked once per run, in the order they are listed here, and what it answers is part
		 * of the cached prompt - so it must say the same thing throughout a conversation. The
		 * application context that Albert's tl-init skill writes is one of them. A change takes
		 * effect when this service is restarted.
		 * </p>
		 *
		 * @see #PROMPT_CONTRIBUTORS
		 */
		@Name(PROMPT_CONTRIBUTORS)
		@EntryTag("contributor")
		List<PolymorphicConfiguration<? extends SystemPromptContributor>> getPromptContributors();

		/**
		 * What each run about an object of a model type is told about that object.
		 *
		 * <p>
		 * One entry for each type the application wants its agents to know about. Every run whose
		 * subject is an object of that type or of a subtype gets the entry: from the chat, a script, a
		 * scheduled task and A2A, also with an agent created in the running application. The
		 * functions run with the rights of the account of the run. A change takes effect when this
		 * service is restarted.
		 * </p>
		 *
		 * @see #SUBJECT_TYPES
		 */
		@Name(SUBJECT_TYPES)
		@EntryTag(SubjectTypeConfig.TAG_NAME)
		List<SubjectTypeConfig> getSubjectTypes();

		/**
		 * What every agent run is told about the situation it runs in: the wording of the
		 * environment block and the application name the model is given.
		 *
		 * @see #ENVIRONMENT
		 */
		@Name(ENVIRONMENT)
		EnvironmentConfig getEnvironment();

		/**
		 * What this application knows about the identifiers a model passes to a tool: the codes its
		 * own users speak, and what to tell a model that passed one instead of an object id.
		 *
		 * @see #OBJECT_IDS
		 */
		@Name(OBJECT_IDS)
		ObjectIdConfig getObjectIds();

		/**
		 * Further ways an answer of this application points at its sources, beside the link.
		 *
		 * <p>
		 * The link ({@link LinkMarkers}) is always understood and is not configured here.
		 * </p>
		 *
		 * @see #CITATION_MARKER_SYNTAXES
		 */
		@Name(CITATION_MARKER_SYNTAXES)
		@EntryTag("syntax")
		List<PolymorphicConfiguration<? extends CitationMarkerSyntax>> getCitationMarkerSyntaxes();
	}

	private static volatile AgentApplicationService _instance;

	private final InstantiationContext _context;

	private List<SystemPromptContributor> _promptContributors = List.of();

	private SubjectTypes _subjectTypes = SubjectTypes.NONE;

	private List<CitationMarkerSyntax> _markerSyntaxes = List.of(LinkMarkers.INSTANCE);

	/**
	 * Creates a new {@link AgentApplicationService} from configuration.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The service configuration.
	 */
	@CalledByReflection
	public AgentApplicationService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_context = context;
	}

	/**
	 * The running instance, or {@code null} while the service is not started.
	 */
	public static AgentApplicationService getInstance() {
		return _instance;
	}

	/**
	 * Whether the service is up; a run is not started while it is not, because it would miss the
	 * application's standing instructions.
	 */
	public static boolean isRunning() {
		return _instance != null;
	}

	@Override
	protected void startUp() {
		super.startUp();
		List<SystemPromptContributor> instances = new ArrayList<>();
		for (PolymorphicConfiguration<? extends SystemPromptContributor> contributor
				: getConfig().getPromptContributors()) {
			SystemPromptContributor instance = _context.getInstance(contributor);
			if (instance != null) {
				instances.add(instance);
			}
		}
		_promptContributors = List.copyOf(instances);
		_subjectTypes = new SubjectTypes(_context, getConfig().getSubjectTypes());
		List<CitationMarkerSyntax> syntaxes = new ArrayList<>();
		syntaxes.add(LinkMarkers.INSTANCE);
		for (PolymorphicConfiguration<? extends CitationMarkerSyntax> syntax
				: getConfig().getCitationMarkerSyntaxes()) {
			syntaxes.add(_context.getInstance(syntax));
		}
		_markerSyntaxes = List.copyOf(syntaxes);
		_instance = this;
	}

	@Override
	protected void shutDown() {
		try {
			_instance = null;
		} finally {
			super.shutDown();
		}
	}

	/**
	 * What this application adds to the system prompt of every agent run, in configuration order.
	 */
	public List<SystemPromptContributor> getPromptContributors() {
		return _promptContributors;
	}

	/**
	 * The configured wording of the environment block, or {@code null} for the shipped one.
	 */
	public ResKey getEnvironmentTemplate() {
		EnvironmentConfig environment = getConfig().getEnvironment();
		return environment == null ? null : environment.getTemplate();
	}

	/**
	 * The configured application name, or {@code null} to use the application's own name.
	 */
	public ResKey getApplicationName() {
		EnvironmentConfig environment = getConfig().getEnvironment();
		return environment == null ? null : environment.getApplication();
	}

	/**
	 * What this application knows about the identifiers a model passes to a tool; <code>null</code>
	 * when nothing is configured.
	 */
	public ObjectIdConfig getObjectIds() {
		return getConfig().getObjectIds();
	}

	/**
	 * What the application adds to every system prompt, also answered when this service is down.
	 *
	 * <p>
	 * Empty for a minimal setup that boots no services, which is the same prompt such a setup built
	 * before the seam existed.
	 * </p>
	 */
	public static List<SystemPromptContributor> promptContributors() {
		AgentApplicationService service = _instance;
		return service == null ? List.of() : service.getPromptContributors();
	}

	/**
	 * What the application states about the subject of a run, also answered when this service is
	 * down: then nothing.
	 */
	public static SubjectTypes subjectTypes() {
		AgentApplicationService service = _instance;
		return service == null ? SubjectTypes.NONE : service._subjectTypes;
	}

	/**
	 * The ways an answer of this application points at its sources: the link first, then the
	 * {@link Config#getCitationMarkerSyntaxes() application's own syntaxes} in configuration order.
	 * Only the link while the service is not running.
	 */
	public static List<CitationMarkerSyntax> citationMarkerSyntaxes() {
		AgentApplicationService service = _instance;
		return service == null ? List.of(LinkMarkers.INSTANCE) : service._markerSyntaxes;
	}

	/**
	 * Module for {@link AgentApplicationService}.
	 */
	public static final class Module extends TypedRuntimeModule<AgentApplicationService> {

		/**
		 * Singleton {@link AgentApplicationService.Module} instance.
		 */
		public static final AgentApplicationService.Module INSTANCE = new AgentApplicationService.Module();

		private Module() {
			// Singleton constructor
		}

		@Override
		public Class<AgentApplicationService> getImplementation() {
			return AgentApplicationService.class;
		}
	}
}
