/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Task "{0}" has processed a due object.
	 */
	public static ResKey1 PROCESSED_DUE_OBJECT__TASK;

	/**
	 * @en Task "{0}" has reacted to the failure for a due object.
	 */
	public static ResKey1 PROCESSED_FAILURE__TASK;

	/**
	 * @en Processed objects: {0}.
	 */
	public static ResKey1 RESULT_PROCESSED__COUNT;

	/**
	 * @en Objects that could not be processed: {0}, successfully processed objects: {1}. See the log
	 *     for all failures.
	 */
	public static ResKey2 RESULT_FAILED__COUNT_PROCESSED;

	/**
	 * @en The task "{0}" does not remember up to when everything is done.
	 */
	public static ResKey1 ERROR_NO_POSITION__TASK;

	/**
	 * @en The task "{0}" is running. Its position can only be reset after the end of the run.
	 */
	public static ResKey1 ERROR_RESET_WHILE_RUNNING__TASK;

	/**
	 * @en The task "{0}" is inactive. Its position can only be reset after the task has been
	 *     activated, because dates that pass while a task is inactive are skipped.
	 */
	public static ResKey1 ERROR_RESET_WHILE_INACTIVE__TASK;

	/**
	 * @en The position cannot be reset to a time in the future.
	 */
	public static ResKey ERROR_RESET_TO_FUTURE;

	/**
	 * @en Enter the time since which everything is to be processed again.
	 */
	public static ResKey ERROR_RESET_WITHOUT_TIME;

	/**
	 * @en The task "{0}" is active. Dates that have passed while it was inactive are not processed.
	 *     To process them, reset the position of the task to the time of its deactivation.
	 */
	public static ResKey1 ACTIVATED_WITHOUT_MISSED_DATES__TASK;

	static {
		initConstants(I18NConstants.class);
	}
}
