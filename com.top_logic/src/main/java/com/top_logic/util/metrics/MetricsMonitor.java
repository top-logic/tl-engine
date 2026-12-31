/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import com.top_logic.util.Resources;
import com.top_logic.util.monitor.AbstractMonitorComponent;
import com.top_logic.util.monitor.ApplicationMonitor;
import com.top_logic.util.monitor.MonitorComponent;
import com.top_logic.util.monitor.MonitorMessage;
import com.top_logic.util.monitor.MonitorMessage.Status;
import com.top_logic.util.monitor.MonitorResult;

/**
 * {@link MonitorComponent} reporting the metrics that have exceeded their limits to the
 * {@link ApplicationMonitor}.
 *
 * <p>
 * Only an error is a {@link Status#ERROR problem} of the application. A warning is an {@link Status#INFO
 * information}, because the application is still available.
 * </p>
 */
public class MetricsMonitor extends AbstractMonitorComponent {

	@Override
	public String getName() {
		return Resources.getInstance().getString(I18NConstants.METRICS_MONITOR);
	}

	@Override
	public String getDescription() {
		return Resources.getInstance().getString(I18NConstants.METRICS_MONITOR.tooltip());
	}

	@Override
	public void checkState(MonitorResult result) {
		Resources resources = Resources.getInstance();
		if (!MetricsService.Module.INSTANCE.isActive()) {
			result.addMessage(new MonitorMessage(Status.INFO,
				resources.getString(I18NConstants.METRICS_NOT_RECORDED), this));
			return;
		}

		boolean ok = true;
		for (MetricAlert alert : MetricsService.getInstance().getStates()) {
			if (alert.state() != MetricState.OK) {
				ok = false;
				result.addMessage(message(alert, this));
			}
		}
		if (ok) {
			result.addMessage(new MonitorMessage(Status.INFO, resources.getString(I18NConstants.METRICS_OK), this));
		}
	}

	/**
	 * The message for a metric that has exceeded a limit.
	 */
	static MonitorMessage message(MetricAlert alert, MonitorComponent sender) {
		Status status = alert.state() == MetricState.ERROR ? Status.ERROR : Status.INFO;
		return new MonitorMessage(status, Resources.getInstance().getString(alert.message()), sender);
	}

}
