/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.impl;

import junit.framework.TestCase;

import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.table.TableId;

/**
 * Test for {@link PersonalConfigViewStateStore}: the key the settings of a table are stored under.
 */
public class TestPersonalConfigViewStateStore extends TestCase {

	/** A key the storage accepts contains the id of the table as it is. */
	public void testShortKey() {
		assertEquals("tableView.my.module:MyType,|name,owner",
			PersonalConfigViewStateStore.key(new TableId("my.module:MyType,|name,owner")));

		String longest = "x".repeat(AbstractFlexDataManager.MAX_ATTRIBUTE_NAME_LENGTH - "tableView.".length());
		assertEquals("tableView." + longest, PersonalConfigViewStateStore.key(new TableId(longest)));
	}

	/** The key of a table with many columns fits into the storage and identifies the table. */
	public void testLongKey() {
		String columns = "my.module:MyType,|" + "column,".repeat(100);
		String first = PersonalConfigViewStateStore.key(new TableId(columns + "first"));
		String second = PersonalConfigViewStateStore.key(new TableId(columns + "second"));

		assertEquals(AbstractFlexDataManager.MAX_ATTRIBUTE_NAME_LENGTH, first.length());
		assertEquals(AbstractFlexDataManager.MAX_ATTRIBUTE_NAME_LENGTH, second.length());
		assertFalse("Tables differing in the last column only have keys of their own.", first.equals(second));
		assertEquals(first, PersonalConfigViewStateStore.key(new TableId(columns + "first")));
	}

}
