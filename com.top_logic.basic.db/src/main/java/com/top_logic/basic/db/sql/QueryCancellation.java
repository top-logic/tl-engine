/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;

import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.EvalCancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;

/**
 * Cancels a running database query when a {@link CancelScope} of its thread is cancelled.
 *
 * <p>
 * A query is cancelled by the {@link CancelScope#current() general scope} of the thread (a
 * scheduled task, a job, an agent run) and by the {@link EvalCancelScope scope of the TL-Script
 * evaluation} (a tool call of an agent with its time limit). When one of them is cancelled, the
 * running {@link Statement} is {@link Statement#cancel() cancelled} from the thread that cancels the
 * scope; the thread executing the query is not interrupted. The query also gets the time left
 * until the earliest {@link CancelScope#getDeadline() deadline} of the scopes as
 * {@link Statement#setQueryTimeout(int) timeout}, so that the database stops it even if the
 * cancellation does not reach it.
 * </p>
 *
 * <p>
 * A failure of the query in a cancelled scope is reported as the
 * {@link CancelScope#checkCancelled(Throwable) cancellation} of that scope: the caller sees the same
 * exception as when the work stops between two steps.
 * </p>
 *
 * <p>
 * Only queries are cancelled, never modifications. A part of the work that must not fail midway,
 * e.g. the commit of the knowledge base, {@link #suppress() suppresses} the cancellation of the
 * queries it runs.
 * </p>
 *
 * <p>
 * The cancellation lasts from {@link #start(Statement)} until {@link #close()}, which is called
 * before the statement is closed: a statement is never cancelled after it was closed, and never
 * while the connection runs a later statement.
 * </p>
 */
public final class QueryCancellation implements AutoCloseable {

	private static final QueryCancellation NONE = new QueryCancellation(null, new CancelScope[0]);

	private static final ThreadLocalBinding<Boolean> SUPPRESSED = new ThreadLocalBinding<>();

	private static final int NO_TIMEOUT = 0;

	private final Statement _statement;

	private final CancelScope[] _scopes;

	private final CancelScope.Registration[] _registrations;

	/** Whether {@link #close()} was called; guarded by {@code this}. */
	private boolean _closed;

	private QueryCancellation(Statement statement, CancelScope[] scopes) {
		_statement = statement;
		_scopes = scopes;
		_registrations = new CancelScope.Registration[scopes.length];
	}

	/**
	 * Suppresses the cancellation of the queries the current thread runs, until the returned handle
	 * is closed.
	 *
	 * <p>
	 * For work that must not fail midway because a query is cancelled, e.g. the commit of the
	 * knowledge base: such work sees the cancellation of its scope only where it checks the scope
	 * itself.
	 * </p>
	 */
	public static ThreadLocalBinding<Boolean>.Handle suppress() {
		return SUPPRESSED.bind(Boolean.TRUE);
	}

	/**
	 * Makes the given statement cancellable by the {@link CancelScope}s of the current thread.
	 *
	 * <p>
	 * Called right before the query is executed. Without a scope, or while the cancellation is
	 * {@link #suppress() suppressed}, the result does nothing.
	 * </p>
	 *
	 * @param statement
	 *        The statement about to execute the query.
	 * @return The cancellation, to be {@link #close() closed} before the statement is closed.
	 * @throws RuntimeException
	 *         The {@link CancelScope#checkCancelled() cancellation} of a scope that is already
	 *         cancelled; the query is not to be executed then.
	 * @throws SQLException
	 *         If setting the timeout of the statement fails.
	 */
	public static QueryCancellation start(Statement statement) throws SQLException {
		if (SUPPRESSED.get() != null) {
			return NONE;
		}
		CancelScope[] scopes = scopes();
		if (scopes.length == 0) {
			return NONE;
		}
		for (CancelScope scope : scopes) {
			scope.checkCancelled();
		}
		QueryCancellation result = new QueryCancellation(statement, scopes);
		try {
			result.register();
		} catch (SQLException | RuntimeException | Error ex) {
			result.release();
			throw ex;
		}
		return result;
	}

	private static CancelScope[] scopes() {
		CancelScope general = CancelScope.current();
		CancelScope eval = EvalCancelScope.current();
		if (eval == null || eval == general) {
			return general == null ? NONE._scopes : new CancelScope[] { general };
		}
		if (general == null) {
			return new CancelScope[] { eval };
		}
		return new CancelScope[] { general, eval };
	}

	private void register() throws SQLException {
		setTimeout();
		for (int n = 0; n < _scopes.length; n++) {
			_registrations[n] = _scopes[n].onCancel(this::cancelStatement);
		}
		// A scope cancelled before its listener was registered has not cancelled the statement.
		for (CancelScope scope : _scopes) {
			scope.checkCancelled();
		}
	}

	private void setTimeout() throws SQLException {
		long remaining = Long.MAX_VALUE;
		for (CancelScope scope : _scopes) {
			remaining = Math.min(remaining, scope.getRemainingMillis());
		}
		if (remaining == Long.MAX_VALUE) {
			return;
		}
		// Rounded up, at least one second: zero would mean no timeout. The scope is cancelled at
		// its deadline anyway, the timeout is only the fallback if that cancellation does not reach
		// the database.
		long seconds = Math.max(1, (remaining + 999) / 1000);
		int timeout = (int) Math.min(Integer.MAX_VALUE, seconds);
		try {
			int current = _statement.getQueryTimeout();
			if (current == NO_TIMEOUT || timeout < current) {
				_statement.setQueryTimeout(timeout);
			}
		} catch (SQLFeatureNotSupportedException ex) {
			// The driver offers no timeout, only the cancellation stops the query.
		}
	}

	private void cancelStatement() {
		synchronized (this) {
			if (_closed) {
				// The statement is closed, or about to be: its connection may run another one.
				return;
			}
			try {
				_statement.cancel();
			} catch (SQLException | RuntimeException ex) {
				Logger.info("Cancelling a database query failed.", ex, QueryCancellation.class);
			}
		}
	}

	/**
	 * Reports a failure of the query as the cancellation of a scope, if a scope is cancelled.
	 *
	 * <p>
	 * Returns normally if no scope is cancelled: then the failure is the query's own.
	 * </p>
	 *
	 * @param failure
	 *        The failure of the query.
	 * @throws RuntimeException
	 *         The {@link CancelScope#checkCancelled(Throwable) cancellation} of the first cancelled
	 *         scope, with the failure as its cause.
	 */
	public void checkCancelled(SQLException failure) {
		for (CancelScope scope : _scopes) {
			scope.checkCancelled(failure);
		}
	}

	/**
	 * Ends the cancellation; the statement is not cancelled any more.
	 *
	 * <p>
	 * Waits for a cancellation that is running at this moment, so that the statement can be closed
	 * afterwards. Idempotent.
	 * </p>
	 */
	@Override
	public void close() {
		release();
	}

	/**
	 * Implementation of {@link #close()}, also for the failure of {@link #start(Statement)}, which
	 * returns no cancellation the caller could close.
	 */
	private void release() {
		synchronized (this) {
			_closed = true;
		}
		for (CancelScope.Registration registration : _registrations) {
			if (registration != null) {
				registration.close();
			}
		}
	}

}
