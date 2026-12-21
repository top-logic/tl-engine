/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.element.model.migration.AbstractLinkTableMigrationTest;

import com.top_logic.basic.LongID;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.element.model.i18n.I18NAttributeStorage;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link ChangeConcreteToDefinitionId} on the table of {@link I18NAttributeStorage}.
 */
@SuppressWarnings("javadoc")
public class TestChangeConcreteToDefinitionId extends AbstractLinkTableMigrationTest {

	private static final String TABLE = I18NAttributeStorage.I18N_STORAGE_KO_TYPE;

	private static final String PROCESSOR =
		"<processor class='" + ChangeConcreteToDefinitionId.class.getName() + "' table='" + TABLE
			+ "' part-column='" + I18NAttributeStorage.META_ATTRIBUTE_ATTRIBUTE_NAME
			+ "' id-columns='OBJECT_ID, LANG'/>";

	/**
	 * A row of an overriding attribute refers to the definition afterwards. Its life time ends where
	 * the one of the next row of the same value starts.
	 */
	public void testReplaceByDefinition() throws Exception {
		TLStructuredTypePart override = findOverride();
		long concreteId = id(override);
		long definitionId = id(override.getDefinition());

		long object = FIRST_ID + 100;
		long otherObject = FIRST_ID + 101;
		insertTranslation(FIRST_ID + 1, 1, MAX, object, concreteId);
		insertTranslation(FIRST_ID + 2, 5, MAX, object, definitionId);
		insertTranslation(FIRST_ID + 3, 1, MAX, otherObject, concreteId);

		migrate(processors(migration(PROCESSOR)), null);

		assertEquals(
			List.of(row(FIRST_ID + 1, 1, 4), row(FIRST_ID + 2, 5, MAX), row(FIRST_ID + 3, 1, MAX)),
			rows(TABLE));
		assertEquals(List.of(definitionId, definitionId, definitionId), attributes());
	}

	private static TLStructuredTypePart findOverride() {
		for (TLModule module : ModelService.getApplicationModel().getModules()) {
			for (TLType type : module.getTypes()) {
				if (type instanceof TLClass) {
					for (TLStructuredTypePart part : ((TLClass) type).getLocalParts()) {
						if (part.getDefinition() != part) {
							return part;
						}
					}
				}
			}
		}
		throw new AssertionError("No overriding attribute in the application model.");
	}

	private static long id(TLStructuredTypePart part) {
		return ((LongID) part.tId().getObjectName()).longValue();
	}

	private void insertTranslation(long id, long revMin, long revMax, long object, long attribute)
			throws SQLException {
		MOClass table = table(TABLE);
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, revMax);
		values.put(BasicTypes.REV_CREATE_DB_NAME, revMin);
		values.put(BasicTypes.BRANCH_DB_NAME, 1L);
		putReference(values, (MOReference) table.getAttribute(I18NAttributeStorage.OBJECT_ATTRIBUTE_NAME),
			ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE, object, 0);
		putReference(values, attributeReference(table), ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE, attribute, 0);
		values.put(table.getAttribute(I18NAttributeStorage.LANGUAGE_ATTRIBUTE_NAME).getDbMapping()[0].getDBName(),
			"en");
		insertRow(TABLE, values);
	}

	private static MOReference attributeReference(MOClass table) {
		return (MOReference) table.getAttribute(I18NAttributeStorage.META_ATTRIBUTE_ATTRIBUTE_NAME);
	}

	/**
	 * The attributes the rows of the test refer to, ordered by the identifier of the row.
	 */
	private static List<Long> attributes() throws SQLException {
		MOClass table = table(TABLE);
		List<Long> result = new ArrayList<>();
		PooledConnection connection = pool().borrowReadConnection();
		try (Statement statement = connection.createStatement()) {
			DBHelper sqlDialect = connection.getSQLDialect();
			String id = sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME);
			try (ResultSet rows = statement.executeQuery("SELECT "
				+ sqlDialect.columnRef(attributeReference(table).getColumn(ReferencePart.name).getDBName()) + " FROM "
				+ sqlDialect.tableRef(table.getDBMapping().getDBName()) + " WHERE " + id + " >= " + FIRST_ID
				+ " ORDER BY " + id)) {
				while (rows.next()) {
					result.add(rows.getLong(1));
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		return result;
	}

	public static Test suite() {
		return suite(TestChangeConcreteToDefinitionId.class);
	}

}
