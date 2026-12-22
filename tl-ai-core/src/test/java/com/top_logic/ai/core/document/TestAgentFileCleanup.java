/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ReflectionUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.basic.LongID;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.sql.DBTableMetaObject;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.db2.HistoryCleanup;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the content of a deleted {@link AgentFile} leaves the database with the cleanup of the
 * unversioned types, and that the content of a file in use stays.
 */
public class TestAgentFileCleanup extends BasicTestCase {

	/** Deletes one of two files and runs the cleanup of the unversioned types. */
	public void testContentOfDeletedFileIsRemoved() throws Exception {
		Person owner = TestPerson.createPerson("agent-file-cleanup");
		AgentFile deleted = agentFile(owner);
		AgentFile kept = agentFile(owner);
		long deletedId = objectId(deleted);
		long keptId = objectId(kept);
		DBTableMetaObject table = (DBTableMetaObject) deleted.tTable();
		assertEquals("The content is stored.", 1, contentRows(deletedId));

		deleteWithContent(deleted);

		assertEquals("The object is removed.", 0, objectRows(table, deletedId));
		assertEquals("Its content is removed.", 0, contentRows(deletedId));
		assertEquals(1, objectRows(table, keptId));
		assertEquals(1, contentRows(keptId));
	}

	/**
	 * Deletes the given file and runs the cleanup that removes its content from the database.
	 */
	public static void deleteWithContent(AgentFile file) throws Exception {
		DBKnowledgeBase kb = (DBKnowledgeBase) PersistencyLayer.getKnowledgeBase();
		DBTableMetaObject table = (DBTableMetaObject) file.tTable();
		HistoryCleanup cleanup = new HistoryCleanup(new AssertProtocol(), kb, List.of(table));
		// In cluster mode the cleanup registers its revision, as its scheduler handle does when started.
		ReflectionUtils.executeMethod(cleanup, "initTable", new Class[0], new Object[0]);
		try {
			try (Transaction tx = kb.beginTransaction()) {
				file.tDelete();
				tx.commit();
			}
			cleanup.run();
		} finally {
			ReflectionUtils.executeMethod(cleanup, "cleanupTable", new Class[0], new Object[0]);
		}
	}

	private static AgentFile agentFile(Person owner) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			AgentFile result = AgentFile.create(owner, "notes.txt", BinaryDataFactory.createBinaryData(
				"Hello".getBytes(StandardCharsets.UTF_8), "text/plain", "notes.txt"), null);
			tx.commit();
			return result;
		}
	}

	private static long objectId(AgentFile file) {
		return ((LongID) file.tIdLocal()).longValue();
	}

	private static int objectRows(DBTableMetaObject table, long id) throws SQLException {
		return count(table.getDBName(), pool().getSQLDialect().columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = " + id);
	}

	private static int contentRows(long id) throws SQLException {
		DBHelper sqlDialect = pool().getSQLDialect();
		return count(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME,
			sqlDialect.columnRef(AbstractFlexDataManager.TYPE_DBNAME) + " = '" + AgentFile.TABLE_NAME + "' AND "
				+ sqlDialect.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + " = " + id);
	}

	private static int count(String table, String where) throws SQLException {
		ConnectionPool pool = pool();
		PooledConnection connection = pool.borrowReadConnection();
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery(
					"SELECT COUNT(*) FROM " + connection.getSQLDialect().tableRef(table) + " WHERE " + where)) {
			assertTrue(result.next());
			return result.getInt(1);
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	private static ConnectionPool pool() {
		return KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
	}

	/**
	 * The model and the accounts owning the files.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAgentFileCleanup.class), ModelService.Module.INSTANCE));
	}

}
