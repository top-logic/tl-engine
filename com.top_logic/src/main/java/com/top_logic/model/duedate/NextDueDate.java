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
 * The first date, at which something has to be done for one of several objects.
 *
 * @param <T>
 *        The type of the objects.
 * @param date
 *        The first date of all objects, also if it is in the past. <code>null</code>, if there is
 *        none.
 * @param failures
 *        The objects whose date cannot be calculated, and for which this has to be processed: They
 *        are part of the next {@link DueDates#getDue(DueDatePosition, DueDatePosition,
 *        com.top_logic.dob.identifier.ObjectKey) due objects}, whatever its time is. They are not
 *        considered in the date.
 * @param processedFailures
 *        The objects whose date cannot be calculated, but which count as processed according to the
 *        {@link DueDatePosition position}. No run is needed for them. They are reported, because
 *        otherwise nobody would notice that a calculation has never worked.
 */
public record NextDueDate<T extends TLObject>(Date date, List<DueObject<T>> failures,
		List<DueObject<T>> processedFailures) {

	// Pure value.

}
