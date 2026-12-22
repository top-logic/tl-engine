/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.ServiceConfigFixture;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Configures {@link UsageLimit}s for a test from the XML an application writes.
 */
public final class UsageLimitFixture {

	private UsageLimitFixture() {
		// Static utility.
	}

	/** The run limits with the given entries of {@link BudgetConfig#getLimits()}. */
	public static RunLimitsConfig config(String... limits) throws Exception {
		AgentPolicyService.Config<?> policy = ServiceConfigFixture.read(AgentPolicyService.class,
			ServiceConfigFixture.file(AgentPolicyService.class.getName(),
				"<instance class=\"" + AgentPolicyService.class.getName() + "\"><budget><limits>"
					+ String.join("", limits) + "</limits></budget></instance>"));
		RunLimitsConfig result = RunLimitSettings.newConfig();
		policy.getBudget().getLimits().forEach(limit -> result.getLimits().add(TypedConfiguration.copy(limit)));
		return result;
	}

	/** Puts the given limits into effect until the result is closed. */
	public static RunLimitSettings.Overridden limits(String... limits) throws Exception {
		return RunLimitSettings.override(config(limits));
	}

}
