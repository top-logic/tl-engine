/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;

/**
 * The time whose usage a {@link ScopedUsageLimit} counts.
 *
 * <p>
 * Day and month are those of the application's {@link TimeZones#systemTimeZone() time zone}.
 * </p>
 */
public enum UsageWindow implements ExternallyNamed {

	/** The given number of hours before the current time. */
	ROLLING("rolling"),

	/** The calendar day, from midnight. */
	DAY("day"),

	/** The calendar month, from midnight of its first day. */
	MONTH("month"),

	;

	private final String _externalName;

	UsageWindow(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * The start of the window that contains the given time.
	 *
	 * @param now
	 *        The time the window is computed for.
	 * @param hours
	 *        The length of a {@link #ROLLING} window, ignored otherwise.
	 */
	public Date since(Date now, int hours) {
		return switch (this) {
			case ROLLING -> new Date(now.getTime() - Duration.ofHours(hours).toMillis());
			case DAY -> midnight(today(now));
			case MONTH -> midnight(today(now).withDayOfMonth(1));
		};
	}

	/**
	 * Names the window, see {@link UsageLimit#window()}.
	 *
	 * @param hours
	 *        The length of a {@link #ROLLING} window, ignored otherwise.
	 */
	public ResKey label(int hours) {
		return switch (this) {
			case ROLLING -> I18NConstants.WINDOW_HOURS__HOURS.fill(Integer.valueOf(hours));
			case DAY -> I18NConstants.WINDOW_DAY;
			case MONTH -> I18NConstants.WINDOW_MONTH;
		};
	}

	private static LocalDate today(Date now) {
		return now.toInstant().atZone(zone()).toLocalDate();
	}

	private static Date midnight(LocalDate day) {
		return Date.from(day.atStartOfDay(zone()).toInstant());
	}

	private static ZoneId zone() {
		return TimeZones.systemTimeZone().toZoneId();
	}

}
