/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.limits.BudgetConfig;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.knowledge.service.db2.InitialDataSetup;
import com.top_logic.knowledge.service.migration.StartupAction;
import com.top_logic.util.StartupHooks;

/**
 * Tells the log at the start when {@link AgentPolicyService} has a money budget, or a limit on
 * money, that cannot be checked today.
 *
 * <p>
 * The money budget is stated in the system currency and runs record US dollars; without a rate of
 * the currency "USD" valid today no ceiling on money is checked (see {@link CostConversion}). The start
 * does not fail over it - nobody is to be blocked for a rate nobody entered - but the administrator
 * learns it here and not only from the first run.
 * </p>
 *
 * <p>
 * Runs as {@link StartupHooks startup hook} after the {@link InitialDataSetup initial data import}:
 * the currencies a start creates can be read only after the transaction of the start is committed,
 * and a rate that the import brings counts.
 * </p>
 */
public class MoneyBudgetRateCheck implements StartupAction {

	@Override
	public void perform() {
		AgentPolicyService policy = AgentPolicyService.getInstance();
		if (policy == null) {
			return;
		}
		BudgetConfig budget = policy.getBudget();
		if ((budget == null || !RunLimitSettings.namesMoney(budget))
			&& !RunLimitSettings.limitsMoney(policy.getLimits())) {
			return;
		}
		if (CostConversion.usdRate(null).isEmpty()) {
			CostConversion.warnNoRate("the money budget of AgentPolicyService is not checked");
		}
	}

}
