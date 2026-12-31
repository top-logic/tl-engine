/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.identity;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Tests the ids {@link DisplayedEntries} give to equal values, across updates.
 */
@SuppressWarnings("javadoc")
public class TestDisplayedEntries extends TestCase {

	private int _nextId;

	private final DisplayedEntries _none = new DisplayedEntries(() -> "v" + _nextId++);

	public void testEqualValues() {
		DisplayedEntries entries = _none.next(List.of("a", "b", "a"));
		assertEquals(List.of("v0", "v1", "v2"), entries.ids());
		assertEquals(List.of("a", "b", "a"), entries.values());
		assertEquals(List.of("v0", "v2"), entries.idsOf("a"));
		assertEquals("The first one.", "v0", entries.idOf("a"));
		assertEquals("a", entries.objectOf("v2"));

		DisplayedEntries next = entries.next(List.of("c", "a", "a", "a"));
		assertEquals(List.of("v3", "v0", "v2", "v4"), next.ids());
		assertNull(next.objectOf("v1"));
		assertFalse(next.contains("b"));
		assertEquals("The former entries are unchanged.", List.of("v0", "v1", "v2"), entries.ids());

		assertEquals("An id is not used again.", List.of("v0", "v5"), next.next(List.of("a", "b")).ids());
	}

	public void testAbsentValue() {
		assertNull(_none.idOf("a"));
		assertNull(_none.idOf(null));
		assertNull(_none.objectOf(null));
		assertEquals(List.of(), _none.idsOf(null));
		assertEquals(Arrays.asList("v0"), _none.next(Arrays.asList((Object) null)).ids());
	}

	/** A value recognized by a key keeps its id when it changes. */
	public void testKey() {
		DisplayedEntries entries = _none.next(List.of(Map.of("id", 1, "n", "x"), Map.of("id", 2)), this::id, x -> null);
		DisplayedEntries next = entries.next(List.of(Map.of("id", 2), Map.of("id", 1, "n", "y")), this::id, x -> null);
		assertEquals(List.of("v1", "v0"), next.ids());
		assertEquals(Map.of("id", 1, "n", "y"), next.objectOf("v0"));
	}

	private Object id(Object value) {
		return ((Map<?, ?>) value).get("id");
	}

	/** Only the first value of a name has it as id. */
	public void testName() {
		DisplayedEntries entries =
			_none.next(List.of("a1", "b1", "a2", "x"), x -> x, x -> x.equals("x") ? null : ((String) x).substring(0, 1));
		assertEquals(List.of("a", "b", "v0", "v1"), entries.ids());
		assertEquals("a2", entries.objectOf("v0"));
	}

	public void testValuesOf() {
		assertEquals("Values are entries each time.", Arrays.asList("a", 1, "a", null, 1),
			DisplayedEntries.valuesOf(Arrays.asList("a", 1, "a", null, 1)));
	}

}
