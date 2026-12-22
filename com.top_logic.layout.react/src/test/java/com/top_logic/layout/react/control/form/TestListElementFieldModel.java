/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.layout.form.model.AbstractFieldModel;

/**
 * Tests {@link ListElementFieldModel}.
 */
public class TestListElementFieldModel extends TestCase {

	/** A file with equal content and another name replaces the element in the collection. */
	public void testRenamedFile() {
		AbstractFieldModel list = new AbstractFieldModel(List.of(file("one.txt"), file("two.txt")));
		ListElementFieldModel element = new ListElementFieldModel(list, 1, file("two.txt"));

		element.setValue(file("two.txt"));
		assertFalse(list.isDirty());

		element.setValue(file("renamed.txt"));
		assertTrue(list.isDirty());
		List<?> files = (List<?>) list.getValue();
		assertEquals("one.txt", ((BinaryData) files.get(0)).getName());
		assertEquals("renamed.txt", ((BinaryData) files.get(1)).getName());
	}

	private static BinaryData file(String name) {
		return BinaryDataFactory.createBinaryData(new byte[] { 1 }, "text/plain", name);
	}

}
