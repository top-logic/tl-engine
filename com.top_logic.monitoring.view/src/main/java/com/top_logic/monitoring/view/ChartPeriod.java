/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.view;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.util.error.TopLogicException;

/**
 * The time range displayed by the charts of the dashboard, divided into sections of the same length.
 *
 * <p>
 * The sections start at full hours or days of the user.
 * </p>
 *
 * @param starts
 *        The start of each section in milliseconds since the epoch, in ascending order.
 * @param end
 *        The end of the last section in milliseconds since the epoch.
 * @param labels
 *        The text for the start of each section in the format of the user.
 */
record ChartPeriod(List<Long> starts, long end, List<String> labels) {

	/**
	 * Creates the {@link ChartPeriod} ending now.
	 *
	 * @param period
	 *        The length: {@link PeriodCounts#HOUR}, {@link PeriodCounts#DAY}, {@link PeriodCounts#WEEK},
	 *        {@link PeriodCounts#MONTH} or {@link PeriodCounts#YEAR}.
	 * @param now
	 *        The current time.
	 * @param interval
	 *        The time between two recordings, which is the minimum length of a section.
	 */
	static ChartPeriod create(String period, Instant now, long interval) {
		ZoneId zone = ThreadContext.getTimeZone().toZoneId();
		Locale locale = ThreadContext.getLocale();
		DateTimeFormatter time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale);
		DateTimeFormatter dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale);
		DateTimeFormatter date = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale);

		ZonedDateTime to = now.atZone(zone);
		return switch (period) {
			case PeriodCounts.HOUR -> create(to.minusHours(1), now, minutes(1, interval), ChronoUnit.MINUTES, time);
			case PeriodCounts.DAY -> create(to.minusDays(1), now, minutes(15, interval), ChronoUnit.MINUTES, time);
			case PeriodCounts.WEEK -> create(to.minusWeeks(1), now, 2, ChronoUnit.HOURS, dateTime);
			case PeriodCounts.MONTH -> create(to.minusMonths(1), now, 6, ChronoUnit.HOURS, dateTime);
			case PeriodCounts.YEAR -> create(to.minusYears(1), now, 1, ChronoUnit.DAYS, date);
			default -> throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_PERIOD__PERIOD.fill(period));
		};
	}

	private static long minutes(long minutes, long interval) {
		return Math.max(minutes, Math.ceilDiv(interval, 60 * 1000L));
	}

	private static ChartPeriod create(ZonedDateTime from, Instant now, long step, ChronoUnit unit,
			DateTimeFormatter format) {
		ZonedDateTime start = from.truncatedTo(ChronoUnit.DAYS);
		ZonedDateTime next = start.plus(step, unit);
		while (!next.isAfter(from)) {
			start = next;
			next = start.plus(step, unit);
		}

		List<Long> starts = new ArrayList<>();
		List<String> labels = new ArrayList<>();
		while (!start.toInstant().isAfter(now)) {
			starts.add(Long.valueOf(start.toInstant().toEpochMilli()));
			labels.add(format.format(start));
			start = start.plus(step, unit);
		}
		return new ChartPeriod(starts, start.toInstant().toEpochMilli(), labels);
	}

	/**
	 * The start of the first section in milliseconds since the epoch.
	 */
	long start() {
		return starts.get(0).longValue();
	}

	/**
	 * The index of the section containing the given time, <code>-1</code> for a time before the first one.
	 */
	int indexOf(long time) {
		int low = 0;
		int high = starts.size() - 1;
		int result = -1;
		while (low <= high) {
			int middle = (low + high) >>> 1;
			if (starts.get(middle).longValue() <= time) {
				result = middle;
				low = middle + 1;
			} else {
				high = middle - 1;
			}
		}
		return result;
	}

}
