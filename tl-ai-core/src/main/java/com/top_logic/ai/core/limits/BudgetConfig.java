/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.Map;

import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.DoubleDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;

/**
 * How many tokens, and how much money, one account may spend in a rolling window.
 *
 * <p>
 * The agent runs against metered provider APIs. With nothing configured here, no run is ever told to
 * stop because the account it acts for has spent enough. <b>The budget is off until it is
 * configured</b>, for the reason {@link CapacityConfig} gives for its ceilings.
 * </p>
 *
 * <p>
 * The budget counts the <em>principal's</em> runs. A delegated sub-agent is part of the run that
 * delegated it and spends its parent's budget rather than one of its own.
 * </p>
 *
 * @see RunLimitSettings
 * @see RunLimits
 */
@TagName("budget")
@DisplayOrder({
	BudgetConfig.TOKEN_BUDGET,
	BudgetConfig.MONEY_BUDGET,
	BudgetConfig.BUDGET_WINDOW_HOURS,
	BudgetConfig.ROLE_BUDGETS,
})
public interface BudgetConfig extends ConfigPart {

	/** Configuration property name for {@link #getTokenBudget()}. */
	String TOKEN_BUDGET = "token-budget";

	/** Configuration property name for {@link #getMoneyBudget()}. */
	String MONEY_BUDGET = "money-budget";

	/** Configuration property name for {@link #getBudgetWindowHours()}. */
	String BUDGET_WINDOW_HOURS = "budget-window-hours";

	/** Configuration property name for {@link #getRoleBudgets()}. */
	String ROLE_BUDGETS = "role-budgets";

	/**
	 * How many tokens one account may spend within {@link #getBudgetWindowHours() the window}.
	 *
	 * <p>
	 * {@code 0}, the default, means unlimited. A run of an account that has already spent this much
	 * is refused before the first request is sent, and a run that reaches the ceiling while it is
	 * going stops between turns with the stop reason {@code BUDGET_EXHAUSTED}, keeping whatever it
	 * had answered so far.
	 * </p>
	 *
	 * <p>
	 * The figure counted is everything the provider was asked to read and write - prompt including
	 * its cached part, and output including reasoning - summed over the account's recorded runs. It
	 * therefore needs run recording to be on; an installation that records nothing has nothing to
	 * count and this limit does nothing.
	 * </p>
	 *
	 * <p>
	 * <b>What it costs.</b> The figure is read from the account's recorded runs once for every
	 * message sent, which is one pass over that account's execution rows. That is why it is off
	 * unless an administrator asks for it.
	 * </p>
	 *
	 * @see #TOKEN_BUDGET
	 */
	@Name(TOKEN_BUDGET)
	@Label("Token budget per account")
	@LongDefault(0)
	long getTokenBudget();

	/**
	 * How much money one account may spend on model requests within
	 * {@link #getBudgetWindowHours() the window}, in the system currency of the application (euro
	 * unless the application configures another). {@code 0}, the default, means no limit.
	 *
	 * <p>
	 * A run of an account that has spent this amount is refused, and a run that reaches it stops
	 * after its current turn. This limit and the {@link #getTokenBudget() token budget} apply
	 * together: the one that is reached first stops the account.
	 * </p>
	 *
	 * <p>
	 * The limit works only with this data:
	 * </p>
	 * <ul>
	 * <li>The price of each model, from the model catalog or from the own model data of the model
	 * in the view "AI models" of the administration. A model without a price counts as costing
	 * nothing: its runs do not use up the budget, and the log names the model once.</li>
	 * <li>An exchange rate of the currency "USD", because the prices are in US dollars: enter it
	 * at the currencies of the administration. Without a rate for today, or for the day of a run
	 * in the window, this budget is not checked at all. The log and the agent activity monitor
	 * say so, and the token budget still applies. A system currency that is US dollars needs no
	 * rate.</li>
	 * <li>The recorded runs of the account: without run recording there is nothing to add up, and
	 * this limit does nothing.</li>
	 * </ul>
	 *
	 * @implNote The money a run cost is computed per model request, as its tokens times the prices
	 *           of the model that answered - input, output, reasoning, cache read and cache write
	 *           each at its own price - and is recorded on the run in US dollars. It is converted
	 *           at the rate of the day the run started: a dated rate of the currency "USD" valid
	 *           on that day, else the conversion factor of the currency, unless it is the 1 every
	 *           currency is created with.
	 *
	 * @see #MONEY_BUDGET
	 */
	@Name(MONEY_BUDGET)
	@Label("Money budget per account")
	@DoubleDefault(0)
	double getMoneyBudget();

	/**
	 * How far back {@link #getTokenBudget()} and {@link #getMoneyBudget()} count, in hours.
	 *
	 * <p>
	 * A rolling window, not a calendar day: a run started now is measured against everything the
	 * account spent since this many hours ago. 24 hours is the default.
	 * </p>
	 *
	 * @see #BUDGET_WINDOW_HOURS
	 */
	@Name(BUDGET_WINDOW_HOURS)
	@Label("Budget window (hours)")
	@IntDefault(24)
	int getBudgetWindowHours();

	/**
	 * Budgets that differ from {@link #getTokenBudget()} and {@link #getMoneyBudget()} for the
	 * holders of a role.
	 *
	 * <p>
	 * An account that holds one of these roles gets the <em>largest</em> budget among them, and an
	 * account that holds none gets {@link #getTokenBudget()}. A role therefore grants headroom and
	 * never takes it away, which is the only reading under which holding one more role cannot make an
	 * account worse off. Tokens and money are decided separately: a role that names only one of the
	 * two figures says nothing about the other.
	 * </p>
	 *
	 * <p>
	 * Deliberately this small. It is a table of numbers, not a place to express when a budget
	 * applies; a rule that needs more than "who gets how much" belongs in the roles themselves.
	 * </p>
	 *
	 * @see #ROLE_BUDGETS
	 */
	@Name(ROLE_BUDGETS)
	@Label("Budgets by role")
	@EntryTag("role-budget")
	@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
	Map<String, RoleBudget> getRoleBudgets();

	/**
	 * What the holders of one role may spend.
	 *
	 * <p>
	 * An entry names at least one of the two figures. One that names neither says nothing about the
	 * role, and the service that holds the budget does not start with it.
	 * </p>
	 *
	 * @see BudgetConfig#getRoleBudgets()
	 */
	@TagName("role-budget")
	interface RoleBudget extends NamedConfigMandatory {

		/** Configuration property name for {@link #getTokens()}. */
		String TOKENS = "tokens";

		/** Configuration property name for {@link #getMoney()}. */
		String MONEY = "money";

		/**
		 * The name of the role, as it is held on the security root.
		 *
		 * @see NamedConfigMandatory#getName()
		 */
		@Override
		@Label("Role")
		String getName();

		/**
		 * How many tokens the holders of this role may spend in the window.
		 *
		 * <p>
		 * {@code 0} means unlimited, exactly as it does for
		 * {@link BudgetConfig#getTokenBudget()} - which is how a role is exempted from a budget
		 * the installation otherwise has. Empty means that this role says nothing about tokens.
		 * </p>
		 *
		 * @see #TOKENS
		 */
		@Name(TOKENS)
		@Label("Tokens")
		@Nullable
		Long getTokens();

		/**
		 * How much money the holders of this role may spend in the window, in the system currency,
		 * like {@link BudgetConfig#getMoneyBudget()}.
		 *
		 * <p>
		 * {@code 0} means unlimited, exactly as it does for
		 * {@link BudgetConfig#getMoneyBudget()}. Empty means that this role says nothing about
		 * money.
		 * </p>
		 *
		 * @see #MONEY
		 */
		@Name(MONEY)
		@Label("Money")
		@Nullable
		Double getMoney();
	}
}
