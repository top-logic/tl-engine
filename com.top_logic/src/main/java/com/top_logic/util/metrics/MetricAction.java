/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import com.top_logic.basic.config.annotation.Label;

/**
 * Reaction to a change of the {@link MetricState} of a metric, e.g. sending a mail to the administrator.
 *
 * @see ThresholdConfig#getActions()
 */
@Label("Action on a change of the state")
public interface MetricAction {

	/**
	 * Called once for each change of the state, also when the metric is back to normal.
	 *
	 * <p>
	 * Runs in a system context. A failure is logged and has no effect on other actions.
	 * </p>
	 */
	void execute(MetricAlert alert) throws Exception;

}
