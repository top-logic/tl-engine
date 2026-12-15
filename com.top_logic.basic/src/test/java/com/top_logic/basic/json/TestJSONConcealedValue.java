/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.json;

import java.util.Arrays;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.ConcealedValue;

/**
 * Test case for the serialization of a {@link ConcealedValue} by {@link JSON}.
 */
public class TestJSONConcealedValue extends TestCase {

	private static final String CONTENT = "4f2a-secret-hash";

	/**
	 * A {@link ConcealedValue} that holds {@link #CONTENT}.
	 */
	private static final class Hidden implements ConcealedValue {

		/** The content, which must never be written. */
		final String _content = CONTENT;

		@Override
		public String toString() {
			return CONCEALED_TEXT;
		}
	}

	/**
	 * A {@link ConcealedValue} is written as {@link ConcealedValue#CONCEALED_TEXT}.
	 */
	public void testConcealedValue() {
		Hidden value = new Hidden();
		String json = JSON.toString(value);
		assertEquals("\"" + ConcealedValue.CONCEALED_TEXT + "\"", json);
		assertFalse(json.contains(value._content));
	}

	/**
	 * A {@link ConcealedValue} inside a list and a map is written as
	 * {@link ConcealedValue#CONCEALED_TEXT}, the string next to it as it is.
	 */
	public void testConcealedValueInCollections() {
		String json = JSON.toString(Map.of("secret", Arrays.asList(new Hidden(), "visible")));
		assertEquals("{\"secret\":[\"***\",\"visible\"]}", json);
		assertFalse(json.contains(CONTENT));
	}

	/**
	 * A string is written as it is.
	 */
	public void testString() {
		assertEquals("\"" + CONTENT + "\"", JSON.toString(CONTENT));
	}

}
