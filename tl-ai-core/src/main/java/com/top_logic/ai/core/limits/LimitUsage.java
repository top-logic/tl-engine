/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.Locale;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.DoubleAdder;

import com.top_logic.ai.core.agent.environment.RunEnvironment;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.UsageLedger.AccountSpend;
import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.ai.core.limits.BudgetAllowance.MoneyBudget;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;

/**
 * The ceilings of one {@link UsageLimit} against what was spent of them: before a run, and by the run
 * and everything it delegated.
 *
 * <p>
 * The one place that computes what is left, for the budgets of an account and for every configured
 * limit.
 * </p>
 *
 * @see BudgetAllowance
 */
public final class LimitUsage {

	/** What {@link #tokenHeadroom()} answers when no ceiling on tokens is checked. */
	static final long NO_TOKEN_CEILING = -1;

	private final UsageLimit _limit;

	private final UsageRequest _request;

	private final UsageSelection _selection;

	private final long _tokensBefore;

	private final long _tokenHeadroom;

	private final MoneyBudget _money;

	private final AtomicLong _tokens = new AtomicLong();

	private final DoubleAdder _cost = new DoubleAdder();

	/** Ceilings without a limit behind them, whose spend begins with the run. */
	LimitUsage(long tokenHeadroom, MoneyBudget money) {
		this(null, null, null, 0, tokenHeadroom, money);
	}

	private LimitUsage(UsageLimit limit, UsageRequest request, UsageSelection selection, long tokensBefore,
			long tokenHeadroom, MoneyBudget money) {
		_limit = limit;
		_request = request;
		_selection = selection;
		_tokensBefore = tokensBefore;
		_tokenHeadroom = tokenHeadroom;
		_money = money;
	}

	/**
	 * The given limit against what is recorded.
	 *
	 * <p>
	 * A ceiling on money is stated in the system currency and the usage is recorded in US dollars, so
	 * it is checked only while a rate of today converts the run that starts, and the rates of their
	 * days converted everything spent in the window. Without them nobody is refused for a sum nobody
	 * could convert: the ceiling is not checked, and {@link CostConversion#warnNoRate(String)} tells
	 * the log. The ceiling on tokens is checked either way.
	 * </p>
	 *
	 * @param limit
	 *        The limit.
	 * @param request
	 *        The request it was first asked about.
	 * @param selection
	 *        The {@link UsageLimit#selection(UsageRequest) selection} for that request.
	 * @param spent
	 *        What is recorded of the selected usage in the window of the limit.
	 */
	static LimitUsage of(UsageLimit limit, UsageRequest request, UsageSelection selection, AccountSpend spent) {
		long tokens = limit.tokens();
		return new LimitUsage(limit, request, selection, spent.tokens(),
			tokens > 0 ? Math.max(0, tokens - spent.tokens()) : NO_TOKEN_CEILING,
			limit.money() > 0 ? moneyBudget(limit, request, spent) : null);
	}

	private static MoneyBudget moneyBudget(UsageLimit limit, UsageRequest request, AccountSpend spent) {
		OptionalDouble rate = CostConversion.usdRate(null);
		if (rate.isEmpty() || !spent.complete()) {
			CostConversion.warnNoRate("the money ceiling of " + limit + " is not checked (" + request + ")");
			return null;
		}
		return new MoneyBudget(limit.money(), spent.cost(), CostConversion.systemCurrency(), rate.getAsDouble());
	}

	/** The usage the ceilings bound; <code>null</code> when they stand for no configured limit. */
	public UsageSelection selection() {
		return _selection;
	}

	/** Whether a ceiling on tokens is checked. */
	public boolean isTokenLimited() {
		return _tokenHeadroom >= 0;
	}

	/** Whether a ceiling on money is checked. */
	public boolean isMoneyLimited() {
		return _money != null;
	}

	/** Whether anything is checked. */
	boolean isLimited() {
		return isTokenLimited() || isMoneyLimited();
	}

	/** How many tokens were left before the run, or a negative number without a ceiling on tokens. */
	long tokenHeadroom() {
		return _tokenHeadroom;
	}

	/** The ceiling on money and what was spent of it before the run, or <code>null</code> without one. */
	MoneyBudget moneyBudget() {
		return _money;
	}

	/** How many tokens the run spent; not counted without a ceiling on tokens. */
	long runTokens() {
		return _tokens.get();
	}

	/** What the run spent in the currency of the ceiling; not counted without a ceiling on money. */
	double runCost() {
		return _cost.sum();
	}

	/** The amount spent of the ceiling on money, including the run; {@code null} without one. */
	public Money spentMoney() {
		return _money == null ? null : new Money(_money.spentBefore() + runCost(), _money.currency());
	}

	/** The ceiling on money, or {@code null} without one. */
	public Money moneyCeiling() {
		return _money == null ? null : new Money(_money.budget(), _money.currency());
	}

	/** Adds one answered request, see {@link BudgetAllowance#record(TokenUsage, Money)}. */
	void record(TokenUsage usage, Money cost) {
		if (usage != null && isTokenLimited()) {
			_tokens.addAndGet(usage.totalTokens());
		}
		if (cost != null && isMoneyLimited()) {
			if (_money.currency().equals(cost.currency())) {
				_cost.add(cost.amount());
			} else if (Money.USD.equals(cost.currency())) {
				_cost.add(cost.amount() * _money.usdRate());
			}
		}
	}

	/** Whether nothing is left of one of the ceilings. */
	public boolean exhausted() {
		return tokensExhausted() || moneyExhausted();
	}

	/** Whether nothing is left of the ceiling on tokens. */
	public boolean tokensExhausted() {
		return isTokenLimited() && _tokens.get() >= _tokenHeadroom;
	}

	/** Whether nothing is left of the ceiling on money. */
	public boolean moneyExhausted() {
		return isMoneyLimited() && runCost() >= _money.headroom();
	}

	/** What the user is told whose run is refused, see {@link UsageLimit#refusal(LimitUsage)}. */
	public ResKey refusal() {
		return _limit.refusal(this);
	}

	/** What the user is told whose run stopped, see {@link UsageLimit#stopNotice(LimitUsage)}. */
	ResKey stopNotice() {
		return _limit.stopNotice(this);
	}

	/**
	 * What the user is told whose run stopped at one of the {@link BudgetConfig#getLimits() limits}, or
	 * <code>null</code> for the budget of the account, whose notice is
	 * {@link RunLimits#budgetStopNotice}.
	 */
	public ResKey limitNotice() {
		return _limit == null || _limit instanceof AccountBudget ? null : stopNotice();
	}

	/** The refusal of a run that has nothing left of this limit, already told to the log. */
	RunLimitExceededException refuse() {
		String message = "Permission to run denied: " + describe();
		Logger.info(message, RunLimits.class);
		return new RunLimitExceededException(refusal(), message, false);
	}

	/**
	 * The amount written in the language of the account the limit was asked for.
	 */
	String format(Money amount) {
		Locale locale = RunEnvironment.localeOf(_request.account());
		return CostConversion.format(amount, locale);
	}

	/** Which limit is spent, how much of it, and for whom it was asked, for the log. */
	public String describe() {
		StringBuilder result = new StringBuilder(_request == null ? "" : _request + ", ");
		result.append(_limit == null ? "a budget" : _limit.toString()).append(" is spent: ");
		if (tokensExhausted() || !moneyExhausted()) {
			result.append(_tokensBefore + _tokens.get()).append(" of ")
				.append(_limit == null ? _tokenHeadroom : _limit.tokens()).append(" tokens");
		} else {
			result.append(spentMoney().amount()).append(" of ").append(_money.budget()).append(' ')
				.append(_money.currency());
		}
		return result.append('.').toString();
	}

	@Override
	public String toString() {
		return "LimitUsage[tokens=" + (isTokenLimited() ? runTokens() + " of " + _tokenHeadroom : "unlimited")
			+ ", money=" + (isMoneyLimited() ? runCost() + " of " + _money.headroom() + " " + _money.currency()
				: "unlimited")
			+ "]";
	}

}
