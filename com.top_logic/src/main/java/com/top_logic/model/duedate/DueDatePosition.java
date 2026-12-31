/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.duedate;

import com.top_logic.knowledge.service.Revision;

/**
 * The time and the state of the data, up to which everything that was due has been done.
 *
 * <p>
 * The position is a value that is kept by the owner of the {@link DueDates}.
 * </p>
 *
 * @param time
 *        The time in milliseconds, up to which dates have been processed.
 * @param revision
 *        The {@link Revision#getCommitNumber() commit number} of the revision, whose data have been
 *        processed.
 */
public record DueDatePosition(long time, long revision) {

	// Pure value.

}
