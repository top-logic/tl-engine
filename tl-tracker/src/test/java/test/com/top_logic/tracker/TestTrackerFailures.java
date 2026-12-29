/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.io.IOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;

import javax.net.ssl.SSLHandshakeException;

import junit.framework.TestCase;

import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.TrackerFailures;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of {@link TrackerFailures}.
 */
@SuppressWarnings("javadoc")
public class TestTrackerFailures extends TestCase {

	private static final String URL = "https://tracker.test/";

	public void testReason() {
		assertEquals(I18NConstants.REASON_UNKNOWN_HOST, reason(new UnknownHostException("tracker.test")));
		assertEquals(I18NConstants.REASON_CONNECTION_REFUSED, reason(new ConnectException()));
		assertEquals(I18NConstants.REASON_TIMEOUT, reason(new HttpTimeoutException("request timed out")));
		assertEquals(I18NConstants.REASON_NO_SECURE_CONNECTION, reason(new SSLHandshakeException(null)));
		assertEquals(I18NConstants.REASON_NO_SECURE_CONNECTION__DETAIL.fill("not trusted"),
			reason(new SSLHandshakeException("not trusted")));
	}

	public void testOtherReason() {
		assertEquals(ResKey.text("connection reset"), reason(new IOException("connection reset")));
		TopLogicException known = new TopLogicException(I18NConstants.ERROR_MISSING_USER, new ConnectException());
		assertEquals("A message for the user takes precedence.", I18NConstants.ERROR_MISSING_USER, reason(known));
	}

	public void testUnreachable() {
		TopLogicException ex = TrackerFailures.unreachable(URL, new ConnectException(), TestTrackerFailures.class);
		assertEquals(I18NConstants.ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM.fill(URL,
			I18NConstants.REASON_CONNECTION_REFUSED), ex.getErrorKey());
		assertEquals("No malfunction of the application.", ErrorSeverity.ERROR, ex.getSeverity());
	}

	private static ResKey reason(Exception failure) {
		return TrackerFailures.reason(new RuntimeException(failure));
	}

}
