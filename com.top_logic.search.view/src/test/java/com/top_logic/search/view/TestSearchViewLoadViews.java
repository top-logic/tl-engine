/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import junit.framework.Test;

import test.com.top_logic.layout.view.TestLoadViews;

/**
 * Loads every view of <code>tl-search-view</code>, each with the views it overlays.
 */
public class TestSearchViewLoadViews {

	/**
	 * The test loading the views of this module.
	 */
	public static Test suite() {
		return TestLoadViews.suite(TestSearchViewLoadViews.class);
	}
}
