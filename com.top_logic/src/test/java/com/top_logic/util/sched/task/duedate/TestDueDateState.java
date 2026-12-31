/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import junit.framework.TestCase;

import com.top_logic.model.duedate.DueDatePosition;

/**
 * Test for {@link DueDateState}.
 */
public class TestDueDateState extends TestCase {

	private static final DueDatePosition DONE = new DueDatePosition(-5, 1);

	private static final DueDatePosition RUN = new DueDatePosition(1700000000000L, 42);

	/** The stored form contains all values. */
	public void testEncode() {
		assertNull(DueDateState.NONE.encode());
		assertSame(DueDateState.NONE, DueDateState.decode(null));

		assertRestored(DueDateState.doneUpTo(DONE));
		assertRestored(new DueDateState(null, RUN, null, 43));
		assertRestored(new DueDateState(DONE, RUN, null, 0));
		assertRestored(new DueDateState(DONE, RUN, "Table;done=x/1/123", 43));
	}

	/** An unreadable value is reported. */
	public void testInvalid() {
		for (String value : new String[] { "x", "x=1", "done=5" }) {
			try {
				DueDateState.decode(value);
				fail("Must not be accepted: " + value);
			} catch (IllegalArgumentException ex) {
				// Expected.
			}
		}
	}

	private static void assertRestored(DueDateState state) {
		assertEquals(state, DueDateState.decode(state.encode()));
	}

}
