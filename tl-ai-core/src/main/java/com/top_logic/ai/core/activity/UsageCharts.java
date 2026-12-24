/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToLongFunction;

import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.CostTotals;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.execution.UsageSum;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.model.TLStructuredTypePart;

/**
 * The charts of the agent activity monitor that show what the accounts consumed in a period, as the
 * {@link UsageLedger} recorded it.
 */
class UsageCharts extends ActivityCharts<UsageSum> {

	private final boolean _usesSecurity;

	private final CostConversion.Rates _rates = CostConversion.usdRates();

	/**
	 * Creates {@link UsageCharts}.
	 *
	 * @param usage
	 *        The usage of the hours of the period, told apart by what the chart shows.
	 * @param usesSecurity
	 *        Whether an account is named only if the current user may discover it.
	 *
	 * @see ActivityCharts#ActivityCharts
	 */
	UsageCharts(ActivityPeriod period, List<UsageSum> usage, boolean colors, boolean usesSecurity) {
		super(period, usage, UsageSum::startOfHour, I18NConstants.CHART_NO_USAGE, colors);
		_usesSecurity = usesSecurity;
	}

	/**
	 * The tokens over time, stacked by the kinds that are billed separately.
	 *
	 * @implNote The thinking tokens are part of the output tokens. Stacked on all of them, they would
	 *           count twice.
	 */
	Map<String, Object> tokensPerDay() {
		return countsOverTime(List.of(
			byCount(TlAiExecutionFactory.getInputTokensUsageRecordAttr(), UsageSum::inputTokens, BLUE),
			TimeSeries.sum(text(I18NConstants.CHART_OUTPUT_WITHOUT_THINKING),
				usage -> usage.outputTokens() - usage.thinkingTokens(), YELLOW, null),
			byCount(TlAiExecutionFactory.getThinkingTokensUsageRecordAttr(), UsageSum::thinkingTokens, GREEN),
			byCount(TlAiExecutionFactory.getCacheReadTokensUsageRecordAttr(), UsageSum::cacheReadTokens, PINK),
			byCount(TlAiExecutionFactory.getCacheWriteTokensUsageRecordAttr(), UsageSum::cacheWriteTokens, PURPLE)));
	}

	/** The billable tokens of the models using the most. */
	Map<String, Object> tokensByModel() {
		return ranking(UsageSum::model, UsageSum::billableTokens, I18NConstants.CHART_BILLABLE_TOKENS);
	}

	/** The billable tokens of the agents using the most. */
	Map<String, Object> tokensByAgent() {
		return ranking(UsageSum::agent, UsageSum::billableTokens, I18NConstants.CHART_BILLABLE_TOKENS);
	}

	/** The cost over time, one series for each currency. */
	Map<String, Object> costPerDay() {
		CostTotals total = costOf(items());
		List<TimeSeries<UsageSum>> series = new ArrayList<>();
		for (String currency : total.currencies()) {
			series.add(new TimeSeries<>(currency, usage -> Double.valueOf(costOf(usage).amount(currency)),
				color(currency), null));
		}
		return overTime(series, total.isEmpty(), I18NConstants.CHART_NO_COSTS, amounts());
	}

	/** The cost of the models that cost most, one series for each currency. */
	Map<String, Object> costByModel() {
		return costRanking(UsageSum::model);
	}

	/** The cost of the agents that cost most, one series for each currency. */
	Map<String, Object> costByAgent() {
		return costRanking(UsageSum::agent);
	}

	/** The cost of the accounts that cost most, one series for each currency. */
	Map<String, Object> costByAccount() {
		return costRanking(usage -> AgentActivity.accountLabel(usage, _usesSecurity));
	}

	private Map<String, Object> costRanking(Function<UsageSum, String> group) {
		Map<String, CostTotals> costs = new HashMap<>();
		groups(items(), group).forEach((name, usage) -> {
			CostTotals cost = costOf(usage);
			if (!cost.isEmpty()) {
				costs.put(name, cost);
			}
		});
		List<String> names = ranked(costs, CostTotals::rank);

		List<Object> datasets = new ArrayList<>();
		for (String currency : costOf(items()).currencies()) {
			datasets.add(rankedDataset(currency,
				names.stream().map(name -> Double.valueOf(costs.get(name).amount(currency))).toList(),
				color(currency)));
		}
		// The currency is the legend: with one currency, it names the unit of the axis.
		return ranking(names, datasets, !costs.isEmpty(), costs.isEmpty(), I18NConstants.CHART_NO_COSTS, amounts());
	}

	private CostTotals costOf(List<UsageSum> usage) {
		return CostTotals.ofUsage(usage, _rates);
	}

	private static String color(String currency) {
		return Money.USD.equals(currency) ? VIOLET : BLUE;
	}

	private static TimeSeries<UsageSum> byCount(TLStructuredTypePart attribute, ToLongFunction<UsageSum> count,
			String color) {
		return TimeSeries.sum(AgentActivity.label(attribute), count, color, null);
	}

}
