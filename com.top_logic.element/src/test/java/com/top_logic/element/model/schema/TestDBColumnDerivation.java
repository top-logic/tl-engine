/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.dsa.DataAccessService;
import com.top_logic.element.config.DefinitionReader;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.meta.DefaultMOFactory;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.model.TLModel;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.element.config.ModelConfig;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test of {@link DBColumnDerivation}.
 */
@SuppressWarnings("javadoc")
public class TestDBColumnDerivation extends TestCase {

	private static final String[] BASE_MODELS =
		{ "/WEB-INF/model/tl.core.model.xml", "/WEB-INF/model/tl.model.model.xml" };

	private static final String ON = "<annotations><with-db-columns/></annotations>";

	private static final String TABLE = "TestTable";

	private static final String SUB_TABLE = "TestSubTable";

	private static final int STRING_SIZE = 1333;

	private static final DBHelper H2 = new H2Helper(new DefaultInstantiationContext(new AssertProtocol()),
		TypedConfiguration.newConfigItem(H2Helper.Config.class));

	private SchemaConfiguration _schema;

	private BufferingProtocol _log;

	private DBHelper _dialect;

	private Map<String, MetaObjectConfig> _result;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_schema = TypedConfiguration.copy(KBUtils.getSchemaConfigResolved(SchemaConfiguration.DEFAULT_NAME).getConfig());
		declareTable(TABLE, "TLObject");
		declareTable(SUB_TABLE, TABLE);
	}

	public void testWithoutAnnotation() throws Exception {
		derive(type("A", TABLE, "", property("text", "String", "")));

		assertNoProblems();
		assertTrue(_result.isEmpty());
	}

	public void testSubtypeInSameTable() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", ""))
			+ subtype("B", "A", null, "", property("number", "Integer", "")));

		assertNoProblems();
		assertColumns(TABLE, "number", "text");
		assertColumn(TABLE, "text", DBType.STRING, STRING_SIZE);
		PrimitiveAttributeConfig number = column(TABLE, "number");
		assertEquals(DBType.INT, number.getDBType());
		assertSame(MOPrimitive.INTEGER, number.getValueType());
		assertFalse(number.isMandatory());
		assertNull(number.getDBName());
	}

	/** An inherited property has a column in the table of the subtype. */
	public void testSubtypeInOwnTable() throws Exception {
		declareTable("Other", "TLObject");
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", ""))
			+ subtype("B", "A", "Other", "", property("number", "Integer", "")));

		assertNoProblems();
		assertColumns(TABLE, "text");
		assertColumns("Other", "number", "text");
	}

	/** A column that the super table has is not repeated. */
	public void testSubtypeInSubTable() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", size(10)))
			+ subtype("B", "A", SUB_TABLE, "", property("text", "String", size(20)).replace("<property", "<property override='true'")
				+ property("number", "Integer", "")));

		assertNoProblems();
		assertColumns(TABLE, "text");
		assertColumn(TABLE, "text", DBType.STRING, 20);
		assertColumns(SUB_TABLE, "number");
	}

	public void testAbstractSuperType() throws Exception {
		derive("<interface name='I'>" + ON + "<attributes>" + property("text", "String", "")
			+ "</attributes></interface>" + subtype("A", "I", TABLE, "", ""));

		assertNoProblems();
		assertColumns(TABLE, "text");
	}

	/** The annotation of a type covers inherited properties. */
	public void testInheritedProperty() throws Exception {
		derive("<interface name='I'><attributes>" + property("text", "String", "") + "</attributes></interface>"
			+ subtype("A", "I", TABLE, "<with-db-columns/>", "") + subtype("B", "I", SUB_TABLE, "", ""));

		assertNoProblems();
		assertEquals(Set.of(TABLE), _result.keySet());
		assertColumns(TABLE, "text");
	}

	/** Switching off affects the properties that the subtype adds, also in further subtypes. */
	public void testSwitchedOff() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", ""))
			+ subtype("B", "A", null, "<with-db-columns value='false'/>", property("b", "String", ""))
			+ subtype("C", "B", null, "", property("c", "String", ""))
			+ subtype("D", "B", null, "<with-db-columns/>", property("d", "String", "")));

		assertNoProblems();
		assertColumns(TABLE, "b", "d", "text");
	}

	public void testSwitchedOffOnly() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", ""))
			+ subtype("B", "A", null, "<with-db-columns value='false'/>", property("b", "String", "")));

		assertNoProblems();
		assertColumns(TABLE, "text");
	}

	public void testPropertyDecides() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>",
			property("off", "String", "<with-db-columns value='false'/>") + property("on", "String", ""))
			+ type("B", SUB_TABLE, "", property("off", "String", "") + property("on", "String", "<with-db-columns/>")
				+ property("only", "String", "<with-db-columns/>")));

		assertNoProblems();
		assertColumns(TABLE, "on");
		assertColumns(SUB_TABLE, "only");
	}

	/** An overriding property uses the decision for the overridden one. */
	public void testOverride() throws Exception {
		derive(type("A", TABLE, "", property("x", "String", "<with-db-columns name='X_COL'/>")
			+ property("y", "String", "<with-db-columns/>"))
			+ subtype("B", "A", "Other", "", override("x", "") + override("y", "<with-db-columns value='false'/>")));

		assertNoProblems();
		assertColumns(TABLE, "X_COL", "y");
		assertColumns("Other", "X_COL");
	}

	public void testOverrideWithOtherName() throws Exception {
		derive(type("A", TABLE, "", property("x", "String", "<with-db-columns name='X_COL'/>"))
			+ subtype("B", "A", null, "", override("x", "<with-db-columns name='Y_COL'/>")));

		assertError("m:A#x", "m:B#x", "X_COL", "Y_COL");
	}

	public void testMultipleGeneralizations() throws Exception {
		String types = "<interface name='On'>" + ON + "</interface>"
			+ "<interface name='Off'><annotations><with-db-columns value='false'/></annotations></interface>"
			+ "<interface name='None'/>";
		String generalizations = "<generalizations><generalization type='On'/><generalization type='Off'/></generalizations>";

		derive(types + type("A", TABLE, "", property("text", "String", "")).replace("</class>",
			generalizations + "</class>"));
		assertError("m:A", "m:On", "m:Off");

		derive(types + type("A", TABLE, "<with-db-columns/>", property("text", "String", "")).replace("</class>",
			generalizations + "</class>"));
		assertNoProblems();
		assertColumns(TABLE, "text");

		derive(types + type("A", TABLE, "", property("text", "String", "")).replace("</class>",
			generalizations.replace("'Off'", "'None'") + "</class>"));
		assertNoProblems();
		assertColumns(TABLE, "text");
	}

	public void testName() throws Exception {
		derive(type("A", TABLE, "", property("shortName", "String", "<with-db-columns name='shortName_X'/>")));

		assertNoProblems();
		assertColumns(TABLE, "shortName_X");
		assertEquals("shortName_X", column(TABLE, "shortName_X").getDBNameEffective());
	}

	public void testInvalidName() throws Exception {
		derive(type("A", TABLE, "", property("text", "String", "<with-db-columns name='1 X'/>")));
		assertError("1 X", "m:A#text");

		derive(type("A", TABLE, "<with-db-columns name='X'/>", property("text", "String", "")));
		assertError("m:A", "name");
	}

	/** The storage attribute of the storage takes precedence over the name of the annotation. */
	public void testExplicitStorageAttribute() throws Exception {
		derive(type("A", TABLE, "", property("text", "String",
			"<with-db-columns name='X'/><storage-algorithm><primitive-storage storage-attribute='myText'/></storage-algorithm>")));

		assertNoProblems();
		assertColumns(TABLE, "myText");
		assertEquals("MY_TEXT", column(TABLE, "myText").getDBNameEffective());
	}

	/** A property without annotation that uses the same column also counts. */
	public void testSharedColumn() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", size(100)))
			+ type("B", TABLE, "", property("text", "String", size(300)))
			+ type("C", TABLE, "<with-db-columns/>", property("text", "String", size(200))));

		assertNoProblems();
		assertColumn(TABLE, "text", DBType.STRING, 300);
	}

	public void testConflictingTypes() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("value", "String", ""))
			+ type("B", TABLE, "<with-db-columns/>", property("value", "Integer", "")));

		assertError("m:A#value", "m:B#value", "name=");
	}

	/** The type of a column of a super table must match. */
	public void testConflictingTypesInSubTable() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("value", "String", ""))
			+ type("B", SUB_TABLE, "<with-db-columns/>", property("value", "Integer", "")));

		assertError("m:A#value", "m:B#value", "name=");
	}

	public void testNameCollision() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>",
			property("shortName", "String", "") + property("short_name", "String", "")));

		assertError("SHORT_NAME", "m:A#shortName", "m:A#short_name", "name=");
	}

	public void testSameNameInOneType() throws Exception {
		derive(type("A", TABLE, "", property("a", "String", "<with-db-columns name='X'/>")
			+ property("b", "String", "<with-db-columns name='X'/>")));

		assertError("m:A#a", "m:A#b");
	}

	public void testDeclaredNameCollision() throws Exception {
		declareColumn(TABLE, "shortName", MOPrimitive.STRING);
		derive(type("A", TABLE, "", property("text", "String", "<with-db-columns name='short_name'/>")));

		assertError("m:A#text", "shortName", "name=");
	}

	public void testSubTableCollision() throws Exception {
		declareColumn(SUB_TABLE, "text", MOPrimitive.STRING);
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", "")));

		assertError("m:A#text", SUB_TABLE);
	}

	public void testSystemColumn() throws Exception {
		for (String name : List.of("IDENTIFIER", "REV_MIN", "REV_MAX", "REV_CREATE")) {
			derive(type("A", TABLE, "", property("text", "String", "<with-db-columns name='" + name + "'/>")));
			assertError(name, "m:A#text");
		}
		derive(type("A", TABLE, "<with-db-columns/>", property("revMin", "Long", "")));
		assertError("revMin", "m:A#revMin", "name=");
	}

	public void testStringSize() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>",
			property("sized", "String", size(50)) + property("lower", "String", "<size-constraint lower-bound='5'/>")
				+ property("name", "Name", "") + property("key", "Key", "") + property("text", "Text", "")));

		assertNoProblems();
		assertColumn(TABLE, "sized", DBType.STRING, 50);
		assertColumn(TABLE, "lower", DBType.STRING, STRING_SIZE);
		assertColumn(TABLE, "name", DBType.STRING, 255);
		assertColumn(TABLE, "key", DBType.STRING, 255);
		assertTrue(column(TABLE, "key").isBinary());
		assertEquals(DBType.CLOB, column(TABLE, "text").getDBType());
	}

	/** The size constraint does not limit the encrypted representation. */
	public void testMappedStringSize() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("password", "Password", size(20))));

		assertNoProblems();
		assertColumn(TABLE, "password", DBType.STRING, STRING_SIZE);
	}

	/** The value type is the one that the storage mapping delivers. */
	public void testNumbers() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("byte", "Byte", "") + property("short", "Short", "")
			+ property("long", "Long", "") + property("double", "Double", "") + property("day", "Day", "")));

		assertNoProblems();
		assertType("byte", DBType.BYTE, MOPrimitive.INTEGER);
		assertType("short", DBType.SHORT, MOPrimitive.INTEGER);
		assertType("long", DBType.LONG, MOPrimitive.LONG);
		assertType("double", DBType.DOUBLE, MOPrimitive.DOUBLE);
		assertType("day", DBType.DATE, MOPrimitive.DATE);
	}

	public void testMultipleValues() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>",
			property("numbers", "Long", "").replace("<property", "<property multiple='true'")));

		assertNoProblems();
		assertEquals(DBType.CLOB, column(TABLE, "numbers").getDBType());
	}

	public void testBinary() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", property("content", "Binary", "")));
		assertNoProblems();
		assertTrue(_result.isEmpty());

		derive(type("A", TABLE, "", property("content", "Binary", "<with-db-columns/>")));
		assertWarning("m:A#content", "FLEX_BINARY");
		assertTrue(_result.isEmpty());
	}

	public void testDeclaredColumnWins() throws Exception {
		declareColumn(TABLE, "text", MOPrimitive.STRING);
		declareColumn(TABLE, "NUMBER_COLUMN", MOPrimitive.INTEGER);
		derive(type("A", TABLE, "<with-db-columns/>", property("text", "String", "")
			+ property("number", "Integer", "<with-db-columns name='NUMBER_COLUMN'/>"))
			+ type("B", SUB_TABLE, "<with-db-columns/>", property("text", "String", "")));

		assertNoProblems();
		assertTrue(_result.isEmpty());
	}

	public void testGenericTable() throws Exception {
		derive(type("A", null, "<with-db-columns/>", property("text", "String", "<with-db-columns/>")));

		assertNull(_result.get("GenericObject"));
		assertTrue(_result.isEmpty());
		assertWarning("'m:A'", "GenericObject");
		assertWarning("'m:A#text'", "GenericObject");
	}

	/** Objects of a subtype in another table use the annotation. */
	public void testGenericTableWithSubtype() throws Exception {
		derive(type("A", null, "<with-db-columns/>", property("text", "String", ""))
			+ subtype("B", "A", TABLE, "", ""));

		assertNoProblems();
		assertEquals(Set.of(TABLE), _result.keySet());
	}

	public void testAbstractAndDerivedProperties() throws Exception {
		String computed = "<storage-algorithm><derived-storage><expression-evaluation>"
			+ "<method-call method='com.top_logic.knowledge.service.Revision#getLog()'/>"
			+ "</expression-evaluation></derived-storage></storage-algorithm>";
		String abstractProperty = property("text", "String", "<with-db-columns/>").replace("<property", "<property abstract='true'");
		derive("<class name='I' abstract='true'><attributes>" + abstractProperty + property("other", "String", "")
			.replace("<property", "<property abstract='true'") + "</attributes></class>"
			+ subtype("A", "I", TABLE, "", override("text", "") + property("computed", "String", computed)));

		assertNoProblems();
		assertColumns(TABLE, "text");
	}

	/** An annotation without effect is reported. */
	public void testAnnotatedDerivedProperty() throws Exception {
		derive(type("A", TABLE, "", property("computed", "String",
			"<with-db-columns/><storage-algorithm><derived-storage><expression-evaluation>"
				+ "<method-call method='com.top_logic.knowledge.service.Revision#getLog()'/>"
				+ "</expression-evaluation></derived-storage></storage-algorithm>")));

		assertWarning("m:A#computed");
		assertTrue(_result.isEmpty());
	}

	public void testReference() throws Exception {
		derive(type("A", TABLE, "", "<reference name='ref' type='A'>" + ON + "</reference>"));

		assertError("m:A#ref", "properties");
	}

	/** A column of a reference is not derived from the annotation of the type. */
	public void testReferenceOfAnnotatedType() throws Exception {
		derive(type("A", TABLE, "<with-db-columns/>", "<reference name='ref' type='A'/>"));

		assertNoProblems();
		assertTrue(_result.isEmpty());
	}

	public void testUndeclaredTable() throws Exception {
		derive(type("A", "NewTable", "<with-db-columns/>", property("text", "String", ""))
			+ type("B", "UnusedTable", "", property("text", "String", "")));

		assertNoProblems();
		assertEquals(Set.of("NewTable"), _result.keySet());
		assertColumns("NewTable", "text");
		assertEquals("TLObject", _result.get("NewTable").getSuperClass());

		derive(type("A", "Test_Table", "<with-db-columns/>", property("text", "String", "")));
		assertError("TEST_TABLE", TABLE);
	}

	public void testNameLength() throws Exception {
		_dialect = new H2Helper(new DefaultInstantiationContext(new AssertProtocol()),
			TypedConfiguration.newConfigItem(H2Helper.Config.class)) {
			@Override
			public int getMaxNameLength() {
				return 10;
			}
		};
		derive(type("A", TABLE, "", property("text", "String", "<with-db-columns name='X234567890'/>")));
		assertNoProblems();
		derive(type("A", TABLE, "", property("text", "String", "<with-db-columns name='X2345678901'/>")));
		assertError("X2345678901", "m:A#text", "name=");
	}

	private void derive(String types) throws Exception {
		_log = new BufferingProtocol();
		InstantiationContext context = new DefaultInstantiationContext(new AssertProtocol());
		ModelConfig modelConfig = null;
		for (String file : BASE_MODELS) {
			modelConfig = DefinitionReader.readElementConfig(context, FileManager.getInstance().getData(file),
				modelConfig, true);
		}
		String xml = "<model xmlns='http://www.top-logic.com/ns/dynamic-types/6.0'><modules><module name='m'><types>"
			+ types + "</types></module></modules></model>";
		modelConfig = DefinitionReader.readElementConfig(context,
			BinaryDataFactory.createBinaryData(xml.getBytes("utf-8"), "text/xml", "test.model.xml"), modelConfig, true);
		TLModel model = DynamicModelService.loadTransientModel(new AssertProtocol(), modelConfig);

		_result = new TreeMap<>();
		List<MetaObjectConfig> derived = DBColumnDerivation.derive(_log, model, _schema, _dialect);
		for (MetaObjectConfig table : derived) {
			_result.put(table.getObjectName(), table);
		}

		// The resulting schema must be valid.
		SchemaConfiguration schema = TypedConfiguration.copy(_schema);
		DBColumnDerivation.addTo(schema, derived);
		new DefaultInstantiationContext(new AssertProtocol()).getInstance(schema)
			.createMORepository(H2, DefaultMOFactory.INSTANCE);
	}

	private static String type(String name, String table, String annotations, String attributes) {
		return "<class name='" + name + "'><annotations>" + (table == null ? "" : "<table name='" + table + "'/>")
			+ annotations + "</annotations><attributes>" + attributes + "</attributes></class>";
	}

	private static String subtype(String name, String superType, String table, String annotations, String attributes) {
		return type(name, table, annotations, attributes).replace("</class>",
			"<generalizations><generalization type='" + superType + "'/></generalizations></class>");
	}

	private static String property(String name, String type, String annotations) {
		return "<property name='" + name + "' type='tl.core:" + type + "'><annotations>" + annotations
			+ "</annotations></property>";
	}

	private static String override(String name, String annotations) {
		return property(name, "String", annotations).replace("<property", "<property override='true'");
	}

	private static String size(int upperBound) {
		return "<size-constraint upper-bound='" + upperBound + "'/>";
	}

	private void declareTable(String name, String superTable) {
		MetaObjectConfig table = TypedConfiguration.newConfigItem(MetaObjectConfig.class);
		table.update(table.descriptor().getProperty(MetaObjectConfig.OBJECT_NAME_ATTRIBUTE), name);
		table.update(table.descriptor().getProperty(MetaObjectConfig.SUPERCLASS_PROPERTY), superTable);
		_schema.getMetaObjects().getTypes().put(name, table);
	}

	private void declareColumn(String table, String name, MOPrimitive type) {
		PrimitiveAttributeConfig column = TypedConfiguration.newConfigItem(PrimitiveAttributeConfig.class);
		column.setAttributeName(name);
		column.setValueType(type);
		((MetaObjectConfig) _schema.getMetaObjects().getTypes().get(table)).getAttributes().add(column);
	}

	private void assertNoProblems() {
		assertEquals(List.of(), _log.getErrors());
		assertEquals(List.of(), _log.getInfos());
	}

	private void assertError(String... parts) {
		assertTrue(_result.isEmpty());
		assertContains(_log.getErrors(), parts);
	}

	private void assertWarning(String... parts) {
		assertEquals(List.of(), _log.getErrors());
		assertContains(_log.getInfos(), parts);
	}

	private static void assertContains(List<String> messages, String... parts) {
		for (String message : messages) {
			if (List.of(parts).stream().allMatch(message::contains)) {
				return;
			}
		}
		fail("No message with " + List.of(parts) + ": " + messages);
	}

	private void assertColumns(String table, String... names) {
		assertTrue("No columns for " + table + ": " + _result.keySet(), _result.containsKey(table));
		List<String> actual = new ArrayList<>();
		for (AttributeConfig column : _result.get(table).getAttributes()) {
			actual.add(column.getAttributeName());
		}
		assertEquals(List.of(names), actual);
	}

	private void assertColumn(String table, String name, DBType type, int size) {
		PrimitiveAttributeConfig column = column(table, name);
		assertEquals(type, column.getDBType());
		assertEquals(Integer.valueOf(size), column.getDBSize());
	}

	private void assertType(String name, DBType dbType, MOPrimitive valueType) {
		assertEquals(dbType, column(TABLE, name).getDBType());
		assertSame(valueType, column(TABLE, name).getValueType());
	}

	private PrimitiveAttributeConfig column(String table, String name) {
		for (AttributeConfig column : _result.get(table).getAttributes()) {
			if (name.equals(column.getAttributeName())) {
				return (PrimitiveAttributeConfig) column;
			}
		}
		throw new AssertionError("No column '" + name + "' in table '" + table + "'.");
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestDBColumnDerivation.class,
			DataAccessService.Module.INSTANCE, AttributeSettings.Module.INSTANCE, CompatibilityService.Module.INSTANCE));
	}

}
