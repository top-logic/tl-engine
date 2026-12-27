/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.Comparator;
import java.util.List;

/**
 * Immutable metadata about a model, resolved from the models.dev catalog.
 *
 * @param id           model identifier (e.g. "claude-sonnet-4-20250514")
 * @param family       model family for grouping (nullable, e.g. "claude-sonnet")
 * @param limits       context window and output limits
 * @param capabilities what the model supports
 * @param cost         pricing information (nullable — informational)
 * @param dates        knowledge cutoff, release, and last-updated dates (nullable)
 * @param openWeights  whether the model weights are publicly available
 * @param status       lifecycle status as reported by the provider catalog ({@code null} = GA /
 *                     production-ready, {@code "alpha"} = early preview, {@code "beta"} =
 *                     feature-complete preview, {@code "deprecated"} = end-of-life announced)
 */
public record ModelInfo(
		String id,
		String family,
		ModelLimits limits,
		ModelCapabilities capabilities,
		ModelCost cost,
		ModelDates dates,
		boolean openWeights,
		String status) {

	/**
	 * This metadata for the model of the given ID.
	 */
	public ModelInfo withId(String newId) {
		return new ModelInfo(newId, family, limits, capabilities, cost, dates, openWeights, status);
	}

	/**
	 * Token limits for a model.
	 *
	 * @param contextWindow maximum input context in tokens
	 * @param maxOutput     maximum output tokens per response,
	 *                      {@link com.top_logic.ai.core.provider.OutputLimit#NONE} if not known
	 * @param maxInput      explicit input token limit (0 if unspecified)
	 */
	public record ModelLimits(int contextWindow, int maxOutput, int maxInput) {}

	/**
	 * Capability flags for a model.
	 *
	 * @param reasoning        supports extended thinking / chain-of-thought
	 * @param toolCall         supports tool/function calling
	 * @param temperature      supports temperature sampling parameter
	 * @param attachment       supports file attachments
	 * @param structuredOutput supports structured (JSON) output
	 * @param modalities       supported input/output modalities (nullable — informational)
	 * @param interleaved      interleaved reasoning support (nullable — absent means unsupported)
	 * @param reasoningOptions how the reasoning of the model can be controlled (nullable — absent
	 *                         means not known); {@link ReasoningOptions#NONE} for a model whose
	 *                         reasoning is known not to be controllable
	 */
	public record ModelCapabilities(
			boolean reasoning,
			boolean toolCall,
			boolean temperature,
			boolean attachment,
			boolean structuredOutput,
			ModelModalities modalities,
			InterleavedConfig interleaved,
			ReasoningOptions reasoningOptions) {}

	/**
	 * What a provider offers for controlling how much a model reasons.
	 *
	 * <p>
	 * A model may offer several of the controls, e.g. a {@link #toggle() switch} and {@link #levels()
	 * levels}. The same model may offer different ones at different providers.
	 * </p>
	 *
	 * @param levels the effort levels the model accepts, exactly as the catalog writes them and in its
	 *               order (e.g. "none", "low", "high"); empty if the model takes no level. May contain
	 *               values this application does not know.
	 * @param toggle whether the reasoning can be switched on and off
	 * @param budget the token budget the model accepts for its reasoning ({@code null} if it takes
	 *               none)
	 */
	public record ReasoningOptions(List<String> levels, boolean toggle, TokenBudget budget) {

		/**
		 * The options of a model whose reasoning cannot be controlled.
		 */
		public static final ReasoningOptions NONE = new ReasoningOptions(List.of(), false, null);

		/**
		 * Creates {@link ReasoningOptions}, keeping each level once.
		 */
		public ReasoningOptions {
			levels = levels.stream().distinct().toList();
		}

		/**
		 * Whether the reasoning of the model cannot be controlled in any way.
		 */
		public boolean isEmpty() {
			return levels.isEmpty() && !toggle && budget == null;
		}

		/**
		 * These options without the {@link #toggle() switch}.
		 */
		public ReasoningOptions withoutToggle() {
			return new ReasoningOptions(levels, false, budget);
		}

		/**
		 * These options without the token {@link #budget() budget}.
		 */
		public ReasoningOptions withoutBudget() {
			return new ReasoningOptions(levels, toggle, null);
		}
	}

	/**
	 * The range of token budgets a model accepts for its reasoning.
	 *
	 * @param min the least budget as stated by the catalog ({@code null} if not stated). A provider
	 *            may give a value a special meaning, e.g. {@code -1}.
	 * @param max the greatest budget ({@code null} if not stated)
	 */
	public record TokenBudget(Integer min, Integer max) {}

	/**
	 * Interleaved reasoning configuration.
	 *
	 * <p>
	 * When a model supports interleaved reasoning, it can return reasoning tokens alongside
	 * regular output. Some models require the reasoning to be passed back via a specific field
	 * name (e.g. {@code "reasoning_content"} or {@code "reasoning_details"}).
	 * </p>
	 *
	 * @param field the provider-specific field name for reasoning content (nullable — when
	 *              {@code null}, the model supports interleaving without a special field)
	 */
	public record InterleavedConfig(String field) {}

	/**
	 * Input/output modality support.
	 *
	 * @param input  supported input types (e.g. "text", "image", "pdf")
	 * @param output supported output types (e.g. "text")
	 */
	public record ModelModalities(List<String> input, List<String> output) {
		/** */
		public ModelModalities {
			input = List.copyOf(input);
			output = List.copyOf(output);
		}
	}

	/**
	 * Per-million-token pricing (informational).
	 *
	 * @param input      cost per million input tokens
	 * @param output     cost per million output tokens
	 * @param cacheRead  cost per million cached-read tokens (nullable)
	 * @param cacheWrite cost per million cached-write tokens (nullable)
	 * @param reasoning  cost per million reasoning tokens (nullable)
	 * @param inputAudio  cost per million audio input tokens (nullable)
	 * @param outputAudio cost per million audio output tokens (nullable)
	 * @param tiers       the price lists for long prompts, sorted by their
	 *                    {@link TieredCost#threshold() thresholds}; empty when the prices do not
	 *                    depend on the prompt size. {@code null} counts as empty.
	 */
	public record ModelCost(
			double input,
			double output,
			Double cacheRead,
			Double cacheWrite,
			Double reasoning,
			Double inputAudio,
			Double outputAudio,
			List<TieredCost> tiers) {

		/**
		 * Creates a {@link ModelCost}, sorting the tiers by their thresholds.
		 */
		public ModelCost {
			tiers = tiers == null ? List.of()
				: tiers.stream().sorted(Comparator.comparingInt(TieredCost::threshold)).toList();
		}

		/**
		 * The price list a request with the given prompt size is charged at.
		 *
		 * @param promptTokens
		 *        The number of tokens of the request's prompt.
		 * @return The tier with the highest {@link TieredCost#threshold()} the prompt exceeds, or
		 *         {@code null} when it exceeds none, so the base prices apply.
		 */
		public TieredCost tierFor(int promptTokens) {
			TieredCost result = null;
			for (TieredCost tier : tiers) {
				if (promptTokens <= tier.threshold()) {
					break;
				}
				result = tier;
			}
			return result;
		}
	}

	/**
	 * Pricing that applies to a whole request when its prompt exceeds a threshold.
	 *
	 * @param threshold  the number of prompt tokens a request must exceed for these prices to apply
	 * @param input      cost per million input tokens
	 * @param output     cost per million output tokens
	 * @param cacheRead  cost per million cached-read tokens (nullable)
	 * @param cacheWrite cost per million cached-write tokens (nullable)
	 */
	public record TieredCost(int threshold, double input, double output, Double cacheRead, Double cacheWrite) {}

	/**
	 * Temporal metadata about a model.
	 *
	 * @param knowledgeCutoff training data cutoff date (nullable, e.g. "2026-01-31")
	 * @param releaseDate     model release date (nullable)
	 * @param lastUpdated     last update date (nullable)
	 */
	public record ModelDates(String knowledgeCutoff, String releaseDate, String lastUpdated) {}
}
