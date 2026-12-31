/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.duedate;

import java.util.Date;
import java.util.List;

import com.top_logic.model.TLObject;

/**
 * The dates that are left after a run, when it is only visible in the data what has been processed.
 *
 * @param <T>
 *        The type of the objects.
 * @param next
 *        The first date after the time of the run. It may have been reached meanwhile.
 *        <code>null</code>, if there is none.
 * @param reached
 *        The objects that are still due, although the run has processed them, including those whose
 *        date cannot be calculated.
 *
 * @see DueDates#getRemaining(java.util.Collection, long)
 */
public record RemainingDates<T extends TLObject>(Date next, List<DueObject<T>> reached) {

	// Pure value.

}
