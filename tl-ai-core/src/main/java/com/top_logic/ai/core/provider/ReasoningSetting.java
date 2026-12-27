/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.catalog.ModelInfo.TokenBudget;

/**
 * What a {@link ReasoningEffort wish} for the reasoning of a model means for a certain model.
 *
 * <p>
 * Travels in the request as the {@link ProviderRequest#modelOptions() model option}
 * {@link ProviderRequest#REASONING}. Each request builder translates it to the protocol it writes. A
 * request without this option leaves the reasoning to the model.
 * </p>
 */
public sealed interface ReasoningSetting {

	/**
	 * The efforts {@link #selectable(ReasoningOptions) offered} for a model that takes a token budget
	 * instead of levels.
	 */
	List<ReasoningEffort> BUDGET_EFFORTS =
		List.of(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.MAX);

	/**
	 * The effort that was asked for. A switch to another model resolves it again.
	 */
	ReasoningEffort wish();

	/**
	 * This setting for a request that cannot express {@link Off}: what applies {@link Off#otherwise()
	 * otherwise}, which is logged. Every other setting stays as it is.
	 *
	 * @param model
	 *        The model the request is for.
	 * @param reason
	 *        Why the request cannot express the switch, for the log.
	 */
	default ReasoningSetting withoutSwitch(String model, String reason) {
		if (this instanceof Off off) {
			ReasoningLog.notSwitchedOff(model, off, reason);
			return off.otherwise();
		}
		return this;
	}

	/**
	 * Whether the model is asked not to reason at all. The answer for {@link Off} holds for a request
	 * that expresses the switch.
	 */
	default boolean isOff() {
		return false;
	}

	/**
	 * The model is given one of its effort levels.
	 *
	 * @param wish
	 *        See {@link ReasoningSetting#wish()}.
	 * @param effort
	 *        The effort the level stands for.
	 * @param name
	 *        The level as the provider spells it.
	 */
	record Level(ReasoningEffort wish, ReasoningEffort effort, String name) implements ReasoningSetting {
		@Override
		public boolean isOff() {
			return effort == ReasoningEffort.NONE;
		}
	}

	/**
	 * The reasoning is switched off with the switch the model has for it.
	 *
	 * @param otherwise
	 *        What applies to a request that cannot express the switch: the least level, else the least
	 *        budget, else {@link Unset}. See {@link ReasoningSetting#withoutSwitch(String, String)}.
	 */
	record Off(ReasoningSetting otherwise) implements ReasoningSetting {
		@Override
		public ReasoningEffort wish() {
			return ReasoningEffort.NONE;
		}

		@Override
		public boolean isOff() {
			return true;
		}
	}

	/**
	 * The model is given a token budget for its reasoning.
	 *
	 * @param wish
	 *        See {@link ReasoningSetting#wish()}.
	 * @param min
	 *        The least budget the model accepts.
	 * @param max
	 *        The greatest budget the model accepts, <code>null</code> if not known.
	 */
	record Budget(ReasoningEffort wish, int min, Integer max) implements ReasoningSetting {

		/**
		 * The budget of a request: the {@link ReasoningEffort#outputShare() share} of the output limit
		 * that belongs to the wish, not less than {@link #min()}, not more than {@link #max()}, and
		 * below the output limit, so that some of it is left for the answer.
		 *
		 * @param outputLimit
		 *        The output limit of the request, greater than {@link #min()}.
		 */
		public int tokens(int outputLimit) {
			int budget = Math.max(min, (int) (outputLimit * wish.outputShare()));
			if (max != null) {
				budget = Math.min(budget, max.intValue());
			}
			return Math.min(budget, outputLimit - 1);
		}
	}

	/**
	 * The model offers nothing to express the wish with, so that the request does not mention the
	 * reasoning.
	 *
	 * @param wish
	 *        See {@link ReasoningSetting#wish()}.
	 */
	record Unset(ReasoningEffort wish) implements ReasoningSetting {
		// Only the wish.
	}

	/**
	 * The setting in the given {@link ProviderRequest#modelOptions() model options}.
	 *
	 * @return The value of {@link ProviderRequest#REASONING}, <code>null</code> if nothing is wished.
	 */
	static ReasoningSetting of(Map<String, Object> modelOptions) {
		return (ReasoningSetting) modelOptions.get(ProviderRequest.REASONING);
	}

	/**
	 * {@link #resolve(ReasoningEffort, ReasoningOptions) Resolves} a wish for the given model, and logs
	 * when the model does not get exactly what is wished.
	 *
	 * @param wish
	 *        The wish, must not be <code>null</code>.
	 * @param model
	 *        The name of the model for the log.
	 * @param info
	 *        The metadata of the model at the provider serving it, <code>null</code> if not known.
	 */
	static ReasoningSetting forModel(ReasoningEffort wish, String model, ModelInfo info) {
		ReasoningSetting result = resolve(wish, optionsOf(info));
		ReasoningLog.resolved(model, result);
		return result;
	}

	/**
	 * What a wish means for a model with the given options.
	 *
	 * <ul>
	 * <li>{@link ReasoningEffort#NONE} is as little reasoning as possible: the level of that name, else
	 * the switch, else the least level, else the least budget. A request that cannot express the switch
	 * goes on with the least level.</li>
	 * <li>Every other wish is the nearest level that does not switch the reasoning off - of two equally
	 * near ones the lower -, else a budget. A model that has only a switch is left to itself.</li>
	 * </ul>
	 *
	 * <p>
	 * A level that is not on the {@link ReasoningEffort scale} is not considered.
	 * </p>
	 *
	 * @param wish
	 *        The wish, must not be <code>null</code>.
	 * @param options
	 *        What the model offers, <code>null</code> if not known.
	 */
	static ReasoningSetting resolve(ReasoningEffort wish, ReasoningOptions options) {
		Objects.requireNonNull(wish, "Wish must not be null.");
		if (options == null) {
			return new Unset(wish);
		}
		List<Level> levels = options.levels().stream()
			.filter(name -> ReasoningEffort.lookup(name) != null)
			.map(name -> new Level(wish, ReasoningEffort.lookup(name), name))
			.toList();
		if (wish == ReasoningEffort.NONE) {
			for (Level level : levels) {
				if (level.isOff()) {
					return level;
				}
			}
			if (options.toggle()) {
				return new Off(reasoning(wish, levels, options.budget()));
			}
		}
		return reasoning(wish, levels, options.budget());
	}

	/**
	 * The efforts worth offering for a model, in increasing order.
	 *
	 * <p>
	 * These are the levels of the model that are on the {@link ReasoningEffort scale}. A model without
	 * such a level, but with a token budget, offers {@link #BUDGET_EFFORTS}.
	 * {@link ReasoningEffort#NONE} is offered as well if the reasoning can be switched off.
	 * {@link #resolve(ReasoningEffort, ReasoningOptions) Resolving} one of them results in exactly that
	 * effort.
	 * </p>
	 *
	 * @param options
	 *        What the model offers, as far as a request can
	 *        {@link LLMProviderConfig#expressibleReasoning(String, ReasoningOptions) express} it;
	 *        <code>null</code> if not known.
	 * @return Empty if there is nothing to choose.
	 * @see LLMProviderService#getSelectableEfforts(String)
	 */
	static List<ReasoningEffort> selectable(ReasoningOptions options) {
		if (options == null) {
			return List.of();
		}
		Set<ReasoningEffort> result = EnumSet.noneOf(ReasoningEffort.class);
		for (String name : options.levels()) {
			ReasoningEffort effort = ReasoningEffort.lookup(name);
			if (effort != null) {
				result.add(effort);
			}
		}
		boolean reasoningLevels = result.stream().anyMatch(effort -> effort != ReasoningEffort.NONE);
		if (!reasoningLevels && options.budget() != null) {
			result.addAll(BUDGET_EFFORTS);
		}
		if (options.toggle()) {
			result.add(ReasoningEffort.NONE);
		}
		return List.copyOf(result);
	}

	/**
	 * The reasoning options of the given model, <code>null</code> if it does not reason or they are not
	 * known.
	 */
	static ReasoningOptions optionsOf(ModelInfo info) {
		boolean reasoning = info != null && info.capabilities() != null && info.capabilities().reasoning();
		return reasoning ? info.capabilities().reasoningOptions() : null;
	}

	/**
	 * The setting for a model that reasons: the level nearest to the wish, else a budget, else
	 * {@link Unset}.
	 */
	private static ReasoningSetting reasoning(ReasoningEffort wish, List<Level> levels, TokenBudget budget) {
		Level nearest = null;
		for (Level level : levels) {
			if (!level.isOff() && (nearest == null || isNearer(level, nearest))) {
				nearest = level;
			}
		}
		if (nearest != null) {
			return nearest;
		}
		if (budget != null) {
			Integer min = budget.min();
			// A negative value has a special meaning at some providers, it is no number of tokens.
			return new Budget(wish, min == null ? 0 : Math.max(0, min.intValue()), budget.max());
		}
		return new Unset(wish);
	}

	private static boolean isNearer(Level level, Level other) {
		int distance = distance(level);
		int otherDistance = distance(other);
		return distance < otherDistance
			|| (distance == otherDistance && level.effort().compareTo(other.effort()) < 0);
	}

	private static int distance(Level level) {
		return Math.abs(level.effort().ordinal() - level.wish().ordinal());
	}
}
