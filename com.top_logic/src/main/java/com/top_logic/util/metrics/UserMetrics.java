/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import com.top_logic.base.accesscontrol.SessionService;

/**
 * Metrics of the use of the application: number of sessions and users.
 */
public class UserMetrics implements MeterBinder {

	/** Metric with the number of sessions, including those of visitors who have not logged in. */
	public static final String SESSIONS = "tl.sessions.active";

	/** Metric with the number of different users logged in. */
	public static final String USERS = "tl.users.active";

	@Override
	public void bindTo(MeterRegistry registry) {
		Gauge.builder(SESSIONS, UserMetrics::sessionCount)
			.description("Number of sessions, including those of visitors who have not logged in.")
			.register(registry);
		Gauge.builder(USERS, UserMetrics::userCount)
			.description("Number of different users logged in.")
			.register(registry);
	}

	private static double sessionCount() {
		return SessionService.Module.INSTANCE.isActive() ? SessionService.getInstance().getSessionIDs().size()
			: Double.NaN;
	}

	private static double userCount() {
		return SessionService.Module.INSTANCE.isActive() ? SessionService.getInstance().getLoggedInUserCount()
			: Double.NaN;
	}

}
