/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.DoubleDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;

/**
 * How many tokens, and how much money, one account may spend in a rolling window, and further limits
 * on the usage of the models.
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
	BudgetConfig.LIMITS,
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

	/** Configuration property name for {@link #getLimits()}. */
	String LIMITS = "limits";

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
	 * its cached part, and output including reasoning - summed over the account's usage records. They
	 * stay when a chat is deleted, so that deleting one does not give any of the budget back.
	 * </p>
	 *
	 * <p>
	 * <b>What it costs.</b> The figure is read once for every message sent, from the account's usage
	 * records of the window.
	 * </p>
	 *
	 * @see #TOKEN_BUDGET
	 */
	@Name(TOKEN_BUDGET)
	@Label("Token budget per account")
	@LongDefault(0)
	long getTokenBudget();

	/**
	 * How much money one account may spend within {@link #getBudgetWindowHours() the window}, in
	 * the application's system currency (euro unless the application configures another).
	 *
	 * <p>
	 * {@code 0}, the default, means unlimited. It is enforced exactly like
	 * {@link #getTokenBudget()} - refused at run start, stopped between turns - and the two apply
	 * together: whichever is reached first stops the account.
	 * </p>
	 *
	 * <p>
	 * The money a run cost is computed per model request, as its tokens times the prices of the
	 * model that answered - input, output, reasoning, cache read and cache write each at its own
	 * price - and is recorded with the tokens. The prices come from the model catalog; a model without a
	 * price there, a local model for example, costs nothing unless its model override in the LLM
	 * providers names one.
	 * </p>
	 *
	 * <p>
	 * The cost is recorded in US dollars, the currency of the prices. It is converted into the
	 * system currency at the exchange rate of the currency "USD" for the day of the request: a dated
	 * rate valid on that day, else the conversion factor of the currency "USD" under Administration
	 * &gt; Basisadministration &gt; Currencies, unless it is the 1 every currency is created with.
	 * While there is no rate for today this budget is not enforced, and the log and the agent
	 * activity monitor say so; the token budget still is. A system currency that is US dollars needs
	 * no rate.
	 * </p>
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
	 * account spent since this many hours ago. The usage is recorded per hour, and an hour that lies
	 * partly in the window counts in full. 24 hours is the default.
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
	 * It is a table of numbers. A rule that needs more than "who gets how much" is one of the
	 * {@link #getLimits() limits}.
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
	 * Further limits on what is consumed: for one role, agent or model, for the whole installation, or
	 * over a calendar day or month.
	 *
	 * <p>
	 * Each limit applies on its own, beside the budgets above. The first one that is spent refuses or
	 * stops the run. The usage records are kept as long as one of the limits counts them.
	 * </p>
	 *
	 * <p>
	 * Several runs that start at the same time each see what was left at their start, so that together
	 * they may exceed a limit.
	 * </p>
	 *
	 * @see #LIMITS
	 * @see ScopedUsageLimit
	 */
	@Name(LIMITS)
	@Label("Further limits")
	List<PolymorphicConfiguration<? extends UsageLimit>> getLimits();

	/**
	 * What the holders of one role may spend.
	 *
	 * <p>
	 * An entry has to name at least one of the two figures. One that names neither would say nothing
	 * about the role.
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
		@Constraint(value = FigureGiven.class, args = @Ref(MONEY))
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

		/** Refuses a {@link RoleBudget} that names neither figure, and says how to exempt a role. */
		class FigureGiven extends TokensOrMoneyGiven {

			/** Creates a {@link FigureGiven}. */
			public FigureGiven() {
				super(I18NConstants.ERROR_ROLE_BUDGET_WITHOUT_FIGURE);
			}
		}
	}
}
