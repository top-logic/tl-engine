/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.RepositoryPlace;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of {@link RepositoryPlace}.
 */
@SuppressWarnings("javadoc")
public class TestRepositoryPlace extends TestCase {

	private static final String URL = "https://tracker.test/";

	public void testParse() {
		RepositoryPlace place = RepositoryPlace.parse(URL, " my-org/My.App_1 ");
		assertEquals("my-org", place.owner());
		assertEquals("My.App_1", place.repository());
		assertEquals("my-org/My.App_1", place.name());
		assertEquals(".github", RepositoryPlace.parse(URL, "org/.github").repository());
	}

	public void testNoRepository() {
		for (String name : List.of("", "/", "app", "org/", "/app", "org/app/more", "../app", "org/..", "org/.",
			"org/a b", "org/app?x=1")) {
			try {
				RepositoryPlace.parse(URL, name);
				fail("Accepted: " + name);
			} catch (TopLogicException ex) {
				assertEquals(I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(URL, name), ex.getErrorKey());
			}
		}
	}

}
