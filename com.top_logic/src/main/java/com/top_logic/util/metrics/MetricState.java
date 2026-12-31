/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import com.top_logic.basic.config.ExternallyNamed;

/**
 * State of a metric with regard to its {@link ThresholdConfig limits}.
 */
public enum MetricState implements ExternallyNamed {

	/** The value is within the limits, or not for long enough outside of them. */
	OK("ok"),

	/** The value has exceeded the {@link ThresholdConfig#getWarning() limit for a warning}. */
	WARNING("warning"),

	/** The value has exceeded the {@link ThresholdConfig#getError() limit for an error}. */
	ERROR("error");

	private final String _externalName;

	MetricState(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

}
