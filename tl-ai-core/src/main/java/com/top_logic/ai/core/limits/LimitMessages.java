/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey4;

/**
 * What the user is told about a spent {@link UsageLimit}, worded after the usage it sums: a limit on
 * the user's own usage, or one that other accounts spend too.
 */
class LimitMessages {

	private LimitMessages() {
		// Static utility.
	}

	/** See {@link UsageLimit#refusal(LimitUsage)}. */
	static ResKey refusal(UsageLimit limit, LimitUsage spent) {
		return message(limit, spent, I18NConstants.OWN_LIMIT_SPENT__SCOPE_WINDOW,
			I18NConstants.OWN_MONEY_LIMIT_SPENT__SCOPE_WINDOW_SPENT_LIMIT,
			I18NConstants.SHARED_LIMIT_SPENT__SCOPE_WINDOW);
	}

	/** See {@link UsageLimit#stopNotice(LimitUsage)}. */
	static ResKey stopNotice(UsageLimit limit, LimitUsage spent) {
		return message(limit, spent, I18NConstants.RUN_STOPPED_OWN_LIMIT_SPENT__SCOPE_WINDOW,
			I18NConstants.RUN_STOPPED_OWN_MONEY_LIMIT_SPENT__SCOPE_WINDOW_SPENT_LIMIT,
			I18NConstants.RUN_STOPPED_SHARED_LIMIT_SPENT__SCOPE_WINDOW);
	}

	private static ResKey message(UsageLimit limit, LimitUsage spent, ResKey2 own, ResKey4 ownMoney,
			ResKey2 shared) {
		UsageSelection selection = spent.selection();
		ResKey scope = scope(selection);
		if (selection.account() == null) {
			return shared.fill(scope, limit.window());
		}
		if (spent.tokensExhausted() || !spent.moneyExhausted()) {
			return own.fill(scope, limit.window());
		}
		return ownMoney.fill(scope, limit.window(), spent.format(spent.spentMoney()),
			spent.format(spent.moneyCeiling()));
	}

	private static ResKey scope(UsageSelection selection) {
		if (selection.model() == null) {
			return selection.agent() == null ? I18NConstants.SCOPE_ALL : I18NConstants.SCOPE_AGENT;
		}
		return (selection.agent() == null ? I18NConstants.SCOPE_MODEL__MODEL
			: I18NConstants.SCOPE_AGENT_MODEL__MODEL).fill(selection.model());
	}

}
