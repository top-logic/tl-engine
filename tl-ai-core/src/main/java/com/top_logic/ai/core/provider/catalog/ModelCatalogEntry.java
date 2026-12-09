/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.Decision;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.ai.core.provider.ConfiguredModel;
import com.top_logic.ai.core.provider.LLMProviderService;

/**
 * Configuration of the model metadata an administrator gives the {@link LLMProviderService} in
 * addition to the catalog: the {@link OverrideConfig own model data} and its
 * {@link PriceProperties prices}.
 *
 * @see LLMProviderService.ModelCatalogConfig#getModelOverrides()
 */
public class ModelCatalogEntry {

	/**
	 * The context window in tokens of a model nothing is known about.
	 *
	 * @see #DEFAULT_MAX_OUTPUT
	 */
	public static final int DEFAULT_CONTEXT_WINDOW = 128_000;

	/**
	 * The maximum output in tokens of a model nothing is known about.
	 *
	 * @see #DEFAULT_CONTEXT_WINDOW
	 */
	public static final int DEFAULT_MAX_OUTPUT = 16_384;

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
	 * The data an administrator enters for one model: its limits, its capabilities and its prices.
	 *
	 * <p>
	 * Own data is needed for a model the catalog does not know, e.g. a model of a local server or
	 * of a gateway. The limits and the capabilities entered here replace those of the catalog for
	 * the same model. Whether the model takes attachments is the one capability that can be left
	 * open: without a statement, the catalog decides it.
	 * </p>
	 *
	 * <p>
	 * <b>Prices.</b> A model without a price costs nothing in a money budget. The prices are
	 * entered in US dollars per million tokens, like those of the catalog. An entry with an input
	 * or an output price replaces the prices of the catalog for that model, an entry with neither
	 * keeps them.
	 * </p>
	 */
	@Label("Own model data")
	@DisplayOrder({
		OverrideConfig.CONTEXT_WINDOW,
		OverrideConfig.MAX_OUTPUT,
		OverrideConfig.REASONING,
		OverrideConfig.TOOL_CALL,
		OverrideConfig.TEMPERATURE,
		OverrideConfig.ATTACHMENT,
		OverrideConfig.INPUT_PRICE,
		OverrideConfig.OUTPUT_PRICE,
		OverrideConfig.CACHE_READ_PRICE,
		OverrideConfig.CACHE_WRITE_PRICE,
		OverrideConfig.REASONING_PRICE,
	})
	public interface OverrideConfig extends NamedConfigMandatory, PriceProperties {

		/** @see #getContextWindow() */
		String CONTEXT_WINDOW = "context-window";

		/** @see #getMaxOutput() */
		String MAX_OUTPUT = "max-output";

		/** @see #getReasoning() */
		String REASONING = "reasoning";

		/** @see #getToolCall() */
		String TOOL_CALL = "tool-call";

		/** @see #getTemperature() */
		String TEMPERATURE = "temperature";

		/** @see #getAttachment() */
		String ATTACHMENT = "attachment";

		/**
		 * The model the data is for: its ID as it is entered in the field "Models" of the provider.
		 *
		 * <p>
		 * Enter the ID without the name of the provider in front. The data applies to the model of
		 * this ID at every provider that offers it.
		 * </p>
		 */
		@Override
		@Label("Model")
		@ConfiguredModel
		String getName();

		/**
		 * How many tokens the model takes in one request: the instructions, the tool descriptions
		 * and the conversation together.
		 *
		 * <p>
		 * A run uses this limit to decide when it shortens the conversation. Enter the value that
		 * the documentation of the model or of your model server names. The agent service can set
		 * another value for a single agent.
		 * </p>
		 *
		 * @see #CONTEXT_WINDOW
		 */
		@Name(CONTEXT_WINDOW)
		@Label("Context window (tokens)")
		@IntDefault(DEFAULT_CONTEXT_WINDOW)
		int getContextWindow();

		/**
		 * How many tokens the model returns in one answer at most.
		 *
		 * <p>
		 * An answer that would be longer is cut off at this limit. Enter the value that the
		 * documentation of the model or of your model server names. The agent service can set
		 * another value for a single agent.
		 * </p>
		 *
		 * @see #MAX_OUTPUT
		 */
		@Name(MAX_OUTPUT)
		@Label("Maximum output (tokens)")
		@IntDefault(DEFAULT_MAX_OUTPUT)
		int getMaxOutput();

		/**
		 * Whether the model can think before it answers (reasoning).
		 *
		 * <p>
		 * Switched off, a run does not ask the model for a reasoning effort: the reasoning effort
		 * set for an agent is not used for this model. Switch it on for a model that supports
		 * reasoning, if you want to set the reasoning effort of its agents.
		 * </p>
		 *
		 * @see #REASONING
		 */
		@Name(REASONING)
		@Label("Supports reasoning")
		@BooleanDefault(false)
		boolean getReasoning();

		/**
		 * Whether the model can call tools.
		 *
		 * <p>
		 * Switched off, an agent that has tools cannot run on this model: the configuration form
		 * reports the model at the agent, and a run of such an agent fails. Switch it off for a
		 * model that only writes text.
		 * </p>
		 *
		 * @see #TOOL_CALL
		 */
		@Name(TOOL_CALL)
		@Label("Supports tool calls")
		@BooleanDefault(true)
		boolean getToolCall();

		/**
		 * Whether the model takes the sampling options temperature and top-p.
		 *
		 * <p>
		 * Switched off, a run leaves both options out of its requests to this model, and the form
		 * of an agent does not offer them. Switch it off for a model that rejects a request with
		 * these options.
		 * </p>
		 *
		 * @see #TEMPERATURE
		 */
		@Name(TEMPERATURE)
		@Label("Supports temperature")
		@BooleanDefault(true)
		boolean getTemperature();

		/**
		 * Whether the model takes attachments: images and PDF documents.
		 *
		 * <p>
		 * "True" and "False" decide it for images and for PDF, whatever the catalog says about the
		 * model. With "False", a tool does not show the model an image or a PDF, and the chat sends it
		 * no message with files. "Default" makes no statement: the catalog decides. For a model the
		 * catalog does not know, nothing is known then: files are passed to the model, and its
		 * provider answers whether it takes them.
		 * </p>
		 *
		 * @see #ATTACHMENT
		 */
		@Name(ATTACHMENT)
		@Label("Supports attachments (images, PDF)")
		Decision getAttachment();

	}

	/**
	 * Converts an {@link OverrideConfig} into a {@link ModelInfo} record.
	 *
	 * <p>
	 * The limits and the three capabilities the override always names replace those of the catalog.
	 * What an override cannot name stays as the catalog says it: whether the model takes structured
	 * output, the field of its interleaved reasoning, its family, its dates and its status.
	 * </p>
	 *
	 * <p>
	 * <b>Attachments.</b> An override that {@link OverrideConfig#getAttachment() makes no statement}
	 * keeps what the catalog says, together with the modalities of the catalog: otherwise a changed
	 * limit would stop a model from reading images. Without a catalog entry nothing is known then
	 * ({@code null}), which is not "no". An override that makes a statement decides for every kind
	 * of file, so the result has no modalities: they could say otherwise for a single kind.
	 * </p>
	 *
	 * @param config
	 *        The override.
	 * @param catalog
	 *        What the catalog says about the same model, or {@code null} when it does not list it.
	 *        Its prices are kept by an override that names no price.
	 */
	public static ModelInfo overrideToModelInfo(OverrideConfig config, ModelInfo catalog) {
		ModelInfo.ModelCost cost = priceOf(config);
		if (cost == null && catalog != null) {
			cost = catalog.cost();
		}
		ModelInfo.ModelCapabilities listed = catalog == null ? null : catalog.capabilities();
		Decision ownAttachment = config.getAttachment();
		Boolean attachment = switch (ownAttachment) {
			case TRUE -> Boolean.TRUE;
			case FALSE -> Boolean.FALSE;
			case DEFAULT -> listed == null ? null : listed.attachment();
		};
		return new ModelInfo(
			config.getName(),
			catalog == null ? null : catalog.family(),
			new ModelInfo.ModelLimits(config.getContextWindow(), config.getMaxOutput(), 0),
			new ModelInfo.ModelCapabilities(
				config.getReasoning(), config.getToolCall(), config.getTemperature(),
				attachment,
				listed != null && listed.structuredOutput(),
				listed == null || ownAttachment.isDecided() ? null : listed.modalities(),
				listed == null ? null : listed.interleaved()),
			cost,
			catalog == null ? null : catalog.dates(),
			catalog != null && catalog.openWeights(),
			catalog == null ? null : catalog.status());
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
