/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.util.LinkedHashMap;
import java.util.Map;

import com.top_logic.layout.react.protocol.PatchEvent;

/**
 * A {@link PatchEvent} waiting in the {@link SSEUpdateQueue} that later patches of the same control
 * are merged into.
 *
 * <p>
 * A patch is a JSON object whose entries replace the entries of the same name in the state the
 * client holds. Two patches of a control delivered one after the other therefore have the same
 * effect as one patch with the entries of both, the later value winning where both name the same
 * entry. Merged, the client applies and renders the change once.
 * </p>
 *
 * <p>
 * The entries are kept as they were serialized: the merge neither parses nor writes a value, it
 * only takes the object apart into its top-level entries and joins them again.
 * </p>
 */
final class MergedPatch {

	private final PatchEvent _event;

	/**
	 * The entries of the patch, by their serialized name, each value serialized. Only taken apart
	 * when a second patch follows, {@code null} before.
	 */
	private Map<String, String> _entries;

	/**
	 * Creates a {@link MergedPatch} that further patches are merged into.
	 *
	 * @param event
	 *        The event waiting in the queue, whose patch is rewritten by each merge.
	 */
	MergedPatch(PatchEvent event) {
		_event = event;
	}

	/**
	 * The event waiting in the queue.
	 */
	PatchEvent getEvent() {
		return _event;
	}

	/**
	 * Merges the given patch into the waiting event.
	 *
	 * @param patch
	 *        The JSON object of a later patch of the same control.
	 * @return Whether the patch was merged. If not, the waiting event is unchanged, and the given
	 *         patch has to be delivered on its own.
	 */
	boolean merge(String patch) {
		Map<String, String> later = entries(patch);
		if (later == null || !takeApart()) {
			return false;
		}
		_entries.putAll(later);
		_event.setPatch(toObject(_entries));
		return true;
	}

	/**
	 * Takes the entries a later patch replaces out of the waiting event, for a later patch that must
	 * keep its place in the queue.
	 *
	 * <p>
	 * As with a {@link #merge(String) merge}, a value replaced before it was sent never reaches the
	 * client: it may be a value the user is not to see.
	 * </p>
	 *
	 * @param patch
	 *        The JSON object of the later patch of the same control.
	 * @return Whether nothing is left of the waiting event.
	 */
	boolean dropReplaced(String patch) {
		Map<String, String> later = entries(patch);
		if (later == null || !takeApart()) {
			return false;
		}
		_entries.keySet().removeAll(later.keySet());
		_event.setPatch(toObject(_entries));
		return _entries.isEmpty();
	}

	/**
	 * Fills {@link #_entries}.
	 *
	 * @return Whether the waiting patch could be taken apart.
	 */
	private boolean takeApart() {
		if (_entries == null) {
			_entries = entries(_event.getPatch());
		}
		return _entries != null;
	}

	private static String toObject(Map<String, String> entries) {
		StringBuilder result = new StringBuilder("{");
		for (Map.Entry<String, String> entry : entries.entrySet()) {
			if (result.length() > 1) {
				result.append(',');
			}
			result.append(entry.getKey()).append(':').append(entry.getValue());
		}
		return result.append('}').toString();
	}

	/**
	 * The top-level entries of the given JSON object, by their names as written (quotes included),
	 * each value as written.
	 *
	 * @return The entries in the order of the object, {@code null} if the given text is no JSON
	 *         object.
	 */
	static Map<String, String> entries(String json) {
		if (json == null) {
			return null;
		}
		int length = json.length();
		int pos = skipSpace(json, 0);
		if (pos >= length || json.charAt(pos) != '{') {
			return null;
		}
		pos = skipSpace(json, pos + 1);
		Map<String, String> result = new LinkedHashMap<>();
		if (pos < length && json.charAt(pos) == '}') {
			return skipSpace(json, pos + 1) == length ? result : null;
		}
		while (true) {
			if (pos >= length || json.charAt(pos) != '"') {
				return null;
			}
			int nameEnd = endOfString(json, pos);
			if (nameEnd < 0) {
				return null;
			}
			String name = json.substring(pos, nameEnd);
			pos = skipSpace(json, nameEnd);
			if (pos >= length || json.charAt(pos) != ':') {
				return null;
			}
			int valueStart = skipSpace(json, pos + 1);
			int valueEnd = endOfValue(json, valueStart);
			if (valueEnd < 0 || valueEnd == valueStart) {
				return null;
			}
			result.put(name, json.substring(valueStart, valueEnd).strip());
			pos = skipSpace(json, valueEnd);
			if (pos >= length) {
				return null;
			}
			char separator = json.charAt(pos);
			if (separator == '}') {
				return skipSpace(json, pos + 1) == length ? result : null;
			}
			if (separator != ',') {
				return null;
			}
			pos = skipSpace(json, pos + 1);
		}
	}

	/**
	 * The position after the string starting with the quote at the given position, {@code -1} if
	 * it does not end.
	 */
	private static int endOfString(String json, int start) {
		int length = json.length();
		int pos = start + 1;
		while (pos < length) {
			char ch = json.charAt(pos);
			if (ch == '\\') {
				pos += 2;
			} else if (ch == '"') {
				return pos + 1;
			} else {
				pos++;
			}
		}
		return -1;
	}

	/**
	 * The position of the separator that ends the value starting at the given position: the comma
	 * or closing brace of the enclosing object. {@code -1} if there is none.
	 */
	private static int endOfValue(String json, int start) {
		int length = json.length();
		int depth = 0;
		int pos = start;
		while (pos < length) {
			char ch = json.charAt(pos);
			switch (ch) {
				case '"':
					pos = endOfString(json, pos);
					if (pos < 0) {
						return -1;
					}
					continue;
				case '{':
				case '[':
					depth++;
					break;
				case '}':
				case ']':
					if (depth == 0) {
						return pos;
					}
					depth--;
					break;
				case ',':
					if (depth == 0) {
						return pos;
					}
					break;
				default:
					break;
			}
			pos++;
		}
		return -1;
	}

	private static int skipSpace(String json, int start) {
		int pos = start;
		while (pos < json.length() && Character.isWhitespace(json.charAt(pos))) {
			pos++;
		}
		return pos;
	}

}
