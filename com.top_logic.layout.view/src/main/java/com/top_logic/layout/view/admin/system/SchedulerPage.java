/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.layout.view.command.ActionValues;
import com.top_logic.util.sched.Scheduler;

/**
 * The functions of the page <code>admin/system/scheduler/overview.view.xml</code>, which lists the
 * {@link SchedulerFunctions#snapshot(SchedulerSnapshot) tasks} of the {@link Scheduler}.
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class SchedulerPage {

	/**
	 * The application service of the scheduler, whose configuration the page opens in the services
	 * administration.
	 *
	 * @param values
	 *        The inputs of the command, which are not used.
	 * @return The runtime module of the {@link Scheduler}.
	 */
	public static BasicRuntimeModule<?> service(ActionValues values) {
		return Scheduler.Module.INSTANCE;
	}

}
