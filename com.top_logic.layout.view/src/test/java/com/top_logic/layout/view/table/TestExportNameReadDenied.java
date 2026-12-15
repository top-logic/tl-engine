/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * Tests that the download name of a table export whose function reads a value the user must not
 * read ({@link ReadDenied}) is the default name, as without a name function, and never the
 * {@link MaskedValues#placeholder()}.
 */
public class TestExportNameReadDenied extends BasicTestCase {

	/**
	 * A denied name function gives the default name.
	 */
	public void testDeniedNameIsTheDefaultName() {
		String defaultName = TableExportCommand.downloadName(null, InputValues.NONE);
		String denied = TableExportCommand.downloadName(fixed(null), InputValues.NONE);

		assertEquals(defaultName, denied);
		assertFalse(denied, denied.contains(MaskedValues.placeholder()));
		assertEquals("A readable name is used.", "report",
			TableExportCommand.downloadName(fixed("report"), InputValues.NONE));
	}

	/**
	 * A name function answering the given value, or reading a denied value for {@code null}.
	 */
	private static InputFunction fixed(Object value) {
		return inputs -> {
			if (value == null) {
				throw ReadDenied.INSTANCE;
			}
			return value;
		};
	}

	/**
	 * The suite, with the services the default name is computed with.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestExportNameReadDenied.class, LabelProviderService.Module.INSTANCE));
	}

}
