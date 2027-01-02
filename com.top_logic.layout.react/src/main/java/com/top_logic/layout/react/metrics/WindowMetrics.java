/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * {@link MeterBinder} for the browser windows of the React UI.
 */
public class WindowMetrics implements MeterBinder {

	/** Metric with the number of open windows of all sessions. */
	public static final String OPEN_WINDOWS = "tl.windows.open";

	@Override
	public void bindTo(MeterRegistry registry) {
		Gauge.builder(OPEN_WINDOWS, WindowMetrics::windowCount)
			.description("Number of open windows and tabs of all browsers.")
			.register(registry);
	}

	private static double windowCount() {
		int[] result = { 0 };
		ReactWindowRegistry.forEachWindow(window -> result[0]++);
		return result[0];
	}

}
