/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.element.meta.kbbased.filtergen.EmptyGenerator;
import com.top_logic.element.model.migration.model.AddTLAnnotations;
import com.top_logic.element.model.migration.model.RemoveTLAnnotations;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.internal.PersistentModelPart;

/**
 * Tests {@link RemoveTLAnnotations} for given values of an annotation and {@link AddTLAnnotations}
 * for a missing annotation.
 */
@SuppressWarnings("javadoc")
public class TestConditionalAnnotations extends AbstractLinkTableMigrationTest {

	public static class FirstOptions extends EmptyGenerator {
		// Only the class name is stored.
	}

	public static class SecondOptions extends EmptyGenerator {
		// Only the class name is stored.
	}

	private static final String PART = "tl.folder:WebFolder#description";

	private static final String FIRST = FirstOptions.class.getName();

	private static final String SECOND = SecondOptions.class.getName();

	private String _baseline;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_baseline = readBaseline();
	}

	@Override
	protected void tearDown() throws Exception {
		run(remove(""));
		storeBaseline(_baseline);
		super.tearDown();
	}

	public void testRemovesEqualValue() throws Exception {
		run(add(FIRST, false));
		assertStored(true, FIRST);

		run(remove(options(FIRST)));
		assertStored(false, FIRST);
	}

	public void testKeepsOtherValue() throws Exception {
		run(add(FIRST, false));

		run(remove(options(SECOND)));
		assertStored(true, FIRST);
	}

	public void testRemovesAnyValue() throws Exception {
		run(add(FIRST, false));

		run(remove(""));
		assertStored(false, FIRST);
	}

	public void testAddsOnlyIfAbsent() throws Exception {
		run(add(FIRST, true));
		assertStored(true, FIRST);

		run(add(SECOND, true));
		assertStored(true, FIRST);
		assertStored(false, SECOND);

		run(add(SECOND, false));
		assertStored(false, FIRST);
		assertStored(true, SECOND);
	}

	private void run(String processor) throws Exception {
		migrate(processors(migration(processor)), null);
	}

	private static String add(String generator, boolean onlyIfAbsent) {
		return "<add-annotations name=\"" + PART + "\" only-if-absent=\"" + onlyIfAbsent + "\"><annotations>"
			+ options(generator) + "</annotations></add-annotations>";
	}

	private static String remove(String value) {
		return "<remove-annotations name=\"" + PART + "\"><annotation class=\"" + TLOptions.class.getName() + "\">"
			+ (value.isEmpty() ? "" : "<annotations>" + value + "</annotations>") + "</annotation></remove-annotations>";
	}

	private static String options(String generator) {
		return "<options><generator class=\"" + generator + "\"/></options>";
	}

	/** Checks the annotations in the model table and in the model baseline. */
	private void assertStored(boolean expected, String generator) throws Exception {
		assertEquals(expected, storedAnnotations().stream().anyMatch(annotations -> annotations.contains(generator)));
		assertEquals(expected, readBaseline().contains(generator));
	}

	private static List<String> storedAnnotations() throws Exception {
		PooledConnection connection = pool().borrowReadConnection();
		try (Statement statement = connection.createStatement()) {
			DBHelper sqlDialect = connection.getSQLDialect();
			var mapping = table(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE);
			String column = mapping.getAttribute(PersistentModelPart.ANNOTATIONS_MO_ATTRIBUTE).getDbMapping()[0].getDBName();
			List<String> result = new ArrayList<>();
			try (ResultSet rows = statement.executeQuery("SELECT " + sqlDialect.columnRef(column) + " FROM "
				+ sqlDialect.tableRef(mapping.getDBMapping().getDBName()))) {
				while (rows.next()) {
					String annotations = rows.getString(1);
					if (annotations != null) {
						result.add(annotations);
					}
				}
			}
			return result;
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	public static Test suite() {
		return suite(TestConditionalAnnotations.class);
	}

}
