/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.LocalTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBaseConfiguration;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.SequenceTypeProvider;
import com.top_logic.knowledge.service.db2.migration.KnowledgeBaseDumper;
import com.top_logic.knowledge.service.db2.migration.sql.InsertWriter;
import com.top_logic.knowledge.service.db2.migration.sql.SQLDumper;
import com.top_logic.knowledge.service.migration.DataMigration;
import com.top_logic.knowledge.service.migration.MigrationInfo;

/**
 * Test of dumping and replaying binary values of dynamic attributes with
 * {@link KnowledgeBaseDumper} and {@link SQLDumper}.
 */
@SuppressWarnings("javadoc")
public class TestDumpBinaryValues extends AbstractDBKnowledgeBaseTest {

	private static final String ATTR = "dynBinary";

	private static final String TABLE = AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME;

	@Override
	protected LocalTestSetup createSetup(Test self) {
		DBKnowledgeBaseTestSetup setup = new DBKnowledgeBaseTestSetup(self);
		setup.addAdditionalTypes(SequenceTypeProvider.INSTANCE);
		return setup;
	}

	/**
	 * Each version of a binary value is part of the change sets of the dump, and is inserted once
	 * when the dump is loaded.
	 */
	public void testReplay() throws Exception {
		List<String> expected = createValues();

		String dump = dump();

		assertEquals(expected, replay(dump));
		assertFalse("The values are part of the change sets.", dump.contains("\"" + TABLE + "\""));
	}

	/**
	 * A dump that additionally contains the rows of the table with the binary values is loaded
	 * without duplicate values.
	 */
	public void testReplayWithTableRows() throws Exception {
		List<String> expected = createValues();

		String dump = dump();
		String endTables = "</tables>";
		assertTrue(dump, dump.contains(endTables));
		String rows = "<table name=\"" + TABLE + "\"><row>"
			+ "<prop name=\"" + AbstractFlexDataManager.TYPE_DBNAME + "\" type=\"STRING\" value=\"" + E_NAME
			+ "\"/></row></table>";

		assertEquals(expected, replay(dump.replace(endTables, rows + endTables)));
	}

	/**
	 * The data of a knowledge base used as base line for additional data contains each value once.
	 */
	public void testLoadCurrent() throws Exception {
		List<String> expected = createValues();

		Inserts inserts = new Inserts();
		BufferingProtocol log = new BufferingProtocol();
		ConnectionPool pool = KBUtils.getConnectionPool(kb());
		MORepository types = kb().getMORepository();
		try (SQLDumper dumper = new SQLDumper(log, pool, types, SQLDumper.DEFAULT_BUFFER_SIZE, inserts)) {
			dumper.loadCurrent(kb(), Set.of());
		}

		assertFalse(log.getErrors().toString(), log.hasErrors());
		assertEquals(expected, inserts.rows());
	}

	/**
	 * Creates an object with two versions of a binary value and an unversioned object with a
	 * binary value.
	 *
	 * @return The expected rows, see {@link Inserts#rows()}.
	 */
	private List<String> createValues() throws Exception {
		KnowledgeObject versioned;
		KnowledgeObject unversioned;
		long first;
		try (Transaction tx = kb().beginTransaction()) {
			versioned = newE("e1");
			versioned.setAttributeValue(ATTR, content("first"));
			unversioned = newA(U_NAME, "u1");
			unversioned.setAttributeValue(ATTR, content("unversioned"));
			tx.commit();
			first = tx.getCommitRevision().getCommitNumber();
		}
		long second;
		try (Transaction tx = kb().beginTransaction()) {
			versioned.setAttributeValue(ATTR, content("second"));
			tx.commit();
			second = tx.getCommitRevision().getCommitNumber();
		}
		return List.of(
			E_NAME + " " + versioned.getObjectName() + " " + (second - 1),
			E_NAME + " " + versioned.getObjectName() + " " + Long.MAX_VALUE,
			U_NAME + " " + unversioned.getObjectName() + " " + Long.MAX_VALUE);
	}

	private static BinaryData content(String text) {
		return BinaryDataFactory.createBinaryData(text.getBytes(StandardCharsets.UTF_8), "text/plain", text + ".txt");
	}

	private String dump() throws IOException {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		new KnowledgeBaseDumper(kb()).dump(buffer);
		return buffer.toString(StandardCharsets.UTF_8);
	}

	private List<String> replay(String dump) throws Exception {
		Inserts inserts = new Inserts();
		BufferingProtocol log = new BufferingProtocol();
		new DataMigration(MigrationInfo.NO_MIGRATION).createInsertSQL(log,
			TypedConfiguration.newConfigItem(KnowledgeBaseConfiguration.class), kb().getSchemaSetup(),
			KBUtils.getConnectionPool(kb()), 1L,
			new ByteArrayInputStream(dump.getBytes(StandardCharsets.UTF_8)), inserts);
		assertFalse(log.getErrors().toString(), log.hasErrors());
		return inserts.rows();
	}

	/**
	 * {@link InsertWriter} collecting the rows of the table with the binary values.
	 */
	private static class Inserts implements InsertWriter {

		private final List<String> _rows = new ArrayList<>();

		@Override
		public void appendInsert(DBTable table, List<Object[]> values) {
			if (!TABLE.equals(table.getDBName())) {
				return;
			}
			List<String> columns = table.getColumns().stream().map(DBColumn::getDBName).toList();
			for (Object[] row : values) {
				_rows.add(row[columns.indexOf(AbstractFlexDataManager.TYPE_DBNAME)] + " "
					+ row[columns.indexOf(AbstractFlexDataManager.IDENTIFIER_DBNAME)] + " "
					+ row[columns.indexOf(BasicTypes.REV_MAX_DB_NAME)]);
			}
		}

		/** The type, identifier, and last revision of each inserted value, sorted. */
		List<String> rows() {
			return _rows.stream().sorted().toList();
		}
	}

	public static Test suite() {
		return suiteDefaultDB(TestDumpBinaryValues.class);
	}

}
