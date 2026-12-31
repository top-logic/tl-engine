/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.List;

import test.com.top_logic.tracker.InMemoryTracker;
import test.com.top_logic.tracker.FixedTrackerType;

import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueState;

/**
 * The issue tracker of the feedback conversations, and the TL-Script functions by which their
 * expectations read what it holds.
 *
 * <p>
 * {@link #reset()} gives every run a tracker with the same two issues, {@link #CALENDAR} open and
 * {@link #CURRENCY} closed, next to the projects of {@link PmFixture}.
 * </p>
 */
@ScriptPrefix(FeedbackFixture.PREFIX)
public class FeedbackFixture extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "evalTracker";

	/** Number of the open issue on a missing calendar. */
	public static final int CALENDAR = 1;

	/** Number of the closed issue on a wrong currency. */
	public static final int CURRENCY = 2;

	/** The place of the tracker. */
	static final String PLACE = "projects";

	private static volatile InMemoryTracker _tracker;

	/** Starts over with the projects, tickets and issues every conversation begins with. */
	static void reset() {
		new PmFixture().reset();
		InMemoryTracker tracker = new InMemoryTracker("https://issues.test/", PLACE);
		tracker.create("Calendar view of the tickets is missing / Kalenderansicht der Tickets fehlt",
			"The tickets can only be seen as a list. A calendar that shows them by their due date would help to plan"
				+ " the week.",
			List.of());
		tracker.create("Wrong currency on the printed project sheet",
			"The project sheet printed amounts in dollars instead of euros.", List.of());
		tracker.update(CURRENCY, new IssueChange(null, null, null, IssueState.CLOSED));
		_tracker = tracker;
		FixedTrackerType.use(tracker);
	}

	/**
	 * The number of issues in the tracker.
	 */
	public static double issues() {
		return _tracker.list(null, List.of(), 1, Integer.MAX_VALUE).size();
	}

	/**
	 * The number of comments on an issue.
	 *
	 * @param number
	 *        The number of the issue.
	 */
	public static double comments(int number) {
		return _tracker.comments(number).size();
	}

	/**
	 * The names of the files attached to an issue; none for an issue that does not exist.
	 *
	 * @param number
	 *        The number of the issue.
	 */
	public static List<String> files(int number) {
		return _tracker.attachments(number).keySet().stream().sorted().toList();
	}

	/**
	 * Title and text of an issue.
	 *
	 * @param number
	 *        The number of the issue.
	 */
	public static String text(int number) {
		return _tracker.get(number).title() + "\n" + _tracker.get(number).body();
	}

}
