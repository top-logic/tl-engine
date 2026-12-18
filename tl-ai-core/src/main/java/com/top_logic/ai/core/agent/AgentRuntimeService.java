/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.constraint.annotation.Bound;
import com.top_logic.basic.config.constraint.annotation.Comparision;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.ai.core.limits.BoundedWorkerPool;
import com.top_logic.ai.core.limits.CapacityConfig;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.observe.RunObserver;
import com.top_logic.ai.core.observe.RunObservers;
import com.top_logic.ai.core.provider.AgentModelAssignment;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.LLMProviderService.ServiceModelOptions;
import com.top_logic.ai.core.provider.ModelToolCallConstraint;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ModelRefConstraint;
import com.top_logic.ai.core.provider.ModelRefFormat;
import com.top_logic.ai.core.provider.ProviderFieldMode;
import com.top_logic.ai.core.security.DefaultSecurityContextFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.SecurityContextFactory;
import com.top_logic.util.error.TopLogicException;

/**
 * Which agent runs how: the model each agent runs on, its execution parameters, how many runs the
 * installation carries at once, which agent a chat starts with, and what decides which tool calls a
 * person must confirm.
 *
 * <p>
 * Set by operations and development. The models it names are those of {@link LLMProviderService},
 * which says how they are reached; this service depends on it, checks at its start that every model
 * it names is exposed by exactly one of its providers (or by the provider named for it), and is
 * restarted with it. Restarting this service does not touch the providers: no catalog is fetched,
 * and what is known about the health of every model is kept.
 * </p>
 *
 * <p>
 * Part of the split of the former {@code LLMService} (Gitea #691); what an agent is told about the
 * application is on {@link AgentApplicationService}, what a run may cost and keep about a person on
 * {@link AgentPolicyService}.
 * </p>
 */
@Label("Agent runtime")
@ServiceDependencies({
	// Every model reference is checked against its providers at start.
	LLMProviderService.Module.class,
	// The time limit of a tool call's TL-Script runs on the scheduler.
	SchedulerService.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class AgentRuntimeService extends ConfiguredManagedClass<AgentRuntimeService.Config<?>> {

	/**
	 * Provides all available agent names for selection in the admin UI.
	 */
	public static class AllAgentNameOptions extends Function0<List<String>> {
		@Override
		public List<String> apply() {
			if (!TopLogicAgentDefinitions.Module.INSTANCE.isActive()) {
				return List.of();
			}
			List<String> names = new ArrayList<>();
			// The configuration holds for every account, so it may name every agent.
			for (AgentDefinition ad : AgentDefinitionQuery.getInstance().getAllAgents(ModelSecurity.UNCHECKED)) {
				names.add(ad.name());
			}
			return names;
		}
	}

	/**
	 * Per-agent override for model selection and execution parameters.
	 *
	 * <p>
	 * Each entry overrides the {@link Config#getDefaultModel() default model} for a specific agent and optionally
	 * configures execution parameters (max turns, timeouts, tool choice) and model-specific settings
	 * (temperature, reasoning effort). Parameters left {@code null} inherit defaults from the model
	 * catalog or system defaults.
	 * </p>
	 */
	@DisplayOrder({
		NamedConfigMandatory.NAME_ATTRIBUTE,
		AgentOverride.MODEL,
		AgentOverride.CONTEXT_WINDOW,
		AgentOverride.MAX_TOKENS,
		AgentOverride.MAX_TURNS,
		AgentOverride.MAX_TOOL_RESULT_CHARS,
		AgentOverride.TOOL_CHOICE,
		AgentOverride.TIMEOUT_SECONDS,
		AgentOverride.MAX_RETRIES,
		AgentOverride.TEMPERATURE,
		AgentOverride.TOP_P,
		AgentOverride.THINKING_EFFORT,
		AgentOverride.TOP_K,
		AgentOverride.REASONING_EFFORT,
		AgentOverride.REASONING_SUMMARY,
	})
	public interface AgentOverride extends NamedConfigMandatory, ConfigPart {
		/** @see #getModel() */
		String MODEL = "model";

		/** @see #getMaxTokens() */
		String MAX_TOKENS = "max-tokens";

		/** @see #getContextWindow() */
		String CONTEXT_WINDOW = "context-window";

		/** @see #getMaxTurns() */
		String MAX_TURNS = "max-turns";

		/** @see #getTemperature() */
		String TEMPERATURE = "temperature";

		/** @see #getTopP() */
		String TOP_P = "top-p";

		/** @see #getThinkingEffort() */
		String THINKING_EFFORT = "thinking-effort";

		/** @see #getTopK() */
		String TOP_K = "top-k";

		/** @see #getReasoningEffort() */
		String REASONING_EFFORT = "reasoning-effort";

		/** @see #getReasoningSummary() */
		String REASONING_SUMMARY = "reasoning-summary";

		/** @see #getToolChoice() */
		String TOOL_CHOICE = "tool-choice";

		/** @see #getTimeoutSeconds() */
		String TIMEOUT_SECONDS = "timeout-seconds";

		/** @see #getMaxRetries() */
		String MAX_RETRIES = "max-retries";

		/** @see #getMaxToolResultChars() */
		String MAX_TOOL_RESULT_CHARS = "max-tool-result-chars";

		@Override
		@Options(fun = AllAgentNameOptions.class)
		String getName();

		/**
		 * The model to use for this agent, written {@code provider/model} or only {@code model}.
		 *
		 * <p>
		 * The provider is the name of a provider entry of the LLM providers. It may be left out
		 * as long as only one provider exposes the model; for a model two provider entries expose -
		 * separate accounts, or an official endpoint next to a gateway - the service refuses to
		 * start without it.
		 * </p>
		 *
		 * @see #MODEL
		 * @see ModelRef
		 */
		@Name(MODEL)
		@Format(ModelRefFormat.class)
		@Options(fun = ServiceModelOptions.class)
		@Constraint(value = ModelRefConstraint.class)
		@Constraint(value = ModelToolCallConstraint.class, args = @Ref(NAME_ATTRIBUTE))
		ModelRef getModel();

		/**
		 * Maximum output tokens per LLM call, or {@code null} for catalog default.
		 *
		 * @see #MAX_TOKENS
		 */
		@Name(MAX_TOKENS)
		@Nullable
		Integer getMaxTokens();

		/**
		 * Context window size override, or {@code null} for catalog default.
		 *
		 * @see #CONTEXT_WINDOW
		 */
		@Name(CONTEXT_WINDOW)
		@Nullable
		Integer getContextWindow();

		/**
		 * Maximum agent loop turns, or {@code null} for default.
		 *
		 * @see #MAX_TURNS
		 */
		@Name(MAX_TURNS)
		@Nullable
		Integer getMaxTurns();

		/**
		 * Sampling temperature, or {@code null} for default.
		 *
		 * @see #TEMPERATURE
		 */
		@Name(TEMPERATURE)
		@Nullable
		@DynamicMode(fun = ProviderFieldMode.TemperatureFieldMode.class, args = @Ref(MODEL))
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0.0)
		@Bound(comparison = Comparision.SMALLER_OR_EQUAL, value = 1.0)
		Double getTemperature();

		/**
		 * Top-p sampling parameter, or {@code null} for default.
		 *
		 * @see #TOP_P
		 */
		@Label("Top-P")
		@Name(TOP_P)
		@Nullable
		@DynamicMode(fun = ProviderFieldMode.TemperatureFieldMode.class, args = @Ref(MODEL))
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0.0)
		@Bound(comparison = Comparision.SMALLER_OR_EQUAL, value = 1.0)
		Double getTopP();

		/**
		 * Anthropic thinking effort (low/medium/high/max), or {@code null}.
		 *
		 * @see #THINKING_EFFORT
		 */
		@Name(THINKING_EFFORT)
		@Nullable
		@DynamicMode(fun = ProviderFieldMode.AnthropicFieldMode.class, args = @Ref(MODEL))
		String getThinkingEffort();

		/**
		 * Anthropic top-k parameter, or {@code null}.
		 *
		 * @see #TOP_K
		 */
		@Label("Top-K")
		@Name(TOP_K)
		@Nullable
		@DynamicMode(fun = ProviderFieldMode.AnthropicFieldMode.class, args = @Ref(MODEL))
		Integer getTopK();

		/**
		 * <code>OpenAI</code>/<code>xAI</code> reasoning effort (low/medium/high), or {@code null}.
		 *
		 * @see #REASONING_EFFORT
		 */
		@Name(REASONING_EFFORT)
		@Nullable
		@DynamicMode(fun = ProviderFieldMode.OpenAIFieldMode.class, args = @Ref(MODEL))
		String getReasoningEffort();

		/**
		 * <code>OpenAI</code>/<code>xAI</code> reasoning summary (auto/detailed), or {@code null}.
		 *
		 * @see #REASONING_SUMMARY
		 */
		@Name(REASONING_SUMMARY)
		@Nullable
		@DynamicMode(fun = ProviderFieldMode.OpenAIFieldMode.class, args = @Ref(MODEL))
		String getReasoningSummary();

		/**
		 * Tool choice (AUTO/REQUIRED/NONE), or {@code null} for provider default.
		 *
		 * <p>
		 * A provider may accept only some of them (see the attribute {@code tool-choice} of the
		 * provider {@code vertex}); forcing a tool call (REQUIRED) on such a provider is warned
		 * about here and fails the run.
		 * </p>
		 *
		 * @see #TOOL_CHOICE
		 */
		@Name(TOOL_CHOICE)
		@Nullable
		@Constraint(value = ModelToolChoiceConstraint.class, args = @Ref(MODEL),
			asWarning = true)
		String getToolChoice();

		/**
		 * Request timeout in seconds, or {@code null} for default.
		 *
		 * @see #TIMEOUT_SECONDS
		 */
		@Name(TIMEOUT_SECONDS)
		@Nullable
		Integer getTimeoutSeconds();

		/**
		 * How often a rate-limited or overloaded model is asked again before the run fails or
		 * moves on to its fallback model, or {@code null} for default. {@code 0} switches retrying
		 * off.
		 *
		 * <p>
		 * A rate-limited run with no fallback model left keeps asking for as long as the
		 * rate-limit wait of the failover section of {@link LLMProviderService} allows.
		 * </p>
		 *
		 * @see #MAX_RETRIES
		 */
		@Name(MAX_RETRIES)
		@Nullable
		Integer getMaxRetries();

		/**
		 * Maximum characters per tool result, or {@code null} for default.
		 *
		 * @see #MAX_TOOL_RESULT_CHARS
		 */
		@Name(MAX_TOOL_RESULT_CHARS)
		@Nullable
		Integer getMaxToolResultChars();
	}

	/**
	 * Configuration interface for {@link AgentRuntimeService}.
	 */
	@DisplayOrder({
		Config.DEFAULT_MODEL,
		Config.AGENT_OVERRIDES,
		Config.MAX_TURNS,
		Config.CHAT_ENTRY_POINT,
		Config.CAPACITY,
		Config.SECURITY_CONTEXT,
		Config.RUN_OBSERVERS,
		Config.SCRIPT_TIME_LIMIT,
		Config.SCRIPT_MAX_ELEMENTS,
		Config.SCRIPT_MAX_TOTAL_ELEMENTS,
		Config.SCRIPT_MAX_DEPTH,
	})
	public interface Config<I extends AgentRuntimeService> extends ConfiguredManagedClass.Config<I> {

		/** Configuration property name for {@link #getDefaultModel()}. */
		String DEFAULT_MODEL = "default-model";

		/** Configuration property name for {@link #getAgentOverrides()}. */
		String AGENT_OVERRIDES = "agent-overrides";

		/** Configuration property name for {@link #getMaxTurns()}. */
		String MAX_TURNS = "max-turns";

		/** Configuration property name for {@link #getChatEntryPoint()}. */
		String CHAT_ENTRY_POINT = "chat-entry-point";

		/** Configuration property name for {@link #getCapacity()}. */
		String CAPACITY = "capacity";

		/** Configuration property name for {@link #getSecurityContext()}. */
		String SECURITY_CONTEXT = "security-context";

		/** Configuration property name for {@link #getRunObservers()}. */
		String RUN_OBSERVERS = "run-observers";

		/** Configuration property name for {@link #getScriptTimeLimit()}. */
		String SCRIPT_TIME_LIMIT = "script-time-limit";

		/** Configuration property name for {@link #getScriptMaxElements()}. */
		String SCRIPT_MAX_ELEMENTS = "script-max-elements";

		/** Configuration property name for {@link #getScriptMaxTotalElements()}. */
		String SCRIPT_MAX_TOTAL_ELEMENTS = "script-max-total-elements";

		/** Configuration property name for {@link #getScriptMaxDepth()}. */
		String SCRIPT_MAX_DEPTH = "script-max-depth";

		/**
		 * The model every agent runs on that has no model of its own in the
		 * {@link #getAgentOverrides() agent overrides}, written {@code provider/model} or only
		 * {@code model}.
		 *
		 * <p>
		 * Left empty, an agent without a model of its own runs on the first model of the first
		 * available provider of the LLM providers, and cannot run while none is available. A model
		 * named here must be exposed by a provider of the LLM providers, and a model two providers
		 * expose must name the provider - otherwise this service does not start.
		 * </p>
		 *
		 * @see #DEFAULT_MODEL
		 * @see ModelRef
		 */
		@Name(DEFAULT_MODEL)
		@Nullable
		@Format(ModelRefFormat.class)
		@Options(fun = ServiceModelOptions.class)
		@Constraint(value = ModelRefConstraint.class)
		ModelRef getDefaultModel();

		/**
		 * Per-agent overrides. Agents not listed here use the {@link #getDefaultModel() default
		 * model}. Applies to all agents regardless of source (config-defined or KB).
		 *
		 * @see #AGENT_OVERRIDES
		 */
		@Name(AGENT_OVERRIDES)
		@EntryTag("agent")
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		Map<String, AgentOverride> getAgentOverrides();

		/**
		 * How many turns an agent run may take when its override names no limit of its own.
		 *
		 * <p>
		 * One turn is one call of the model, which may hold several tool calls. A run that reaches
		 * the limit stops, so it is the bound on a model that loops - and also on a long task that
		 * does not.
		 * </p>
		 *
		 * @see #MAX_TURNS
		 */
		@Name(MAX_TURNS)
		@IntDefault(AgentParams.DEFAULT_MAX_TURNS)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 1)
		int getMaxTurns();

		/**
		 * The agent that serves as the main entry point when a user opens a new chat session.
		 *
		 * <p>
		 * This agent receives the initial user message and orchestrates the conversation. It may
		 * delegate to other agents via its delegations list.
		 * </p>
		 *
		 * @see #CHAT_ENTRY_POINT
		 */
		@Name(CHAT_ENTRY_POINT)
		@StringDefault(DEFAULT_CHAT_ENTRY_POINT)
		@Options(fun = AllAgentNameOptions.class)
		String getChatEntryPoint();

		/**
		 * How many agent runs this installation carries at once.
		 *
		 * <p>
		 * The number of chat workers and the length of their queue are read once per application
		 * start; a change of those two takes effect when the application is restarted.
		 * </p>
		 *
		 * @see #CAPACITY
		 */
		@Name(CAPACITY)
		CapacityConfig getCapacity();

		/**
		 * What decides, for every agent run, which tool calls need a person to confirm them.
		 *
		 * <p>
		 * The shipped default asks the tool's mode: a read runs, everything that changes something is
		 * confirmed. An application whose answer depends on what is being changed - overwriting an
		 * empty section is not overwriting what a colleague wrote - names its own implementation
		 * here.
		 * </p>
		 *
		 * @see #SECURITY_CONTEXT
		 */
		@Name(SECURITY_CONTEXT)
		@ItemDefault
		@ImplementationClassDefault(DefaultSecurityContextFactory.class)
		PolymorphicConfiguration<? extends SecurityContextFactory> getSecurityContext();

		/**
		 * What learns of every agent run of this application, from its start to its end.
		 *
		 * <p>
		 * None by default. An observer sees what the run sees; one that passes it on outside the
		 * application must authenticate that itself - see {@link RunObserver}.
		 * </p>
		 *
		 * @see #RUN_OBSERVERS
		 */
		@Name(RUN_OBSERVERS)
		List<PolymorphicConfiguration<? extends RunObserver>> getRunObservers();

		/**
		 * How many seconds the TL-Script of one tool call may run, zero for no limit.
		 *
		 * <p>
		 * A script that runs longer - a query the agent made up that reads far too much - is aborted,
		 * and the agent gets the abort as the failure of the tool, so that it can ask in another way.
		 * The evaluation stops between two expressions: a single long database query is not
		 * interrupted.
		 * </p>
		 *
		 * @see #SCRIPT_TIME_LIMIT
		 */
		@Name(SCRIPT_TIME_LIMIT)
		@IntDefault(DEFAULT_SCRIPT_TIME_LIMIT)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0)
		int getScriptTimeLimit();

		/**
		 * How many elements a collection may have that the TL-Script of one tool call builds, zero
		 * for no limit.
		 *
		 * <p>
		 * The limit applies to every collection of the evaluation, not only to its result: a script
		 * that counts a huge intermediate result is aborted as well. The agent gets the abort as the
		 * failure of the tool.
		 * </p>
		 *
		 * @see #SCRIPT_MAX_ELEMENTS
		 */
		@Name(SCRIPT_MAX_ELEMENTS)
		@Label("Script collection limit")
		@IntDefault(DEFAULT_SCRIPT_MAX_ELEMENTS)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0)
		int getScriptMaxElements();

		/**
		 * How many elements all collections may have together that the TL-Script of one tool call
		 * builds, zero for no limit.
		 *
		 * <p>
		 * Catches a script that builds many collections, none of them above
		 * {@link #getScriptMaxElements()} - e.g. a nested iteration that reads a list for each
		 * element of another. Reading a variable does not count its value again.
		 * </p>
		 *
		 * @see #SCRIPT_MAX_TOTAL_ELEMENTS
		 */
		@Name(SCRIPT_MAX_TOTAL_ELEMENTS)
		@Label("Script collections total limit")
		@LongDefault(DEFAULT_SCRIPT_MAX_TOTAL_ELEMENTS)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0)
		long getScriptMaxTotalElements();

		/**
		 * How deep the expressions of the TL-Script of one tool call may nest while it is evaluated,
		 * zero for no limit.
		 *
		 * <p>
		 * Stops an endless recursion with a message the agent understands, before the stack of the
		 * thread overflows.
		 * </p>
		 *
		 * @see #SCRIPT_MAX_DEPTH
		 */
		@Name(SCRIPT_MAX_DEPTH)
		@Label("Script nesting limit")
		@IntDefault(DEFAULT_SCRIPT_MAX_DEPTH)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 0)
		int getScriptMaxDepth();
	}

	/**
	 * Default of {@link Config#getScriptTimeLimit()} in seconds.
	 */
	public static final int DEFAULT_SCRIPT_TIME_LIMIT = 120;

	/**
	 * Default of {@link Config#getScriptMaxElements()}.
	 */
	public static final int DEFAULT_SCRIPT_MAX_ELEMENTS = 1_000_000;

	/**
	 * Default of {@link Config#getScriptMaxTotalElements()}.
	 */
	public static final long DEFAULT_SCRIPT_MAX_TOTAL_ELEMENTS = 10_000_000;

	/**
	 * Default of {@link Config#getScriptMaxDepth()}.
	 */
	public static final int DEFAULT_SCRIPT_MAX_DEPTH = 1000;

	/**
	 * The chat entry point of an installation that names none.
	 *
	 * @see Config#getChatEntryPoint()
	 */
	public static final String DEFAULT_CHAT_ENTRY_POINT = "TL_SingleAgent";

	private static volatile AgentRuntimeService _instance;

	/** Name of the threads the tool calls of parallel batches run on. */
	public static final String TOOL_WORKER_THREAD_NAME = "agent-tool-worker";

	/** How long the tool calls in progress may take to end when the service shuts down, in seconds. */
	private static final long TOOL_WORKERS_STOP_SECONDS = 10;

	/**
	 * The workers of the concurrent tool batches of all runs of this node, see
	 * {@link #toolWorkers()}. They start with the first batch.
	 */
	private final BoundedWorkerPool _toolWorkers = new BoundedWorkerPool(AgentLoop.class,
		"Parallel tool calls", "a call", CapacityConfig.TOOL_WORKERS, n -> TOOL_WORKER_THREAD_NAME,
		RunLimitSettings::toolWorkers, () -> BoundedWorkerPool.UNBOUNDED_QUEUE);

	private final InstantiationContext _context;

	private SecurityContextFactory _securityContextFactory = DefaultSecurityContextFactory.INSTANCE;

	/**
	 * Creates a new {@link AgentRuntimeService} from configuration.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The service configuration.
	 */
	@CalledByReflection
	public AgentRuntimeService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_context = context;
	}

	/**
	 * The running instance, or {@code null} while the service is not started.
	 */
	public static AgentRuntimeService getInstance() {
		return _instance;
	}

	/**
	 * Whether the service is up.
	 *
	 * <p>
	 * While it is restarted it is not, and a run started in that window would get the default
	 * security context and no capacity limits. {@link AgentFactory} therefore refuses to start one.
	 * </p>
	 */
	public static boolean isRunning() {
		return _instance != null;
	}

	@Override
	protected void startUp() {
		super.startUp();

		List<String> refusals = modelRefusals(LLMProviderService.getInstance());
		if (!refusals.isEmpty()) {
			for (String refusal : refusals) {
				_context.error(refusal);
			}
			// Thrown as well as reported: the context is tested for errors before startUp runs, so a
			// report alone would let an in-app restart of this service go on with a configuration it
			// refused.
			throw new ConfigurationError(ResKey.text("The agents' model configuration cannot be routed to the"
				+ " LLM providers, so this service is not running: " + String.join(" ", refusals)));
		}

		// Resolved once: a run must not pay for instantiating it, and an application that configured a
		// broken one must learn about it when the service starts rather than at the first tool call.
		SecurityContextFactory securityContextFactory = _context.getInstance(getConfig().getSecurityContext());
		_securityContextFactory = securityContextFactory == null
			? DefaultSecurityContextFactory.INSTANCE : securityContextFactory;

		RunObservers.install(TypedConfiguration.getInstanceList(_context, getConfig().getRunObservers()));

		_instance = this;
	}

	@Override
	protected void shutDown() {
		try {
			_instance = null;
			RunObservers.install(List.of());
		} finally {
			try {
				if (!_toolWorkers.close(TOOL_WORKERS_STOP_SECONDS, TimeUnit.SECONDS)) {
					Logger.warn("A tool call of a parallel batch is still running after the shutdown.",
						AgentRuntimeService.class);
				}
			} finally {
				super.shutDown();
			}
		}
	}

	/**
	 * The worker pool for the concurrent tool batches of the agent runs, over all runs of this
	 * node, bounded by {@link RunLimitSettings#toolWorkers()}. A call beyond the ceiling waits for a
	 * free worker.
	 *
	 * <p>
	 * The pool belongs to this service: its shutdown ends the workers, and a call arriving
	 * afterwards is refused.
	 * </p>
	 */
	public BoundedWorkerPool toolWorkers() {
		return _toolWorkers;
	}

	/**
	 * Everything about the model references of this configuration that must stop the service from
	 * starting: every reference the LLM providers cannot {@link LLMProviderService#resolve(ModelRef)
	 * resolve} - a model no provider exposes, a provider that does not expose the model, and an
	 * abbreviated reference to a model that two providers expose.
	 *
	 * @param providers
	 *        The running LLM providers; <code>null</code> refuses every model named.
	 * @return One sentence per problem, in configuration order.
	 */
	List<String> modelRefusals(LLMProviderService providers) {
		Config<?> config = getConfig();
		List<ModelRef> refs = new ArrayList<>();
		List<String> subjects = new ArrayList<>();
		subjects.add("The default model");
		refs.add(config.getDefaultModel());
		for (Map.Entry<String, AgentOverride> entry : config.getAgentOverrides().entrySet()) {
			subjects.add("Agent '" + entry.getKey() + "'");
			// An override without a model of its own runs the default model, which is checked once.
			refs.add(entry.getValue().getModel());
		}
		List<String> result = new ArrayList<>();
		for (int n = 0; n < refs.size(); n++) {
			ModelRef ref = refs.get(n);
			if (ref == null) {
				// No model to route; reported by the resolution itself when the agent runs.
				continue;
			}
			String refusal = providers == null
				? subjects.get(n) + ": model '" + ref + "' is named, but the LLM providers are not running."
				: providers.routingRefusal(subjects.get(n), ref);
			if (refusal != null) {
				result.add(refusal);
			}
		}
		return result;
	}

	/**
	 * The agent a new chat session starts with.
	 */
	public String getChatEntryPoint() {
		return getConfig().getChatEntryPoint();
	}

	/**
	 * The configured default model, or {@code null} if none is set.
	 */
	public ModelRef getDefaultModel() {
		return getConfig().getDefaultModel();
	}

	/**
	 * The configured override of the given agent, or {@code null} when it has none.
	 */
	public AgentOverride getAgentOverride(String agentName) {
		return getConfig().getAgentOverrides().get(agentName);
	}

	/**
	 * How many turns a run may take whose agent names no limit of its own.
	 */
	public int getMaxTurns() {
		return getConfig().getMaxTurns();
	}

	/**
	 * The limits of the TL-Script of one tool call.
	 *
	 * @see Config#getScriptTimeLimit()
	 * @see Config#getScriptMaxElements()
	 * @see Config#getScriptMaxTotalElements()
	 * @see Config#getScriptMaxDepth()
	 */
	public ScriptLimitScope.Limits getScriptLimits() {
		Config<?> config = getConfig();
		int seconds = config.getScriptTimeLimit();
		return new ScriptLimitScope.Limits(seconds == 0 ? null : Duration.ofSeconds(seconds),
			config.getScriptMaxElements(), config.getScriptMaxTotalElements(), config.getScriptMaxDepth());
	}

	/**
	 * How many agent runs this installation carries at once; <code>null</code> when nothing is
	 * configured.
	 */
	public CapacityConfig getCapacity() {
		return getConfig().getCapacity();
	}

	/**
	 * What builds the {@link SecurityContext} of an agent run; never {@code null}.
	 */
	public SecurityContextFactory getSecurityContextFactory() {
		return _securityContextFactory;
	}

	/**
	 * The model of a run that is assigned none.
	 *
	 * <p>
	 * The configured {@link #getDefaultModel() default model}; when none is configured, the
	 * {@link LLMProviderService#defaultTarget() first model of the first available provider},
	 * resolved anew for each run.
	 * </p>
	 *
	 * @return The model reference, {@link LLMProviderService#resolve(ModelRef) resolved} where it
	 *         resolves; never <code>null</code>.
	 * @throws TopLogicException
	 *         if no default model is configured and no provider is available.
	 */
	public ModelRef defaultTarget() {
		LLMProviderService providers = LLMProviderService.getInstance();
		ModelRef model = getDefaultModel();
		if (model != null) {
			return resolved(providers, model);
		}
		if (providers == null) {
			throw new TopLogicException(com.top_logic.ai.core.provider.I18NConstants.ERROR_NO_PROVIDER_CONFIGURED);
		}
		ModelRef target = providers.defaultTarget();
		if (target == null) {
			throw new TopLogicException(providers.noProviderAvailable());
		}
		return target;
	}

	/**
	 * Resolves the model name for the given agent.
	 *
	 * @throws TopLogicException
	 *         if no model is configured and no provider is available
	 * @see #resolveModelAssignment(String)
	 */
	public String resolveModel(String agentName) {
		return resolveModelAssignment(agentName).model().model();
	}

	/**
	 * Resolves the full model assignment for the given agent, including all tuning parameters.
	 *
	 * <p>
	 * Resolution order for the model: the agent's {@link Config#getAgentOverrides() override},
	 * then the {@link #getDefaultModel() default model}, then the
	 * {@link LLMProviderService#defaultTarget() first model of the first available provider}. The
	 * reference is {@link LLMProviderService#resolve(ModelRef) resolved} where it resolves; one
	 * that does not is refused when the run builds its provider. Tuning parameters are taken from
	 * the override if present; otherwise all are {@code null} (meaning "use defaults").
	 * </p>
	 *
	 * @param agentName
	 *        the agent name
	 * @return the full assignment including model and all optional tuning parameters
	 * @throws TopLogicException
	 *         if no model is configured and no provider is available
	 *
	 * @see AgentModelAssignment
	 */
	public AgentModelAssignment resolveModelAssignment(String agentName) {
		AgentOverride perAgent = getAgentOverride(agentName);
		ModelRef own = perAgent == null ? null : perAgent.getModel();
		ModelRef ref = own != null ? resolved(LLMProviderService.getInstance(), own) : defaultTarget();
		if (perAgent != null) {
			return new AgentModelAssignment(ref,
				perAgent.getMaxTokens(), perAgent.getContextWindow(), perAgent.getMaxTurns(),
				perAgent.getTemperature(), perAgent.getTopP(),
				perAgent.getThinkingEffort(), perAgent.getTopK(),
				perAgent.getReasoningEffort(), perAgent.getReasoningSummary(),
				perAgent.getToolChoice(),
				perAgent.getTimeoutSeconds(), perAgent.getMaxRetries(),
				perAgent.getMaxToolResultChars());
		}
		return new AgentModelAssignment(ref,
			null, null, null, null, null, null, null, null, null, null, null, null, null);
	}

	/**
	 * The given reference {@link LLMProviderService#resolve(ModelRef) resolved}, or the reference
	 * itself if it does not resolve or no providers are running.
	 */
	private static ModelRef resolved(LLMProviderService providers, ModelRef ref) {
		ModelRef target = providers == null ? null : providers.tryResolve(ref);
		return target == null ? ref : target;
	}

	/**
	 * The running instance, or {@code null} while it is not.
	 */
	private static AgentRuntimeService runningInstance() {
		return _instance;
	}

	/**
	 * The configured override of the given agent, also answered when this service is down.
	 *
	 * @return The override, or {@code null} when the agent has none or the service is not running.
	 */
	public static AgentOverride agentOverride(String agentName) {
		AgentRuntimeService service = runningInstance();
		return service == null ? null : service.getAgentOverride(agentName);
	}

	/**
	 * The agent a new chat session starts with, or {@code null} when the service is not running.
	 */
	public static String chatEntryPoint() {
		AgentRuntimeService service = runningInstance();
		return service == null ? null : service.getChatEntryPoint();
	}

	/**
	 * How many turns a run may take whose agent names no limit of its own; the shipped default when
	 * the service is not running.
	 */
	public static int maxTurns() {
		AgentRuntimeService service = runningInstance();
		return service == null ? AgentParams.DEFAULT_MAX_TURNS : service.getMaxTurns();
	}

	/**
	 * Module for {@link AgentRuntimeService}.
	 */
	public static final class Module extends TypedRuntimeModule<AgentRuntimeService> {

		/**
		 * Singleton {@link AgentRuntimeService.Module} instance.
		 */
		public static final AgentRuntimeService.Module INSTANCE = new AgentRuntimeService.Module();

		private Module() {
			// Singleton constructor
		}

		@Override
		public Class<AgentRuntimeService> getImplementation() {
			return AgentRuntimeService.class;
		}
	}
}
