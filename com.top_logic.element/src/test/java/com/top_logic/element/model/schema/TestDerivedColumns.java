/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.service.db2.H2QueryPlans;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.DateUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.meta.form.constraint.ColumnSizeCheck;
import com.top_logic.element.meta.form.constraint.I18NConstants;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.config.annotation.WithDBIndex;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of storing values in the columns that {@link WithDBColumns} requests, in a database that is
 * set up with the annotated model.
 */
@SuppressWarnings("javadoc")
public class TestDerivedColumns extends BasicTestCase {

	private static final Class<TestDerivedColumns> THIS_CLASS = TestDerivedColumns.class;

	private static final String ITEM = "TestDerivedColumns:Item";

	/** Type with a table that is not declared. */
	private static final String SPECIAL_ITEM = "TestDerivedColumns:SpecialItem";

	private static final Date DAY = DateUtil.createDate(2026, 0, 15);

	private static final Map<String, Object> VALUES = Map.of(
		"text", "some text",
		"shortName", "a name",
		"number", 42,
		"small", 1234,
		"tiny", 12,
		"flag", true,
		"day", DAY,
		"values", List.of(1L, 2L));

	private TLObject _item;

	@Override
	protected void tearDown() throws Exception {
		if (_item != null) {
			inTransaction(() -> _item.tDelete());
		}
		super.tearDown();
	}

	public void testItem() throws Exception {
		doTest(ITEM);
	}

	public void testSpecialItem() throws Exception {
		doTest(SPECIAL_ITEM);
	}

	private void doTest(String typeName) throws Exception {
		create(typeName);
		inTransaction(() -> {
			VALUES.forEach(_item::tUpdateByName);
			_item.tUpdateByName("flex", "flex value");
		});
		Revision created = HistoryUtils.getLastRevision();
		assertValues(_item);
		assertEquals(Set.of("flex"), flexAttributes());
		assertEquals("some text", columnValue("TEXT"));
		assertEquals("a name", columnValue("itemName"));
		assertEquals(42, ((Number) columnValue("NUMBER")).intValue());
		assertEquals(1234, ((Number) columnValue("SMALL")).intValue());
		assertEquals(12, ((Number) columnValue("TINY")).intValue());

		inTransaction(() -> {
			_item.tUpdateByName("text", "changed");
			_item.tUpdateByName("number", null);
		});
		assertEquals("changed", columnValue("TEXT"));
		assertNull(columnValue("NUMBER"));
		assertEquals(Set.of("flex"), flexAttributes());

		// Load all values from the database.
		PersistencyLayer.getKnowledgeBase().refetch();
		assertEquals("changed", _item.tValueByName("text"));
		assertValues(WrapperHistoryUtils.getWrapper(created, _item));
	}

	/** Searching objects by the value of the column. */
	public void testSearch() throws Exception {
		create(ITEM);
		inTransaction(() -> _item.tUpdateByName("shortName", "wanted"));

		MOClass table = table(ITEM);
		assertEquals("itemName", table.getAttribute("itemName").getName());
		assertEquals(_item.tHandle(),
			PersistencyLayer.getKnowledgeBase().getObjectByAttribute(table.getName(), "itemName", "wanted"));
	}

	/** The search by the value of a column uses the index requested by {@link WithDBIndex}. */
	public void testIndexUsage() throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		ConnectionPool pool = KBUtils.getConnectionPool(kb);
		if (!H2QueryPlans.isSupported(pool)) {
			return;
		}
		List<TLObject> items = new ArrayList<>();
		inTransaction(() -> {
			for (int n = 0; n < 300; n++) {
				TLObject item = DynamicModelService.getInstance().createObject(type(ITEM));
				item.tUpdateByName("shortName", "name" + n);
				item.tUpdateByName("text", "text" + n);
				item.tUpdateByName("number", n);
				items.add(item);
			}
		});
		try {
			assertIndexUsed(pool, "itemName", "name42", items.get(42), 3);
			assertIndexUsed(pool, "number", 42, items.get(42), 3);

			// Without index, the table is read until the object is found.
			assertTrue(H2QueryPlans.scanCount(searchPlan(pool, "text", "text42", items.get(42))) > 42);
		} finally {
			inTransaction(() -> items.forEach(TLObject::tDelete));
		}
	}

	private void assertIndexUsed(ConnectionPool pool, String attribute, Object value, TLObject expected, int maxRows)
			throws Exception {
		String plan = searchPlan(pool, attribute, value, expected);
		String column = table(ITEM).getAttribute(attribute).getDbMapping()[0].getDBName();
		String condition = H2QueryPlans.indexCondition(plan);
		assertTrue(plan, condition.contains(table(ITEM).getDBMapping().getDBName() + "_" + column));
		assertTrue(plan, condition.contains(column + "\" = ") || condition.contains(column + " = "));
		assertTrue(plan, H2QueryPlans.scanCount(plan) <= maxRows);
	}

	private String searchPlan(ConnectionPool pool, String attribute, Object value, TLObject expected)
			throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		MOClass table = table(ITEM);
		String column = table.getAttribute(attribute).getDbMapping()[0].getDBName();
		try (H2QueryPlans plans = new H2QueryPlans(pool)) {
			assertEquals(expected.tHandle(),
				kb.getObjectByAttribute(table.getName(), attribute, value));
			// Without a branch column, the requested branch is compared with the trunk.
			Long trunk = HistoryUtils.getTrunk().getBranchId();
			String plan = plans.explain(sql -> sql.startsWith("SELECT")
				&& sql.contains("FROM \"" + table.getDBMapping().getDBName() + "\"")
				&& sql.substring(sql.indexOf("WHERE")).contains(column),
				Revision.CURRENT_REV, Revision.CURRENT_REV, trunk, trunk, value);
			Logger.info("Search by '" + attribute + "': " + plan, TestDerivedColumns.class);
			return plan;
		}
	}

	/** The columns of the inherited properties are part of the derived table. */
	public void testTables() throws Exception {
		assertNotNull(table(ITEM).getAttributeOrNull("text"));
		assertNull(table(ITEM).getAttributeOrNull("extra"));
		assertNull(table(ITEM).getAttributeOrNull("flex"));
		assertNull(table(ITEM).getAttributeOrNull("shortName"));
		assertNotNull(table(SPECIAL_ITEM).getAttributeOrNull("text"));
		assertNotNull(table(SPECIAL_ITEM).getAttributeOrNull("extra"));

		BufferingProtocol log = new BufferingProtocol();
		KBSchemaUtil.checkTables(log, PersistencyLayer.getKnowledgeBase());
		assertEquals(List.of(), log.getErrors());
	}

	/** Resolving the schema repeatedly delivers the same definitions. */
	public void testResolve() {
		SchemaSetup first = KBUtils.getSchemaConfigResolved(SchemaConfiguration.DEFAULT_NAME);
		SchemaSetup second = KBUtils.getSchemaConfigResolved(SchemaConfiguration.DEFAULT_NAME);
		assertTrue(first.getConfig().getContributors().isEmpty());
		assertEquals(first.getConfig().toString(), second.getConfig().toString());
	}

	/** The size of the column limits the values in a form. */
	public void testColumnSize() {
		create(ITEM);
		TLStructuredTypePart name = _item.tType().getPart("shortName");
		TLStructuredTypePart flex = _item.tType().getPart("flex");
		inTransaction(() -> {
			_item.tUpdateByName("shortName", "x".repeat(255));
			_item.tUpdateByName("flex", "x".repeat(5000));
		});
		assertEquals(255, ColumnSizeCheck.getMaxLength(_item.tType(), name));
		assertNull(ColumnSizeCheck.INSTANCE.check(_item, name));
		assertEquals(Integer.MAX_VALUE, ColumnSizeCheck.getMaxLength(_item.tType(), flex));
		assertNull(ColumnSizeCheck.INSTANCE.check(_item, flex));
	}

	/** A text that is too long is rejected in a form, before it is stored. */
	public void testFormValidation() {
		TLObject input = TransientObjectFactory.INSTANCE.createObject(type(ITEM));
		TLStructuredTypePart name = input.tType().getPart("shortName");
		TLStructuredTypePart flex = input.tType().getPart("flex");
		FormValidationModel form = new FormValidationModel();
		form.addOverlay(input, null);
		assertTrue(form.isValid());

		input.tUpdate(flex, "x".repeat(5000));
		form.onValueChanged(input, flex);
		assertTrue(form.isValid());

		input.tUpdate(name, "x".repeat(256));
		form.onValueChanged(input, name);
		assertEquals(List.of(I18NConstants.ERROR_STRING_TOO_LONG__MAX_ACTUAL.fill(255, 256)),
			form.getValidation(input, name).getErrors());

		input.tUpdate(name, "x".repeat(255));
		form.onValueChanged(input, name);
		assertTrue(form.isValid());
	}

	/** Without the requested column in the table, the value is stored like without annotation. */
	public void testMissingColumn() throws Exception {
		create(ITEM);
		TLClass type = type(ITEM);
		inTransaction(() -> {
			TLProperty late = TLModelUtil.addProperty(type, "late", (TLType) TLModelUtil.findType("tl.core:Name"));
			WithDBColumns annotation = TypedConfiguration.newConfigItem(WithDBColumns.class);
			annotation.setName("LATE_COLUMN");
			late.setAnnotation(annotation);
		});
		TLStructuredTypePart late = type.getPart("late");
		try {
			String text = "x".repeat(1000);
			inTransaction(() -> _item.tUpdate(late, text));
			assertEquals(text, _item.tValue(late));
			assertEquals(Set.of("late"), flexAttributes());
			assertEquals(Integer.MAX_VALUE, ColumnSizeCheck.getMaxLength(type, late));
			assertNull(ColumnSizeCheck.INSTANCE.check(_item, late));
		} finally {
			inTransaction(late::tDelete);
		}
	}

	private void create(String typeName) {
		inTransaction(() -> _item = DynamicModelService.getInstance().createObject(type(typeName)));
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	private static MOClass table(String typeName) {
		MetaObject result = PersistencyLayer.getKnowledgeBase().getMORepository()
			.getMetaObject(TLAnnotations.getTable(type(typeName)));
		return (MOClass) result;
	}

	private static void assertValues(TLObject item) {
		VALUES.forEach((name, value) -> assertEquals(name, value, item.tValueByName(name)));
	}

	/** The value in the current row of the item. */
	private Object columnValue(String column) throws Exception {
		String tableName = ((MOClass) _item.tTable()).getDBMapping().getDBName();
		return query(tableName, column, result -> {
			assertTrue(result.next());
			Object value = result.getObject(1);
			assertFalse(result.next());
			return value;
		});
	}

	/** The attributes of the item with a value in the current rows of the flex table. */
	private Set<String> flexAttributes() throws Exception {
		return query(AbstractFlexDataManager.FLEX_DATA_DB_NAME, AbstractFlexDataManager.ATTRIBUTE_DBNAME, result -> {
			Set<String> attributes = new TreeSet<>();
			while (result.next()) {
				attributes.add(result.getString(1));
			}
			return attributes;
		});
	}

	private interface Reader<T> {
		T read(ResultSet result) throws Exception;
	}

	/** Reads a column of the current rows of the item. */
	private <T> T query(String table, String column, Reader<T> reader) throws Exception {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement("SELECT " + sql.columnRef(column) + " FROM "
				+ sql.tableRef(table) + " WHERE " + sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + "=? AND "
				+ sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + "=?")) {
				statement.setObject(1, _item.tIdLocal().toStorageValue());
				statement.setLong(2, Revision.CURRENT_REV);
				try (ResultSet result = statement.executeQuery()) {
					return reader.read(result);
				}
			}
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	public static Test suite() {
		String configFileName = THIS_CLASS.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		Test customConfigSetup = TestUtils.doNotMerge(new CustomPropertiesSetup(KBSetup.getSingleKBTest(THIS_CLASS),
			CustomPropertiesDecorator.createFileName(THIS_CLASS, configFileName), true));
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}

}
