/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.List;
import java.util.Map;

/**
 * History of a single series of a metric on a single cluster node.
 *
 * @param node
 *        The name of the cluster node, <code>null</code> for a metric with the same values on all nodes.
 * @param metric
 *        The name of the metric.
 * @param tags
 *        The values of the tags by which the metric is split, by tag name.
 * @param resolution
 *        The length of the periods described by the {@link #points()}.
 * @param points
 *        The values in the order of their time. A period without values has no point.
 *
 * @see MetricsService#query(String, String, long, long)
 */
public record MetricTimeline(String node, String metric, Map<String, String> tags, MetricResolution resolution,
		List<MetricPoint> points) {

	// Pure data.

}
