/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.execution.UsageSum;
import com.top_logic.model.TLClassifier;

/**
 * What the accounts consumed in a period, summed for each month and all that the
 * {@link UsageLedger} tells usage apart by, as dictionaries a table reads by the keys declared here.
 */
class UsageRows {

	/** The month as <code>yyyy-MM</code>, which sorts by time in every language. */
	static final String MONTH = "month";

	/** The name of the account. */
	static final String ACCOUNT = "account";

	/** The name of the agent. */
	static final String AGENT = "agent";

	/** The id of the provider. */
	static final String PROVIDER = "provider";

	/** The name of the model. */
	static final String MODEL = "model";

	/** What the requests were made for, a classifier of <code>tl.ai.execution:UsagePurpose</code>. */
	static final String PURPOSE = "purpose";

	/** The input tokens. */
	static final String INPUT_TOKENS = "inputTokens";

	/** The output tokens, the {@link #THINKING_TOKENS} included. */
	static final String OUTPUT_TOKENS = "outputTokens";

	/** The tokens the models thought with. */
	static final String THINKING_TOKENS = "thinkingTokens";

	/** The tokens read from the cache. */
	static final String CACHE_READ_TOKENS = "cacheReadTokens";

	/** The tokens written to the cache. */
	static final String CACHE_WRITE_TOKENS = "cacheWriteTokens";

	/** All tokens that count against a budget: input, output and the cache traffic. */
	static final String TOKENS = "tokens";

	/** The cost in the {@link #CURRENCY}; <code>null</code> if none was recorded. */
	static final String COST = "cost";

	/** The ISO 4217 code of the currency of the {@link #COST}. */
	static final String CURRENCY = "currency";

	private UsageRows() {
		// Static utility.
	}

	/**
	 * What the usage of one row has in common.
	 *
	 * <p>
	 * The hours without an exchange rate are a row of their own, because their cost is in another
	 * currency.
	 * </p>
	 */
	private record Key(YearMonth month, String account, String agent, String provider, String model,
			TLClassifier purpose, String currency) {
		// Pure data.
	}

	/** The sums of a row. */
	private static final class Sums {

		private long _input;

		private long _output;

		private long _thinking;

		private long _cacheRead;

		private long _cacheWrite;

		private long _tokens;

		private double _cost;

		void add(UsageSum usage, double cost) {
			_input += usage.inputTokens();
			_output += usage.outputTokens();
			_thinking += usage.thinkingTokens();
			_cacheRead += usage.cacheReadTokens();
			_cacheWrite += usage.cacheWriteTokens();
			_tokens += usage.tokens();
			_cost += cost;
		}
	}

	/**
	 * The rows of the given usage, which is told apart by all characteristics.
	 *
	 * @param usesSecurity
	 *        Whether an account is named only if the current user may discover it.
	 */
	static List<Map<String, Object>> of(ActivityPeriod period, List<UsageSum> usage, boolean usesSecurity) {
		CostConversion.Rates rates = CostConversion.usdRates();
		Map<Key, Sums> rows = new LinkedHashMap<>();
		for (UsageSum sum : usage) {
			Money cost = CostConversion.shown(new Money(sum.usd(), Money.USD), sum.startOfHour(), rates);
			Key key = new Key(YearMonth.from(period.dayOf(sum.startOfHour())),
				AgentActivity.accountLabel(sum, usesSecurity), sum.agent(), sum.provider(), sum.model(),
				sum.purpose(), cost.currency());
			rows.computeIfAbsent(key, unused -> new Sums()).add(sum, cost.amount());
		}
		return rows.entrySet().stream().map(row -> row(row.getKey(), row.getValue())).toList();
	}

	private static Map<String, Object> row(Key key, Sums sums) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(MONTH, key.month().toString());
		result.put(ACCOUNT, key.account());
		result.put(AGENT, key.agent());
		result.put(PROVIDER, key.provider());
		result.put(MODEL, key.model());
		result.put(PURPOSE, key.purpose());
		result.put(INPUT_TOKENS, Long.valueOf(sums._input));
		result.put(OUTPUT_TOKENS, Long.valueOf(sums._output));
		result.put(THINKING_TOKENS, Long.valueOf(sums._thinking));
		result.put(CACHE_READ_TOKENS, Long.valueOf(sums._cacheRead));
		result.put(CACHE_WRITE_TOKENS, Long.valueOf(sums._cacheWrite));
		result.put(TOKENS, Long.valueOf(sums._tokens));
		result.put(COST, sums._cost > 0 ? Double.valueOf(sums._cost) : null);
		result.put(CURRENCY, sums._cost > 0 ? key.currency() : null);
		return result;
	}

}
