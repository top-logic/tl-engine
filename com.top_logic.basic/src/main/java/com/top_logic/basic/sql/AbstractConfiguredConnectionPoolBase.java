/*
 * SPDX-FileCopyrightText: 2015 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

import javax.sql.DataSource;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Subtypes;
import com.top_logic.basic.config.annotation.Subtypes.Subtype;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.credential.NeededFor;
import com.top_logic.basic.credential.OptionalSecretConfig;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;

/**
 * {@link AbstractConnectionPool} with underlying {@link DataSource}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class AbstractConfiguredConnectionPoolBase extends AbstractConnectionPool {

	/**
	 * Configuration options for an {@link AbstractConfiguredConnectionPool}.
	 */
	public interface Config extends AbstractConnectionPool.Config {

		/**
		 * Settings for the underlying {@link DataSource}.
		 */
		@Name("data-source")
		@ItemDefault
		@ImplementationClassDefault(DefaultDataSourceFactory.class)
		DataSourceConfig getDataSource();

		/**
		 * The SQL dialect to use.
		 * 
		 * <p>
		 * If not given, it is guessed from {@link DatabaseMetaData}.
		 * </p>
		 */
		@Name("sql-dialect")
		PolymorphicConfiguration<? extends DBHelper> getSQLDialect();

		/**
		 * @see #getSQLDialect()
		 */
		void setSQLDialect(PolymorphicConfiguration<? extends DBHelper> value);
	}

	/**
	 * Settings for the pool {@link DataSource}.
	 */
	public interface DataSourceConfig extends PolymorphicConfiguration<DataSourceFactory> {

		/**
		 * The name under which the datasource is looked up from JNDI service.
		 */
		@Name("jndi-name")
		String getJndiName();

		/**
		 * @see #getJndiName()
		 */
		void setJndiName(String value);

		/**
		 * The driver class to create for accessing the database.
		 * 
		 * <p>
		 * Only relevant for non-JNDI datasources.
		 * </p>
		 */
		@Name("driver-class")
		String getDriverClassName();

		/**
		 * @see #getDriverClassName()
		 */
		void setDriverClassName(String value);

		/**
		 * Generic options passed to the database driver.
		 * 
		 * <p>
		 * Only relevant for non-JNDI datasources.
		 * </p>
		 * 
		 * <p>
		 * An option holding a secret, e.g. the database password, is given as
		 * {@link EncryptedDriverOption}. Its value is read from its {@link SecretSource} each time
		 * a new connection is opened:
		 * </p>
		 * 
		 * <pre>
		 * &lt;options&gt;
		 *   &lt;option name="url" value="jdbc:postgresql://db/app" /&gt;
		 *   &lt;option name="user" value="app" /&gt;
		 *   &lt;encrypted-option name="password"&gt;
		 *     &lt;value name="DB_PASSWORD" /&gt;
		 *   &lt;/encrypted-option&gt;
		 * &lt;/options&gt;
		 * </pre>
		 * 
		 * @see #getDriverClassName()
		 */
		@Name("options")
		@Key(AbstractDriverOption.NAME_ATTRIBUTE)
		@Subtypes({
			@Subtype(tag = "option", type = DriverOption.class),
			@Subtype(tag = "encrypted-option", type = EncryptedDriverOption.class),
		})
		Map<String, AbstractDriverOption> getDriverOptions();

		/**
		 * Single database driver option.
		 * 
		 * @see DataSourceConfig#getDriverOptions()
		 */
		@Abstract
		interface AbstractDriverOption extends NamedConfigMandatory {

			/**
			 * Name of the driver option.
			 */
			@Override
			public String getName();

		}

		/**
		 * {@link AbstractDriverOption} with a plain value.
		 */
		interface DriverOption extends AbstractDriverOption {

			/**
			 * Generic value of the driver option.
			 */
			@Name("value")
			String getValue();
		}

		/**
		 * {@link AbstractDriverOption} for passing a secret, e.g. a password.
		 */
		interface EncryptedDriverOption extends AbstractDriverOption, OptionalSecretConfig {

			/**
			 * @see #getValue()
			 */
			String VALUE = "value";

			/**
			 * The source of the secret value of the driver option.
			 * 
			 * <p>
			 * Recommended is a reference to the secret by its name, so that the secret is not part
			 * of the configuration, e.g. <code>&lt;value name="DB_PASSWORD"/&gt;</code>, which the
			 * default secret store reads from the environment variable of that name holding the
			 * plain password.
			 * </p>
			 * 
			 * <p>
			 * The secret is read each time a new connection to the database is opened. A secret its
			 * source does not hold - e.g. a named secret that is not set - leaves the option out of
			 * the driver options, so that the driver behaves as without the option. The log names
			 * the option and the secret, as warning, or as information if the option is marked as
			 * {@link #isOptional() optional}. A secret that is present but cannot be read, e.g. an
			 * empty secret file, fails the connection. Without a value, the option is passed with
			 * an empty value.
			 * </p>
			 */
			@Name(VALUE)
			@Format(SecretSourceFormat.class)
			@NeededFor(SecretPhase.STARTUP)
			PolymorphicConfiguration<? extends SecretSource> getValue();

			/**
			 * @see #getValue()
			 */
			void setValue(PolymorphicConfiguration<? extends SecretSource> value);
		}
	}

	/**
	 * The {@link DataSource} to take {@link Connection} implementations from.
	 */
	private DataSource ds;

	/**
	 * The SQL dialect of the initialized pool, <code>null</code> before the initialization has
	 * succeeded.
	 * 
	 * @see ConnectionPool#getSQLDialect()
	 */
	private volatile DBHelper dbHelper;

	/**
	 * Lock held by the thread initializing the pool.
	 * 
	 * <p>
	 * The initialization uses connections of its own. It therefore never waits for a connection that
	 * is held by a thread waiting for this lock.
	 * </p>
	 */
	private final ReentrantLock _initLock = new ReentrantLock();

	/**
	 * The dialect the {@link #initDBHelper() initialization} in progress has determined so far.
	 */
	private DBHelper _initializingDialect;

	/**
	 * The failure of the last {@link #initDBHelper() initialization}, <code>null</code> if there was
	 * none.
	 */
	private volatile SQLException _initFailure;

	/**
	 * Number of completed {@link #initDBHelper() initializations}, including failed ones.
	 */
	private volatile int _initAttempts;

	/**
	 * Creates a {@link AbstractConfiguredConnectionPoolBase} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AbstractConfiguredConnectionPoolBase(InstantiationContext context, Config config)
			throws ConfigurationException {
		super(context, config);

		this.ds = context.getInstance(config.getDataSource()).createDataSource(context);
	}

	AbstractConfiguredConnectionPoolBase(DataSource aDs, DBHelper sqlDialect, Config config) {
		super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		if (aDs == null) {
			throw new IllegalArgumentException("Data source must be given.");
		}

		this.ds = aDs;
		this.dbHelper = sqlDialect;
	}

	@Override
	public DataSource getDataSource() {
		return ds;
	}

	@Override
	public DBHelper getSQLDialect() throws SQLException {
		DBHelper result = dbHelper;
		if (result != null) {
			return result;
		}

		int attemptsBefore = _initAttempts;
		_initLock.lock();
		try {
			if (_initLock.getHoldCount() > 1) {
				// Called by the initialization itself.
				if (_initializingDialect == null) {
					throw new IllegalStateException("The SQL dialect is not yet determined.");
				}
				return _initializingDialect;
			}
			if (dbHelper == null) {
				if (_initAttempts != attemptsBefore) {
					// Another thread failed, while this one was waiting. Do not let all waiting threads
					// try one after the other.
					checkInitialization();
				}
				initDBHelper();
			}
			return dbHelper;
		} finally {
			_initLock.unlock();
		}
	}

	/**
	 * Initializes this pool, if this has not yet happened.
	 * 
	 * <p>
	 * Must be called before a connection is taken from this pool, so that the database is prepared
	 * before the application uses it.
	 * </p>
	 * 
	 * <p>
	 * A failure is not reported here, but by {@link #checkInitialization()}, when the connection is
	 * used.
	 * </p>
	 */
	final void ensureInitialized() {
		if (dbHelper != null || ds == null || _initLock.isHeldByCurrentThread()) {
			return;
		}
		try {
			getSQLDialect();
		} catch (SQLException ex) {
			Logger.debug("Initialization of connection pool '" + getName() + "' failed.", ex,
				AbstractConfiguredConnectionPoolBase.class);
		}
	}

	/**
	 * Whether the dialect is known and the database is prepared.
	 */
	final boolean isInitialized() {
		return dbHelper != null;
	}

	/**
	 * Reports the failure of the last initialization, if this pool is still not initialized.
	 * 
	 * @throws SQLException
	 *         If the initialization has failed.
	 */
	final void checkInitialization() throws SQLException {
		if (dbHelper != null || _initLock.isHeldByCurrentThread() && _initializingDialect != null) {
			return;
		}
		SQLException failure = _initFailure;
		if (failure != null) {
			throw new SQLException(
				"Initialization of connection pool '" + getName() + "' failed: " + failure.getMessage(),
				failure.getSQLState(), failure.getErrorCode(), failure);
		}
	}

	@Override
	protected void initDBHelper() throws SQLException {
		_initLock.lock();
		try {
			dbHelper = null;
			dbHelper = determineAndPrepare();
			_initFailure = null;
		} catch (SQLException ex) {
			_initFailure = ex;
			throw ex;
		} finally {
			_initializingDialect = null;
			_initAttempts++;
			_initLock.unlock();
		}
	}

	/**
	 * Determines the dialect and prepares the database.
	 * 
	 * <p>
	 * The connections used are not taken from the pool and are closed at the end: A dialect may need
	 * to be the only user of the database for its preparation.
	 * </p>
	 */
	private DBHelper determineAndPrepare() throws SQLException {
		DBHelper result;
		PolymorphicConfiguration<? extends DBHelper> sqlDialectConfig = config().getSQLDialect();
		if (sqlDialectConfig != null) {
			result =
				SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(sqlDialectConfig);
		} else {
			result = null;
		}

		if (result == null || result.getConfig().getAdjustFromConnection()) {
			PooledConnectionImpl readConnection = createInitConnection(true);
			try {
				if (result == null) {
					result = DBHelper.getDBHelper(readConnection);
				}
				if (result.getConfig().getAdjustFromConnection()) {
					result = result.init(readConnection);
				}
				result.check(readConnection);
			} finally {
				closeInitConnection(readConnection);
			}
		}

		_initializingDialect = result;

		// After the dialect is known and checked, prepare the database for the generated SQL, e.g.
		// create the case-insensitive collation that non-binary string columns rely on
		// (PostgreSQL). This runs once per connection pool on a write connection (DDL), so every
		// table-creation path - including tests and low-level DDL that bypass the schema setup -
		// finds the required database objects. It is a no-op for dialects that need no preparation.
		PooledConnectionImpl writeConnection = createInitConnection(false);
		try {
			result.prepareDatabase(writeConnection);
			writeConnection.commit();
		} finally {
			closeInitConnection(writeConnection);
		}
		return result;
	}

	/**
	 * Creates a connection for the {@link #initDBHelper() initialization} that does not belong to the
	 * connections handed out by this pool.
	 * 
	 * @param readOnly
	 *        Whether the connection is only used for reading.
	 */
	PooledConnectionImpl createInitConnection(boolean readOnly) {
		PooledConnectionImpl connection =
			new PooledConnectionImpl(this, Connection.TRANSACTION_READ_COMMITTED, readOnly, readOnly);
		connection.activate();
		return connection;
	}

	private static void closeInitConnection(PooledConnectionImpl connection) {
		connection.closeConnection(null);
		connection.deactivate();
	}

	private Config config() {
		return (Config) getConfig();
	}

	@Override
	public void close() {
		ds = null;
		dbHelper = null;
	}

}
