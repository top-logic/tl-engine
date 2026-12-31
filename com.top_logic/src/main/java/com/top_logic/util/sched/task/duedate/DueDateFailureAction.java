/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.FailureWithValue;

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
	 * <p>
	 * A script gets the object, the message and the value, like the <code>catch</code> function of
	 * <code>try</code> gets the message and the value.
	 * </p>
	 *
	 * @param object
	 *        The object that could not be processed.
	 * @param message
	 *        The message describing the problem, a {@link ResKey} or a technical text.
	 * @param value
	 *        The value given by the code that reported the problem, <code>null</code> if there is none.
	 * @param failure
	 *        The problem that occurred when calculating the date, processing the object, or committing
	 *        the changes.
	 *
	 * @see FailureWithValue#message(Throwable)
	 * @see FailureWithValue#value(Throwable)
	 */
	@ScriptWithoutSecurity
	void onFailure(TLObject object, Object message, Object value, @ScriptHidden Throwable failure);

}
