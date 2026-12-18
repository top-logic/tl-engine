/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import com.top_logic.basic.sql.ResultSetProxy;

/**
 * {@link ResultSetProxy} that closes a given {@link Statement} after {@link #close()}.
 * 
 * <p>
 * If the statement was started with a {@link QueryCancellation}, the cancellation lasts until the
 * result is closed: reading the rows of a large result is often the expensive part of a query. A
 * failure while reading in a cancelled scope is reported as the cancellation.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class StatementClosingResultSet extends ResultSetProxy {

	private final ResultSet _resultSetImpl;

	private final Statement _stmt;

	private final QueryCancellation _cancellation;

	/**
	 * Creates a {@link StatementClosingResultSet}.
	 * 
	 * @param resultSetImpl
	 *        The actual wrapped {@link ResultSet}.
	 * @param stmt
	 *        A {@link Statement} to close when this {@link ResultSet} is closed.
	 */
	public StatementClosingResultSet(ResultSet resultSetImpl, Statement stmt) {
		this(resultSetImpl, stmt, null);
	}

	/**
	 * Creates a {@link StatementClosingResultSet}.
	 * 
	 * @param resultSetImpl
	 *        The actual wrapped {@link ResultSet}.
	 * @param stmt
	 *        A {@link Statement} to close when this {@link ResultSet} is closed.
	 * @param cancellation
	 *        The {@link QueryCancellation} of the statement, closed before the statement;
	 *        {@code null} for none.
	 */
	public StatementClosingResultSet(ResultSet resultSetImpl, Statement stmt, QueryCancellation cancellation) {
		_resultSetImpl = resultSetImpl;
		_stmt = stmt;
		_cancellation = cancellation;
	}

	@Override
	protected ResultSet impl() {
		return _resultSetImpl;
	}

	@Override
	public boolean next() throws SQLException {
		try {
			return super.next();
		} catch (SQLException ex) {
			if (_cancellation != null) {
				_cancellation.checkCancelled(ex);
			}
			throw ex;
		}
	}

	@Override
	public void close() throws SQLException {
		try {
			super.close();
		} finally {
			try {
				if (_cancellation != null) {
					_cancellation.close();
				}
			} finally {
				_stmt.close();
			}
		}
	}
}
