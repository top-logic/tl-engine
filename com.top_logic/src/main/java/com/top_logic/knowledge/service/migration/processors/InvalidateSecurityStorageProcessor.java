/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;

/**
 * {@link MigrationProcessor} invalidating the {@link SecurityStorage}: it marks the storage as
 * dirty, so that it is rebuilt when the application starts.
 *
 * <p>
 * A migration uses this processor, when the roles stored in the security storage may be wrong
 * after the update, e.g. because the update fixes how the stored roles are computed. The processor
 * inserts the {@link SecurityStorage#DIRTY_FLAG dirty flag}. At the end of the startup, the access
 * manager finds the storage {@link SecurityStorage#isDirty() dirty} and rebuilds it, according to
 * its configuration either during the startup or afterwards.
 * </p>
 *
 * <p>
 * Nothing is done, if the security storage table does not exist or the flag is already set.
 * </p>
 */
public class InvalidateSecurityStorageProcessor extends AbstractConfiguredInstance<InvalidateSecurityStorageProcessor.Config>
		implements MigrationProcessor {

	/**
	 * Configuration options of {@link InvalidateSecurityStorageProcessor}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<InvalidateSecurityStorageProcessor> {

		/**
		 * Tag name of {@link Config} in a migration script.
		 */
		String TAG_NAME = "invalidate-security-storage";

	}

	/**
	 * Creates a {@link InvalidateSecurityStorageProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public InvalidateSecurityStorageProcessor(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		try {
			if (!DBSchemaUtils.exists(connection, SecurityStorage.TABLE_NAME)) {
				log.info("No security storage table, nothing to mark dirty.");
				return;
			}
			DBHelper sql = connection.getSQLDialect();
			String table = sql.tableRef(SecurityStorage.TABLE_NAME);
			String condition = " WHERE " + sql.columnRef(SecurityStorage.ATTRIBUTE_GROUP) + "=? AND "
				+ sql.columnRef(SecurityStorage.ATTRIBUTE_BUSINESS_OBJECT) + "=? AND "
				+ sql.columnRef(SecurityStorage.ATTRIBUTE_ROLE) + "=? AND "
				+ sql.columnRef(SecurityStorage.ATTRIBUTE_REASON) + "=?";
			if (hasDirtyFlag(connection, "SELECT 1 FROM " + table + condition)) {
				log.info("Security storage is already marked dirty.");
				return;
			}
			String insert = "INSERT INTO " + table + " ("
				+ sql.columnRef(SecurityStorage.ATTRIBUTE_GROUP) + ", "
				+ sql.columnRef(SecurityStorage.ATTRIBUTE_BUSINESS_OBJECT) + ", "
				+ sql.columnRef(SecurityStorage.ATTRIBUTE_ROLE) + ", "
				+ sql.columnRef(SecurityStorage.ATTRIBUTE_REASON) + ") VALUES (?, ?, ?, ?)";
			try (PreparedStatement statement = connection.prepareStatement(insert)) {
				setDirtyFlag(statement);
				statement.executeUpdate();
			}
			log.info("Marked security storage dirty, it is rebuilt at the next startup.");
		} catch (SQLException ex) {
			log.error("Unable to mark the security storage dirty.", ex);
		}
	}

	private static boolean hasDirtyFlag(PooledConnection connection, String query) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(query)) {
			setDirtyFlag(statement);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	private static void setDirtyFlag(PreparedStatement statement) throws SQLException {
		Object[] flag = SecurityStorage.DIRTY_FLAG;
		for (int n = 0; n < flag.length; n++) {
			statement.setObject(n + 1, flag[n]);
		}
	}

}
