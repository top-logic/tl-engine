/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;

import javax.net.ssl.SSLException;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;

/**
 * The errors a {@link TrackerProvider} reports for technical failures of its requests.
 */
public final class TrackerFailures {

	private TrackerFailures() {
		// Static operations only.
	}

	/**
	 * The error of a request the tracker did not answer.
	 *
	 * <p>
	 * The cause lies outside the application, so the error has the severity
	 * {@link ErrorSeverity#ERROR} in spite of its technical cause. The technical details are written
	 * to the log.
	 * </p>
	 *
	 * @param url
	 *        The {@link TrackerConnectionSettings#url() URL} of the server.
	 * @param failure
	 *        The failure of the request.
	 * @param caller
	 *        The class to log for.
	 * @return The error to throw, with the message
	 *         {@link I18NConstants#ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM}.
	 */
	public static TopLogicException unreachable(String url, Throwable failure, Class<?> caller) {
		Logger.info("Issue tracker " + url + " not reachable: " + ExceptionUtil.getFullMessage(failure), caller);
		TopLogicException result = new TopLogicException(
			I18NConstants.ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM.fill(url, reason(failure)), failure);
		result.initSeverity(ErrorSeverity.ERROR);
		return result;
	}

	/**
	 * The reason of the given failure for a message a user reads.
	 *
	 * <p>
	 * Exceptions of the network often have no message, or one that says little to a user, e.g. only
	 * the name of an unknown host. The usual ones are therefore described here; for all others the
	 * reason is {@link ExceptionUtil#reasonKey(Throwable)}.
	 * </p>
	 */
	public static ResKey reason(Throwable failure) {
		if (ExceptionUtil.findI18NFailure(failure) == null) {
			for (Throwable cause : ExceptionUtil.getCauseChain(failure)) {
				ResKey reason = networkReason(cause);
				if (reason != null) {
					return reason;
				}
			}
		}
		return ExceptionUtil.reasonKey(failure);
	}

	private static ResKey networkReason(Throwable failure) {
		if (failure instanceof UnknownHostException) {
			return I18NConstants.REASON_UNKNOWN_HOST;
		}
		if (failure instanceof HttpTimeoutException || failure instanceof SocketTimeoutException) {
			return I18NConstants.REASON_TIMEOUT;
		}
		if (failure instanceof ConnectException) {
			return I18NConstants.REASON_CONNECTION_REFUSED;
		}
		if (failure instanceof SSLException) {
			String detail = failure.getMessage();
			return detail == null || detail.isBlank() ? I18NConstants.REASON_NO_SECURE_CONNECTION
				: I18NConstants.REASON_NO_SECURE_CONNECTION__DETAIL.fill(detail);
		}
		return null;
	}

}
