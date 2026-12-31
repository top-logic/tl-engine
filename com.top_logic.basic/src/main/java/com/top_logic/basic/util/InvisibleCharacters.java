/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.util;

import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Characters of a text that show nothing: controls, format characters (among them those that turn
 * the writing direction and those of zero width), separators of lines and paragraphs, private and
 * unassigned characters, blank letters and variation selectors.
 *
 * <p>
 * A text written by a user, a model or another system can hide something behind such characters or
 * pretend to be another text. Where it is displayed, they are named by their code.
 * </p>
 *
 * @implNote The function {@code visibleString} in {@code visible-text.tsx} of the module
 *           {@code com.top_logic.layout.react} names the same characters in the browser. The tests of
 *           both use the same texts.
 */
public class InvisibleCharacters {

	/**
	 * The group {@value #SHOWN} matches what is left as it is: a line break written as CR LF, and an
	 * emoji with the joiners inside of it, which the emoji itself shows.
	 */
	private static final String SHOWN = "shown";

	private static final String EMOJI = "\\p{IsExtended_Pictographic}[\\x{FE0F}\\p{IsEmoji_Modifier}]*";

	private static final Pattern PATTERN = Pattern.compile(
		"(?<" + SHOWN + ">\\r\\n|" + EMOJI + "(?:\\x{200D}" + EMOJI + ")*)"
			+ "|(?![\\n\\t])[\\p{Cc}\\p{Cf}\\p{Cn}\\p{Co}\\p{Cs}\\p{Zl}\\p{Zp}\\x{034F}\\x{115F}\\x{1160}\\x{17B4}"
			+ "\\x{17B5}\\x{2800}\\x{3164}\\x{FFA0}\\x{FE00}-\\x{FE0F}\\x{E0100}-\\x{E01EF}]");

	private InvisibleCharacters() {
		// Static functions only.
	}

	/**
	 * The given text with every invisible character replaced by its code, such as {@code U+202E}.
	 *
	 * @param text
	 *        The text, may be {@code null}.
	 * @return The text to display, {@code null} for {@code null}.
	 */
	public static String name(String text) {
		return replace(text, found -> String.format("U+%04X", found.codePointAt(0)));
	}

	/**
	 * The given JSON document with every invisible character in the escaped notation of JSON.
	 *
	 * <p>
	 * A person reading the document sees the character by its code, a program reading it gets the same
	 * values as before.
	 * </p>
	 *
	 * @param json
	 *        A valid JSON document, may be {@code null}.
	 * @return The same document to read, {@code null} for {@code null}.
	 *
	 * @implNote Outside of its strings, a JSON document has no invisible character but white space,
	 *           and in a string none follows the start of an escape sequence.
	 */
	public static String escapeJson(String json) {
		return replace(json, found -> found.chars()
			.mapToObj(unit -> String.format("\\u%04X", unit))
			.collect(Collectors.joining()));
	}

	/**
	 * The given text without its invisible characters. Line breaks and tabulators stay.
	 *
	 * @param text
	 *        The text, may be {@code null}.
	 * @return The text that is left, {@code null} for {@code null}.
	 */
	public static String remove(String text) {
		return replace(text, found -> "");
	}

	/**
	 * Whether the given text is one line that shows all of its characters.
	 *
	 * @param text
	 *        The text, not {@code null}.
	 */
	public static boolean isVisibleLine(String text) {
		return text.chars().noneMatch(Character::isISOControl) && remove(text).equals(text);
	}

	private static String replace(String text, UnaryOperator<String> notation) {
		if (text == null) {
			return null;
		}
		return PATTERN.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
			match.group(1) != null ? match.group(1) : notation.apply(match.group())));
	}

}
