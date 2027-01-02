/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.Collections;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Identifies a series of values: the name of the metric and the values of the tags by which it is split.
 *
 * <p>
 * Names and tags that are too long for the database are shortened. A hash code at the end of a shortened text
 * keeps different texts apart.
 * </p>
 *
 * @param metric
 *        The name of the metric.
 * @param tags
 *        The values of the tags by tag name, empty if the metric is not split.
 */
record MetricKey(String metric, SortedMap<String, String> tags) {

	/** Maximum length of {@link #encodeMetric()}. */
	static final int MAX_METRIC_LENGTH = 120;

	/** Maximum length of {@link #encodeTags()}. */
	static final int MAX_TAGS_LENGTH = 200;

	private static final int MIN_VALUE_LENGTH = 10;

	/** Tag replacing all others, if there are too many of them. */
	private static final String HASH_TAG = "hash";

	private static final char BEGIN = '{';

	private static final char END = '}';

	private static final char SEPARATOR = ',';

	private static final char ASSIGN = '=';

	private static final char ESCAPE = '\\';

	/** Follows {@link #ESCAPE} before the {@link #CODE_LENGTH} hexadecimal digits of a character. */
	private static final char CODE = 'u';

	private static final int CODE_LENGTH = 4;

	private static final int HEX = 16;

	/**
	 * Creates a {@link MetricKey}.
	 */
	static MetricKey create(String metric, Map<String, String> tags) {
		return new MetricKey(limit(metric, MAX_METRIC_LENGTH), shortenTags(tags));
	}

	/**
	 * Creates a {@link MetricKey} from the texts stored in the database.
	 *
	 * @param encodedMetric
	 *        See {@link #encodeMetric()}.
	 * @param encodedTags
	 *        See {@link #encodeTags()}.
	 */
	static MetricKey decode(String encodedMetric, String encodedTags) {
		SortedMap<String, String> tags = new TreeMap<>();
		StringBuilder buffer = new StringBuilder();
		String name = null;
		for (int n = 1; n < encodedTags.length(); n++) {
			char ch = encodedTags.charAt(n);
			switch (ch) {
				case ESCAPE -> n = unescape(buffer, encodedTags, n);
				case ASSIGN -> {
					name = buffer.toString();
					buffer.setLength(0);
				}
				case SEPARATOR, END -> {
					if (name != null) {
						tags.put(name, buffer.toString());
					}
					name = null;
					buffer.setLength(0);
				}
				default -> buffer.append(ch);
			}
		}
		return new MetricKey(decodeText(encodedMetric), Collections.unmodifiableSortedMap(tags));
	}

	/**
	 * The given text consisting only of characters that are the same in all databases.
	 *
	 * <p>
	 * Not every database can store all characters in a column that distinguishes upper and lower case.
	 * </p>
	 */
	static String encodeText(String text) {
		StringBuilder result = new StringBuilder();
		escape(result, text);
		return result.toString();
	}

	/**
	 * The original text of {@link #encodeText(String)}.
	 */
	static String decodeText(String encoded) {
		StringBuilder result = new StringBuilder();
		for (int n = 0; n < encoded.length(); n++) {
			char ch = encoded.charAt(n);
			if (ch == ESCAPE) {
				n = unescape(result, encoded, n);
			} else {
				result.append(ch);
			}
		}
		return result.toString();
	}

	/**
	 * Decodes the escaped character at the given position.
	 *
	 * @return The position of the last character read.
	 */
	private static int unescape(StringBuilder result, String encoded, int pos) {
		char ch = encoded.charAt(pos + 1);
		if (ch != CODE) {
			result.append(ch);
			return pos + 1;
		}
		int end = pos + 2 + CODE_LENGTH;
		result.append((char) Integer.parseInt(encoded.substring(pos + 2, end), HEX));
		return end - 1;
	}

	/**
	 * The {@link #metric()} as stored in the database.
	 */
	String encodeMetric() {
		return encodeText(metric);
	}

	/**
	 * The {@link #tags()} as a single text.
	 *
	 * <p>
	 * The text is never empty, because some databases do not distinguish an empty text from a missing one.
	 * </p>
	 */
	String encodeTags() {
		return encode(tags);
	}

	private static String encode(SortedMap<String, String> tags) {
		StringBuilder result = new StringBuilder();
		result.append(BEGIN);
		tags.forEach((name, value) -> {
			if (result.length() > 1) {
				result.append(SEPARATOR);
			}
			escape(result, name);
			result.append(ASSIGN);
			escape(result, value);
		});
		result.append(END);
		return result.toString();
	}

	private static void escape(StringBuilder result, String text) {
		for (int n = 0; n < text.length(); n++) {
			char ch = text.charAt(n);
			if (ch == BEGIN || ch == END || ch == SEPARATOR || ch == ASSIGN || ch == ESCAPE) {
				result.append(ESCAPE).append(ch);
			} else if (ch < ' ' || ch > '~') {
				result.append(ESCAPE).append(CODE).append(String.format("%04x", (int) ch));
			} else {
				result.append(ch);
			}
		}
	}

	private static SortedMap<String, String> shortenTags(Map<String, String> tags) {
		SortedMap<String, String> result = new TreeMap<>(tags);
		for (int length = MAX_TAGS_LENGTH; encode(result).length() > MAX_TAGS_LENGTH; length = length * 3 / 4) {
			if (length < MIN_VALUE_LENGTH) {
				String hash = hash(encode(new TreeMap<>(tags)));
				return Collections.unmodifiableSortedMap(new TreeMap<>(Map.of(HASH_TAG, hash)));
			}
			int maxLength = length;
			result.replaceAll((name, value) -> shorten(tags.get(name), maxLength));
		}
		return Collections.unmodifiableSortedMap(result);
	}

	/**
	 * Shortens the given text, so that its {@link #encodeText(String) encoded form} has at most the given
	 * length.
	 */
	static String limit(String text, int maxLength) {
		String result = text;
		for (int length = maxLength; encodeText(result).length() > maxLength; length = length * 3 / 4) {
			result = shorten(text, length);
		}
		return result;
	}

	/**
	 * Limits the length of the given text.
	 *
	 * @param maxLength
	 *        Must be at least 10.
	 */
	private static String shorten(String text, int maxLength) {
		if (text.length() <= maxLength) {
			return text;
		}
		String suffix = "#" + hash(text);
		return text.substring(0, maxLength - suffix.length()) + suffix;
	}

	private static String hash(String text) {
		return String.format("%08x", text.hashCode());
	}

}
