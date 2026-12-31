/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.Map;

import junit.framework.TestCase;

/**
 * Tests {@link MetricKey}.
 */
@SuppressWarnings("javadoc")
public class TestMetricKey extends TestCase {

	private static final String METRIC = "test.metric";

	public void testEncodeAndDecode() {
		assertRoundTrip(Map.of());
		assertRoundTrip(Map.of("a", "1"));
		assertRoundTrip(Map.of("a", "1", "b", ""));
		assertRoundTrip(Map.of("a,b=c", "{x\\y},=", "d", "\\"));
	}

	private static void assertRoundTrip(Map<String, String> tags) {
		MetricKey key = MetricKey.create(METRIC, tags);
		assertEquals(tags, key.tags());
		assertFalse(key.encodeTags().isEmpty());
		assertEquals(key, MetricKey.decode(key.encodeMetric(), key.encodeTags()));
	}

	/** The stored texts only consist of characters that all databases can store. */
	public void testNonAscii() {
		MetricKey key = MetricKey.create("Aufträge – offen", Map.of("Büro", "Köln \u6771\ud83d\ude00\n"));
		assertTrue(key.encodeMetric(), key.encodeMetric().matches("[ -~]*"));
		assertTrue(key.encodeTags(), key.encodeTags().matches("[ -~]*"));
		assertEquals(key, MetricKey.decode(key.encodeMetric(), key.encodeTags()));
		assertEquals("Aufträge – offen", key.metric());
	}

	/** Texts that are too long are shortened, different ones stay different. */
	public void testShorten() {
		String longText = "x".repeat(500);

		MetricKey key1 = MetricKey.create(longText + "1", Map.of("a", longText + "1", "b", "short"));
		MetricKey key2 = MetricKey.create(longText + "2", Map.of("a", longText + "2", "b", "short"));

		assertFits(key1);
		assertFits(key2);
		assertFalse(key1.metric().equals(key2.metric()));
		assertFalse(key1.encodeTags().equals(key2.encodeTags()));
		assertEquals("short", key1.tags().get("b"));
	}

	/** Even many tags and characters that need escaping fit. */
	public void testManyTags() {
		assertFits(MetricKey.create(METRIC, Map.of("a", ",".repeat(300), "b", "=".repeat(300))));
		assertFits(MetricKey.create(METRIC, Map.of("a".repeat(300), "1")));
		assertFits(MetricKey.create("ä".repeat(300), Map.of("a", "ä".repeat(300))));
	}

	private static void assertFits(MetricKey key) {
		assertTrue(key.encodeMetric().length() <= MetricKey.MAX_METRIC_LENGTH);
		assertTrue(key.encodeTags(), key.encodeTags().length() <= MetricKey.MAX_TAGS_LENGTH);
		assertEquals(key, MetricKey.decode(key.encodeMetric(), key.encodeTags()));
	}

}
