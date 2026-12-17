/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import junit.framework.TestCase;

import com.top_logic.basic.io.Content;

/**
 * Tests for {@link PdfContent}.
 */
public class TestPdfContent extends TestCase {

	/** Null data is rejected. */
	@SuppressWarnings("unused")
	public void testNullDataRejected() {
		try {
			new PdfContent(null, "application/pdf");
			fail("Expected NullPointerException");
		} catch (NullPointerException e) {
			// expected
		}
	}

	/** Empty data is rejected. */
	@SuppressWarnings("unused")
	public void testEmptyDataRejected() {
		try {
			new PdfContent("", "application/pdf");
			fail("Expected IllegalArgumentException");
		} catch (IllegalArgumentException e) {
			// expected
		}
	}

	/** Null mediaType defaults to application/pdf. */
	public void testNullMediaTypeDefaults() {
		PdfContent pdf = new PdfContent("base64data", null);
		assertEquals("application/pdf", pdf.mediaType());
	}

	/** The file name is kept as it is. */
	public void testName() {
		assertEquals("my file.pdf", new PdfContent("base64data", "application/pdf", "my file.pdf").name());
	}

	/** A name that names nothing is an unknown one. */
	public void testUnknownName() {
		assertNull(new PdfContent("base64data", "application/pdf").name());
		for (String unknown : new String[] { null, "", " \t", Content.NO_NAME }) {
			assertNull(new PdfContent("base64data", "application/pdf", unknown).name());
		}
	}
}
