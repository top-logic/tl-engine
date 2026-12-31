/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2.migration.sql;

import java.io.StringWriter;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.LocalTestSetup;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.DBKnowledgeBaseTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.knowledge.event.ChangeSet;
import com.top_logic.knowledge.event.ObjectCreation;
import com.top_logic.knowledge.objects.identifier.ObjectBranchId;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.MOKnowledgeItemImpl;
import com.top_logic.knowledge.service.db2.SequenceTypeProvider;
import com.top_logic.knowledge.service.db2.migration.sql.SQLDumper;
import com.top_logic.util.TLContext;

/**
 * Test of the errors reported by the {@link SQLDumper}.
 */
@SuppressWarnings("javadoc")
public class TestSQLDumper extends AbstractDBKnowledgeBaseTest {

	private static final String UNKNOWN_TYPE = "TestSQLDumperUnknownType";

	@Override
	protected LocalTestSetup createSetup(Test self) {
		DBKnowledgeBaseTestSetup setup = new DBKnowledgeBaseTestSetup(self);
		setup.addAdditionalTypes(SequenceTypeProvider.INSTANCE);
		return setup;
	}

	/**
	 * An object of a type the target does not have is reported with the exception of the type
	 * lookup.
	 */
	public void testUnknownType() throws Exception {
		BufferingProtocol log = dumpObject(new MOKnowledgeItemImpl(UNKNOWN_TYPE));

		assertReported(log, UNKNOWN_TYPE);
		assertInstanceof(log.getFirstProblem(), UnknownTypeException.class);
	}

	/**
	 * An object whose type is not the one of the target is reported with the name of its type.
	 */
	public void testOtherType() throws Exception {
		assertReported(dumpObject(new MOKnowledgeItemImpl(U_NAME)), "Object type '" + U_NAME + "' does not match");
	}

	private static void assertReported(BufferingProtocol log, String text) {
		List<String> errors = log.getErrors();
		assertFalse("No error reported.", errors.isEmpty());
		assertTrue(errors.get(0), errors.get(0).contains(text));
	}

	/**
	 * Writes an unversioned object of the given type to a {@link SQLDumper} for the types of the
	 * {@link #kb()}.
	 *
	 * @return The errors reported.
	 */
	private BufferingProtocol dumpObject(MetaObject type) throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		ConnectionPool pool = KBUtils.getConnectionPool(kb());
		ChangeSet cs = new ChangeSet(Revision.CURRENT_REV);
		cs.addCreation(new ObjectCreation(Revision.CURRENT_REV,
			new ObjectBranchId(TLContext.TRUNK_ID, type, LongID.valueOf(1))));
		try (SQLDumper dumper = new SQLDumper(log, pool, kb().getMORepository(), SQLDumper.DEFAULT_BUFFER_SIZE,
			SQLDumper.createInsertWriter(pool.getSQLDialect(), SQLDumper.DEFAULT_INSERT_CHUNK_SIZE,
				new StringWriter()))) {
			dumper.getUnversionedWriter().write(cs);
		}
		return log;
	}

	public static Test suite() {
		return suiteDefaultDB(TestSQLDumper.class);
	}

}
