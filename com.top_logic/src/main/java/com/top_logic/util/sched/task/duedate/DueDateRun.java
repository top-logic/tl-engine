/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

/**
 * Result of a run of a {@link DueDateProcessor}.
 *
 * @param processed
 *        The number of objects processed successfully.
 * @param failed
 *        The number of objects that could not be processed.
 * @param firstFailure
 *        The first problem, <code>null</code>, if there is none.
 */
record DueDateRun(int processed, int failed, Throwable firstFailure) {

	// Pure value.

}
