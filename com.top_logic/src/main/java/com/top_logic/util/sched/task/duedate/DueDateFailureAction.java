/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import com.top_logic.model.TLObject;

/**
 * What a {@link DueDateTask} does, when it cannot process an object, e.g. inform an administrator.
 *
 * @see DueDateTask.Config#getOnError()
 */
public interface DueDateFailureAction {

	/**
	 * Reacts to the failure.
	 *
	 * <p>
	 * Called in a transaction of its own that is committed afterwards. The changes of the failed
	 * action have been rolled back. The failure has already been logged.
	 * </p>
	 *
	 * @param object
	 *        The object that could not be processed.
	 * @param failure
	 *        The problem that occurred when calculating the date, processing the object, or committing
	 *        the changes.
	 */
	void onFailure(TLObject object, Throwable failure);

}
