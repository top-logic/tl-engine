/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.common;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import junit.framework.TestCase;

import com.top_logic.layout.react.state.UtcOffset;

/**
 * Tests {@link UtcOffsets}.
 */
public class TestUtcOffsets extends TestCase {

	private static final long HOUR = 3600000L;

	private static final TimeZone BERLIN = TimeZone.getTimeZone("Europe/Berlin");

	private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

	/** The current time is read by the offset now and the next changes. */
	public void testNow() {
		assertEquals(List.of(
			first(HOUR),
			from("2026-03-29T01:00:00Z", 2 * HOUR),
			from("2026-10-25T01:00:00Z", HOUR),
			from("2027-03-28T01:00:00Z", 2 * HOUR),
			from("2027-10-31T01:00:00Z", HOUR)), UtcOffsets.between(BERLIN, NOW, NOW));
	}

	/** An earlier time is read by the offset it had, whatever the offset now is. */
	public void testPast() {
		assertEquals(List.of(
			first(2 * HOUR),
			from("2024-10-27T01:00:00Z", HOUR),
			from("2025-03-30T01:00:00Z", 2 * HOUR),
			from("2025-10-26T01:00:00Z", HOUR),
			from("2026-03-29T01:00:00Z", 2 * HOUR),
			from("2026-10-25T01:00:00Z", HOUR),
			from("2027-03-28T01:00:00Z", 2 * HOUR),
			from("2027-10-31T01:00:00Z", HOUR)),
			UtcOffsets.between(BERLIN, Instant.parse("2024-07-01T00:00:00Z"), NOW));
	}

	/** A time zone without changes has one offset. */
	public void testWithoutChanges() {
		TimeZone kolkata = TimeZone.getTimeZone("Asia/Kolkata");
		assertEquals(List.of(first(5 * HOUR + HOUR / 2)), UtcOffsets.fromNow(kolkata));
		assertEquals(List.of(first(5 * HOUR + HOUR / 2)), UtcOffsets.since(kolkata, NOW));
	}

	private static Map<String, Object> first(long offset) {
		return Map.of(UtcOffset.OFFSET__PROP, offset);
	}

	private static Map<String, Object> from(String start, long offset) {
		return Map.of(UtcOffset.OFFSET__PROP, offset, UtcOffset.FROM__PROP, Instant.parse(start).toEpochMilli());
	}

}
