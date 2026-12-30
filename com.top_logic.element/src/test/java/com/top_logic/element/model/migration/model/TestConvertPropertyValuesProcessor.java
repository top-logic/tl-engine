/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import junit.framework.Test;

import com.top_logic.basic.DateUtil;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.element.model.schema.AbstractColumnAdaptionTest;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.model.TLPrimitive;

/**
 * Test of {@link ConvertPropertyValuesProcessor}.
 */
@SuppressWarnings("javadoc")
public class TestConvertPropertyValuesProcessor extends AbstractColumnAdaptionTest {

	private static final String OLD = "ToBeDeleted_1";

	public void testNumberToText() throws Exception {
		doTest("Integer", "String", String::valueOf, 1, 2, 2, null, -3);
	}

	public void testNumberToTextWithColumn() throws Exception {
		doTestWithColumn("Integer", "String", String::valueOf, 1, 2, 2, null, -3);
	}

	public void testTextToNumber() throws Exception {
		doTest("String", "Integer", value -> Integer.valueOf(value.toString().strip()), "1", " 2 ", null, "-3");
	}

	public void testTextToNumberWithColumn() throws Exception {
		doTestWithColumn("String", "Double", value -> Double.valueOf(value.toString()), "1", "2.5", null, "-3e2");
	}

	public void testEmptyText() throws Exception {
		doTest("String", "Integer", value -> Map.of("1", 1).get(value), "1", "", " ", "1");
	}

	public void testBooleanToText() throws Exception {
		doTest("Tristate", "String", String::valueOf, true, false, null, true);
	}

	public void testTextToBoolean() throws Exception {
		doTest("String", "Tristate", value -> Boolean.valueOf(value.toString()), "true", "False", null);
	}

	public void testNumberToBoolean() throws Exception {
		doTest("Integer", "Tristate", value -> value.equals(1), 1, 0, null);
	}

	public void testDayToText() throws Exception {
		doTest("Day", "String", value -> value.equals(DAY) ? "2026-01-15" : "2026-07-01", DAY,
			DateUtil.createDate(2026, 6, 1));
	}

	public void testTextToDay() throws Exception {
		doTestWithColumn("String", "Day", value -> DAY, "2026-01-15");
	}

	public void testDateTime() throws Exception {
		Date date = new Date(DAY.getTime() + 12345678);
		doTest("DateTime", "Long", value -> ((Date) value).getTime(), date);
	}

	public void testDateTimeToText() throws Exception {
		doTest("DateTime", "String", value -> "2026-01-15T10:20:30.123Z", new Date(1768472430123L));
	}

	/** The migration fails with the reasons and keeps the old values. */
	public void testNotConvertible() throws Exception {
		String sub =
			type("Special", subTable(_id), "", "<generalizations><generalization type=\"Item\"/></generalizations>");
		start(model(item("", property("a", "String")), sub));
		create("valid", "Item", Map.of("a", "one"));
		ObjectId first = create("first", "Special", Map.of("a", "1"));
		set(first, "a", "one");
		set(first, "a", "1.5");
		create("second", "Special", Map.of("a", "99999999999"));
		String right = model(item("", property("a", "Integer")), sub);
		String problem = failedStart(right, migration("Integer", ""));
		assertContains("4 values of the property '" + type("Item") + "#" + OLD
			+ "' cannot be converted to the data type 'tl.core:Integer' of the property '" + type("Item") + "#a'",
			problem);
		assertContains("'one' (no number)", problem);
		assertContains("'1.5' (", problem);
		assertContains("'99999999999' (", problem);
		resetMigration();

		// Nothing is stored for the new property, the old values are kept.
		assertEquals(List.of(OLD), flexAttributes());
		assertEquals(List.of("1", "1.5", "99999999999", "one", "one"),
			sql("SELECT " + ref(AbstractFlexDataManager.VARCHAR_DATA_DBNAME) + " FROM "
				+ ref(AbstractFlexDataManager.FLEX_DATA_DB_NAME) + " WHERE "
				+ ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " = '" + OLD + "' AND "
				+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " IN ('" + table() + "', '" + subTable(_id)
				+ "') ORDER BY 1").stream().map(row -> row.get(0)).toList());
		start(_files.get(MODEL_FILE));
	}

	/** Maps words to numbers and ignores all others. */
	public static class WordConversion implements PropertyValueConversion {
		@Override
		public Object convert(TLPrimitive sourceType, TLPrimitive targetType, Object value) {
			assertEquals("String", sourceType.getName());
			assertEquals("Integer", targetType.getName());
			return switch ((String) value) {
				case "one" -> 1;
				case "two" -> 2;
				default -> null;
			};
		}
	}

	public void testOwnRule() throws Exception {
		doTest("String", "Integer", WordConversion.class, false,
			value -> Map.of("one", 1, "two", 2).get(value), "one", "three", "two");
	}

	/** Returns values of a wrong type. */
	public static class WrongConversion implements PropertyValueConversion {
		@Override
		public Object convert(TLPrimitive sourceType, TLPrimitive targetType, Object value) {
			return "text";
		}
	}

	public void testRuleWithWrongType() throws Exception {
		start(model(item("", property("a", "String"))));
		create("first", "Item", Map.of("a", "1"));
		String problem = failedStart(model(item("", property("a", "Integer"))), migration("Integer", conversion(WrongConversion.class)));
		assertContains("the result of the conversion has the type 'java.lang.String'", problem);
		resetMigration();
		start(_files.get(MODEL_FILE));
	}

	public void testMultiple() throws Exception {
		String attributes = "\" multiple=\"true\" ordered=\"true\" bag=\"true";
		start(model(item("", property("a", "Integer" + attributes))));
		ObjectId first = create("first", "Item", Map.of("a", List.of(1, 2)));
		set(first, "a", List.of(3));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		start(model(item("", property("a", "String" + attributes))),
			migration("String\" multiple=\"true\" ordered=\"true\" bag=\"true", ""));
		before.replaceAll((key, value) -> value instanceof List<?> list ? list.stream().map(String::valueOf).toList()
			: value);
		assertState(before, state(rev));
		assertComplete();
	}

	/** Both properties have the same column. */
	public void testExplicitColumnName() throws Exception {
		doTestSameStorage(column("shared"), true);
	}

	/** Both properties have the same storage attribute. */
	public void testExplicitStorageAttribute() throws Exception {
		doTestSameStorage(
			"<storage-algorithm><primitive-storage storage-attribute=\"shared\"/></storage-algorithm>", false);
	}

	private void doTestSameStorage(String annotation, boolean column) throws Exception {
		start(model(item("", property("a", "Integer", annotation))));
		ObjectId first = create("first", "Item", Map.of("a", 1));
		set(first, "a", 2);
		create("second", "Item", Map.of("a", 3));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String right = model(item("", property("a", "String", annotation)));
		start(right, proposedMigration(right));
		before.replaceAll((key, value) -> value instanceof Integer ? value.toString() : value);
		assertState(before, state(rev));
		assertEquals(column ? List.of() : List.of("shared"), flexAttributes());
		assertComplete();
	}

	/** The migration proposed by the comparison of the models keeps the values. */
	public void testProposedMigration() throws Exception {
		String sub = type("Special", subTable(_id), "", "<generalizations><generalization type=\"Item\"/></generalizations>");
		for (String annotation : new String[] { "", ON }) {
			String name = annotation.isEmpty() ? "flex" : "column";
			start(model(item(annotation, property(name, "Integer"), property("other", "String")), sub));
			ObjectId first = create("first" + name, "Item", Map.of(name, 1, "other", "x"));
			create("sub" + name, "Special", Map.of(name, 3));
			set(first, name, 2);
			set(first, "other", "y");
			long rev = lastRevision();
			Map<String, Object> before = state(rev);

			String right = model(item(annotation, property(name, "String"), property("other", "String")), sub);
			String processors = proposedMigration(right);
			int last = -1;
			for (String tag : List.of("<update-property", "<create-property", "<convert-property-values",
				"<delete-property")) {
				int index = processors.indexOf(tag);
				assertTrue(tag + " in " + processors, index > last);
				last = index;
			}
			start(right, processors);
			before.replaceAll((key, value) -> value instanceof Integer ? value.toString() : value);
			assertState(before, state(rev));
			assertComplete();
			for (ObjectId id : _objects.keySet()) {
				inTransaction(() -> object(id, Revision.CURRENT_REV).tDelete());
			}
			_objects.clear();
		}
	}

	/** The converted values are moved to a declared column. */
	public void testDeclaredColumn() throws Exception {
		start(model(item("", property("a", "Integer"))));
		ObjectId first = create("first", "Item", Map.of("a", 1));
		set(first, "a", 2);
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		PrimitiveAttributeConfig declared = TypedConfiguration.newConfigItem(PrimitiveAttributeConfig.class);
		declared.setAttributeName("b");
		declared.setValueType(MOPrimitive.STRING);
		declared.setDBSize(100);
		_declaredColumns.put(table(), List.of(declared));
		String b = property("b", "String");
		start(model(item("", b)),
			"<add-mo-attribute table=\"" + table() + "\"><mo_attribute att_name=\"b\" att_type=\"String\" db_size=\"100\"/>"
				+ "</add-mo-attribute><create-property name=\"" + type("Item") + "#b\" type=\"tl.core:String\"/>"
				+ convert("a", "b", "") + "<delete-property name=\"" + type("Item") + "#a\"/>");
		before.replaceAll((key, value) -> value.toString());
		assertState(before, state(rev, Map.of("a", "b")));
		assertTrue(hasColumn(table(), "b"));
		assertEquals(List.of(), flexAttributes());
	}

	/** Existing values are not replaced. */
	public void testExistingTargetValues() throws Exception {
		start(model(item("", property("a", "Integer"), property("b", "String"))));
		create("first", "Item", Map.of("a", 1, "b", "x"));
		String problem = failedStart(_files.get(MODEL_FILE), convert("a", "b", ""));
		assertContains("already have values of the property", problem);
		resetMigration();
		start(_files.get(MODEL_FILE));
	}

	/** The errors of a migration that fails. */
	private String failedStart(String model, String processors) throws Exception {
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.ERROR), true);
		try {
			assertNotNull(tryStart(model, processors));
			return log.getLogEntries().stream().map(LogEntry::getMessage).collect(Collectors.joining("\n"));
		} finally {
			log.deactivate();
		}
	}

	private void doTest(String left, String right, Function<Object, Object> expected, Object... values)
			throws Exception {
		doTest(left, right, null, false, expected, values);
	}

	private void doTestWithColumn(String left, String right, Function<Object, Object> expected, Object... values)
			throws Exception {
		doTest(left, right, null, true, expected, values);
	}

	private void doTest(String left, String right, Class<? extends PropertyValueConversion> rule, boolean column,
			Function<Object, Object> expected, Object... values) throws Exception {
		String annotation = column ? ON : "";
		start(model(item(annotation, property("a", left))));
		Map<String, Object> initial = new HashMap<>();
		initial.put("a", values[0]);
		ObjectId first = create("first", "Item", initial);
		create("second", "Item", initial);
		for (int n = 1; n < values.length; n++) {
			set(first, "a", values[n]);
		}
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item(annotation, property("a", right))),
			migration(right, rule == null ? "" : conversion(rule)));
		before.replaceAll((key, value) -> value == null || value.equals("deleted") ? value : expected.apply(value));
		assertState(before, state(rev));
		assertEquals(column ? List.of() : List.of("a"), flexAttributes());
		assertEquals(column, hasColumn(table(), "a"));
		assertFalse(hasColumn(table(), OLD));
		assertComplete();
	}

	private static String conversion(Class<? extends PropertyValueConversion> rule) {
		return "<conversion class=\"" + rule.getName() + "\"/>";
	}

	private String migration(String type, String conversion) {
		return "<update-property name=\"" + type("Item") + "#a\" new-name=\"" + type("Item") + "#" + OLD + "\"/>"
			+ "<create-property name=\"" + type("Item") + "#a\" type=\"tl.core:" + type + "\"/>"
			+ convert(OLD, "a", conversion)
			+ deleteOld();
	}

	private String deleteOld() {
		return "<delete-property name=\"" + type("Item") + "#" + OLD + "\"/>";
	}

	private String convert(String source, String target, String conversion) {
		return "<convert-property-values source=\"" + type("Item") + "#" + source + "\" target=\"" + type("Item")
			+ "#" + target + "\">" + conversion + "</convert-property-values>";
	}

	public static Test suite() {
		return suite(TestConvertPropertyValuesProcessor.class);
	}

}
