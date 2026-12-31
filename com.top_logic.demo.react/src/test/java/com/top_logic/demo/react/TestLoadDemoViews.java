/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.layout.view.ViewLoader;

/**
 * Loads every view the demo application serves, the views of the modules it consists of included:
 * loading a view creates its elements, commands and rules with the model of the application, and
 * reports each one that is misconfigured.
 */
public class TestLoadDemoViews extends AbstractSearchExpressionTest {

	private static final String VIEW_SUFFIX = ".view.xml";

	/** The views the tests of the modules display, which need the models of these tests. */
	private static final String TEST_VIEWS = ViewLoader.fullPath("test/");

	/** No view of the application is misconfigured. */
	public void testLoad() {
		Set<String> views = new TreeSet<>();
		collect(ViewLoader.VIEW_BASE_PATH, views);
		assertTrue("The views of the demo are found: " + views,
			views.contains(ViewLoader.fullPath("demo/table-columns.view.xml")));

		List<String> problems = new ArrayList<>();
		for (String view : views) {
			try {
				ViewLoader.loadView(view);
			} catch (Exception ex) {
				problems.add(view + ": " + messages(ex));
			}
		}
		assertTrue(problems.size() + " of " + views.size() + " views cannot be loaded:\n" + String.join("\n", problems),
			problems.isEmpty());
	}

	private static void collect(String directory, Set<String> views) {
		for (String path : FileManager.getInstance().getResourcePaths(directory)) {
			if (path.equals(TEST_VIEWS)) {
				continue;
			}
			if (path.endsWith("/")) {
				collect(path, views);
			} else if (path.endsWith(VIEW_SUFFIX)) {
				views.add(path);
			}
		}
	}

	private static String messages(Throwable problem) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
			result.append(cause.getMessage()).append(" | ");
		}
		return result.toString();
	}

	/** The test suite. */
	public static Test suite() {
		return suite(TestLoadDemoViews.class);
	}

}
