/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.layout.react.control.common.UtcOffsets;
import com.top_logic.layout.react.state.UtcOffset;
import com.top_logic.util.TLContext;

/**
 * The browser writes the times of a chat in the time zone the account has now, those of old
 * messages by the offset they had.
 */
public class TestChatTimeZone extends BasicTestCase {

	private static final long HOUR = 3600000L;

	/** The offsets cover the messages of past years, and follow a switched time zone. */
	public void testOffsets() {
		TLContext context = TLContext.getContext();
		TimeZone previous = context.getCurrentTimeZone();
		try {
			context.setCurrentTimeZone(TimeZone.getTimeZone("Europe/Berlin"));
			List<?> berlin = offsets();
			assertEquals(Map.of(UtcOffset.OFFSET__PROP, HOUR), berlin.get(0));
			assertTrue(berlin.contains(from("2025-03-30T01:00:00Z", 2 * HOUR)));
			assertTrue(berlin.contains(from("2025-10-26T01:00:00Z", HOUR)));

			context.setCurrentTimeZone(TimeZone.getTimeZone("Asia/Tokyo"));
			assertEquals(List.of(Map.of(UtcOffset.OFFSET__PROP, 9 * HOUR)), offsets());
		} finally {
			context.setCurrentTimeZone(previous);
		}
	}

	private static List<?> offsets() {
		Map<String, Object> state = new HashMap<>();
		ChatControl.writeRenderState(state::put);
		return (List<?>) state.get(UtcOffsets.UTC_OFFSETS);
	}

	private static Map<String, Object> from(String start, long offset) {
		return Map.of(UtcOffset.OFFSET__PROP, offset, UtcOffset.FROM__PROP, Instant.parse(start).toEpochMilli());
	}

	/** Test suite. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(new TestSuite(TestChatTimeZone.class));
	}

}
