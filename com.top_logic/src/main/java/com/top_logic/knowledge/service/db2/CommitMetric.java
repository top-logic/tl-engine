/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;

import com.top_logic.knowledge.service.merge.MergeConflictException;
import com.top_logic.util.error.ErrorReporting;

/**
 * Metric of the commits of the knowledge base.
 *
 * <p>
 * A transaction without changes is not counted.
 * </p>
 */
public enum CommitMetric {

	/** Commit that has stored its changes. */
	SUCCESS,

	/** Commit that has been refused, because of concurrent changes of the same objects. */
	CONFLICT,

	/**
	 * Commit that has been refused, because of the changes of the user: a violated constraint, or a
	 * deleted object that is still in use.
	 */
	REJECTED,

	/** Commit that has failed, because of an internal problem. */
	ERROR;

	/** Name of the metric with the number and the duration of the commits. */
	public static final String NAME = "tl.db.commit";

	/** Tag with the result, the name of a {@link CommitMetric} in lower case. */
	public static final String RESULT_TAG = "result";

	private final Timer _timer;

	CommitMetric() {
		_timer = Timer.builder(CommitMetric.NAME)
			.description("Duration of the commits of the knowledge base.")
			.tag(CommitMetric.RESULT_TAG, name().toLowerCase(Locale.ROOT))
			.register(Metrics.globalRegistry);
	}

	/**
	 * Counts a commit with this result.
	 *
	 * @param startNanos
	 *        The value of {@link System#nanoTime()} at the start of the commit.
	 */
	void recordSince(long startNanos) {
		_timer.record(System.nanoTime() - startNanos, TimeUnit.NANOSECONDS);
	}

	/**
	 * The result of a commit that has failed with the given exception.
	 */
	static CommitMetric resultOf(Throwable failure) {
		for (Throwable ex = failure; ex != null; ex = ex.getCause()) {
			if (ex instanceof MergeConflictException) {
				return CONFLICT;
			}
		}
		return ErrorReporting.isInternalError(failure) ? ERROR : REJECTED;
	}

}
