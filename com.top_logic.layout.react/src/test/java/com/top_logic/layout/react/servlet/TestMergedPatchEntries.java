/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.util.LinkedHashMap;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Tests that {@link MergedPatch} takes a patch apart into its top-level entries as written.
 */
public class TestMergedPatchEntries extends TestCase {

	/** Nested values and strings with separators in them are one entry each. */
	public void testNestedValues() {
		Map<String, String> expected = new LinkedHashMap<>();
		expected.put("\"a\"", "{\"x\":[1,{\"y\":\"}\"}],\"z\":null}");
		expected.put("\"b\"", "\"text, with \\\"quotes\\\" and ]\"");
		expected.put("\"c\"", "-1.5e3");
		expected.put("\"d\"", "[]");
		expected.put("\"e\\\"f\"", "true");

		assertEquals(expected, MergedPatch.entries(
			"{\"a\":{\"x\":[1,{\"y\":\"}\"}],\"z\":null},\"b\":\"text, with \\\"quotes\\\" and ]\","
				+ " \"c\" : -1.5e3 ,\"d\":[],\"e\\\"f\":true}"));
	}

	/** An empty object has no entries. */
	public void testEmptyObject() {
		assertEquals(Map.of(), MergedPatch.entries(" { } "));
	}

	/** What is no JSON object is not taken apart. */
	public void testNoObject() {
		assertNull(MergedPatch.entries("[1]"));
		assertNull(MergedPatch.entries("{\"a\":1"));
		assertNull(MergedPatch.entries("{\"a\":1}x"));
		assertNull(MergedPatch.entries("{\"a\"}"));
		assertNull(MergedPatch.entries("{\"a\":}"));
		assertNull(MergedPatch.entries(null));
	}

}
