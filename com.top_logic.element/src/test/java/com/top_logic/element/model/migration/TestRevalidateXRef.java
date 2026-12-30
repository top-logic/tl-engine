/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.model.schema.AbstractColumnAdaptionTest;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.RevisionXref;
import com.top_logic.knowledge.service.migration.MigrationContext;

/**
 * Test of {@link MigrationContext#revalidateXRef(com.top_logic.basic.Log, PooledConnection)}.
 */
@SuppressWarnings("javadoc")
public class TestRevalidateXRef extends AbstractColumnAdaptionTest {

	/** The entries of the {@link RevisionXref} are the ones written by the commits. */
	public void testDeletion() throws Exception {
		start(model(item("", property("text", "String"))));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		ObjectId second = create("second", "Item", Map.of("text", "two"));
		// A revision that only deletes objects of the type.
		inTransaction(() -> object(first, Revision.CURRENT_REV).tDelete());
		set(second, "text", "three");
		inTransaction(() -> object(second, Revision.CURRENT_REV).tDelete());

		List<List<Object>> before = entries();
		assertEquals(5, before.size());
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			BufferingProtocol log = new BufferingProtocol();
			MigrationContext context = new MigrationContext(log, connection);
			context.invalidateXRef((MOStructure) context.getSchemaRepository().getMetaObject(table()));
			context.revalidateXRef(log, connection);
			assertEquals(List.of(), log.getErrors());
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
		assertEquals(before, entries());
	}

	private List<List<Object>> entries() throws SQLException {
		return sql("SELECT " + ref("REV") + ", " + ref("BRANCH") + " FROM " + ref("REVISION_XREF") + " WHERE "
			+ ref("TYPE") + "='" + table() + "' ORDER BY 1, 2");
	}

	public static Test suite() {
		return suite(TestRevalidateXRef.class);
	}

}
