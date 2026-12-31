/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.common;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import com.top_logic.layout.react.state.DatePickerState;
import com.top_logic.layout.react.state.UtcOffset;

/**
 * The offsets of a time zone from UTC, by which a client reads a clock in that time zone, whatever
 * the time zone of the browser is.
 *
 * <p>
 * A control puts them into its state as {@link #UTC_OFFSETS}. The client turns a point in time into
 * what the clock shows with the function {@code wallClock} of {@code tl-react-bridge}. They only
 * serve the display: a control hides the key from agents and scripts by its
 * {@code scriptingPresentationKeys()}.
 * </p>
 */
public final class UtcOffsets {

	/** State key holding the offsets, a list of {@link UtcOffset} entries. */
	public static final String UTC_OFFSETS = DatePickerState.UTC_OFFSETS__PROP;

	/** The number of changes yet to come: enough for a page staying open for more than a year. */
	private static final int CHANGES_TO_COME = 4;

	private UtcOffsets() {
		// Only static methods.
	}

	/**
	 * The offsets for reading the current time: the one now, followed by the next changes.
	 *
	 * @param timeZone
	 *        The time zone of the clock.
	 */
	public static List<Map<String, Object>> fromNow(TimeZone timeZone) {
		Instant now = Instant.now();
		return between(timeZone, now, now);
	}

	/**
	 * The offsets for reading any point in time from the given one on: the offset at that time,
	 * followed by all changes since then and the next ones.
	 *
	 * @param timeZone
	 *        The time zone of the clock.
	 * @param start
	 *        The earliest point in time read.
	 */
	public static List<Map<String, Object>> since(TimeZone timeZone, Instant start) {
		return between(timeZone, start, Instant.now());
	}

	/**
	 * The offset at the given start, followed by the changes until now and the next ones.
	 */
	static List<Map<String, Object>> between(TimeZone timeZone, Instant start, Instant now) {
		ZoneRules rules = timeZone.toZoneId().getRules();
		List<Map<String, Object>> result = new ArrayList<>();
		result.add(Map.of(UtcOffset.OFFSET__PROP, millis(rules.getOffset(start))));
		int toCome = 0;
		ZoneOffsetTransition change = rules.nextTransition(start);
		while (change != null && toCome < CHANGES_TO_COME) {
			result.add(Map.of(UtcOffset.OFFSET__PROP, millis(change.getOffsetAfter()),
				UtcOffset.FROM__PROP, Long.valueOf(change.getInstant().toEpochMilli())));
			if (change.getInstant().isAfter(now)) {
				toCome++;
			}
			change = rules.nextTransition(change.getInstant());
		}
		return result;
	}

	private static Long millis(ZoneOffset offset) {
		return Long.valueOf(Duration.ofSeconds(offset.getTotalSeconds()).toMillis());
	}

}
