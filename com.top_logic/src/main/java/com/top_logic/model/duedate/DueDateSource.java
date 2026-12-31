/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.duedate;

import java.util.Collection;
import java.util.Date;

import com.top_logic.model.TLObject;

/**
 * The objects with a date, at which something has to be done for them.
 *
 * @param <T>
 *        The type of the objects.
 *
 * @see DueDates
 */
public interface DueDateSource<T extends TLObject> {

	/**
	 * The persistent objects that may have a {@link #getDueDate(TLObject) date} now.
	 *
	 * <p>
	 * This is a preselection. Whatever makes a date appear or disappear must be decided by
	 * {@link #getDueDate(TLObject)}: Only that method is also evaluated for the former state of an
	 * object.
	 * </p>
	 */
	Collection<? extends T> getObjects();

	/**
	 * The date, at which something has to be done for the given object.
	 *
	 * <p>
	 * If this method fails, only the given object is affected, see {@link DueObject#failure()}.
	 * </p>
	 *
	 * @param object
	 *        One of the {@link #getObjects()}, an object that has changed, or the version of such an
	 *        object in a former revision.
	 * @return The date, or <code>null</code>, if there is nothing to do for the object.
	 */
	Date getDueDate(T object);

}
