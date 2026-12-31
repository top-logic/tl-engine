/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.util;

import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.json.JSON;

/**
 * Tests {@link InvisibleCharacters} with the texts of {@code visible-text.test.tsx}.
 */
public class TestInvisibleCharacters extends TestCase {

	/** Characters showing nothing are named where they stand. */
	public void testNamed() {
		assertEquals("aU+200Bb", InvisibleCharacters.name("a\u200Bb"));
		assertEquals("safeU+202Egnp.exe", InvisibleCharacters.name("safe\u202Egnp.exe"));
		assertEquals("U+E0041xU+2028U+3164U+0007U+00AD",
			InvisibleCharacters.name(Character.toString(0xE0041) + "x\u2028\u3164\u0007\u00AD"));
		// A carriage return alone lets a line overwrite its start in other places.
		assertEquals("aU+000Db", InvisibleCharacters.name("a\rb"));
	}

	/** What is visible stays as it is. */
	public void testUnchanged() {
		for (String text : List.of("", "Gr\u00F6\u00DFe: 5 \u20AC $1", "one\ntwo\tthree", "one\r\ntwo",
			"\u05E2\u05D1\u05E8\u05D9\u05EA \u0627\u0644\u0639\u0631\u0628\u064A\u0629",
			"\uD83D\uDC69\uD83C\uDFFD\u200D\uD83D\uDCBB \u2764\uFE0F \uD83D\uDC4D")) {
			assertEquals(text, InvisibleCharacters.name(text));
		}
		assertNull(InvisibleCharacters.name(null));
	}

	/** A joiner that joins no emoji is named. */
	public void testJoinerWithoutEmoji() {
		assertEquals("passU+200Dword \uD83D\uDC4DU+200D", InvisibleCharacters.name("pass\u200Dword \uD83D\uDC4D\u200D"));
		assertEquals("aU+FE0F", InvisibleCharacters.name("a\uFE0F"));
	}

	/** In a JSON document, the characters are escaped: they can be seen, and the values stay the same. */
	public void testRemove() {
		assertNull(InvisibleCharacters.remove(null));
		assertEquals("a b\nc", InvisibleCharacters.remove("a\u202E b\nc\u200B"));
	}

	public void testVisibleLine() {
		assertTrue(InvisibleCharacters.isVisibleLine("Gr\u00FC\u00DFe \uD83D\uDE00"));
		for (String text : new String[] { "a\nb", "a\r\nb", "a\tb", "a\u2028b", "a\u200Bb", "\u202Ea" }) {
			assertFalse(InvisibleCharacters.isVisibleLine(text));
		}
	}

	public void testEscapeJson() throws Exception {
		String text = "safe\u202Egnp.exe " + Character.toString(0xE0041) + " \uD83D\uDC4D \"\\\u200B\"";
		String json = "{\n\t\"text\": " + JSON.toString(text) + "\n}";

		String escaped = InvisibleCharacters.escapeJson(json);

		assertEquals(escaped, InvisibleCharacters.name(escaped));
		assertTrue(escaped, escaped.contains("safe\\u202Egnp.exe \\uDB40\\uDC41 "));
		assertEquals(Map.of("text", text), JSON.fromString(escaped));
		assertEquals("{\"a\": \"b\"}", InvisibleCharacters.escapeJson("{\"a\": \"b\"}"));
		assertNull(InvisibleCharacters.escapeJson(null));
	}

}
