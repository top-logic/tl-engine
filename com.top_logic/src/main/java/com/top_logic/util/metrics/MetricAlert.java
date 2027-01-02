/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.Map;

import com.top_logic.basic.util.ResKey;

/**
 * The state of a metric that has a limit.
 *
 * @param info
 *        The metric.
 * @param tags
 *        The values of the tags by tag name, empty if the metric is not split.
 * @param value
 *        The current value.
 * @param limit
 *        The limit that has been exceeded, <code>null</code> for {@link MetricState#OK}.
 * @param state
 *        The current state.
 * @param former
 *        The state before the last change.
 * @param node
 *        The name of the cluster node that has measured the value.
 *
 * @see MetricAction
 */
public record MetricAlert(MetricInfo info, Map<String, String> tags, double value, Double limit, MetricState state,
		MetricState former, String node) {

	/**
	 * The name of the metric.
	 */
	public String metric() {
		return info.name();
	}

	/**
	 * The label and the tags for users.
	 */
	public ResKey title() {
		ResKey label = info.label();
		return tags.isEmpty() ? label
			: I18NConstants.METRIC_PART__LABEL_TAGS.fill(label, TagLabels.label(tags));
	}

	/**
	 * Description of the state for users.
	 */
	public ResKey message() {
		String text = info.format(value);
		return switch (state) {
			case OK -> I18NConstants.METRIC_OK__METRIC_VALUE.fill(title(), text);
			case WARNING -> I18NConstants.METRIC_WARNING__METRIC_VALUE_LIMIT.fill(title(), text, info.format(limit));
			case ERROR -> I18NConstants.METRIC_ERROR__METRIC_VALUE_LIMIT.fill(title(), text, info.format(limit));
		};
	}

}
