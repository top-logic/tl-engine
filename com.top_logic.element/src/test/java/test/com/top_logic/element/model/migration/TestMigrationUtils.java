/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.SQLException;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.service.migration.FailingConnection;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.migration.model.MigrationUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;

/**
 * Test of the {@link MigrationUtils}.
 */
@SuppressWarnings("javadoc")
public class TestMigrationUtils extends BasicTestCase {

	/**
	 * The changed model baseline cannot be stored: The {@link SQLException} is reported.
	 */
	public void testFailureToStoreModel() throws Exception {
		SQLException problem = new SQLException("Simulated failure of the database.");
		BufferingProtocol log = new BufferingProtocol();
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY,
				DynamicModelService.APPLICATION_MODEL_PROPERTY, "<model/>");
			MigrationUtils.modifyTLModel(log, FailingConnection.onPrepare(connection, "UPDATE", problem),
				document -> {
					document.getDocumentElement().setAttribute("changed", "true");
					return true;
				});
		} finally {
			connection.rollback();
			pool.releaseWriteConnection(connection);
		}

		assertTrue("No error reported.", log.hasErrors());
		assertSame(problem, log.getFirstProblem());
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestMigrationUtils.class);
	}

}
