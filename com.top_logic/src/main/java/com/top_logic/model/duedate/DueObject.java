/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.duedate;

import java.util.Date;

import com.top_logic.model.TLObject;

/**
 * An object whose date is reached, or whose date cannot be calculated.
 *
 * @param <T>
 *        The type of the object.
 * @param object
 *        The current version of the object.
 * @param date
 *        The reached date, <code>null</code>, if the calculation has failed.
 * @param failure
 *        Why the date cannot be calculated, <code>null</code>, if there is a date.
 */
public record DueObject<T extends TLObject>(T object, Date date, Throwable failure) {

	/** Whether the date of the object cannot be calculated. */
	public boolean isFailed() {
		return failure != null;
	}

}
