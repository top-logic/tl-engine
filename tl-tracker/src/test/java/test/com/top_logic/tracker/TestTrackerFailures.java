/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.net.ConnectException;

import junit.framework.TestCase;

import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.TrackerFailures;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of {@link TrackerFailures}.
 */
@SuppressWarnings("javadoc")
public class TestTrackerFailures extends TestCase {

	private static final String URL = "https://tracker.test/";

	public void testUnreachable() {
		TopLogicException ex = TrackerFailures.unreachable(URL, new ConnectException(), TestTrackerFailures.class);
		assertEquals(I18NConstants.ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM.fill(URL,
			com.top_logic.basic.I18NConstants.REASON_NO_CONNECTION), ex.getErrorKey());
		assertEquals("No malfunction of the application.", ErrorSeverity.ERROR, ex.getSeverity());
	}

}
