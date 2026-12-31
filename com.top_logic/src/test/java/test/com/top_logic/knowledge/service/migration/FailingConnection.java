/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.migration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.sql.Statement;

import com.top_logic.basic.sql.PooledConnection;

/**
 * Factory for {@link PooledConnection}s that simulate a failure of the database.
 */
public class FailingConnection {

	/**
	 * The given connection, failing to prepare a statement that starts with the given keyword.
	 *
	 * @param connection
	 *        The connection to use for everything else.
	 * @param keyword
	 *        Start of the SQL of the failing statements.
	 * @param problem
	 *        The exception to throw.
	 */
	public static PooledConnection onPrepare(PooledConnection connection, String keyword, SQLException problem) {
		return failing(connection, problem,
			(method, args) -> method.equals("prepareStatement") && ((String) args[0]).startsWith(keyword));
	}

	/**
	 * The given connection, failing to create a {@link Statement}.
	 *
	 * @param connection
	 *        The connection to use for everything else.
	 * @param problem
	 *        The exception to throw.
	 */
	public static PooledConnection onCreateStatement(PooledConnection connection, SQLException problem) {
		return failing(connection, problem, (method, args) -> method.equals("createStatement"));
	}

	private static PooledConnection failing(PooledConnection connection, SQLException problem, Failure failure) {
		return (PooledConnection) Proxy.newProxyInstance(FailingConnection.class.getClassLoader(),
			new Class<?>[] { PooledConnection.class }, (proxy, method, args) -> {
				if (failure.test(method.getName(), args)) {
					throw problem;
				}
				try {
					return method.invoke(connection, args);
				} catch (InvocationTargetException ex) {
					throw ex.getCause();
				}
			});
	}

	/**
	 * Decides whether a call of the connection fails.
	 */
	private interface Failure {

		/**
		 * Whether the call of the method with the given name and arguments fails.
		 */
		boolean test(String method, Object[] args);

	}

}
