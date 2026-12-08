/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.monitor;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the {@link com.top_logic.layout.view.admin.monitor} package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Section
	 */
	public static ResKey COLUMN_SECTION;

	/**
	 * @en Name
	 */
	public static ResKey COLUMN_NAME;

	/**
	 * @en Value
	 */
	public static ResKey COLUMN_VALUE;

	/**
	 * @en System properties
	 */
	public static ResKey SYSTEM_ENVIRONMENT_SECTION_SYSTEM_PROPERTIES;

	/**
	 * @en VM arguments
	 */
	public static ResKey SYSTEM_ENVIRONMENT_SECTION_VM_ARGUMENTS;

	/**
	 * @en Status
	 */
	public static ResKey APPLICATION_MONITOR_SECTION_STATUS;

	/**
	 * @en Memory
	 */
	public static ResKey APPLICATION_MONITOR_SECTION_MEMORY;

	/**
	 * @en Java VM
	 */
	public static ResKey APPLICATION_MONITOR_SECTION_JAVA;

	/**
	 * @en System
	 */
	public static ResKey APPLICATION_MONITOR_SECTION_SYSTEM;

	/**
	 * @en Used
	 */
	public static ResKey APPLICATION_MONITOR_MEMORY_USED;

	/**
	 * @en Free
	 */
	public static ResKey APPLICATION_MONITOR_MEMORY_FREE;

	/**
	 * @en Allocated
	 */
	public static ResKey APPLICATION_MONITOR_MEMORY_ALLOCATED;

	/**
	 * @en Available
	 */
	public static ResKey APPLICATION_MONITOR_MEMORY_AVAILABLE;

	/**
	 * @en Maximum
	 */
	public static ResKey APPLICATION_MONITOR_MEMORY_MAXIMUM;

	/**
	 * @en Name
	 */
	public static ResKey APPLICATION_MONITOR_JAVA_NAME;

	/**
	 * @en Version
	 */
	public static ResKey APPLICATION_MONITOR_JAVA_VERSION;

	/**
	 * @en Vendor
	 */
	public static ResKey APPLICATION_MONITOR_JAVA_VENDOR;

	/**
	 * @en Info
	 */
	public static ResKey APPLICATION_MONITOR_JAVA_INFO;

	/**
	 * @en Application
	 */
	public static ResKey APPLICATION_MONITOR_SYSTEM_APPLICATION;

	/**
	 * @en Host
	 */
	public static ResKey APPLICATION_MONITOR_SYSTEM_HOST;

	/**
	 * @en Time zone
	 */
	public static ResKey APPLICATION_MONITOR_SYSTEM_TIME_ZONE;

	/**
	 * @en Started
	 */
	public static ResKey APPLICATION_MONITOR_SYSTEM_STARTED;

	/**
	 * @en Current time
	 */
	public static ResKey APPLICATION_MONITOR_SYSTEM_CURRENT_TIME;

	/**
	 * @en Name
	 */
	public static ResKey THREAD_COLUMN_NAME;

	/**
	 * @en State
	 */
	public static ResKey THREAD_COLUMN_STATE;

	/**
	 * @en Priority
	 */
	public static ResKey THREAD_COLUMN_PRIORITY;

	/**
	 * @en Kind
	 */
	public static ResKey THREAD_COLUMN_KIND;

	/**
	 * @en Group
	 */
	public static ResKey THREAD_COLUMN_GROUP;

	/**
	 * @en Daemon
	 */
	public static ResKey THREAD_KIND_DAEMON;

	/**
	 * @en Normal
	 */
	public static ResKey THREAD_KIND_NORMAL;

	/**
	 * @en Stack trace
	 */
	public static ResKey THREAD_COLUMN_STACK_FRAME;

	/**
	 * @en Select a thread to show its current stack trace.
	 */
	public static ResKey THREAD_STACK_EMPTY;

	/**
	 * @en User
	 */
	public static ResKey SESSION_COLUMN_USER;

	/**
	 * @en Login
	 */
	public static ResKey SESSION_COLUMN_LOGIN;

	/**
	 * @en Logout
	 */
	public static ResKey SESSION_COLUMN_LOGOUT;

	/**
	 * @en Client
	 */
	public static ResKey SESSION_COLUMN_CLIENT;

	/**
	 * @en Server
	 */
	public static ResKey SESSION_COLUMN_SERVER;

	/**
	 * @en Log mark
	 * @tooltip The mark the log entries written for the session carry.
	 */
	public static ResKey SESSION_COLUMN_LOG_MARK;

	/**
	 * @en Time
	 */
	public static ResKey FAILED_LOGIN_COLUMN_TIME;

	/**
	 * @en User
	 */
	public static ResKey FAILED_LOGIN_COLUMN_USER;

	/**
	 * @en Client IP
	 */
	public static ResKey FAILED_LOGIN_COLUMN_IP;

	/**
	 * @en Server
	 */
	public static ResKey FAILED_LOGIN_COLUMN_SERVER;

	/**
	 * @en Reason
	 */
	public static ResKey FAILED_LOGIN_COLUMN_REASON;

	/**
	 * @en Statement
	 */
	public static ResKey SQL_COLUMN_STATEMENT;

	/**
	 * @en Calls
	 */
	public static ResKey SQL_COLUMN_CALLS;

	/**
	 * @en Total time (ms)
	 */
	public static ResKey SQL_COLUMN_TIME_TOTAL;

	/**
	 * @en Avg. time (ms)
	 */
	public static ResKey SQL_COLUMN_TIME_AVG;

	/**
	 * @en Max. time (ms)
	 */
	public static ResKey SQL_COLUMN_TIME_MAX;

	/**
	 * @en Rows
	 */
	public static ResKey SQL_COLUMN_ROWS;

	/**
	 * @en SQL monitoring is not available: the configured data source is not a logging proxy.
	 */
	public static ResKey SQL_MONITORING_UNAVAILABLE;

	static {
		initConstants(I18NConstants.class);
	}
}
