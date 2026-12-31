/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.Locale;

import com.top_logic.util.error.ErrorReporting;

/**
 * How an operation of a user has ended.
 */
public enum OperationResult {

	/** The operation has done its work. */
	SUCCESS,

	/** The operation has been refused, e.g. because of invalid input or unsaved changes. */
	REJECTED,

	/** The operation has failed, because of an internal problem. */
	ERROR;

	/** Tag of a metric with the {@link #getTagValue() result}. */
	public static final String TAG = "result";

	/**
	 * The value of the {@link #TAG}.
	 */
	public String getTagValue() {
		return name().toLowerCase(Locale.ROOT);
	}

	/**
	 * The result of an operation that ended with the given exception.
	 *
	 * @param failure
	 *        <code>null</code> for an operation without an exception.
	 */
	public static OperationResult of(Throwable failure) {
		if (failure == null) {
			return SUCCESS;
		}
		return ErrorReporting.isInternalError(failure) ? ERROR : REJECTED;
	}

	/**
	 * The worse one of both results.
	 */
	public OperationResult and(OperationResult other) {
		return other.compareTo(this) > 0 ? other : this;
	}

}
