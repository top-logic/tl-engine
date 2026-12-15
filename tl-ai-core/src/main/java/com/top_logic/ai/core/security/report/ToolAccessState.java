/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolAccessPolicy;

/**
 * The policies the reports answer for at one point in time.
 *
 * @param saved
 *        The policy the configuration files say, <code>null</code> if they cannot be read.
 * @param running
 *        The policy the running service applies, <code>null</code> while it is not running.
 *
 * @implNote Two states are equal if they hold the same configuration items: storing the policy
 *           replaces the one, restarting the service the other.
 */
public record ToolAccessState(ToolAccessPolicy saved, ToolAccessPolicy running) {

	/** The policies as they are now. */
	public static ToolAccessState current() {
		return new ToolAccessState(AiToolAccessService.savedPolicy(), AiToolAccessService.policy());
	}

	/** Whether the service is running, without which neither report has an answer. */
	public boolean isRunning() {
		return running() != null;
	}

	/** Whether the saved policy is not the one being applied, so that the two reports answer differently. */
	public boolean isPending() {
		return AiToolAccessService.differsFromRunningPolicy(saved());
	}

}
