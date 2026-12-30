/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.model.FlexStorageAnalysis.TableUsage;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link FlexStorageAnalysis} and of its report when the model is loaded, and of the
 * comparison of all tables of the engine with the database.
 */
@SuppressWarnings("javadoc")
public class TestFlexStorageAnalysis extends TestWithModelExtension {

	private static final String MODULE = TestFlexStorageAnalysis.class.getName();

	private static final String STRING = "tl.core:String";

	private static final String BINARY = "tl.core:Binary";

	private static final String TABLE = "StructuredElement";

	private static final String TABLE_DB_NAME = "STRUCTURED_ELEMENT";

	/** The only column that {@link #TABLE} adds for a property. */
	private static final String COLUMN = "name";

	/** Another table without a column {@link #COLUMN}. */
	private static final String OTHER_TABLE = "CompositePart";

	/** A derived property of the engine. */
	private static final String DERIVED = "tl.accounts:AccessToken#connectionName";

	private TLModule _module;

	private Transaction _tx;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_module = addModule(MODULE);
		_tx = beginTX();
	}

	@Override
	protected void tearDown() throws Exception {
		// The types of the test are not committed.
		_tx.rollback();
		delete(_module);
		super.tearDown();
	}

	public void testColumnDecides() {
		TLClass type = newType("Element", TABLE);
		TLProperty column = addProperty(type, COLUMN, STRING);
		TLProperty flex = addProperty(type, "text", STRING);
		TLProperty binary = addProperty(type, "content", BINARY);

		TableUsage usage = usage(TABLE);
		assertTrue(usage.types().contains(type));
		assertTrue(usage.hasFlexProperties());
		assertFalse(usage.flexData().contains(column));
		assertTrue(usage.flexData().contains(flex));
		assertFalse(usage.flexBinary().contains(flex));
		assertTrue(usage.flexBinary().contains(binary));
		assertFalse(usage.flexData().contains(binary));
		assertEquals(usage.table().getDBMapping().getDBAttributes().size(), usage.columnCount());
	}

	/** The storage attribute names the column, not the name of the property. */
	public void testStorageAttribute() {
		TLClass type = newType("Element", TABLE);
		TLProperty renamed = addProperty(type, "title", STRING);
		renamed.setAnnotation(primitiveStorage(COLUMN));
		TLProperty noColumn = addProperty(type, COLUMN, STRING);
		noColumn.setAnnotation(primitiveStorage("other"));

		assertFalse(usage(TABLE).flexData().contains(renamed));
		assertTrue(usage(TABLE).flexData().contains(noColumn));
	}

	public void testNoStoredValue() {
		TLClass type = newType("Element", TABLE);
		TLProperty derived = addProperty(type, "computed", STRING);
		derived.setAnnotation(TypedConfiguration
			.copy(((TLStructuredTypePart) TLModelUtil.resolveQualifiedName(DERIVED)).getAnnotation(TLStorage.class)));
		assertTrue(derived.isDerived());
		TLClass general = TLModelUtil.addClass(_module, "General");
		general.setAbstract(true);
		type.getGeneralizations().add(general);
		TLProperty abstractProperty = addProperty(general, "abstractText", STRING);
		abstractProperty.setAbstract(true);
		TLProperty otherStorage = addProperty(type, "translated", "tl.model.i18n:I18NString");

		assertNotReported(derived);
		assertNotReported(abstractProperty);
		assertNotReported(otherStorage);
	}

	/** The table of the concrete type decides about an inherited property. */
	public void testInheritedProperty() {
		TLClass general = TLModelUtil.addClass(_module, "General");
		TLProperty text = addProperty(general, "text", STRING);
		TLProperty name = addProperty(general, COLUMN, STRING);
		assertNotReported(text);

		TLClass element = newType("Element", TABLE);
		element.getGeneralizations().add(general);
		TLClass secondElement = newType("SecondElement", TABLE);
		secondElement.getGeneralizations().add(general);
		TLClass other = newType("Other", OTHER_TABLE);
		other.getGeneralizations().add(general);

		assertTrue(usage(TABLE).flexData().contains(text));
		assertFalse(usage(TABLE).flexData().contains(name));
		assertTrue(usage(OTHER_TABLE).flexData().contains(text));
		assertTrue(usage(OTHER_TABLE).flexData().contains(name));
		assertFalse(usage(TABLE).types().contains(general));
	}

	/** The storage of an override decides, not the one of the overridden property. */
	public void testOverride() {
		TLClass general = TLModelUtil.addClass(_module, "General");
		TLProperty text = addProperty(general, "text", STRING);
		TLClass element = newType("Element", TABLE);
		element.getGeneralizations().add(general);
		TLProperty override = addProperty(element, "text", STRING);
		assertTrue(override.isOverride());
		assertTrue(usage(TABLE).flexData().contains(override));
		assertNotReported(text);

		override.setAnnotation(primitiveStorage(COLUMN));
		assertNotReported(override);
	}

	/** Neither an abstract type nor a type in the generic table is reported. */
	public void testTypesNotReported() {
		TLClass generic = TLModelUtil.addClass(_module, "Generic");
		TLProperty text = addProperty(generic, "text", STRING);
		TLClass abstractType = newType("Abstract", TABLE);
		abstractType.setAbstract(true);
		TLProperty abstractText = addProperty(abstractType, "text", STRING);

		assertTrue(find(TLAnnotations.GENERIC_TABLE_NAME).isEmpty());
		assertNotReported(text);
		assertNotReported(abstractText);
		assertFalse(usages().stream().anyMatch(usage -> usage.types().contains(abstractType)));
	}

	/** One message without warning level for each table with properties without column. */
	public void testLog() {
		TLClass type = newType("Element", TABLE);
		addProperty(type, "text", STRING);
		addProperty(type, "content", BINARY);

		BufferingProtocol log = new BufferingProtocol();
		DynamicModelService.logFlexProperties(log, ModelService.getApplicationModel(), _kb.getMORepository());

		assertEquals(List.of(), log.getErrors());
		assertEquals(usages().stream().filter(TableUsage::hasFlexProperties).count(), log.getInfos().size());
		List<String> messages =
			log.getInfos().stream().filter(message -> message.contains("'" + TABLE_DB_NAME + "'")).toList();
		assertEquals(log.getInfos().toString(), 1, messages.size());
		String message = messages.get(0);
		Logger.info(message, TestFlexStorageAnalysis.class);
		assertTrue(message, message.contains(" with " + usage(TABLE).columnCount() + " columns"));
		int binary = message.indexOf("Stored in FLEX_BINARY: ");
		assertTrue(message, message.lastIndexOf(TLModelUtil.qualifiedName(type) + " (content)") > binary);
		int text = message.indexOf(TLModelUtil.qualifiedName(type) + " (text)");
		assertTrue(message, text > 0 && text < binary);
	}

	/** The database of the test matches the definitions of all tables of the engine. */
	public void testTablesMatchDefinitions() throws SQLException {
		int tableCount = KBSchemaUtil.tableDefinitions(_kb).getTables().size();
		for (int n = 0; n < 5; n++) {
			BufferingProtocol log = new BufferingProtocol();
			long start = System.nanoTime();
			KBSchemaUtil.checkTables(log, _kb);
			Logger.info("Compared " + tableCount + " tables in " + (System.nanoTime() - start) / 1000000 + " ms.",
				TestFlexStorageAnalysis.class);
			assertEquals(List.of(), log.getErrors());
		}
	}

	private TLClass newType(String name, String table) {
		TLClass type = TLModelUtil.addClass(_module, name);
		TLAnnotations.setTable(type, table);
		return type;
	}

	private static TLProperty addProperty(TLClass type, String name, String valueType) {
		return TLModelUtil.addProperty(type, name, TLModelUtil.findType(valueType));
	}

	private static TLStorage primitiveStorage(String storageAttribute) {
		PrimitiveStorage.Config<?> storage = TypedConfiguration.newConfigItem(PrimitiveStorage.Config.class);
		storage.setStorageAttribute(storageAttribute);
		TLStorage annotation = TypedConfiguration.newConfigItem(TLStorage.class);
		annotation.setImplementation(storage);
		return annotation;
	}

	private void assertNotReported(TLProperty property) {
		for (TableUsage usage : usages()) {
			for (Set<TLProperty> properties : List.of(usage.flexData(), usage.flexBinary())) {
				assertFalse(usage.describe(), properties.contains(property));
			}
		}
	}

	private TableUsage usage(String table) {
		return find(table).orElseThrow(() -> new AssertionError("No objects in table '" + table + "'."));
	}

	private Optional<TableUsage> find(String table) {
		return usages().stream().filter(usage -> usage.table().getName().equals(table)).findFirst();
	}

	private List<TableUsage> usages() {
		return FlexStorageAnalysis.analyze(ModelService.getApplicationModel(), _kb.getMORepository());
	}

	public static Test suite() {
		return suite(TestFlexStorageAnalysis.class);
	}

}
