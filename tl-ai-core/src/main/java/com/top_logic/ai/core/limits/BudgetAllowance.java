/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.UsageAttribution;
import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.ai.core.limits.RunLimits.SpendReading;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * What is left of the budgets and limits that apply to a run when it starts, and what the run has
 * spent of them since.
 *
 * <p>
 * One instance per <em>run tree</em>. A delegated sub-agent shares its parent's instance - see
 * {@code ToolContext.forDelegation} - because a delegate is part of the run that delegated it and
 * spends the same headroom. That is also what keeps a run from multiplying its budget by delegating.
 * </p>
 *
 * <p>
 * The loop records every answered request into it - its tokens and what they cost, also those of the
 * request that summarizes a conversation outgrowing its model - and asks between turns whether
 * something is {@link #spent(String, String, String) spent} that applies to the next request; a run
 * that spent it stops with {@link com.top_logic.ai.core.agent.StopReason#BUDGET_EXHAUSTED}, keeping
 * what it had answered so far.
 * </p>
 *
 * <p>
 * The budgets of the account count every request of the tree. A {@link UsageLimit} may apply to one
 * agent or model only. It is asked about each request with the agent and the model that make it, and
 * its spend is read from the usage records when it first applies, which may be in the middle of a run
 * that fails over to another model or delegates to another agent.
 * </p>
 *
 * @see RunLimits
 */
public final class BudgetAllowance {

	/** What {@link #tokenHeadroom()} answers for an allowance that bounds no tokens. */
	public static final long UNLIMITED_TOKENS = LimitUsage.NO_TOKEN_CEILING;

	/**
	 * The allowance of a run nothing limits.
	 *
	 * <p>
	 * A shared instance, which is safe because it records nothing and is never exhausted. It is what
	 * every context answers until a run start puts a real one in its place, so a loop can ask without
	 * a null check.
	 * </p>
	 */
	public static final BudgetAllowance UNLIMITED = new BudgetAllowance(null, Set.of(), List.of(), List.of(), null);

	private final Person _account;

	private final Set<String> _heldRoles;

	/** What every request of the run tree is taken from. */
	private final List<LimitUsage> _budgets;

	private final List<UsageLimit> _limits;

	/** The limits that applied to a request so far, by the usage they sum. */
	private final Map<UsageLimit, Map<UsageSelection, LimitUsage>> _applied = new IdentityHashMap<>();

	/** The limits that apply whatever agent and model make a request. */
	private final List<LimitUsage> _shared;

	/**
	 * The reading of the run start; <code>null</code> once the run has consumed something, when a limit
	 * that begins to apply needs the current figures.
	 */
	private SpendReading _reading;

	private BudgetAllowance(Person account, Set<String> heldRoles, List<LimitUsage> budgets,
			List<UsageLimit> limits, SpendReading reading) {
		_account = account;
		_heldRoles = heldRoles;
		_budgets = budgets;
		_limits = limits;
		_reading = reading;
		_shared = new ArrayList<>(budgets);
		_shared.addAll(applying(request(null, null, null)));
	}

	/**
	 * An allowance of the given number of tokens, with no money limit.
	 *
	 * @param tokenHeadroom
	 *        How many tokens are left of the principal's budget. A value of {@code 0} or less is an
	 *        allowance that is exhausted from the start; use {@link #UNLIMITED} for no limit.
	 */
	public static BudgetAllowance of(long tokenHeadroom) {
		return ofBudget(new LimitUsage(Math.max(0, tokenHeadroom), null));
	}

	/**
	 * An allowance with the given limits.
	 *
	 * @param tokenHeadroom
	 *        How many tokens are left of the principal's budget, or {@link #UNLIMITED_TOKENS}.
	 * @param money
	 *        The principal's money budget and what of it was spent before the run, or {@code null}
	 *        for no money limit.
	 */
	public static BudgetAllowance of(long tokenHeadroom, MoneyBudget money) {
		if (tokenHeadroom == UNLIMITED_TOKENS && money == null) {
			return UNLIMITED;
		}
		return ofBudget(
			new LimitUsage(tokenHeadroom == UNLIMITED_TOKENS ? UNLIMITED_TOKENS : Math.max(0, tokenHeadroom), money));
	}

	private static BudgetAllowance ofBudget(LimitUsage budget) {
		return new BudgetAllowance(null, Set.of(), List.of(budget), List.of(), null);
	}

	/**
	 * The allowance of a run that starts now.
	 *
	 * @param account
	 *        The account the run acts for, or <code>null</code>.
	 * @param heldRoles
	 *        The roles the account holds on the security root.
	 * @param budget
	 *        The budgets of the account, or <code>null</code> when it has none.
	 * @param limits
	 *        The configured limits.
	 * @param reading
	 *        Where the recorded usage is read from.
	 */
	static BudgetAllowance of(Person account, Set<String> heldRoles, UsageLimit budget, List<UsageLimit> limits,
			SpendReading reading) {
		List<LimitUsage> budgets = new ArrayList<>();
		if (budget != null) {
			UsageRequest request = new UsageRequest(account, heldRoles, null, null, null);
			LimitUsage usage = read(budget, request, budget.selection(request), reading);
			if (usage.isLimited()) {
				budgets.add(usage);
			}
		}
		if (budgets.isEmpty() && limits.isEmpty()) {
			return UNLIMITED;
		}
		return new BudgetAllowance(account, heldRoles, budgets, limits, reading);
	}

	private static LimitUsage read(UsageLimit limit, UsageRequest request, UsageSelection selection,
			SpendReading reading) {
		return LimitUsage.of(limit, request, selection, reading.spent(selection, limit.since(reading.now())));
	}

	private UsageRequest request(String agent, String provider, String model) {
		return new UsageRequest(_account, _heldRoles, agent, provider, model);
	}

	/** The limits that apply to the given request, each with what was spent of it. */
	private synchronized List<LimitUsage> applying(UsageRequest request) {
		if (_limits.isEmpty()) {
			return List.of();
		}
		List<LimitUsage> result = new ArrayList<>();
		for (UsageLimit limit : _limits) {
			UsageSelection selection = limit.selection(request);
			if (selection != null) {
				result.add(_applied.computeIfAbsent(limit, any -> new HashMap<>()).computeIfAbsent(selection,
					any -> read(limit, request, selection,
						_reading != null ? _reading : new SpendReading(_account))));
			}
		}
		return result;
	}

	/** Whether this allowance bounds anything that every request of the run tree is taken from. */
	public boolean isLimited() {
		return isTokenLimited() || isMoneyLimited();
	}

	/** Whether this allowance bounds the tokens the run tree may spend. */
	public boolean isTokenLimited() {
		return tightestTokens() != null;
	}

	/** Whether this allowance bounds the money the run tree may spend. */
	public boolean isMoneyLimited() {
		return tightestMoney() != null;
	}

	/**
	 * How many tokens were left when the run started, or {@link #UNLIMITED_TOKENS}: the smallest number
	 * among what every request of the run tree is taken from.
	 */
	public long tokenHeadroom() {
		LimitUsage tightest = tightestTokens();
		return tightest == null ? UNLIMITED_TOKENS : tightest.tokenHeadroom();
	}

	/**
	 * The money budget this allowance bounds, or {@code null} when it bounds no money: the one with the
	 * least left among what every request of the run tree is taken from.
	 */
	public MoneyBudget moneyBudget() {
		LimitUsage tightest = tightestMoney();
		return tightest == null ? null : tightest.moneyBudget();
	}

	private LimitUsage tightestTokens() {
		LimitUsage result = null;
		for (LimitUsage usage : _shared) {
			if (usage.isTokenLimited() && (result == null || usage.tokenHeadroom() < result.tokenHeadroom())) {
				result = usage;
			}
		}
		return result;
	}

	private LimitUsage tightestMoney() {
		LimitUsage result = null;
		for (LimitUsage usage : _shared) {
			if (usage.isMoneyLimited()
				&& (result == null || usage.moneyBudget().headroom() < result.moneyBudget().headroom())) {
				result = usage;
			}
		}
		return result;
	}

	/** How many tokens the run tree has spent of its {@link #tokenHeadroom()} since it started. */
	public long spentTokens() {
		LimitUsage tightest = tightestTokens();
		return tightest == null ? 0 : tightest.runTokens();
	}

	/**
	 * How much money the run tree has spent since it started, in the currency of the
	 * {@link #moneyBudget() money budget}; {@code 0} when it bounds no money.
	 */
	public double spentMoney() {
		LimitUsage tightest = tightestMoney();
		return tightest == null ? 0 : tightest.runCost();
	}

	/**
	 * Adds what one answered request used and cost, whose agent and model are not known: it is taken
	 * from what every request of the run tree is taken from.
	 *
	 * @param usage
	 *        The usage of the request; {@code null} counts as nothing.
	 * @param cost
	 *        What the request cost; {@code null} counts as nothing. An amount in US dollars, as a run
	 *        records it, is converted at the {@link MoneyBudget#usdRate() rate} of the money budget;
	 *        an amount in the budget's own currency counts as it is, and one in a third currency is
	 *        not counted.
	 */
	public void record(TokenUsage usage, Money cost) {
		record(request(null, null, null), usage, cost);
	}

	/**
	 * {@link #record(TokenUsage, Money)} for a request whose agent and model are known: it is also taken
	 * from the limits that apply to them.
	 *
	 * <p>
	 * To be called before the request is booked in the usage ledger. A limit that applies for the first
	 * time reads the ledger here, and would count the request twice otherwise.
	 * </p>
	 */
	public void record(UsageAttribution attribution, TokenUsage usage, Money cost) {
		record(request(attribution.agent(), attribution.provider(), attribution.model()), usage, cost);
	}

	private void record(UsageRequest request, TokenUsage usage, Money cost) {
		synchronized (this) {
			_reading = null;
		}
		for (LimitUsage budget : _budgets) {
			budget.record(usage, cost);
		}
		for (LimitUsage limit : applying(request)) {
			limit.record(usage, cost);
		}
	}

	/**
	 * Refuses a run whose first request has nothing left of a limit.
	 *
	 * <p>
	 * Asked by the loop before a run sends anything, also for a delegated run. Only the
	 * {@link BudgetConfig#getLimits() limits} are asked: the budgets of the account were checked where
	 * the run tree started, and a delegate is part of it.
	 * </p>
	 *
	 * @param agent
	 *        See {@link UsageRequest#agent()}.
	 * @param provider
	 *        See {@link UsageRequest#provider()}.
	 * @param model
	 *        See {@link UsageRequest#model()}.
	 * @throws RunLimitExceededException
	 *         If nothing is left of a limit that applies to the request.
	 */
	public void refuseSpentLimit(String agent, String provider, String model) throws RunLimitExceededException {
		LimitUsage spent = spentLimit(agent, provider, model);
		if (spent != null) {
			throw spent.refuse();
		}
	}

	/**
	 * The limit that leaves nothing for a request of the given agent to the given model, or
	 * <code>null</code> when there is none. The budgets of the account are not asked.
	 *
	 * @see #spent(String, String, String)
	 */
	public LimitUsage spentLimit(String agent, String provider, String model) {
		return firstExhausted(applying(request(agent, provider, model)));
	}

	/**
	 * The budget or limit that leaves nothing for a request of the given agent to the given model, or
	 * <code>null</code> when the request may be made.
	 */
	public LimitUsage spent(String agent, String provider, String model) {
		LimitUsage budget = firstExhausted(_budgets);
		return budget != null ? budget : spentLimit(agent, provider, model);
	}

	/** Refuses a run when something is spent that all its requests would be taken from. */
	void refuseSpent() throws RunLimitExceededException {
		LimitUsage spent = firstExhausted(_shared);
		if (spent != null) {
			throw spent.refuse();
		}
	}

	private static LimitUsage firstExhausted(List<LimitUsage> usages) {
		for (LimitUsage usage : usages) {
			if (usage.exhausted()) {
				return usage;
			}
		}
		return null;
	}

	/** Whether the run tree has spent something that every request of it is taken from. */
	public boolean exhausted() {
		return firstExhausted(_shared) != null;
	}

	/** Whether the run tree has spent its token headroom. */
	public boolean tokensExhausted() {
		return _shared.stream().anyMatch(LimitUsage::tokensExhausted);
	}

	/** Whether the run tree has spent its money headroom. */
	public boolean moneyExhausted() {
		return _shared.stream().anyMatch(LimitUsage::moneyExhausted);
	}

	@Override
	public String toString() {
		return isLimited() ? "BudgetAllowance" + _shared : "BudgetAllowance[unlimited]";
	}

	/**
	 * A principal's money budget for the window, and what of it the principal had spent when the
	 * run started.
	 *
	 * @param budget
	 *        What the principal may spend in the window; positive.
	 * @param spentBefore
	 *        What the principal's requests in the window had cost when this run started.
	 * @param currency
	 *        The ISO 4217 code both amounts are in: the system currency.
	 * @param usdRate
	 *        How many units of {@code currency} one US dollar is worth on the day the run started;
	 *        what the run's own costs, recorded in US dollars, are converted with.
	 */
	public record MoneyBudget(double budget, double spentBefore, String currency, double usdRate) {

		/** What was left of the budget when the run started; {@code 0} or more. */
		public double headroom() {
			return Math.max(0, budget - spentBefore);
		}
	}
}
