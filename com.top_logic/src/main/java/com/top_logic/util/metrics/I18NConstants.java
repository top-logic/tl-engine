/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Metrics
	 * @tooltip Metrics of the application with values outside their limits.
	 */
	public static ResKey METRICS_MONITOR;

	/**
	 * @en All metrics are within their limits.
	 */
	public static ResKey METRICS_OK;

	/**
	 * @en Metrics are not recorded.
	 */
	public static ResKey METRICS_NOT_RECORDED;

	/**
	 * @en {0} ({1})
	 */
	public static ResKey2 METRIC_PART__LABEL_TAGS;

	/**
	 * @en {0} is back to normal: {1}
	 */
	public static ResKey2 METRIC_OK__METRIC_VALUE;

	/**
	 * @en Warning: {0} is {1}, limit {2}.
	 */
	public static ResKey3 METRIC_WARNING__METRIC_VALUE_LIMIT;

	/**
	 * @en Error: {0} is {1}, limit {2}.
	 */
	public static ResKey3 METRIC_ERROR__METRIC_VALUE_LIMIT;

	/**
	 * @en Used memory
	 */
	public static ResKey MEMORY_USED;

	/**
	 * @en Reserved memory
	 */
	public static ResKey MEMORY_COMMITTED;

	/**
	 * @en Long-lived memory
	 */
	public static ResKey MEMORY_AFTER_GC;

	/**
	 * @en Pauses for garbage collection
	 */
	public static ResKey GC_PAUSE;

	/**
	 * @en Share of garbage collection
	 */
	public static ResKey GC_OVERHEAD;

	/**
	 * @en Processor load of the application
	 */
	public static ResKey CPU_PROCESS;

	/**
	 * @en Processor load of the system
	 */
	public static ResKey CPU_SYSTEM;

	/**
	 * @en Threads
	 */
	public static ResKey THREADS;

	/**
	 * @en Deadlocked threads
	 */
	public static ResKey THREADS_DEADLOCKED;

	/**
	 * @en Log messages
	 */
	public static ResKey LOG_MESSAGES;

	/**
	 * @en Database connections in use
	 */
	public static ResKey CONNECTIONS_ACTIVE;

	/**
	 * @en Free connections
	 */
	public static ResKey CONNECTIONS_IDLE;

	/**
	 * @en Use of database connections
	 */
	public static ResKey CONNECTIONS_USAGE;

	/**
	 * @en Waiting time for a database connection
	 */
	public static ResKey CONNECTIONS_WAIT;

	/**
	 * @en Duration of storing changes
	 */
	public static ResKey COMMITS;

	/**
	 * @en Objects in the cache
	 */
	public static ResKey CACHE_SIZE;

	/**
	 * @en Sessions
	 */
	public static ResKey SESSIONS;

	/**
	 * @en Users logged in
	 */
	public static ResKey USERS;

	/**
	 * @en Failed logins
	 */
	public static ResKey LOGINS_FAILED;

	/**
	 * @en Running tasks
	 */
	public static ResKey TASKS_RUNNING;

	/**
	 * @en Duration of tasks
	 */
	public static ResKey TASKS_RUN;

	/**
	 * @en Delay of tasks
	 */
	public static ResKey TASKS_DELAY;

	/**
	 * @en {0}, {1}
	 */
	public static ResKey2 TAGS__FIRST_NEXT;

	/**
	 * @en Objects
	 */
	public static ResKey TAG_HEAP;

	/**
	 * @en Classes and code
	 */
	public static ResKey TAG_NON_HEAP;

	/**
	 * @en Successful
	 */
	public static ResKey TAG_SUCCESS;

	/**
	 * @en Refused
	 */
	public static ResKey TAG_REJECTED;

	/**
	 * @en Conflict
	 */
	public static ResKey TAG_CONFLICT;

	/**
	 * @en Warnings
	 */
	public static ResKey TAG_WARNING;

	/**
	 * @en Failed
	 */
	public static ResKey TAG_FAILURE;

	/**
	 * @en Error
	 */
	public static ResKey TAG_ERROR;

	/**
	 * @en Canceled
	 */
	public static ResKey TAG_CANCELED;

	/**
	 * @en Fatal
	 */
	public static ResKey TAG_FATAL;

	/**
	 * @en Warnings
	 */
	public static ResKey TAG_WARN;

	/**
	 * @en Password
	 */
	public static ResKey TAG_PASSWORD;

	/**
	 * @en Second factor
	 */
	public static ResKey TAG_SECOND_FACTOR;

	/**
	 * @en Passkey
	 */
	public static ResKey TAG_PASSKEY;

	/**
	 * @en External login
	 */
	public static ResKey TAG_EXTERNAL;

	/**
	 * @en Interface
	 */
	public static ResKey TAG_API;

	/**
	 * @en Reading
	 */
	public static ResKey TAG_READ;

	/**
	 * @en Writing
	 */
	public static ResKey TAG_WRITE;

	/**
	 * @en Others
	 */
	public static ResKey TAG_OTHER;

	static {
		initConstants(I18NConstants.class);
	}

}
