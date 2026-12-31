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
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.Decision;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.config.KeyAttributes;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.sql.DB2Helper;
import com.top_logic.basic.sql.MSSQLHelper;
import com.top_logic.basic.sql.MySQLHelper;
import com.top_logic.basic.sql.Oracle12Helper;
import com.top_logic.basic.sql.PostgreSQLHelper;
import com.top_logic.dob.schema.config.IndexConfig;
import com.top_logic.dob.schema.config.IndexPartConfig;
import com.top_logic.dob.xml.DOXMLConstants;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.H2Helper;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference.DeletionPolicy;
import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.dob.schema.config.ReferenceAttributeConfig;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.dsa.DataAccessService;
import com.top_logic.element.config.DefinitionReader;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.KIReferenceConfig;
import com.top_logic.knowledge.objects.meta.DefaultMOFactory;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences.InlineReference;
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

	private static final String ON_INDEX = "<with-db-columns/><with-db-index/>";

	private static final String TABLE = "TestTable";

	private static final String SUB_TABLE = "TestSubTable";

	private static final int STRING_SIZE = 1333;

	private static final DBHelper H2 = new H2Helper(new DefaultInstantiationContext(new AssertProtocol()),
		TypedConfiguration.newConfigItem(H2Helper.Config.class));

	private SchemaConfiguration _schema;

	private BufferingProtocol _log;

	private DBHelper _dialect;

	private List<DBHelper> _otherDialects = List.of();

	private Map<String, MetaObjectConfig> _result;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_schema = TypedConfiguration.copy(KBUtils.getSchemaConfigResolved(SchemaConfiguration.DEFAULT_NAME).getConfig());
		// The column of the branch makes the indexes larger.
		setMultipleBranches(true);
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

	/** The column stores the identifier only, if all targets are in one table. */
	public void testReference() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>")));

		assertNoProblems();
		assertColumns(TABLE, "ref");
		assertReference(TABLE, "ref", TABLE, HistoryType.CURRENT, DeletionPolicy.CLEAR_REFERENCE);
		assertEquals("m:A#ref=ref", inlineReferences(TABLE));
	}

	public void testPolymorphicReference() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "I", "", "<with-db-columns/>"))
			+ "<interface name='I'/>" + subtype("T1", "I", TABLE, "", "") + subtype("T2", "I", "Other", "", ""));

		assertNoProblems();
		assertReference(TABLE, "ref", "Object", HistoryType.CURRENT, DeletionPolicy.CLEAR_REFERENCE);
	}

	public void testClassifierReference() throws Exception {
		derive("<enum name='E'><classifiers><classifier name='x'/></classifiers></enum>"
			+ type("A", TABLE, "", reference("ref", "E", "", "<with-db-columns/>")));

		assertNoProblems();
		assertReference(TABLE, "ref", "FastListElt", HistoryType.CURRENT, DeletionPolicy.CLEAR_REFERENCE);
	}

	/** The definition of the column behaves like the link table used without annotation. */
	public void testReferenceProperties() throws Exception {
		derive(type("A", TABLE, "",
			reference("clear", "A", "deletion-policy='clear-reference'", "<with-db-columns/>")
				+ reference("delete", "A", "deletion-policy='delete-referer'", "<with-db-columns/>")
				+ reference("veto", "A", "deletion-policy='veto'", "<with-db-columns/>")
				+ reference("historic", "A", "history-type='historic'", "<with-db-columns/>")
				+ reference("mixed", "A", "history-type='mixed'", "<with-db-columns/>")));

		assertNoProblems();
		assertColumns(TABLE, "clear", "delete", "historic", "mixed", "veto");
		assertReference(TABLE, "clear", TABLE, HistoryType.CURRENT, DeletionPolicy.CLEAR_REFERENCE);
		assertReference(TABLE, "delete", TABLE, HistoryType.CURRENT, DeletionPolicy.DELETE_REFERER);
		assertReference(TABLE, "veto", TABLE, HistoryType.CURRENT, DeletionPolicy.VETO);
		assertEquals(HistoryType.HISTORIC, reference(TABLE, "historic").getHistoryType());
		assertEquals(HistoryType.MIXED, reference(TABLE, "mixed").getHistoryType());
	}

	/** The name is used unchanged for the columns. */
	public void testReferenceName() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns name='myOwner'/>")));

		assertNoProblems();
		assertColumns(TABLE, "myOwner");
		assertEquals("myOwner", reference(TABLE, "myOwner").getDBName());
		assertEquals("m:A#ref=myOwner", inlineReferences(TABLE));
		assertEquals(List.of("myOwner_ID"), dbColumns(TABLE, "myOwner"));
	}

	/** The subtypes in other tables have the columns, too. */
	public void testReferenceOfSubtypes() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>"))
			+ subtype("B", "A", SUB_TABLE, "", "") + subtype("C", "A", "Other", "", ""));

		assertNoProblems();
		assertColumns(TABLE, "ref");
		assertColumns(SUB_TABLE);
		assertColumns("Other", "ref");
		assertEquals("m:A#ref=ref", inlineReferences(SUB_TABLE));
		assertReference(TABLE, "ref", "Object", HistoryType.CURRENT, DeletionPolicy.CLEAR_REFERENCE);
	}

	/** References of independent types share a column. */
	public void testSharedReferenceColumn() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>"))
			+ type("B", TABLE, "", reference("ref", "B", "", "<with-db-columns/>")));
		assertNoProblems();
		assertColumns(TABLE, "ref");
		assertEquals("m:A#ref=ref, m:B#ref=ref", inlineReferences(TABLE));

		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>"))
			+ type("B", TABLE, "", reference("ref", "B", "history-type='historic'", "<with-db-columns/>")));
		assertError("m:A#ref", "m:B#ref", "name=");

		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns name='X'/>")
			+ reference("other", "A", "", "<with-db-columns name='X'/>")));
		assertError("m:A#ref", "m:A#other");
	}

	public void testReferenceOverride() throws Exception {
		derive("<interface name='I'><attributes>"
			+ reference("ref", "I", "abstract='true'", "<with-db-columns name='X'/>") + "</attributes></interface>"
			+ subtype("A", "I", TABLE, "", reference("ref", "I", "override='true'", "")));
		assertNoProblems();
		assertEquals("m:A#ref=X", inlineReferences(TABLE));

		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>"))
			+ subtype("B", "A", null, "", reference("ref", "B", "override='true'", "<with-db-columns value='false'/>")));
		assertError("m:A#ref", "m:B#ref", "contradicts");
	}

	public void testReferenceInGenericTable() throws Exception {
		derive(type("A", null, "", reference("ref", "A", "", "<with-db-columns/>")));

		assertError("m:A#ref", "'m:A'", "GenericObject");
	}

	public void testMultipleReference() throws Exception {
		derive(type("A", TABLE, "", reference("refs", "A", "multiple='true'", "<with-db-columns/>")));

		assertError("m:A#refs", "multiple");
	}

	public void testBackwardReference() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "A", "", "")
			+ reference("back", "A", "multiple='true' inverse-reference='ref' kind='backwards'", "<with-db-columns/>")));

		assertError("m:A#back", "backward");
	}

	public void testReferenceWithExplicitStorage() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/><storage-algorithm>"
			+ "<foreign-key-storage storage-type='" + TABLE + "' storage-attribute='x'/></storage-algorithm>")));

		assertWarning("m:A#ref", "explicitly");
		assertTrue(_result.isEmpty());
	}

	public void testCompositions() throws Exception {
		derive(type("P", TABLE, "", "") + type("A", "Other", "",
			reference("single", "P", "composite='true'", "<with-db-columns/>")
				+ reference("set", "P", "composite='true' multiple='true'", "<with-db-columns/>")
				+ reference("list", "P", "composite='true' multiple='true' ordered='true'", "<with-db-columns/>")
				+ reference("own", "P", "composite='true' multiple='true' ordered='true'",
					"<with-db-columns name='OWNER'/>")));

		assertNoProblems();
		assertColumns(TABLE, "OWNER", "OWNER_ORDER", "OWNER_REFERENCE", "container", "containerOrder",
			"containerReference");
		assertReference(TABLE, "container", "Object", HistoryType.CURRENT, DeletionPolicy.DELETE_REFERER);
		assertReference(TABLE, "containerReference", "MetaAttribute", HistoryType.CURRENT,
			DeletionPolicy.DELETE_REFERER);
		assertEquals("m:A#list=container/containerReference/containerOrder, m:A#own=OWNER/OWNER_REFERENCE/OWNER_ORDER,"
			+ " m:A#set=container/containerReference, m:A#single=container/containerReference",
			inlineReferences(TABLE));
		assertEquals(List.of("OWNER_TYPE", "OWNER_ID"), dbColumns(TABLE, "OWNER"));
		assertEquals(List.of("OWNER_REFERENCE_ID"), dbColumns(TABLE, "OWNER_REFERENCE"));

		SchemaConfiguration schema = TypedConfiguration.copy(_schema);
		DBColumnDerivation.addTo(schema, List.copyOf(_result.values()));
		KeyAttributes keys = ((MetaObjectConfig) schema.getMetaObjects().getTypes().get(TABLE))
			.getAnnotation(KeyAttributes.class);
		assertTrue(keys.getAttributes().containsAll(
			Set.of("container", "containerReference", "OWNER", "OWNER_REFERENCE")));
	}

	public void testCompositionWithPartsInSeveralTables() throws Exception {
		String composition =
			type("A", TABLE, "", reference("parts", "I", "composite='true' multiple='true'", "<with-db-columns/>"));
		derive(composition + "<interface name='I'/>" + subtype("P1", "I", TABLE, "", "")
			+ subtype("P2", "I", "Other", "", ""));
		assertError("m:A#parts", "'m:P1' in '" + TABLE + "'", "'m:P2' in 'Other'");

		derive(composition + "<interface name='I'/>" + subtype("P1", "I", null, "", ""));
		assertError("m:A#parts", "'m:P1'", "GenericObject");

		derive(composition + "<interface name='I'/>");
		assertWarning("m:A#parts", "no concrete type");
	}

	/** A composition with other rules for the deletion needs a link table. */
	public void testCompositionWithDeletionPolicy() throws Exception {
		derive(type("P", TABLE, "", "") + type("A", "Other", "",
			reference("part", "P", "composite='true' deletion-policy='veto'", "<with-db-columns/>")));

		assertError("m:A#part", "deletion policy");
	}

	/** A versioned object cannot refer to a container without history. */
	public void testCompositionOfUnversionedOwner() throws Exception {
		String types = type("P", TABLE, "", "") + type("A", "Owners", "",
			reference("parts", "P", "composite='true' multiple='true'", "<with-db-columns/>"));
		declareTable("Owners", "TLObject");
		setUnversioned("Owners");
		derive(types);
		assertError("m:A#parts", "'" + TABLE + "'", "'m:A'", "without history");

		setUnversioned(TABLE);
		derive(types);
		assertNoProblems();
		assertColumns(TABLE, "container", "containerReference");
	}

	private void setUnversioned(String table) {
		DBColumnDerivation.set(_schema.getMetaObjects().getTypes().get(table),
			MetaObjectConfig.VERSIONED_PROPERTY, Decision.FALSE);
	}

	public void testReferenceNameCollisions() throws Exception {
		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>")
			+ property("text", "String", "<with-db-columns name='Ref_Id'/>")));
		assertError("REF_ID", "m:A#ref", "m:A#text", "name=");

		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns name='text'/>")
			+ property("text", "String", "")));
		assertError("m:A#ref", "m:A#text", "name=");

		declareColumn(TABLE, "refId", MOPrimitive.LONG);
		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>")));
		assertError("REF_ID", "m:A#ref", "refId", "name=");
	}

	/** A declared reference is used, if it can store the values. */
	public void testDeclaredReferenceColumn() throws Exception {
		KIReferenceConfig declared = TypedConfiguration.newConfigItem(KIReferenceConfig.class);
		declared.setAttributeName("ref");
		declared.setValueType(TABLE);
		declared.setMonomorphic(true);
		((MetaObjectConfig) _schema.getMetaObjects().getTypes().get(TABLE)).getAttributes().add(declared);

		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-columns/>")));
		assertNoProblems();
		assertColumns(TABLE);
		assertEquals("m:A#ref=ref", inlineReferences(TABLE));

		derive(type("A", TABLE, "", reference("ref", "B", "", "<with-db-columns/>")) + type("B", "Other", "", ""));
		assertError("m:A#ref", "declared");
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

	/** The index is part of the definition that contains the column. */
	public void testIndex() throws Exception {
		derive(type("A", TABLE, "", property("text", "String", ON_INDEX)
			+ property("named", "Integer", "<with-db-columns name='NAMED_COL'/><with-db-index/>")
			+ property("plain", "String", "<with-db-columns/>")
			+ property("off", "String", "<with-db-columns/><with-db-index value='false'/>")));

		assertNoProblems();
		assertIndexes(TABLE, "NAMED_COL(NAMED_COL)", "text(text)");
		assertEquals(Map.of("NAMED_COL", "BRANCH NAMED_COL REV_MAX", "TEXT", "BRANCH TEXT REV_MAX"),
			dbIndexes(TABLE, false));
		assertEquals(Map.of("NAMED_COL", "NAMED_COL BRANCH REV_MAX", "TEXT", "TEXT BRANCH REV_MAX"),
			dbIndexes(TABLE, true));
		assertEquals(dbIndexes(TABLE, true), dbIndexes(SUB_TABLE, true));

		setMultipleBranches(false);
		assertEquals(Map.of("NAMED_COL", "NAMED_COL REV_MAX", "TEXT", "TEXT REV_MAX"), dbIndexes(TABLE, false));
	}

	/** An overriding property inherits the annotation. */
	public void testIndexOfOverride() throws Exception {
		declareTable("Other", "TLObject");
		declareTable("Third", "TLObject");
		derive(type("A", TABLE, "", property("x", "String", ON_INDEX))
			+ subtype("B", "A", "Other", "", override("x", ""))
			+ subtype("C", "A", "Third", "", override("x", "<with-db-index value='false'/>")));

		assertNoProblems();
		assertIndexes(TABLE, "x(x)");
		assertIndexes("Other", "x(x)");
		assertIndexes("Third");
		assertColumns("Third", "x");
	}

	/** One request is enough for a shared column, the index is not repeated in a sub table. */
	public void testIndexOfSharedColumn() throws Exception {
		derive(type("A", TABLE, "", property("x", "String", "<with-db-columns/>"))
			+ type("B", TABLE, "", property("x", "String", ON_INDEX))
			+ type("C", TABLE, "", property("x", "String", ON_INDEX))
			+ subtype("D", "C", SUB_TABLE, "", ""));
		assertNoProblems();
		assertIndexes(TABLE, "x(x)");
		assertNull(_result.get(SUB_TABLE));

		// Only the sub table needs the index.
		derive(type("A", TABLE, "", property("x", "String", "<with-db-columns/>"))
			+ subtype("D", "A", SUB_TABLE, "", override("x", "<with-db-index/>")));
		assertNoProblems();
		assertIndexes(TABLE);
		assertIndexes(SUB_TABLE, "x(x)");
		assertColumns(SUB_TABLE);
	}

	/** The column is declared in the definition of the table. */
	public void testIndexOfDeclaredColumn() throws Exception {
		declareColumn(TABLE, "text", MOPrimitive.STRING);
		declareColumn(TABLE, "other", MOPrimitive.STRING);
		declareColumn(TABLE, "last", MOPrimitive.STRING);
		String types = type("A", TABLE, "", property("text", "String", "<with-db-index/>"));
		derive(types);
		assertNoProblems();
		assertColumns(TABLE);
		assertIndexes(TABLE, "text(text)");

		// The declared index starts with another column.
		declareIndex(TABLE, "idx", false, "other", "text");
		derive(types);
		assertNoProblems();
		assertIndexes(TABLE, "text(text)");

		// An equal index, also if it has more columns.
		declareIndex(TABLE, "idx2", false, "text", "other");
		derive(types);
		assertNoProblems();
		assertTrue(_result.isEmpty());
		derive(type("A", SUB_TABLE, "", property("text", "String", "<with-db-index/>")));
		assertNoProblems();
		assertTrue(_result.isEmpty());
	}

	/** The columns of a reference have an index already. */
	public void testIndexOfReference() throws Exception {
		derive(type("P", SUB_TABLE, "", "") + type("A", TABLE, "", reference("ref", "A", "", ON_INDEX)
			+ reference("historic", "A", "history-type='mixed'", ON_INDEX)
			+ reference("parts", "P", "composite='true' multiple='true'", ON_INDEX)));

		assertNoProblems();
		assertIndexes(TABLE);
		assertIndexes(SUB_TABLE);
		assertEquals("BRANCH REF_ID REV_MAX", dbIndexes(TABLE, false).get("REF"));
		assertEquals("BRANCH CONTAINER_ID REV_MAX", dbIndexes(SUB_TABLE, false).get("CONTAINER"));
	}

	/** A declared reference that switches off its index. */
	public void testIndexOfDeclaredReference() throws Exception {
		KIReferenceConfig declared = TypedConfiguration.newConfigItem(KIReferenceConfig.class);
		declared.setAttributeName("ref");
		declared.setValueType(TABLE);
		declared.setMonomorphic(true);
		DBColumnDerivation.set(declared, DOXMLConstants.USE_DEFAULT_INDEX_ATTRIBUTE, Boolean.FALSE);
		((MetaObjectConfig) _schema.getMetaObjects().getTypes().get(TABLE)).getAttributes().add(declared);

		derive(type("A", TABLE, "", reference("ref", "A", "", ON_INDEX)));
		assertNoProblems();
		assertIndexes(TABLE, "ref(ref)");
		assertEquals(Map.of("REF_ID", "BRANCH REF_ID REV_MAX"), dbIndexes(TABLE, false));

		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-index/><storage-algorithm>"
			+ "<foreign-key-storage storage-attribute='ref'/></storage-algorithm>")));
		assertNoProblems();
		assertIndexes(TABLE, "ref(ref)");
	}

	/** At an attribute without column, the annotation has no effect. */
	public void testIndexWithoutColumn() throws Exception {
		derive(type("A", TABLE, "", property("text", "String", "<with-db-index/>")));
		assertWarning("m:A#text", "<with-db-index>", "<with-db-columns>");
		assertTrue(_result.isEmpty());

		derive(type("A", null, "", property("text", "String", ON_INDEX)));
		assertWarning("m:A#text", "<with-db-index>", "GenericObject", "<table>");

		derive(type("A", TABLE, "", property("content", "Binary", "<with-db-index/>")));
		assertWarning("m:A#content", "binary");

		derive(type("A", TABLE, "", property("computed", "String",
			"<with-db-index/><storage-algorithm><derived-storage><expression-evaluation>"
				+ "<method-call method='com.top_logic.knowledge.service.Revision#getLog()'/>"
				+ "</expression-evaluation></derived-storage></storage-algorithm>")));
		assertWarning("m:A#computed", "not stored");

		derive(type("A", TABLE, "", reference("ref", "A", "", "<with-db-index/>")));
		assertWarning("m:A#ref", "link table", "<with-db-columns>");
		derive(type("A", TABLE, "", reference("refs", "A", "multiple='true'", "<with-db-index/>")));
		assertWarning("m:A#refs", "link table");
		assertFalse(_log.getInfos().toString().contains("<with-db-columns>"));

		// Only a part of the objects has no column.
		declareTable("Other", "TLObject");
		derive(type("A", TABLE, "", property("x", "String", ON_INDEX))
			+ subtype("B", "A", "Other", "", override("x", "<with-db-columns value='false'/>")));
		assertWarning("m:A#x", "some objects", "'Other'");
		assertIndexes(TABLE, "x(x)");

		// The objects of a type without own table have no effect on the others.
		derive(type("A", null, "", property("x", "String", ON_INDEX)) + subtype("B", "A", TABLE, "", ""));
		assertNoProblems();
		assertIndexes(TABLE, "x(x)");
	}

	/** The annotation is not allowed at a type. */
	public void testIndexOfType() throws Exception {
		try {
			derive(type("A", TABLE, "<with-db-index/>", property("text", "String", "")));
		} catch (Throwable ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("with-db-index"));
			return;
		}
		fail("The type must not have the annotation.");
	}

	/** A column without limited size cannot be indexed. */
	public void testIndexOfUnlimitedColumn() throws Exception {
		derive(type("A", TABLE, "", property("numbers", "Long", ON_INDEX).replace("<property", "<property multiple='true'")));
		assertError("m:A#numbers", "<with-db-index>", "NUMBERS", "no limited size");
		derive(type("A", TABLE, "", property("text", "Text", ON_INDEX)));
		assertError("m:A#text", "no limited size");

		// The database stores such a text as CLOB.
		H2Helper.Config config = TypedConfiguration.newConfigItem(H2Helper.Config.class);
		config.setNVarcharLimit(1000);
		_dialect = new H2Helper(new DefaultInstantiationContext(new AssertProtocol()), config);
		derive(type("A", TABLE, "", property("text", "String", ON_INDEX + size(1000))));
		assertNoProblems();
		derive(type("A", TABLE, "", property("text", "String", ON_INDEX)));
		assertError("m:A#text", "no limited size", "<size-constraint>");
	}

	/** The size of the values in an index is limited. */
	public void testIndexSize() throws Exception {
		String unlimited = type("A", TABLE, "", property("text", "String", ON_INDEX));
		Map<Class<? extends DBHelper>, Integer> limits = Map.of(MSSQLHelper.class, 842, MySQLHelper.class, 764,
			PostgreSQLHelper.class, 666, DB2Helper.class, 248);
		for (var limit : limits.entrySet()) {
			_dialect = DBHelper.createDefaultInstance(limit.getKey());
			int size = limit.getValue();
			derive(unlimited);
			assertError("m:A#text", "TEXT", "1333", "at most " + size + " characters", "<size-constraint>");
			derive(type("A", TABLE, "", property("text", "String", ON_INDEX + size(size + 1))));
			assertError("m:A#text", "at most " + size + " characters");
			derive(type("A", TABLE, "", property("text", "String", ON_INDEX + size(size))));
			assertNoProblems();
			// The largest size counts.
			derive(type("A", TABLE, "", property("text", "String", ON_INDEX + size(size)))
				+ type("B", TABLE, "", property("text", "String", "<with-db-columns/>")));
			assertError("m:A#text", "at most " + size + " characters", "all properties");
		}
		for (Class<? extends DBHelper> dialect : List.of(H2Helper.class, Oracle12Helper.class)) {
			_dialect = DBHelper.createDefaultInstance(dialect);
			derive(unlimited);
			assertNoProblems();
		}

		_dialect = DBHelper.createDefaultInstance(MySQLHelper.class);
		declareColumn(TABLE, "text", MOPrimitive.STRING);
		derive(unlimited);
		assertNoProblems();
		((PrimitiveAttributeConfig) ((MetaObjectConfig) _schema.getMetaObjects().getTypes().get(TABLE))
			.getAttributes().get(0)).setDBSize(1000);
		derive(unlimited);
		assertError("m:A#text", "definition of the table");
	}

	/** An index that another database cannot create is reported once. */
	public void testIndexInOtherDatabases() throws Exception {
		_otherDialects = ModelSchemaContributor.otherDialects(H2);
		String model = type("A", TABLE, "", property("text", "String", ON_INDEX) + property("short", "String", ON_INDEX
			+ size(248)) + property("number", "Integer", ON_INDEX))
			+ type("B", TABLE, "", property("text", "String", ON_INDEX));
		derive(model);
		assertWarning("m:A#text", "m:B#text", "TEXT", TABLE, "1333 characters", "Db2 (5348 bytes required, 1008 bytes",
			"SQL Server (2682 bytes required, 1700 bytes", "MySQL (", "PostgreSQL (", "<size-constraint>",
			"at most 248 characters");
		assertEquals(_log.getInfos().toString(), 1, _log.getInfos().size());
		assertFalse(_log.getInfos().toString(), _log.getInfos().get(0).contains("Oracle"));
		assertIndexes(TABLE, "number(number)", "short(short)", "text(text)");

		// Some databases store such a text as CLOB.
		derive(type("A", TABLE, "", property("text", "String", ON_INDEX + size(20000))));
		assertWarning("m:A#text", "cannot be indexed", "at most 248 characters");

		derive(type("A", TABLE, "", property("text", "String", ON_INDEX + size(249))));
		assertWarning("Db2", "at most 248 characters");
		assertFalse(_log.getInfos().toString(), _log.getInfos().get(0).contains("MySQL"));
		derive(type("A", TABLE, "", property("text", "String", ON_INDEX + size(248))));
		assertNoProblems();

		// The index is not possible in the current database.
		_dialect = DBHelper.createDefaultInstance(MySQLHelper.class);
		_otherDialects = ModelSchemaContributor.otherDialects(_dialect);
		derive(model);
		assertError("m:A#text");
		assertEquals(List.of(), _log.getInfos());

		H2Helper.Config config = TypedConfiguration.newConfigItem(H2Helper.Config.class);
		config.setMaxIndexSize(Long.valueOf(10000));
		_dialect = new H2Helper(new DefaultInstantiationContext(new AssertProtocol()), config);
		_otherDialects = ModelSchemaContributor.otherDialects(_dialect);
		derive(model);
		assertNoProblems();
	}

	/** The name of an index is unique in the database. */
	public void testIndexNames() throws Exception {
		// The name of another index of the table.
		declareColumn(TABLE, "a", MOPrimitive.STRING);
		declareColumn(TABLE, "b", MOPrimitive.STRING);
		declareIndex(TABLE, "a", false, "b");
		// In the name space of the database: TEST_TABLE_X.
		declareTable("TestTableX", "TLObject");
		String types = type("A", TABLE, "", property("a", "String", "<with-db-index/>")
			+ property("x", "String", ON_INDEX));
		derive(types);
		assertNoProblems();
		List<String> names = indexNames(TABLE);
		assertEquals(names.toString(), 2, names.size());
		assertTrue(names.get(0), names.get(0).startsWith("a_"));
		assertTrue(names.get(1), names.get(1).startsWith("x_"));
		derive(types);
		assertEquals(names, indexNames(TABLE));
	}

	private List<String> indexNames(String table) {
		return _result.get(table).getIndex().stream().map(IndexConfig::getName).sorted().toList();
	}

	/** Checks the contributed indexes with the names of their attributes. */
	private void assertIndexes(String table, String... expected) {
		List<IndexConfig> indexes = _result.containsKey(table) ? _result.get(table).getIndex() : List.of();
		for (IndexConfig index : indexes) {
			assertTrue(index.isContributed());
			assertFalse(index.isUnique());
			assertFalse(index.isCustom());
		}
		assertEquals(List.of(expected), indexes.stream().map(index -> index.getName() + "(" + index.getIndexParts()
			.stream().map(IndexPartConfig::getName).collect(Collectors.joining(",")) + ")").sorted().toList());
	}

	private void setMultipleBranches(boolean multipleBranches) {
		DBColumnDerivation.set(_schema, SchemaConfiguration.MULTIPLE_BRANCHES_ATTRIBUTE,
			Boolean.valueOf(multipleBranches));
	}

	/**
	 * The columns of the indexes of the given table in the database by the name of the index, without
	 * the indexes that each table has.
	 */
	private Map<String, String> dbIndexes(String table, boolean branchLast) throws Exception {
		SchemaConfiguration schema = TypedConfiguration.copy(_schema);
		DBColumnDerivation.addTo(schema, List.copyOf(_result.values()));
		schema.setBranchLast(Boolean.valueOf(branchLast));
		MOClass type = (MOClass) new DefaultInstantiationContext(new AssertProtocol()).getInstance(schema)
			.createMORepository(H2, DefaultMOFactory.INSTANCE).getMetaObject(table);
		Map<String, String> result = new TreeMap<>();
		for (DBIndex index : SchemaSetup.createTable(type).getIndices()) {
			result.put(index.getDBName(),
				index.getColumns().stream().map(DBColumn::getDBName).collect(Collectors.joining(" ")));
		}
		result.keySet().removeAll(Set.of("REV_MIN", "REV_MAX", "T_TYPE"));
		return result;
	}

	private void declareIndex(String table, String name, boolean unique, String... columns) {
		IndexConfig index = TypedConfiguration.newConfigItem(IndexConfig.class);
		index.setName(name);
		DBColumnDerivation.set(index, DOXMLConstants.UNIQUE_ATTRIBUTE, Boolean.valueOf(unique));
		for (String column : columns) {
			IndexPartConfig part = TypedConfiguration.newConfigItem(IndexPartConfig.class);
			part.setName(column);
			index.getIndexParts().add(part);
		}
		((MetaObjectConfig) _schema.getMetaObjects().getTypes().get(table)).getIndex().add(index);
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
		List<MetaObjectConfig> derived = DBColumnDerivation.derive(_log, model, _schema, _dialect, _otherDialects);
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

	private static String reference(String name, String type, String attributes, String annotations) {
		return "<reference name='" + name + "' type='" + type + "'" + (attributes.isEmpty() ? "" : " " + attributes)
			+ "><annotations>" + annotations + "</annotations></reference>";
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

	private void assertReference(String table, String name, String targetType, HistoryType historyType,
			DeletionPolicy deletionPolicy) {
		ReferenceAttributeConfig column = reference(table, name);
		assertEquals(targetType, column.getValueType());
		assertEquals(!"Object".equals(targetType), column.isMonomorphic());
		assertEquals(historyType, column.getHistoryType());
		assertEquals(deletionPolicy, column.getDeletionPolicy());
		assertFalse(column.isMandatory());
		assertTrue(column.isContributed());
	}

	/** The columns of the references in the given table. */
	private String inlineReferences(String table) {
		return ContributedAttributes.references(_result.get(table)).stream()
			.map(reference -> reference.getName() + "="
				+ InlineReference.attributes(reference).stream().collect(Collectors.joining("/")))
			.sorted().collect(Collectors.joining(", "));
	}

	/** The names of the database columns of the given attribute in the resulting schema. */
	private List<String> dbColumns(String table, String attribute) throws Exception {
		SchemaConfiguration schema = TypedConfiguration.copy(_schema);
		DBColumnDerivation.addTo(schema, List.copyOf(_result.values()));
		MOClass type = (MOClass) new DefaultInstantiationContext(new AssertProtocol()).getInstance(schema)
			.createMORepository(H2, DefaultMOFactory.INSTANCE).getMetaObject(table);
		return Stream.of(type.getAttribute(attribute).getDbMapping()).map(DBAttribute::getDBName).toList();
	}

	private ReferenceAttributeConfig reference(String table, String name) {
		return (ReferenceAttributeConfig) attribute(table, name);
	}

	private PrimitiveAttributeConfig column(String table, String name) {
		return (PrimitiveAttributeConfig) attribute(table, name);
	}

	private AttributeConfig attribute(String table, String name) {
		for (AttributeConfig column : _result.get(table).getAttributes()) {
			if (name.equals(column.getAttributeName())) {
				return column;
			}
		}
		throw new AssertionError("No column '" + name + "' in table '" + table + "'.");
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestDBColumnDerivation.class,
			DataAccessService.Module.INSTANCE, AttributeSettings.Module.INSTANCE, CompatibilityService.Module.INSTANCE));
	}

}
