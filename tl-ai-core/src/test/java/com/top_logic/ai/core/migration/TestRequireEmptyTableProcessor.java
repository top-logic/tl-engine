/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import java.sql.SQLException;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.service.migration.FailingConnection;

import com.top_logic.ai.core.migration.RequireEmptyTableProcessor.TableNotEmpty;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Test of the {@link RequireEmptyTableProcessor}.
 */
@SuppressWarnings("javadoc")
public class TestRequireEmptyTableProcessor extends BasicTestCase {

	/**
	 * The rows of the table cannot be counted: The error has the {@link SQLException} as cause.
	 */
	public void testFailureToCountRows() throws Exception {
		SQLException problem = new SQLException("Simulated failure of the database.");
		RequireEmptyTableProcessor.Config config =
			TypedConfiguration.newConfigItem(RequireEmptyTableProcessor.Config.class);
		TypedConfigUtil.setProperty(config, RequireEmptyTableProcessor.Config.TABLE, Person.OBJECT_NAME);
		RequireEmptyTableProcessor processor = TypedConfigUtil.createInstance(config);

		BufferingProtocol log = new BufferingProtocol();
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowWriteConnection();
		TableNotEmpty failure = null;
		try {
			MigrationContext context = new MigrationContext(log, connection);
			processor.doMigration(context, log, FailingConnection.onCreateStatement(connection, problem));
		} catch (TableNotEmpty ex) {
			failure = ex;
		} finally {
			pool.releaseWriteConnection(connection);
		}

		assertNotNull("No failure: " + log.getInfos(), failure);
		assertSame(problem, failure.getCause());
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestRequireEmptyTableProcessor.class));
	}

}
