/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.Date;

import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey3;

/**
 * The {@link BudgetConfig#getTokenBudget() token} and the {@link BudgetConfig#getMoneyBudget() money
 * budget} of one account, with the figures the roles of the account give it.
 *
 * @see RunLimitSettings#tokenBudget(java.util.Collection)
 * @see RunLimitSettings#moneyBudget(java.util.Collection)
 */
record AccountBudget(long tokens, double money, int hours) implements UsageLimit {

	@Override
	public UsageSelection selection(UsageRequest request) {
		return request.account() == null ? null : UsageSelection.ofAccount(request.account());
	}

	@Override
	public Date since(Date now) {
		return UsageWindow.ROLLING.since(now, hours);
	}

	@Override
	public ResKey window() {
		return UsageWindow.ROLLING.label(hours);
	}

	@Override
	public ResKey refusal(LimitUsage spent) {
		return spent.tokensExhausted()
			? I18NConstants.TOKEN_BUDGET_SPENT__HOURS.fill(Integer.valueOf(hours))
			: moneySpent(spent, I18NConstants.MONEY_BUDGET_SPENT__SPENT_BUDGET_HOURS);
	}

	@Override
	public ResKey stopNotice(LimitUsage spent) {
		return spent.moneyExhausted()
			? moneySpent(spent, I18NConstants.RUN_STOPPED_MONEY_BUDGET_SPENT__SPENT_BUDGET_HOURS)
			: I18NConstants.RUN_STOPPED_BUDGET_SPENT__HOURS.fill(Integer.valueOf(hours));
	}

	private ResKey moneySpent(LimitUsage spent, ResKey3 template) {
		return template.fill(spent.format(spent.spentMoney()), spent.format(spent.moneyCeiling()),
			Integer.valueOf(hours));
	}

	@Override
	public String toString() {
		return "the budget of the last " + hours + "h";
	}

}
