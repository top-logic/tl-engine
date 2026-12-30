/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration;

import java.sql.SQLException;

import com.top_logic.basic.Log;
import com.top_logic.basic.db.schema.setup.config.SchemaContributor;
import com.top_logic.basic.sql.PooledConnection;

/**
 * Algorithm that adapts an existing database to a schema change without a configured migration.
 *
 * <p>
 * A {@link SchemaContributor} that adds {@link com.top_logic.dob.schema.config.AttributeConfig#isContributed()
 * contributed} attributes or indexes to the schema is accompanied by an adaption that creates the
 * columns and indexes and moves the existing values.
 * </p>
 *
 * <p>
 * The {@link MigrationService} calls the adaptions before the knowledge base starts, after the
 * configured migrations. Only one node of a cluster does this at the same time.
 * </p>
 *
 * @see MigrationService.Config#getSchemaAdaptions()
 */
public interface SchemaAdaption {

	/**
	 * Whether {@link #apply(MigrationContext, Log, PooledConnection)} may have to change the
	 * database.
	 *
	 * <p>
	 * Called at each start without configured migrations, therefore an implementation must be fast.
	 * The database must not be changed.
	 * </p>
	 */
	boolean isPending(MigrationContext context, Log log, PooledConnection connection) throws SQLException;

	/**
	 * Checks that {@link #apply(MigrationContext, Log, PooledConnection)} can adapt the database
	 * without loss of data.
	 *
	 * <p>
	 * An error reported to the given log stops the start before any automatic change. The database
	 * must not be changed.
	 * </p>
	 */
	void check(MigrationContext context, Log log, PooledConnection connection) throws SQLException;

	/**
	 * Changes the database.
	 *
	 * <p>
	 * The change must be repeatable: after an interruption, it is started again on a database, in
	 * which a part of the tables may have been changed already.
	 * </p>
	 *
	 * <p>
	 * The changes are committed by the caller.
	 * </p>
	 */
	void apply(MigrationContext context, Log log, PooledConnection connection) throws SQLException;

}
