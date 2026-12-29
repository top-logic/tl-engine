/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.layout.react.I18NConstants;

/**
 * Tests {@link UploadRejection}.
 */
public class TestUploadRejection extends TestCase {

	/** Every reason is found by the name the client reports, an unknown name is none. */
	public void testWireNames() {
		for (UploadRejection rejection : UploadRejection.values()) {
			assertSame(rejection, UploadRejection.fromWire(rejection.wireName()));
		}
		assertNull(UploadRejection.fromWire("other"));
		assertNull(UploadRejection.fromWire(null));
	}

	/** The refusal of folders names all of them. */
	public void testFolderMessage() {
		assertEquals(I18NConstants.ERROR_UPLOAD_FOLDER__NAMES.fill("a, b"),
			UploadRejection.FOLDER.message(List.of("a", "b"), 0));
	}

}
