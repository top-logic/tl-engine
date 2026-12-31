/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import com.top_logic.basic.util.ResKey;

/**
 * Description of a recorded metric.
 *
 * @param name
 *        The technical name.
 * @param label
 *        The name for users.
 * @param display
 *        The kind of values.
 * @param unit
 *        Unit displayed after a value, <code>null</code> for none.
 * @param custom
 *        Whether the metric is defined by the application, see {@link CustomMetric}.
 * @param clusterWide
 *        Whether the value is the same on all cluster nodes.
 */
public record MetricInfo(String name, ResKey label, MetricDisplay display, String unit, boolean custom,
		boolean clusterWide) {

	/**
	 * The text for the given value in the language of the current user.
	 */
	public String format(double value) {
		String text = display.format(value);
		return unit == null ? text : text + " " + unit;
	}

}
