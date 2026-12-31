/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;

/**
 * Additional output of all metrics of the application, e.g. for a monitoring tool.
 *
 * <p>
 * The {@link MetricsService} attaches the {@link #getRegistry() registry} of each configured output to
 * {@link Metrics#globalRegistry} while it is running, and closes it at its end.
 * </p>
 *
 * @see MetricsService.Config#getOutputs()
 */
public interface MetricsOutput {

	/**
	 * The registry that receives all metrics.
	 *
	 * @return The same instance in each call.
	 */
	MeterRegistry getRegistry();

}
