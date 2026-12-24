/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Test of the publication of {@link SearchIndexStatusSource}.
 */
public class TestSearchIndexStatusSource extends TestCase {

	private final List<Object> _published = new ArrayList<>();

	private Object _status;

	private SearchIndexStatusSource.Feed newFeed() {
		return new SearchIndexStatusSource.Feed(_published::add, () -> _status, 1000);
	}

	/**
	 * The first look publishes the status, also when there is none; later looks publish only a
	 * changed status.
	 */
	public void testPublishesOnChangeOnly() {
		SearchIndexStatusSource.Feed feed = newFeed();

		_status = null;
		feed.poll();
		assertEquals("The channel learns the state right away.", Arrays.asList((Object) null), _published);

		feed.poll();
		assertEquals("Nothing changed, nothing published.", 1, _published.size());

		_status = status(192, false);
		feed.poll();
		feed.poll();
		_status = status(192, false);
		feed.poll();
		assertEquals("An equal status of a new look is no change.", List.of(status(192, false)),
			_published.subList(1, _published.size()));

		_status = status(601, true);
		feed.poll();
		assertEquals(List.of(status(192, false), status(601, true)), _published.subList(1, _published.size()));
	}

	/**
	 * Stopping publishes that there is no status; a feed that never started does not look at the
	 * index.
	 */
	public void testStopPublishesNothingToShow() {
		SearchIndexStatusSource.Feed feed = newFeed();
		_status = status(1, false);
		feed.poll();
		feed.show(false);
		assertEquals(Arrays.asList(status(1, false), null), _published);

		feed.show(false);
		assertEquals("No status twice is no change.", 2, _published.size());
	}

	private static Map<String, Object> status(long done, boolean meaning) {
		return Map.of("buildDone", done, "meaning", meaning);
	}

}
