/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.sql.SQLException;
import java.util.Objects;
import java.util.function.UnaryOperator;

import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.service.Committable;
import com.top_logic.knowledge.service.CommittableAdapter;

/**
 * Storage of a {@link DueDateState} in a cluster-wide entry of the {@link DBProperties}.
 *
 * <p>
 * Reading always returns the current value of the database, no matter which cluster node has written
 * it. Each change is based on the value it replaces, so that concurrent changes do not get lost.
 * </p>
 */
class DueDateStore {

	private static final int MAX_ATTEMPTS = 10;

	private final ConnectionPool _pool;

	private final String _property;

	/**
	 * Creates a {@link DueDateStore}.
	 *
	 * @param property
	 *        The name of the entry.
	 */
	DueDateStore(ConnectionPool pool, String property) {
		_pool = pool;
		_property = property;
	}

	/** The current state. */
	DueDateState load() {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			return load(connection);
		} catch (SQLException ex) {
			throw new RuntimeException("Failed to read '" + _property + "'.", ex);
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private DueDateState load(PooledConnection connection) throws SQLException {
		return DueDateState.decode(DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, _property));
	}

	/**
	 * Replaces the given state.
	 *
	 * @return Whether the state was the expected one. Otherwise, nothing is changed.
	 */
	boolean replace(DueDateState expected, DueDateState state) {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			boolean result = replace(connection, expected, state);
			connection.commit();
			return result;
		} catch (SQLException ex) {
			throw new RuntimeException("Failed to store '" + _property + "'.", ex);
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	private boolean replace(PooledConnection connection, DueDateState expected, DueDateState state)
			throws SQLException {
		return DBProperties.compareAndSet(connection, DBProperties.GLOBAL_PROPERTY, _property, expected.encode(),
			state.encode());
	}

	/**
	 * Changes the current state.
	 *
	 * @param change
	 *        Computes the new state from the current one. Called again, if another cluster node changes
	 *        the state at the same time.
	 * @return The new state.
	 */
	DueDateState update(UnaryOperator<DueDateState> change) {
		for (int n = 0; n < MAX_ATTEMPTS; n++) {
			DueDateState current = load();
			DueDateState update = change.apply(current);
			if (Objects.equals(current, update) || replace(current, update)) {
				return update;
			}
		}
		throw new IllegalStateException("Too many concurrent changes of '" + _property + "'.");
	}

	/**
	 * Stores the given object as the one {@link DueDateState#withLast(ObjectKey) processed last}
	 * together with the changes of a transaction.
	 */
	Committable storeLast(ObjectKey key) {
		return new CommittableAdapter() {
			@Override
			public boolean commit(CommitContext context) {
				PooledConnection connection = context.getConnection();
				try {
					for (int n = 0; n < MAX_ATTEMPTS; n++) {
						DueDateState current = load(connection);
						if (replace(connection, current, current.withLast(key))) {
							return true;
						}
					}
					return false;
				} catch (SQLException ex) {
					throw new RuntimeException("Failed to store '" + _property + "'.", ex);
				}
			}
		};
	}

}
