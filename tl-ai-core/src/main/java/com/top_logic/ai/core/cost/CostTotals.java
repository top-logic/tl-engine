/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.cost;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Collection;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.top_logic.ai.core.execution.UsageSum;
import com.top_logic.ai.core.execution.model.AgentExecution;

/**
 * What a number of runs, or the usage of a number of hours, cost together, one sum for each
 * currency.
 *
 * <p>
 * A cost counts as it is {@link CostConversion#shown(Money, Date) shown}: in the system currency, or
 * in US dollars while there is no rate for its day. Amounts in different currencies are never added.
 * What recorded no cost is not counted.
 * </p>
 */
public final class CostTotals {

	/** How an amount is written; four decimals, because a single short run often costs less than a cent. */
	private static final String AMOUNT_PATTERN = "#,##0.00##";

	private static final String SEPARATOR = " + ";

	private final SortedMap<String, Double> _amounts = new TreeMap<>();

	private CostTotals() {
		// See the factory method.
	}

	/**
	 * The total cost of the given runs.
	 */
	public static CostTotals of(Collection<? extends AgentExecution> runs) {
		CostTotals result = new CostTotals();
		CostConversion.Rates rates = CostConversion.usdRates();
		for (AgentExecution run : runs) {
			if (run.getCost() != null) {
				result.add(run.getCost().doubleValue(), run.getStartedAt(), rates);
			}
		}
		return result;
	}

	/**
	 * The total cost of the given usage.
	 *
	 * <p>
	 * The ledger does not distinguish usage without a price from usage that was free of charge:
	 * neither counts as a recorded cost.
	 * </p>
	 *
	 * @param rates
	 *        See {@link CostConversion#usdRates()}.
	 */
	public static CostTotals ofUsage(Collection<UsageSum> usage, CostConversion.Rates rates) {
		CostTotals result = new CostTotals();
		for (UsageSum sum : usage) {
			if (sum.usd() > 0) {
				result.add(sum.usd(), sum.startOfHour(), rates);
			}
		}
		return result;
	}

	private void add(double usd, Date day, CostConversion.Rates rates) {
		Money shown = CostConversion.shown(new Money(usd, Money.USD), day, rates);
		_amounts.merge(shown.currency(), Double.valueOf(shown.amount()), Double::sum);
	}

	/**
	 * Whether no cost was recorded.
	 */
	public boolean isEmpty() {
		return _amounts.isEmpty();
	}

	/**
	 * The ISO 4217 codes of the currencies there is an amount in, in alphabetical order.
	 */
	public Set<String> currencies() {
		return _amounts.keySet();
	}

	/**
	 * The amount in the given currency, 0 if there is none.
	 */
	public double amount(String currency) {
		return _amounts.getOrDefault(currency, Double.valueOf(0)).doubleValue();
	}

	/**
	 * The plain sum of the numbers in all currencies, for ranking totals only: it is an amount of
	 * money only if there is a single currency.
	 */
	public double rank() {
		return _amounts.values().stream().mapToDouble(Double::doubleValue).sum();
	}

	/**
	 * The amounts as a person of the given locale reads them, one after the other; <code>null</code>
	 * if {@link #isEmpty() empty}.
	 */
	public String format(Locale locale) {
		if (isEmpty()) {
			return null;
		}
		DecimalFormat format = new DecimalFormat(AMOUNT_PATTERN, DecimalFormatSymbols.getInstance(locale));
		return _amounts.entrySet().stream()
			.map(entry -> format.format(entry.getValue()) + " " + entry.getKey())
			.collect(Collectors.joining(SEPARATOR));
	}
}
