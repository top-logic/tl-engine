/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.SQLException;
import java.text.ParseException;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.migration.FailingConnection;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.element.model.migration.model.CreateTLObjectProcessor;
import com.top_logic.element.model.migration.model.UpdateTLObjectProcessor;
import com.top_logic.element.model.migration.model.refactor.InvertLinkTableProcessor;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;

/**
 * Test that a failing {@link MigrationProcessor} reports the exception that is the reason of its
 * failure, so that the exception terminating the start names it as cause.
 */
@SuppressWarnings("javadoc")
public class TestReportedMigrationProblems extends AbstractDBKnowledgeBaseTest {

	/**
	 * The links to invert cannot be read.
	 */
	public void testInvertLinkTable() throws Exception {
		InvertLinkTableProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(InvertLinkTableProcessor.Config.class);
		config.setTable(AB_NAME);
		InvertLinkTableProcessor processor = TypedConfigUtil.createInstance(config);

		SQLException problem = new SQLException("Simulated failure of the database.");
		BufferingProtocol log = new BufferingProtocol();
		ConnectionPool pool = KBUtils.getConnectionPool(kb());
		PooledConnection connection = pool.borrowReadConnection();
		try {
			MigrationContext context = new MigrationContext(log, connection) {
				@Override
				public MORepository getPersistentRepository() {
					return kb().getMORepository();
				}
			};
			processor.doMigration(context, log, FailingConnection.onPrepare(connection, "SELECT", problem));
		} finally {
			pool.releaseReadConnection(connection);
		}

		assertReason(SQLException.class, log);
	}

	/**
	 * A value of the object to create cannot be parsed.
	 */
	public void testCreateObject() {
		CreateTLObjectProcessor.Config config = TypedConfiguration.newConfigItem(CreateTLObjectProcessor.Config.class);
		config.getValues().add(invalidValue());

		assertReportsParseException(config);
	}

	/**
	 * A value of the object to update cannot be parsed.
	 */
	public void testUpdateObject() {
		UpdateTLObjectProcessor.Config config = TypedConfiguration.newConfigItem(UpdateTLObjectProcessor.Config.class);
		config.getValues().add(invalidValue());

		assertReportsParseException(config);
	}

	private static CreateTLObjectProcessor.Value invalidValue() {
		CreateTLObjectProcessor.Value value = TypedConfiguration.newConfigItem(CreateTLObjectProcessor.Value.class);
		value.setColumn("column");
		value.setColumnType(DBType.DATE);
		value.setValue("no date");
		return value;
	}

	private static void assertReportsParseException(PolymorphicConfiguration<?> config) {
		BufferingProtocol log = new BufferingProtocol();
		new DefaultInstantiationContext(log).getInstance(config);

		assertReason(ParseException.class, log);
	}

	private static void assertReason(Class<? extends Exception> expected, BufferingProtocol log) {
		assertTrue("No error reported.", log.hasErrors());
		assertTrue("Reason not reported: " + log.getFirstProblem(),
			ExceptionUtil.getCauseChain(log.getFirstProblem()).stream().anyMatch(expected::isInstance));
	}

	public static Test suite() {
		return suiteDefaultDB(TestReportedMigrationProblems.class);
	}

}
