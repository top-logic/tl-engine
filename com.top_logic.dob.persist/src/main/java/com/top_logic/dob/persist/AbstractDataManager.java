/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dob.persist;

import java.sql.SQLException;

import javax.sql.DataSource;

import com.top_logic.basic.TLID;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.sql.CommitContextWrapper;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.DataObject;
import com.top_logic.dob.NamedValues;
import com.top_logic.dob.simple.GenericDataObject;


/**
 * Base class for DB-based {@link DataManager} implementations.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@ServiceDependencies(ConnectionPoolRegistry.Module.class)
public abstract class AbstractDataManager extends DataManager {

	/** Type tag of a stored {@link String} value. */
	protected static final byte STRING_TYPE = 's';

	/** Type tag of a stored {@link Integer} value. */
	protected static final byte INTEGER_TYPE = 'i';

	/** Type tag of a stored {@link Long} value. */
	protected static final byte LONG_TYPE = 'l';

	/** Type tag of a stored {@link Float} value. */
	protected static final byte FLOAT_TYPE = 'f';

	/** Type tag of a stored {@link Double} value. */
	protected static final byte DOUBLE_TYPE = 'd';

	/** Type tag of the stored boolean value <code>true</code>. */
	protected static final byte BOOLEAN_TRUE = 'T';

	/** Type tag of the stored boolean value <code>false</code>. */
	protected static final byte BOOLEAN_FALSE = 'F';

	/** Type tag of a stored date value. */
	protected static final byte DATE_TYPE = 'D';

	/** Type tag of a stored link to another object. */
	protected static final byte LINK_TYPE = 'L';

	/** Type tag of a stored value of an unsupported type. */
	protected static final byte UNKNOWN_TYPE = 'U';

	/** Type tag of a stored <code>null</code> value. */
	protected static final byte NULL_TYPE = 'N';


	/** A {@link DataSource} to fork of new Database Connections */
	protected DataSource dataSource;

	/** The DBHeloper to maneuver around the differnces in these Databases */
	protected DBHelper dbHelper;

	/** The connection pool to access the database. */
	protected final ConnectionPool connectionPool;

	/**
	 * Configuration for {@link AbstractDataManager}.
	 * 
	 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
	 */
	public interface Config extends ServiceConfiguration<AbstractDataManager> {
		/**
		 * Connection Pool.
		 */
		@StringDefault(ConnectionPoolRegistry.DEFAULT_POOL_NAME)
		String getConnectionPool();
	}

	/**
	 * @param context
	 *        {@link InstantiationContext} context to instantiate sub configurations.
	 * @param config
	 *        Configuration for {@link AbstractDataManager}.
	 */
	public AbstractDataManager(InstantiationContext context, Config config) throws SQLException {
		super(context, config);

		this.connectionPool = ConnectionPoolRegistry.getConnectionPool(config.getConnectionPool());
		this.dataSource = connectionPool.getDataSource();
		init();
	}

	/**
	 * Secondary CTor to setup the DBHelper (will setup the first Connection as
	 * well)
	 */
	protected final void init() throws SQLException {
		dbHelper = connectionPool.getSQLDialect();
	}

	@Override
	public final boolean store(DataObject anObject) throws SQLException {
		return inWriteTransaction(context -> optimizedStore(context, anObject));
	}

	/**
	 * Runs the given operation in a transaction of its own and commits it.
	 * 
	 * <p>
	 * If the operation or the commit fails with an exception the {@link DBHelper#canRetry(SQLException)
	 * SQL dialect reports as retryable} (e.g. a deadlock), the transaction is rolled back and the
	 * operation is run again on a new connection, up to {@link DBHelper#retryCount()} attempts.
	 * </p>
	 * 
	 * @param operation
	 *        The operation to run, must not commit itself.
	 * @return The result of the operation.
	 * @throws SQLException
	 *         If the operation fails with a non-retryable exception, or the last attempt fails.
	 */
	protected final boolean inWriteTransaction(WriteOperation operation) throws SQLException {
		int retry = dbHelper.retryCount();
		while (true) {
			PooledConnection connection = connectionPool.borrowWriteConnection();
			try {
				boolean result = operation.run(new CommitContextWrapper(connection));
				connection.commit();
				return result;
			} catch (SQLException ex) {
				if (--retry > 0 && dbHelper.canRetry(ex)) {
					discard(connection, ex);
					continue;
				}
				throw ex;
			} finally {
				connectionPool.releaseWriteConnection(connection);
			}
		}
	}

	private static void discard(PooledConnection connection, SQLException problem) {
		try {
			connection.rollback();
		} catch (SQLException ex) {
			// The connection is closed in any case, which ends its transaction.
		}
		connection.closeConnection(problem);
	}

	@Override
	public final boolean store(DataObject anObject, CommitContext aCache) throws SQLException {
		return optimizedStore(aCache, anObject);
	}

	private boolean optimizedStore(CommitContext context, DataObject anObject) throws SQLException {
		if (anObject instanceof GenericDataObject) {
			return internalStore(context, ((GenericDataObject) anObject).getMetaObjectName(), anObject.getIdentifier(), anObject);
		} else {
			return internalStore(context, anObject.tTable().getName(), anObject.getIdentifier(), anObject);
		}
	}
	
	@Override
	public final boolean storeValues(CommitContext context, String type, TLID id, NamedValues values)
			throws SQLException {
        return internalStore(context, type, id, values);
	}

	/**
	 * Implementation of {@link DataManager#storeValues(CommitContext, String, TLID, NamedValues)}
	 */
	protected abstract boolean internalStore(CommitContext context, String type, TLID id, NamedValues values)
			throws SQLException;


	/**
	 * Operation of {@link AbstractDataManager#inWriteTransaction(WriteOperation)}.
	 */
	@FunctionalInterface
	protected interface WriteOperation {

		/**
		 * Performs the operation in the transaction of the given context.
		 * 
		 * @param context
		 *        The context of the transaction to use, must not be committed by the operation.
		 * @return The result of the operation.
		 */
		boolean run(CommitContext context) throws SQLException;

	}

	@Override
	public void close() {
		// TODO KHA: Why?
		// Ignore.
	}

}
