/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.common.webfolder.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.common.webfolder.model.WebFolderAccessor;

/**
 * Test of {@link WebFolderUIFactory}.
 */
@SuppressWarnings("javadoc")
public class TestWebFolderUIFactory extends BasicTestCase {

	/** Each option hides exactly its own column, whatever the other options are. */
	public void testDefaultColumns() {
		for (boolean withUpdate : new boolean[] { true, false }) {
			for (boolean withDelete : new boolean[] { true, false }) {
				for (boolean withClipboard : new boolean[] { true, false }) {
					List<String> expected = new ArrayList<>(Arrays.asList(WebFolderAccessor.DEFAULT_COLUMNS));
					if (!withUpdate) {
						expected.remove(WebFolderAccessor.UPDATE);
					}
					if (!withDelete) {
						expected.remove(WebFolderAccessor.DELETE);
					}
					if (!withClipboard) {
						expected.remove(WebFolderAccessor.CLIPBOARD);
					}
					assertEquals(expected, Arrays.asList(
						WebFolderUIFactory.getInstance().defaultColumns(withUpdate, withDelete, withClipboard)));
				}
			}
		}
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup
			.setupModule(ServiceTestSetup.createSetup(TestWebFolderUIFactory.class, WebFolderUIFactory.Module.INSTANCE));
	}

}
