/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.ai.core.agent.environment.AgentFact;
import com.top_logic.ai.core.agent.environment.EnvironmentConfig;
import com.top_logic.ai.core.agent.environment.EnvironmentSettings;
import com.top_logic.ai.core.agent.environment.PromptPlaceholders;
import com.top_logic.ai.core.agent.environment.SubjectTypeConfig;
import com.top_logic.ai.core.agent.environment.SubjectTypes;
import com.top_logic.ai.core.agent.environment.UserMemoryConfig;
import com.top_logic.ai.core.citation.CitationMarkerSyntax;
import com.top_logic.ai.core.citation.LinkMarkers;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.limits.BoundedWorkerPool;
import com.top_logic.ai.core.limits.BudgetConfig.RoleBudget;
import com.top_logic.ai.core.limits.BudgetConfig;
import com.top_logic.ai.core.limits.CapacityConfig;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.observe.RunObserver;
import com.top_logic.ai.core.observe.RunObservers;
import com.top_logic.ai.core.provider.AgentModelAssignment;
import com.top_logic.ai.core.provider.ConfiguredModel;
import com.top_logic.ai.core.provider.LLMProviderService.ServiceModelOptions;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ModelRefConstraint;
import com.top_logic.ai.core.provider.ModelRefFormat;
import com.top_logic.ai.core.provider.ModelToolCallConstraint;
import com.top_logic.ai.core.provider.ProviderFieldMode;
import com.top_logic.ai.core.security.DefaultSecurityContextFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.SecurityContextFactory;
import com.top_logic.ai.core.tools.model.ObjectIdConfig;
import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.base.services.CurrencySystem;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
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
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.LabelPositioning;
import com.top_logic.layout.form.values.edit.annotation.MultiLine;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.PropertyGroup;
import com.top_logic.model.annotate.LabelPosition;
import com.top_logic.util.error.TopLogicException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The agents of this application and everything that is configured about them.
 *
 * <ul>
 * <li>How they run: the model of each agent and its execution parameters, the turn limit, how many
 * runs the installation carries at once, which agent a chat starts with, how long a run waits for
 * a person, and what decides which tool calls a person must confirm.</li>
 * <li>What a run may cost and what an agent may keep about a person: the token and money budget of
 * an account, the memories an agent keeps across conversations, and the preference text an account
 * gives every agent.</li>
 * <li>What an agent knows about the application: the standing instructions of every run - the
 * application context of {@code tl-init} among them -, what a run about an object is told about
 * that object, the wording of the environment block, the identifiers its users speak, and how an
 * answer points at its sources.</li>
 * <li>Which agents and skills exist: the definitions this product ships and the ones a module
 * adds. Agents and skills of one application are created in the Agent Editor instead.</li>
 * </ul>
 *
 * <p>
 * A module extends the keyed lists of a shipped agent ({@link AgentConfig#getTools tools},
 * {@link AgentConfig#getSkills skills}, {@link AgentConfig#getDelegations delegations},
 * {@link AgentConfig#getMcpServers mcp-servers}) with the configuration overlay of the engine: it
 * names only the entries it adds or removes. A scalar property such as {@code system-prompt} is
 * replaced as a whole when a later configuration sets it. The two texts a user reads,
 * {@link AgentConfig#getDisplayName display-name} and {@link AgentConfig#getSummary summary}, are
 * overridden the same way; that is how an installation renames a shipped agent.
 * </p>
 *
 * <p>
 * The models named here are those of {@link LLMProviderService}, which says how they are reached.
 * This service depends on it, checks at its start that every model it names is exposed by exactly
 * one provider (or by the provider named for it), and is restarted with it. A restart of this
 * service does not touch the providers. A change of the configuration takes effect when this
 * service is restarted; no run is started while it is down.
 * </p>
 *
 * @see AgentDefinition
 * @see SkillDefinition
 * @see AgentSource#CONFIG
 * @see NameRef
 */
@Label("Agents")
@ServiceDependencies({
	// Every model reference is checked against its providers at start.
	LLMProviderService.Module.class,
})
@ServiceCategory.Of(AICategory.class)
public class AgentService extends ConfiguredManagedClass<AgentService.Config<?>> {

	/**
	 * Provides all available agent names for selection in the admin UI.
	 */
	public static class AllAgentNameOptions extends Function0<List<String>> {
		@Override
		public List<String> apply() {
			if (!AgentService.Module.INSTANCE.isActive()) {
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
		@ConfiguredModel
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
		 * Lets the model pick each next token only from the K most probable ones.
		 *
		 * <p>
		 * A smaller number makes the answers more predictable, a larger one more varied. Leave the
		 * field empty unless the documentation of the provider recommends a value. Not every provider
		 * supports the value: the field is displayed only for a model of a provider that does.
		 * </p>
		 *
		 * @implNote Sent as {@code top_k} to the models of the Anthropic interface.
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
		 * Whether the model may, must or must not call a tool in a turn: {@code AUTO},
		 * {@code REQUIRED} or {@code NONE}.
		 *
		 * <p>
		 * {@code AUTO}: the model decides in each turn whether it calls a tool or answers, which is
		 * what an agent normally needs. {@code REQUIRED}: the model must call a tool in every turn
		 * and answers with text only in the last turn its turn limit allows. {@code NONE}: the model
		 * calls no tool and only writes text. Empty: the provider decides, normally like
		 * {@code AUTO}.
		 * </p>
		 *
		 * <p>
		 * Not every provider accepts every value. The form warns when the model of this agent cannot
		 * be forced to call a tool ({@code REQUIRED}); a run with this setting fails.
		 * </p>
		 *
		 * @implNote A provider may accept only some of the values, see the attribute
		 *           {@code tool-choice} of the provider {@code vertex}.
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
	 * Configuration for a single agent definition.
	 *
	 * <p>
	 * Contains only identity and capabilities. Tuning parameters belong in
	 * {@link AgentService.AgentOverride AgentOverride}.
	 * </p>
	 *
	 * <p>
	 * This is where an installation renames an agent it was shipped, or describes it in its own
	 * words. What is saved here reaches the users when this service is restarted - the restart
	 * button in the list of services, or the next start of the application; saving alone changes
	 * nothing a running agent does.
	 * </p>
	 *
	 * <p>
	 * Saving stores only the properties that differ from the shipped configuration, so the
	 * wording, the prompt and the tool list of a later release still arrive where the installation
	 * changed nothing.
	 * </p>
	 */
	@DisplayOrder({
		AgentConfig.DISPLAY_NAME,
		AgentConfig.SUMMARY,
		AgentConfig.DESCRIPTION,
		AgentConfig.TOOLS,
		AgentConfig.SKILLS,
		AgentConfig.DELEGATIONS,
		AgentConfig.MCP_SERVERS,
		AgentConfig.SYSTEM_PROMPT,
		AgentConfig.FACTS,
	})
	public interface AgentConfig extends NamedConfigMandatory {

		/** Configuration property name for {@link #getDescription()}. */
		String DESCRIPTION = "description";

		/** Configuration property name for {@link #getDisplayName()}. */
		String DISPLAY_NAME = "display-name";

		/** Configuration property name for {@link #getSummary()}. */
		String SUMMARY = "summary";

		/** Configuration property name for {@link #getSystemPrompt()}. */
		String SYSTEM_PROMPT = "system-prompt";

		/** Configuration property name for {@link #isInfrastructure()}. */
		String INFRASTRUCTURE = "infrastructure";

		/** Configuration property name for {@link #getFacts()}. */
		String FACTS = "facts";

		/** Configuration property name for {@link #getTools()}. */
		String TOOLS = "tools";

		/** Configuration property name for {@link #getMcpServers()}. */
		String MCP_SERVERS = "mcp-servers";

		/** Configuration property name for {@link #getSkills()}. */
		String SKILLS = "skills";

		/** Configuration property name for {@link #getDelegations()}. */
		String DELEGATIONS = "delegations";

		/**
		 * Human-readable description of the agent.
		 */
		@Name(DESCRIPTION)
		@Nullable
		@LabelPositioning(LabelPosition.ABOVE)
		@MultiLine
		String getDescription();

		/**
		 * What to call this agent in front of a user, in their language.
		 *
		 * <p>
		 * This is the name the chat's agent menu shows, and it is the one field an installation
		 * changes to rename an agent it was shipped. Leave it out and the agent is offered under the
		 * technical name above, which is its identifier: other configuration, the skills and every
		 * conversation already held with this agent refer to that identifier, so it stays as it is
		 * even when it reads badly - this is the field to change instead.
		 * </p>
		 *
		 * <p>
		 * Takes effect when this service is restarted.
		 * </p>
		 */
		@Name(DISPLAY_NAME)
		@Nullable
		ResKey getDisplayName();

		/**
		 * One line saying what this agent is for, in the language of whoever reads it.
		 *
		 * <p>
		 * This is the line under the name in the chat's agent menu, and the second field an
		 * installation changes to describe an agent it was shipped in its own words. Leave it out and
		 * the agent is offered by its name alone - which is better than showing the description
		 * below, because that one is written for a model rather than for a person.
		 * </p>
		 *
		 * <p>
		 * Takes effect when this service is restarted.
		 * </p>
		 */
		@Name(SUMMARY)
		@Nullable
		ResKey getSummary();

		/**
		 * The agent's system prompt text.
		 */
		@Name(SYSTEM_PROMPT)
		@Nullable
		@LabelPositioning(LabelPosition.ABOVE)
		@MultiLine
		String getSystemPrompt();

		/**
		 * Whether the application runs this agent <em>for</em> a user instead of letting them talk to
		 * it.
		 *
		 * <p>
		 * The chat's prompt improver is such an agent: it rewrites the draft a user is about to send
		 * and never answers as a persona. An agent marked here is offered by no menu and is refused
		 * wherever a user's own run would name it, whatever the agent access policy grants - see
		 * the developer article {@code ai/security/run-access}. The product's own call path stays open:
		 * it builds its run with {@code SecurityContext.withoutAgentChoice()}, which is what says in
		 * code that the agent is not the user's choice.
		 * </p>
		 */
		@Name(INFRASTRUCTURE)
		boolean isInfrastructure();

		/**
		 * What this agent is told about the situation when a run starts, one line for each fact.
		 *
		 * <p>
		 * A fact has a name and a value. A TL-Script without arguments computes the value, with the
		 * rights of the user the agent works for. Example: the name {@code department} with the value
		 * {@code currentUser().get(`tl.accounts:Person#department`)}, in an application whose
		 * accounts have the attribute {@code department}.
		 * </p>
		 *
		 * @implNote The lines are rendered into the {@code {{context}}} section of the environment
		 *           block. These are the facts that need no page, so they are the same whether the
		 *           run comes from the chat, from {@code aiAgentChat} or from the scheduler; a fact
		 *           that needs what a page is showing is declared on the chat conversation element
		 *           instead.
		 *
		 * @see FactConfig#getStable()
		 */
		@Name(FACTS)
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("fact")
		List<FactConfig> getFacts();

		/**
		 * The tools this agent may call. Each entry gives the agent one tool.
		 *
		 * <p>
		 * A tool that changes data, for example {@code object-edit.deleteObject}, lets the agent
		 * change or delete objects with the rights of the user it works for. Whether a person must
		 * confirm such a call first is decided by the security context of this service; the default
		 * asks. Give an agent only the tools its task needs.
		 * </p>
		 *
		 * @implNote Per-entry keyed list: application overlays may add or remove individual tools
		 *           without restating the full platform list. See {@link NameRef}.
		 */
		@Name(TOOLS)
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("tool")
		List<ToolRef> getTools();

		/**
		 * MCP server names available to this agent.
		 *
		 * <p>
		 * Per-entry keyed list: application overlays may add or remove individual servers without
		 * restating the full platform list. See {@link NameRef}.
		 * </p>
		 */
		@Name(MCP_SERVERS)
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("mcp-server")
		List<McpServerRef> getMcpServers();

		/**
		 * Skill names available to this agent.
		 *
		 * <p>
		 * Per-entry keyed list: application overlays may add or remove individual skills without
		 * restating the full platform list. See {@link NameRef}.
		 * </p>
		 */
		@Name(SKILLS)
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("skill")
		List<SkillRef> getSkills();

		/**
		 * Agent names this agent may delegate to.
		 *
		 * <p>
		 * Per-entry keyed list: application overlays may add or remove individual delegates
		 * without restating the full platform list. See {@link NameRef}.
		 * </p>
		 */
		@Name(DELEGATIONS)
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("delegation")
		List<DelegationRef> getDelegations();

	}

	/**
	 * The properties every fact has, whatever its value is computed from.
	 *
	 * @see FactConfig
	 * @see com.top_logic.ai.core.agent.environment.SubjectTypeConfig.Fact
	 */
	@Abstract
	public interface FactProperties extends NamedConfigMandatory {

		/** Configuration property name of the value of a fact. */
		String VALUE = "value";

		/** Configuration property name for {@link #getStable()}. */
		String STABLE = "stable";

		@Override
		@Label("Name")
		String getName();

		/**
		 * Whether the value stays the same during a conversation.
		 *
		 * <p>
		 * Switched on, the value is computed once, when the conversation starts, and must not change
		 * afterwards. Switched off, the value is computed again with every message. Switch it off
		 * for a value that changes while the user works, for example the current selection.
		 * </p>
		 *
		 * @implNote Only a stable fact is rendered into the environment block: that block sits in
		 *           front of every request of the conversation and must stay byte-identical, or the
		 *           provider's prompt cache misses on every turn. A fact that changes while the
		 *           conversation runs is rendered into the
		 *           {@link com.top_logic.ai.core.agent.environment.TurnContext per-turn block}
		 *           instead, which travels in the turn itself.
		 */
		@Name(STABLE)
		@Label("Stable")
		@BooleanDefault(true)
		boolean getStable();
	}

	/**
	 * One fact an agent states about the situation a run of it happens in.
	 *
	 * @see AgentConfig#getFacts()
	 */
	@TagName("fact")
	public interface FactConfig extends FactProperties {

		/**
		 * The TL-Script that computes the value: an expression without arguments, for example
		 * {@code currentUser()}.
		 *
		 * <p>
		 * It runs when a run starts, with the rights of the user the agent works for. A script that
		 * gives nothing or an empty text gives no line.
		 * </p>
		 *
		 * @implNote A Java class computes the value by implementing {@link Value}.
		 */
		@Name(VALUE)
		@Label("Value")
		@Mandatory
		@NonNullable
		PolymorphicConfiguration<? extends Value> getValue();

		/**
		 * The computation of the value of a fact of an agent.
		 *
		 * @see FactConfig#getValue()
		 */
		interface Value {

			/**
			 * Computes the value of the fact when a run starts.
			 *
			 * @return The value: a string, or an object whose label is stated. Nothing or an empty
			 *         text gives no line.
			 */
			Object value();

		}
	}

	/**
	 * Configuration for a single skill definition.
	 */
	@DisplayOrder({
		SkillConfig.DESCRIPTION,
		SkillConfig.CONTENT,
		SkillConfig.TOOLS,
	})
	public interface SkillConfig extends NamedConfigMandatory {

		/** Configuration property name for {@link #getDescription()}. */
		String DESCRIPTION = "description";

		/** Configuration property name for {@link #getContent()}. */
		String CONTENT = "content";

		/** Configuration property name for {@link #getTools()}. */
		String TOOLS = "tools";

		/**
		 * Human-readable description shown in the skill catalog.
		 */
		@Name(DESCRIPTION)
		@Nullable
		@LabelPositioning(LabelPosition.ABOVE)
		@MultiLine
		String getDescription();

		/**
		 * The actual prompt text for this skill.
		 */
		@Name(CONTENT)
		@Nullable
		@LabelPositioning(LabelPosition.ABOVE)
		@MultiLine
		String getContent();

		/**
		 * Qualified tool names delivered when this skill is loaded.
		 *
		 * <p>
		 * Per-entry keyed list: application overlays may add or remove individual tools without
		 * restating the full platform list. See {@link NameRef}.
		 * </p>
		 *
		 * @see AgentConfig#getTools()
		 */
		@Name(TOOLS)
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("tool")
		List<ToolRef> getTools();
	}

	/**
	 * What every agent learns in addition to its own instructions: about the user (the personal
	 * instructions and the memory), and about the application (the instructions for all agents, the
	 * knowledge per object type, the environment and the own identifiers).
	 */
	@PropertyGroup
	@Label("Context of the agents")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface AgentContextGroup {
		// Pure marker.
	}

	/**
	 * The agents and skills of this application: those that the TopLogic modules ship, and the own
	 * ones of the application. Add an own agent or skill to the same lists. An agent override
	 * changes the model and the turn limit of one agent without a copy of the agent.
	 */
	@PropertyGroup(closed = true)
	@Label("Agents and skills")
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface AgentsAndSkillsGroup {
		// Pure marker.
	}

	/**
	 * Configuration interface for {@link AgentService}.
	 */
	@DisplayOrder({
		Config.DEFAULT_MODEL,
		Config.CHAT_ENTRY_POINT,
		Config.MAX_TURNS,
		Config.APPROVAL_TIMEOUT_MINUTES,
		Config.QUESTION_TIMEOUT_MINUTES,
		Config.USER_PREFERENCES,
		Config.USER_MEMORY,
		Config.PROMPT_CONTRIBUTORS,
		Config.SUBJECT_TYPES,
		Config.ENVIRONMENT,
		Config.OBJECT_IDS,
		Config.AGENTS,
		Config.SKILLS,
		Config.AGENT_OVERRIDES,
		Config.BUDGET,
		Config.CAPACITY,
		Config.MAX_PREFERENCES_LENGTH,
		Config.SECURITY_CONTEXT,
		Config.RUN_OBSERVERS,
		Config.CITATION_MARKER_SYNTAXES,
	})
	public interface Config<I extends AgentService> extends ConfiguredManagedClass.Config<I> {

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

		/** Configuration property name for {@link #getApprovalTimeoutMinutes()}. */
		String APPROVAL_TIMEOUT_MINUTES = "approval-timeout-minutes";

		/** Configuration property name for {@link #getQuestionTimeoutMinutes()}. */
		String QUESTION_TIMEOUT_MINUTES = "question-timeout-minutes";

		/** Configuration property name for {@link #getSecurityContext()}. */
		String SECURITY_CONTEXT = "security-context";

		/** Configuration property name for {@link #getRunObservers()}. */
		String RUN_OBSERVERS = "run-observers";

		/** Configuration property name for {@link #getBudget()}. */
		String BUDGET = "budget";

		/** Configuration property name for {@link #getUserMemory()}. */
		String USER_MEMORY = "user-memory";

		/** Configuration property name for {@link #getUserPreferences()}. */
		String USER_PREFERENCES = "user-preferences";

		/** Configuration property name for {@link #getMaxPreferencesLength()}. */
		String MAX_PREFERENCES_LENGTH = "max-preferences-length";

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

		/** Configuration property name for {@link #getAgents()}. */
		String AGENTS = "agents";

		/** Configuration property name for {@link #getSkills()}. */
		String SKILLS = "skills";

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
		@ConfiguredModel(firstAvailableIfEmpty = true)
		@Constraint(value = ModelRefConstraint.class)
		ModelRef getDefaultModel();

		/**
		 * Per-agent overrides. Agents not listed here use the {@link #getDefaultModel() default
		 * model}. Applies to all agents regardless of source (config-defined or KB).
		 *
		 * @see #AGENT_OVERRIDES
		 */
		@Name(AGENT_OVERRIDES)
		@AgentsAndSkillsGroup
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
		 * The agent that answers when a user opens a new chat.
		 *
		 * <p>
		 * It can hand work to other agents through its delegations.
		 * </p>
		 *
		 * @see #CHAT_ENTRY_POINT
		 */
		@Name(CHAT_ENTRY_POINT)
		@Label("Agent for new chats")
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
		@Advanced
		@ItemDefault
		CapacityConfig getCapacity();

		/**
		 * How long a tool call waits for the user to approve or reject it, in minutes.
		 *
		 * <p>
		 * The time is measured from the moment the approval is requested. When it has passed, the
		 * approval is treated as refused: the tool call is denied and the agent is told the approval
		 * timed out. The default leaves a person the time to ask a colleague before approving a
		 * change of shared data.
		 * </p>
		 *
		 * @see #APPROVAL_TIMEOUT_MINUTES
		 */
		@Name(APPROVAL_TIMEOUT_MINUTES)
		@IntDefault(DEFAULT_INTERACTION_TIMEOUT_MINUTES)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 1)
		int getApprovalTimeoutMinutes();

		/**
		 * How long a question the agent asked waits for the user's answer, in minutes.
		 *
		 * <p>
		 * When the time has passed, the agent is told that nobody answered, and to go on with an
		 * assumption it names in its answer. A chat application sets a few minutes here.
		 * </p>
		 *
		 * @see #QUESTION_TIMEOUT_MINUTES
		 */
		@Name(QUESTION_TIMEOUT_MINUTES)
		@IntDefault(DEFAULT_INTERACTION_TIMEOUT_MINUTES)
		@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 1)
		int getQuestionTimeoutMinutes();

		/**
		 * Decides which tool calls of an agent a person must confirm before they run.
		 *
		 * <p>
		 * The default lets a call that only reads run, and asks for every call that changes
		 * something. Another rule can be chosen only in an application that brings one of its own.
		 * </p>
		 *
		 * @implNote An application whose answer depends on what is being changed - overwriting an
		 *           empty section is not overwriting what a colleague wrote - implements a
		 *           {@link SecurityContextFactory} and names it here.
		 *
		 * @see #SECURITY_CONTEXT
		 */
		@Name(SECURITY_CONTEXT)
		@Advanced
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
		@Advanced
		List<PolymorphicConfiguration<? extends RunObserver>> getRunObservers();

		/**
		 * How many tokens and how much money one account may spend in a rolling window, and the
		 * currency this installation states the cost of a run in.
		 *
		 * @see #BUDGET
		 */
		@Name(BUDGET)
		@Advanced
		@ItemDefault
		BudgetConfig getBudget();

		/**
		 * What the agents may remember about the users.
		 *
		 * <p>
		 * The difference to the personal instructions: a user writes the personal instructions. A
		 * memory is a sentence that the agent stores about the user, for example "Prefers tables to
		 * running text". The agent stores it only when the user asks for it, or agrees to a question
		 * of the agent whether it shall remember something. The agent gets the memories of a user in
		 * the later conversations of this user.
		 * </p>
		 *
		 * @see #USER_MEMORY
		 */
		@Name(USER_MEMORY)
		@AgentContextGroup
		@Label("Memory")
		@ItemDefault
		UserMemoryConfig getUserMemory();

		/**
		 * Whether the personal instructions of the users are sent to the agents.
		 *
		 * <p>
		 * Each user can write a text of their own in the user settings, for example "Answer
		 * briefly". The text goes with every request of this user, to every agent. Switched off, no
		 * such text is sent. The texts stay stored, and they are sent again when this is switched on
		 * again.
		 * </p>
		 *
		 * @see #USER_PREFERENCES
		 */
		@Name(USER_PREFERENCES)
		@AgentContextGroup
		@Label("Personal instructions of users")
		@BooleanDefault(true)
		boolean getUserPreferences();

		/**
		 * How long the personal instructions of one user may be, in characters.
		 *
		 * <p>
		 * The text is sent with every request of the user, so its length costs tokens in every turn
		 * of every conversation. A longer text is refused when the user enters it, with a message
		 * that names the limit.
		 * </p>
		 *
		 * @see #MAX_PREFERENCES_LENGTH
		 */
		@Name(MAX_PREFERENCES_LENGTH)
		@Label("Maximum length of personal instructions")
		@Advanced
		@IntDefault(EnvironmentSettings.DEFAULT_MAX_PREFERENCES_LENGTH)
		int getMaxPreferencesLength();

		/**
		 * Instructions that every agent of this application follows.
		 *
		 * <p>
		 * For rules that belong to the application and not to one agent, so that they need not be
		 * written into every agent. Each entry adds its text to the system prompt of every run, in
		 * the order of the list. A change takes effect when this service is restarted.
		 * </p>
		 *
		 * @implNote Each entry is asked once per run, and what it answers is part of the cached
		 *           prompt - so it must say the same thing throughout a conversation. The application
		 *           context that the skill {@code tl-init} writes is one of them.
		 *
		 * @see #PROMPT_CONTRIBUTORS
		 */
		@Name(PROMPT_CONTRIBUTORS)
		@AgentContextGroup
		@Label("Instructions for all agents")
		@EntryTag("contributor")
		List<PolymorphicConfiguration<? extends SystemPromptContributor>> getPromptContributors();

		/**
		 * What an agent knows about an object without calling a tool, for each object type.
		 *
		 * <p>
		 * When a user asks an agent about an object of a type listed here, for example in a chat
		 * that was opened at this object, the agent directly gets the facts of the entry, computed
		 * for this object, and optionally a rule text. Example: an entry for the type
		 * {@code my.module:MyType} with the fact {@code Status}, whose value is the script
		 * {@code x -> $x.get(`my.module:MyType#status`)}. The scripts run with the rights of the user
		 * the agent works for. A change takes effect when this service is restarted.
		 * </p>
		 *
		 * @implNote Every run whose subject is an object of the type or of a subtype gets the entry:
		 *           from the chat, a script, a scheduled task and A2A, also with an agent created in
		 *           the running application.
		 *
		 * @see #SUBJECT_TYPES
		 */
		@Name(SUBJECT_TYPES)
		@AgentContextGroup
		@Label("Knowledge per object type")
		@EntryTag(SubjectTypeConfig.TAG_NAME)
		List<SubjectTypeConfig> getSubjectTypes();

		/**
		 * What every agent run is told about the situation it runs in: the wording of the
		 * environment block and the application name the model is given.
		 *
		 * @see #ENVIRONMENT
		 */
		@Name(ENVIRONMENT)
		@AgentContextGroup
		@ItemDefault
		EnvironmentConfig getEnvironment();

		/**
		 * The identifiers the users of this application speak, for example an order number such as
		 * {@code ORDER-014}.
		 *
		 * <p>
		 * A model sometimes passes such a code to a tool that needs the internal id of an object. A
		 * hint then tells the model what the code is and which tool finds the object.
		 * </p>
		 *
		 * @see #OBJECT_IDS
		 */
		@Name(OBJECT_IDS)
		@AgentContextGroup
		@Label("Own identifiers")
		@ItemDefault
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
		@Advanced
		@EntryTag("syntax")
		List<PolymorphicConfiguration<? extends CitationMarkerSyntax>> getCitationMarkerSyntaxes();

		/**
		 * Map of config-defined agent definitions, keyed by agent name.
		 */
		@Name(AGENTS)
		@AgentsAndSkillsGroup
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("agent")
		Map<String, AgentConfig> getAgents();

		/**
		 * Map of config-defined skill definitions, keyed by skill name.
		 */
		@Name(SKILLS)
		@AgentsAndSkillsGroup
		@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
		@EntryTag("skill")
		Map<String, SkillConfig> getSkills();
	}

	/**
	 * The chat entry point of an installation that names none.
	 *
	 * @see Config#getChatEntryPoint()
	 */
	public static final String DEFAULT_CHAT_ENTRY_POINT = "TL_SingleAgent";

	/**
	 * The minutes a person gets to answer an agent in an installation that sets none, and while
	 * this service is not running.
	 *
	 * @see Config#getApprovalTimeoutMinutes()
	 * @see Config#getQuestionTimeoutMinutes()
	 */
	public static final int DEFAULT_INTERACTION_TIMEOUT_MINUTES = 30;

	private static volatile AgentService _instance;

	/**
	 * The service that was current when this one started. It is current again when this one
	 * stops, so a second service that a test starts by hand does not take the running one away.
	 */
	private AgentService _replaced;

	private final InstantiationContext _context;

	private final Map<String, List<AgentFact>> _facts;

	private Map<String, AgentDefinition> _agents = Map.of();

	private Map<String, SkillDefinition> _skills = Map.of();

	private SecurityContextFactory _securityContextFactory = DefaultSecurityContextFactory.INSTANCE;

	private List<SystemPromptContributor> _promptContributors = List.of();

	private SubjectTypes _subjectTypes = SubjectTypes.NONE;

	private List<CitationMarkerSyntax> _markerSyntaxes = List.of(LinkMarkers.INSTANCE);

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

	/**
	 * Creates a new {@link AgentService} from configuration.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The service configuration.
	 */
	@CalledByReflection
	public AgentService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_context = context;
		Map<String, List<AgentFact>> facts = new LinkedHashMap<>();
		for (Map.Entry<String, AgentConfig> entry : config.getAgents().entrySet()) {
			facts.put(entry.getKey(), toFacts(context, entry.getValue().getFacts()));
		}
		_facts = facts;
	}

	/**
	 * The running instance, or {@code null} while the service is not started.
	 */
	public static AgentService getInstance() {
		return _instance;
	}

	/**
	 * Whether the service is up.
	 *
	 * <p>
	 * While it is restarted it is not, and a run started in that window would get the default
	 * security context, no capacity limits, no budget and none of the application's standing
	 * instructions. {@link AgentFactory} therefore refuses to start one.
	 * </p>
	 */
	public static boolean isRunning() {
		return _instance != null;
	}

	@Override
	protected void startUp() {
		super.startUp();

		// The checks come first: the run observers are global and are installed only by a start that
		// succeeds.
		refuseUnroutableModels();
		warnWithoutRate(getConfig().getBudget());
		refuseEmptyRoleBudgets(getConfig().getBudget());

		startDefinitions();
		startApplicationKnowledge();

		// Resolved once: a run must not pay for instantiating it, and an application that configured a
		// broken one must learn about it when the service starts rather than at the first tool call.
		SecurityContextFactory securityContextFactory = _context.getInstance(getConfig().getSecurityContext());
		_securityContextFactory = securityContextFactory == null
			? DefaultSecurityContextFactory.INSTANCE : securityContextFactory;

		RunObservers.install(TypedConfiguration.getInstanceList(_context, getConfig().getRunObservers()));

		_replaced = _instance;
		_instance = this;
	}

	private void refuseUnroutableModels() {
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
	}

	private void startDefinitions() {
		Map<String, AgentDefinition> agents = new LinkedHashMap<>();
		for (Map.Entry<String, AgentConfig> entry : getConfig().getAgents().entrySet()) {
			String name = entry.getKey();
			AgentConfig cfg = entry.getValue();
			checkPlaceholders(name, cfg.getSystemPrompt());
			agents.put(name, new AgentDefinition(
				name,
				cfg.getDisplayName(),
				cfg.getDescription(),
				cfg.getSummary(),
				cfg.getSystemPrompt(),
				toNames(cfg.getTools()),
				toNames(cfg.getMcpServers()),
				toNames(cfg.getSkills()),
				toNames(cfg.getDelegations()),
				AgentSource.CONFIG,
				_facts.get(name),
				cfg.isInfrastructure()));
		}
		_agents = Collections.unmodifiableMap(agents);

		Map<String, SkillDefinition> skills = new LinkedHashMap<>();
		for (Map.Entry<String, SkillConfig> entry : getConfig().getSkills().entrySet()) {
			String name = entry.getKey();
			SkillConfig cfg = entry.getValue();
			skills.put(name, new SkillDefinition(
				name,
				cfg.getDescription(),
				cfg.getContent(),
				toNames(cfg.getTools()),
				AgentSource.CONFIG));
		}
		_skills = Collections.unmodifiableMap(skills);

		Logger.info("AgentService started with " + _agents.size()
			+ " agent(s) and " + _skills.size() + " skill(s).",
			AgentService.class);
	}

	private void startApplicationKnowledge() {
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
	}

	@Override
	protected void shutDown() {
		try {
			if (_instance == this) {
				_instance = _replaced;
			}
			_replaced = null;
			RunObservers.install(List.of());
		} finally {
			try {
				if (!_toolWorkers.close(TOOL_WORKERS_STOP_SECONDS, TimeUnit.SECONDS)) {
					Logger.warn("A tool call of a parallel batch is still running after the shutdown.",
						AgentService.class);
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
	 * How long a tool approval waits for the user's decision.
	 *
	 * <p>
	 * {@link #DEFAULT_INTERACTION_TIMEOUT_MINUTES} while the service is not running, which is the
	 * case in unit tests and in embedded uses that boot no module system.
	 * </p>
	 *
	 * @see Config#getApprovalTimeoutMinutes()
	 */
	public static Duration approvalTimeout() {
		AgentService service = _instance;
		return Duration.ofMinutes(service == null
			? DEFAULT_INTERACTION_TIMEOUT_MINUTES
			: service.getConfig().getApprovalTimeoutMinutes());
	}

	/**
	 * How long a question an agent asked waits for the answer.
	 *
	 * @see #approvalTimeout() For the value while the service is not running.
	 * @see Config#getQuestionTimeoutMinutes()
	 */
	public static Duration questionTimeout() {
		AgentService service = _instance;
		return Duration.ofMinutes(service == null
			? DEFAULT_INTERACTION_TIMEOUT_MINUTES
			: service.getConfig().getQuestionTimeoutMinutes());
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
	 * How many agent runs this installation carries at once: the shipped values when nothing is
	 * configured, <code>null</code> when the configuration removes the section.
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
	 * The configured override of the given agent, also answered when this service is down.
	 *
	 * @return The override, or {@code null} when the agent has none or the service is not running.
	 */
	public static AgentOverride agentOverride(String agentName) {
		AgentService service = _instance;
		return service == null ? null : service.getAgentOverride(agentName);
	}

	/**
	 * The agent a new chat session starts with, or {@code null} when the service is not running.
	 */
	public static String chatEntryPoint() {
		AgentService service = _instance;
		return service == null ? null : service.getChatEntryPoint();
	}

	/**
	 * How many turns a run may take whose agent names no limit of its own; the shipped default when
	 * the service is not running.
	 */
	public static int maxTurns() {
		AgentService service = _instance;
		return service == null ? AgentParams.DEFAULT_MAX_TURNS : service.getMaxTurns();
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
	 * What this application knows about the identifiers a model passes to a tool: no hints when
	 * nothing is configured, <code>null</code> when the configuration removes the section.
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
		AgentService service = _instance;
		return service == null ? List.of() : service.getPromptContributors();
	}

	/**
	 * What the application states about the subject of a run, also answered when this service is
	 * down: then nothing.
	 */
	public static SubjectTypes subjectTypes() {
		AgentService service = _instance;
		return service == null ? SubjectTypes.NONE : service._subjectTypes;
	}

	/**
	 * The ways an answer of this application points at its sources: the link first, then the
	 * {@link Config#getCitationMarkerSyntaxes() application's own syntaxes} in configuration order.
	 * Only the link while the service is not running.
	 */
	public static List<CitationMarkerSyntax> citationMarkerSyntaxes() {
		AgentService service = _instance;
		return service == null ? List.of(LinkMarkers.INSTANCE) : service._markerSyntaxes;
	}

	/**
	 * Stops the start when a role budget names neither tokens nor money.
	 *
	 * <p>
	 * Such an entry says nothing: its holders get the section's budget. Before the two figures could
	 * be left empty (#747), {@code <role-budget name="..."/>} gave the role an unlimited token budget,
	 * and an installation that exempted a role that way would find it limited after the upgrade.
	 * Refusing the entry makes the administrator write what is meant (#825).
	 * </p>
	 */
	private static void refuseEmptyRoleBudgets(BudgetConfig budget) {
		if (budget == null) {
			return;
		}
		for (RoleBudget role : budget.getRoleBudgets().values()) {
			if (role.getTokens() == null && role.getMoney() == null) {
				throw new RuntimeException("The <role-budget name=\"" + role.getName()
					+ "\"/> of AgentService names neither tokens nor money, so it changes nothing for"
					+ " the role. Write tokens=\"0\" (and money=\"0\") to exempt the role from the budget,"
					+ " give it the figures it may spend, or delete the entry.");
			}
		}
	}

	/**
	 * Tells the log at the start when a money budget is configured that cannot be checked today.
	 *
	 * <p>
	 * The money budget is stated in the system currency and runs record US dollars; without a rate of
	 * the currency "USD" valid today the budget is not checked (see {@link CostConversion}). The
	 * start does not fail over it - nobody is to be blocked for a rate nobody entered - but the
	 * administrator learns it here and not only from the first run. The currency system is asked
	 * only when it is already running; otherwise the first budget check tells the log.
	 * </p>
	 */
	private static void warnWithoutRate(BudgetConfig budget) {
		if (budget == null || !RunLimitSettings.namesMoney(budget) || !CurrencySystem.Module.INSTANCE.isActive()) {
			return;
		}
		if (CostConversion.usdRate(null).isEmpty()) {
			CostConversion.warnNoRate("the money budget of AgentService is not checked");
		}
	}

	/**
	 * The budget section: the shipped values when nothing is configured, <code>null</code> when the
	 * configuration removes the section.
	 */
	public BudgetConfig getBudget() {
		return getConfig().getBudget();
	}

	/**
	 * What an agent may remember about the accounts of this installation: the shipped values when
	 * nothing is configured, <code>null</code> when the configuration removes the section.
	 */
	public UserMemoryConfig getUserMemory() {
		return getConfig().getUserMemory();
	}

	/**
	 * Whether the accounts' preference texts are sent at all.
	 */
	public boolean getUserPreferences() {
		return getConfig().getUserPreferences();
	}

	/**
	 * How long an account's preference text may be, in characters.
	 */
	public int getMaxPreferencesLength() {
		return getConfig().getMaxPreferencesLength();
	}

	/**
	 * Refuses an agent whose system prompt names a placeholder the harness cannot fill.
	 *
	 * <p>
	 * A placeholder nobody fills would reach the model verbatim and read as an instruction the
	 * harness failed to honour, and the typo behind it is invisible in the answer. Failing here -
	 * while the definitions are read - names the agent and the placeholder, which is what makes it a
	 * two-second fix rather than a puzzle.
	 * </p>
	 */
	static void checkPlaceholders(String agentName, String systemPrompt) {
		List<String> unknown = PromptPlaceholders.unknownIn(systemPrompt);
		if (unknown.isEmpty()) {
			return;
		}
		String names = String.join(", ", unknown.stream().map(n -> "{{" + n + "}}").toList());
		throw new ConfigurationError(ResKey.text("Agent '" + agentName + "' uses unknown placeholder(s)"
			+ " in its system prompt: " + names + ". Known are: " + PromptPlaceholders.knownNames()));
	}

	private static List<AgentFact> toFacts(InstantiationContext context, List<FactConfig> configs) {
		if (configs == null || configs.isEmpty()) {
			return List.of();
		}
		List<AgentFact> facts = new ArrayList<>(configs.size());
		for (FactConfig config : configs) {
			FactConfig.Value value = context.getInstance(config.getValue());
			if (value == null) {
				// Reported to the context.
				continue;
			}
			facts.add(new AgentFact(config.getName(), config.getStable(), arguments -> value.value()));
		}
		return List.copyOf(facts);
	}

	private static List<String> toNames(List<? extends NameRef> refs) {
		if (refs == null || refs.isEmpty()) {
			return List.of();
		}
		return refs.stream().map(NamedConfigMandatory::getName).toList();
	}

	/**
	 * Returns the config-defined agent with the given name, or {@code null} if not found.
	 */
	public AgentDefinition getConfigAgent(String name) {
		return _agents.get(name);
	}

	/**
	 * Returns all config-defined agent definitions.
	 */
	public Map<String, AgentDefinition> getAllConfigAgents() {
		return _agents;
	}

	/**
	 * Returns the config-defined skill with the given name, or {@code null} if not found.
	 */
	public SkillDefinition getConfigSkill(String name) {
		return _skills.get(name);
	}

	/**
	 * Returns all config-defined skill definitions.
	 */
	public Map<String, SkillDefinition> getAllConfigSkills() {
		return _skills;
	}

	/**
	 * Whether a config-defined agent with the given name exists.
	 */
	public boolean hasConfigAgent(String name) {
		return _agents.containsKey(name);
	}

	/**
	 * Whether a config-defined skill with the given name exists.
	 */
	public boolean hasConfigSkill(String name) {
		return _skills.containsKey(name);
	}

	/**
	 * Module for {@link AgentService}.
	 */
	public static final class Module extends TypedRuntimeModule<AgentService> {

		/**
		 * Singleton {@link AgentService.Module} instance.
		 */
		public static final AgentService.Module INSTANCE = new AgentService.Module();

		private Module() {
			// Singleton constructor
		}

		@Override
		public Class<AgentService> getImplementation() {
			return AgentService.class;
		}
	}
}
