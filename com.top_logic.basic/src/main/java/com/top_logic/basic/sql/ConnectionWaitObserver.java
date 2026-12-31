/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import com.top_logic.basic.sql.AbstractConfiguredConnectionPool.ConnectionType;

/**
 * Observer of the time that passes until an {@link AbstractConfiguredConnectionPool} hands out a
 * connection.
 *
 * <p>
 * The observer is called by the thread requesting the connection. It must return quickly, must not
 * throw an exception, and must not access the pool.
 * </p>
 *
 * @see AbstractConfiguredConnectionPool#setWaitObserver(ConnectionWaitObserver)
 */
public interface ConnectionWaitObserver {

	/**
	 * Informs about a request for a connection that has ended.
	 *
	 * @param type
	 *        The type of the requested connection.
	 * @param nanos
	 *        The time in nanoseconds between the request and its end, also if no connection was
	 *        available within the maximum waiting time of the pool.
	 */
	void connectionRequested(ConnectionType type, long nanos);

}
