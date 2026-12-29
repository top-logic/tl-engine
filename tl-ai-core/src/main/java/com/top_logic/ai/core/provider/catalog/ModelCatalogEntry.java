/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.List;

import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.constraint.annotation.Comparision;
import com.top_logic.basic.config.constraint.annotation.ComparisonDependency;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.NonNegative;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.OutputLimit;
import com.top_logic.ai.core.provider.chatcompletions.ReasoningOffConfig;

/**
 * Configuration of the model metadata an administrator gives the {@link LLMProviderService} in
 * addition to the catalog: the {@link OverrideConfig model overrides} and their
 * {@link PriceProperties prices}.
 *
 * @see LLMProviderService.ModelCatalogConfig#getModelOverrides()
 */
public class ModelCatalogEntry {

	/**
	 * The prices of a model, per million tokens, in US dollars - the unit and the currency of the
	 * models.dev catalog.
	 *
	 * <p>
	 * What a run costs is computed from these: each kind of token the provider reports is charged at
	 * its own price. A price that is not given falls back - cache read and cache write to the input
	 * price, reasoning to the output price - because the provider charges those tokens all the same.
	 * </p>
	 */
	public interface PriceProperties extends ConfigurationItem {

		/** @see #getInputPrice() */
		String INPUT_PRICE = "input-price";

		/** @see #getOutputPrice() */
		String OUTPUT_PRICE = "output-price";

		/** @see #getCacheReadPrice() */
		String CACHE_READ_PRICE = "cache-read-price";

		/** @see #getCacheWritePrice() */
		String CACHE_WRITE_PRICE = "cache-write-price";

		/** @see #getReasoningPrice() */
		String REASONING_PRICE = "reasoning-price";

		/**
		 * The price of one million prompt tokens that are not read from the provider's cache, in US
		 * dollars.
		 *
		 * @see #INPUT_PRICE
		 */
		@Name(INPUT_PRICE)
		@Label("Input price (USD per million tokens)")
		@Nullable
		Double getInputPrice();

		/**
		 * The price of one million response tokens, in US dollars.
		 *
		 * @see #OUTPUT_PRICE
		 */
		@Name(OUTPUT_PRICE)
		@Label("Output price (USD per million tokens)")
		@Nullable
		Double getOutputPrice();

		/**
		 * The price of one million prompt tokens read from the provider's cache, in US dollars.
		 * Empty means the input price.
		 *
		 * @see #CACHE_READ_PRICE
		 */
		@Name(CACHE_READ_PRICE)
		@Label("Cache read price (USD per million tokens)")
		@Nullable
		Double getCacheReadPrice();

		/**
		 * The price of one million prompt tokens written to the provider's cache, in US dollars.
		 * Empty means the input price.
		 *
		 * @see #CACHE_WRITE_PRICE
		 */
		@Name(CACHE_WRITE_PRICE)
		@Label("Cache write price (USD per million tokens)")
		@Nullable
		Double getCacheWritePrice();

		/**
		 * The price of one million reasoning tokens, in US dollars. Empty means the output price.
		 *
		 * @see #REASONING_PRICE
		 */
		@Name(REASONING_PRICE)
		@Label("Reasoning price (USD per million tokens)")
		@Nullable
		Double getReasoningPrice();
	}

	/**
	 * Editable model metadata, for manually configured models (e.g. local or <code>OpenAI</code>-compatible
	 * endpoints) that are not in the model catalog, or for correcting what the catalog says about a model.
	 *
	 * <p>
	 * An override takes precedence over the catalog entry of the same model, for every provider that
	 * serves the model. What the override does not state is taken from the catalog entry of the
	 * respective provider.
	 * </p>
	 *
	 * <p>
	 * <b>Prices.</b> A local model has no price in the catalog and so costs nothing in a money
	 * budget. The price properties give it one, in US dollars per million tokens like the catalog.
	 * An override that sets an input or an output price replaces the catalog's prices of that model;
	 * one that sets neither keeps them.
	 * </p>
	 *
	 * <p>
	 * <b>Limits.</b> The same holds for the context window and the output limit: a limit the override
	 * sets replaces the catalog's, one it leaves empty is the catalog's. A model the catalog does not
	 * list has a context window of {@value #DEFAULT_CONTEXT_WINDOW} tokens unless the override sets
	 * one, and no known output limit unless the override sets one, see
	 * {@link OutputLimit}.
	 * </p>
	 *
	 * <p>
	 * <b>Reasoning.</b> The reasoning levels, the reasoning switch and the reasoning budget say how the
	 * reasoning of the model can be controlled. An override that sets one of them replaces all three of
	 * the catalog; one that sets none keeps them. An override that sets the parameters switching the
	 * reasoning off has the reasoning switch, unless it denies it; if it sets none of the three, the
	 * reasoning levels and the reasoning budget stay those of the catalog.
	 * </p>
	 */
	@DisplayOrder({
		OverrideConfig.CONTEXT_WINDOW,
		OverrideConfig.MAX_OUTPUT,
		OverrideConfig.REASONING,
		OverrideConfig.REASONING_LEVELS,
		OverrideConfig.REASONING_SWITCH,
		OverrideConfig.REASONING_MIN_BUDGET,
		OverrideConfig.REASONING_MAX_BUDGET,
		OverrideConfig.REASONING_OFF_PARAMETERS,
		OverrideConfig.TOOL_CALL,
		OverrideConfig.TEMPERATURE,
		OverrideConfig.INPUT_PRICE,
		OverrideConfig.OUTPUT_PRICE,
		OverrideConfig.CACHE_READ_PRICE,
		OverrideConfig.CACHE_WRITE_PRICE,
		OverrideConfig.REASONING_PRICE,
	})
	public interface OverrideConfig extends NamedConfigMandatory, PriceProperties, ReasoningOffConfig {

		/** @see #getContextWindow() */
		String CONTEXT_WINDOW = "context-window";

		/** @see #getMaxOutput() */
		String MAX_OUTPUT = "max-output";

		/** @see #getReasoning() */
		String REASONING = "reasoning";

		/** @see #getReasoningLevels() */
		String REASONING_LEVELS = "reasoning-levels";

		/** @see #getReasoningSwitch() */
		String REASONING_SWITCH = "reasoning-switch";

		/** @see #getReasoningMinBudget() */
		String REASONING_MIN_BUDGET = "reasoning-min-budget";

		/** @see #getReasoningMaxBudget() */
		String REASONING_MAX_BUDGET = "reasoning-max-budget";

		/** @see #getToolCall() */
		String TOOL_CALL = "tool-call";

		/** @see #getTemperature() */
		String TEMPERATURE = "temperature";

		/**
		 * The context window of a model the catalog does not list and whose override sets none.
		 *
		 * @see #getContextWindow()
		 */
		int DEFAULT_CONTEXT_WINDOW = 128_000;

		/**
		 * Maximum input context window size in tokens.
		 *
		 * <p>
		 * Empty means the context window of the catalog, and {@value #DEFAULT_CONTEXT_WINDOW} for a
		 * model the catalog does not list.
		 * </p>
		 *
		 * @see #CONTEXT_WINDOW
		 */
		@Name(CONTEXT_WINDOW)
		@Nullable
		@Constraint(Positive.class)
		Integer getContextWindow();

		/**
		 * Maximum output tokens per response.
		 *
		 * <p>
		 * Empty means the output limit of the catalog. For a model the catalog does not list, the
		 * output limit is then not known: a request asks for no limit where the protocol of the
		 * provider allows that, and otherwise for what the context window leaves beside the input.
		 * </p>
		 *
		 * @see #MAX_OUTPUT
		 */
		@Name(MAX_OUTPUT)
		@Nullable
		@Constraint(Positive.class)
		Integer getMaxOutput();

		/**
		 * Whether the model supports extended thinking / chain-of-thought reasoning.
		 *
		 * <p>
		 * Empty means yes if the override says how the reasoning can be controlled (reasoning levels,
		 * reasoning switch, reasoning budget or the parameters switching the reasoning off), and otherwise what the catalog says. A model the
		 * catalog does not list then does not reason.
		 * </p>
		 *
		 * @see #REASONING
		 */
		@Name(REASONING)
		@Nullable
		Boolean getReasoning();

		/**
		 * The reasoning effort levels the provider accepts for the model, separated by comma, e.g.
		 * <code>none, low, high</code>.
		 *
		 * <p>
		 * Written exactly as the provider expects them.
		 * </p>
		 *
		 * @see #REASONING_LEVELS
		 */
		@Name(REASONING_LEVELS)
		@Format(CommaSeparatedStrings.class)
		List<String> getReasoningLevels();

		/**
		 * Whether the reasoning of the model can be switched on and off.
		 *
		 * <p>
		 * Empty means yes if the override sets the parameters switching the reasoning off.
		 * </p>
		 *
		 * <p>
		 * With "no" and without reasoning levels and reasoning budget, the reasoning of the model
		 * cannot be controlled, whatever the catalog says.
		 * </p>
		 *
		 * @see #REASONING_SWITCH
		 */
		@Name(REASONING_SWITCH)
		@Nullable
		Boolean getReasoningSwitch();

		/**
		 * The least number of tokens the model accepts as budget for its reasoning.
		 *
		 * <p>
		 * The model takes a token budget if the minimum or the maximum is set.
		 * </p>
		 *
		 * @see #REASONING_MIN_BUDGET
		 */
		@Name(REASONING_MIN_BUDGET)
		@Label("Minimum reasoning budget")
		@Nullable
		@Constraint(NonNegative.class)
		Integer getReasoningMinBudget();

		/**
		 * The greatest number of tokens the model accepts as budget for its reasoning.
		 *
		 * <p>
		 * The model takes a token budget if the minimum or the maximum is set.
		 * </p>
		 *
		 * @see #REASONING_MAX_BUDGET
		 */
		@Name(REASONING_MAX_BUDGET)
		@Label("Maximum reasoning budget")
		@Nullable
		@Constraint(Positive.class)
		@ComparisonDependency(comparison = Comparision.GREATER_OR_EQUAL, other = @Ref(REASONING_MIN_BUDGET))
		Integer getReasoningMaxBudget();

		/**
		 * Whether the model supports tool/function calling.
		 *
		 * <p>
		 * Empty means what the catalog says, and yes for a model the catalog does not list.
		 * </p>
		 *
		 * @see #TOOL_CALL
		 */
		@Name(TOOL_CALL)
		@Nullable
		Boolean getToolCall();

		/**
		 * Whether the model supports the temperature sampling parameter.
		 *
		 * <p>
		 * Empty means what the catalog says, and yes for a model the catalog does not list.
		 * </p>
		 *
		 * @see #TEMPERATURE
		 */
		@Name(TEMPERATURE)
		@Nullable
		Boolean getTemperature();

	}

	/**
	 * What is assumed about the capabilities of a model that neither the catalog nor an override
	 * describes: it calls tools and takes a temperature, and it does not reason.
	 */
	public static final ModelInfo.ModelCapabilities DEFAULT_CAPABILITIES =
		new ModelInfo.ModelCapabilities(false, true, true, false, false, null, null, null);

	/**
	 * Converts an {@link OverrideConfig} into a {@link ModelInfo} record.
	 *
	 * @param config
	 *        The override.
	 * @param catalog
	 *        What the catalog says about the same model at the provider the result is for, or
	 *        {@code null} when it does not list it. Everything the override does not state is taken
	 *        from it.
	 */
	public static ModelInfo overrideToModelInfo(OverrideConfig config, ModelInfo catalog) {
		ModelInfo.ModelCost cost = priceOf(config);
		if (cost == null && catalog != null) {
			cost = catalog.cost();
		}
		ModelInfo.ModelLimits limits = limitsOf(config, catalog == null ? null : catalog.limits());
		ModelInfo.ModelCapabilities capabilities =
			capabilitiesOf(config, catalog == null ? null : catalog.capabilities());
		if (catalog == null) {
			return new ModelInfo(config.getName(), null, limits, capabilities, cost, null, false, null);
		}
		return new ModelInfo(config.getName(), catalog.family(), limits, capabilities, cost, catalog.dates(),
			catalog.openWeights(), catalog.status());
	}

	/**
	 * The capabilities of a model with the given override.
	 *
	 * @param catalog
	 *        The capabilities the catalog lists for the model, <code>null</code> if it does not list
	 *        it.
	 */
	private static ModelInfo.ModelCapabilities capabilitiesOf(OverrideConfig config,
			ModelInfo.ModelCapabilities catalog) {
		ModelInfo.ModelCapabilities inherited = catalog == null ? DEFAULT_CAPABILITIES : catalog;
		ModelInfo.ReasoningOptions stated = reasoningOptionsOf(config, inherited.reasoningOptions());
		boolean reasoning = valueOf(config.getReasoning(), stated != null || inherited.reasoning());
		ModelInfo.ReasoningOptions options = stated != null ? stated : inherited.reasoningOptions();
		return new ModelInfo.ModelCapabilities(
			reasoning,
			valueOf(config.getToolCall(), inherited.toolCall()),
			valueOf(config.getTemperature(), inherited.temperature()),
			inherited.attachment(),
			inherited.structuredOutput(),
			inherited.modalities(),
			inherited.interleaved(),
			// There is nothing to control in a model that does not reason.
			reasoning ? options : null);
	}

	private static boolean valueOf(Boolean stated, boolean inherited) {
		return stated == null ? inherited : stated.booleanValue();
	}

	/**
	 * The reasoning options of a model whose override says something about them, <code>null</code> if
	 * it says nothing.
	 *
	 * @param catalog
	 *        The options the catalog lists for the model, <code>null</code> if they are not known. They
	 *        apply to an override that only says how the reasoning is switched off.
	 */
	private static ModelInfo.ReasoningOptions reasoningOptionsOf(OverrideConfig config,
			ModelInfo.ReasoningOptions catalog) {
		List<String> levels = config.getReasoningLevels();
		Boolean toggle = config.getReasoningSwitch();
		Integer min = config.getReasoningMinBudget();
		Integer max = config.getReasoningMaxBudget();
		// Whoever knows how the reasoning is switched off says that it can be.
		boolean offKnown = config.getReasoningOffParameters() != null;
		if (levels.isEmpty() && toggle == null && min == null && max == null) {
			if (!offKnown) {
				return null;
			}
			return catalog == null ? new ModelInfo.ReasoningOptions(List.of(), true, null)
				: new ModelInfo.ReasoningOptions(catalog.levels(), true, catalog.budget());
		}
		return new ModelInfo.ReasoningOptions(levels, valueOf(toggle, offKnown),
			min == null && max == null ? null : new ModelInfo.TokenBudget(min, max));
	}

	/**
	 * The limits of a model with the given override.
	 *
	 * @param catalog
	 *        The limits the catalog lists for the model, <code>null</code> if it does not list it.
	 */
	private static ModelInfo.ModelLimits limitsOf(OverrideConfig config, ModelInfo.ModelLimits catalog) {
		Integer contextWindow = config.getContextWindow();
		Integer maxOutput = config.getMaxOutput();
		return new ModelInfo.ModelLimits(
			contextWindow != null ? contextWindow.intValue()
				: catalog != null ? catalog.contextWindow() : OverrideConfig.DEFAULT_CONTEXT_WINDOW,
			maxOutput != null ? maxOutput.intValue()
				: catalog != null ? catalog.maxOutput() : OutputLimit.NONE,
			catalog != null ? catalog.maxInput() : 0);
	}

	/**
	 * The prices an override names, or {@code null} when it names neither an input nor an output
	 * price.
	 *
	 * <p>
	 * Cache and reasoning prices alone do not make a price list: without the price of the tokens
	 * every request has, there is nothing to fall back to.
	 * </p>
	 */
	static ModelInfo.ModelCost priceOf(PriceProperties config) {
		Double input = config.getInputPrice();
		Double output = config.getOutputPrice();
		if (input == null && output == null) {
			return null;
		}
		return new ModelInfo.ModelCost(
			input == null ? 0 : input.doubleValue(),
			output == null ? 0 : output.doubleValue(),
			config.getCacheReadPrice(),
			config.getCacheWritePrice(),
			config.getReasoningPrice(),
			null, null, List.of());
	}
}
