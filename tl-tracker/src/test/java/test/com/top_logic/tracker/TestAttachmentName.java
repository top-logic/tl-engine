/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import junit.framework.TestCase;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.tracker.AttachmentName;

/**
 * Test of {@link AttachmentName}.
 */
@SuppressWarnings("javadoc")
public class TestAttachmentName extends TestCase {

	public void testOrdinaryNameIsKept() {
		assertEquals("\u00dcbersicht \"neu\" (1).txt", name("\u00dcbersicht \"neu\" (1).txt"));
		assertEquals(".profile", name(".profile"));
	}

	public void testFoldersAreLeftOut() {
		assertEquals("c.txt", name("a/b/c.txt"));
		assertEquals("c.txt", name("C:\\b\\c.txt"));
		assertEquals("c.txt", name("../..\\c.txt"));
	}

	public void testControlCharactersAreBlanks() {
		assertEquals("a  b c.txt", name("a\r\nb\u0000c.txt\n"));
	}

	public void testNothingLeft() {
		for (String name : new String[] { "", " ", "a/", "..", "a/..", ".", "\r\n" }) {
			assertEquals(AttachmentName.DEFAULT_NAME, name(name));
		}
	}

	private static String name(String name) {
		BinaryData file = BinaryDataFactory.createBinaryData(new byte[0], "text/plain", name);
		return AttachmentName.of(file);
	}

}
