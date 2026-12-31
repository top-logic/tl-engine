/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import static com.top_logic.model.search.expr.query.QueryExecutor.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import junit.framework.Test;

import test.com.top_logic.model.search.model.testJavaBinding.EnumsDerived;
import test.com.top_logic.model.search.model.testJavaBinding.Primitives;
import test.com.top_logic.model.search.model.testJavaBinding.ReferencesDerived;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.col.MapBuilder;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.XmlDateTimeFormat;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyTemplate;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.meta.MetaAttributeFactory;
import com.top_logic.element.meta.MetaElementFactory;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassProperty;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLScope;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.TransientObject;
import com.top_logic.model.config.annotation.UnorderedEnum;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.search.expr.AnnotatedSearchExpression;
import com.top_logic.model.search.expr.CompareKind;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.operations.CalendarFunctions;
import com.top_logic.model.search.expr.config.operations.DateFunctions;
import com.top_logic.model.search.expr.config.operations.DisplayFunctions;
import com.top_logic.model.search.expr.config.operations.FormatFunctions;
import com.top_logic.model.search.expr.config.operations.TLScriptMethod;
import com.top_logic.model.search.expr.config.operations.TextFunctions;
import com.top_logic.model.search.expr.interpreter.ConstantFolding;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.expr.supplier.SearchExpressionNow;
import com.top_logic.model.search.expr.supplier.SearchExpressionToday;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test for evaluating {@link SearchExpression}s.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestSearchExpression extends AbstractSearchExpressionTest {

	public void testKBSearchWithTransientObjects() {
		with("TestSearchExpression-testKBSearchTransient.scenario.xml",
			scenario -> {
				TLObject a0 = scenario.getObject("a0");
				assertEquals("A0", a0.tValueByName("name"));
				TLObject a1 = scenario.getObject("a1");
				assertEquals("A1", a1.tValueByName("name"));
				TLObject a2 = scenario.getObject("a2");
				assertEquals("A1", a2.tValueByName("name"));
				assertNotNull(a2);

				QueryExecutor search = QueryExecutor.compile(search(
					"context -> all(`TestSearchExpression:A`).filter(x -> $x != $context).filter(x -> $x.get(`TestSearchExpression:A#name`) == $context.get(`TestSearchExpression:A#name`)).toSet()"));
				assertEquals(set(), search.execute(a0));
				assertEquals(set(a1), search.execute(a2));
				assertEquals(set(a2), search.execute(a1));

				TLClass tType = (TLClass) a0.tType();
				TLObject transientObject = TransientObjectFactory.INSTANCE.createObject(tType);
				transientObject.tUpdateByName("name", "A1");

				assertEquals(set(a1, a2), search.execute(transientObject));

				TLObject newPersistentObject =
					DynamicModelService.getFactoryFor(tType.getModule().getName()).createObject(tType);
				newPersistentObject.tUpdateByName("name", "A1");

				assertEquals(set(a1, a2), search.execute(newPersistentObject));

				// An unstored object need not report a table: it can never be stored in one. A form's
				// editing buffer for an object being created is such an object.
				assertEquals(set(a1, a2), search.execute(new WithoutTable(tType, "A1")));
			});
	}

	/**
	 * Unstored {@link TLObject} that has neither a handle nor a table, as an editing buffer for an
	 * object being created has.
	 */
	private static class WithoutTable extends TransientObject {

		private final TLStructuredType _type;

		private final String _name;

		WithoutTable(TLStructuredType type, String name) {
			_type = type;
			_name = name;
		}

		@Override
		public TLStructuredType tType() {
			return _type;
		}

		@Override
		public Object tValue(TLStructuredTypePart part) {
			return "name".equals(part.getName()) ? _name : null;
		}

		@Override
		public MOStructure tTable() {
			throw new UnsupportedOperationException("Not stored in any table.");
		}
	}

	public void testKBSearch() {
		with("TestSearchExpression-testKBSearch.scenario.xml",
			scenario -> {
				TLObject a0 = scenario.getObject("a0");
				assertNotNull(a0);
				assertNotNull(
					"Test should test delegating filter access to KB, therefore the name attribute must be a database column",
					a0.tTable().getAttributeOrNull("name"));
				TLObject a1 = scenario.getObject("a1");
				assertNotNull(a1);
				TLObject a2 = scenario.getObject("a2");
				assertNotNull(a2);
				SearchExpression search = search(
					"x -> all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#name`) == 'A0').singleElement() == $x");
				assertTrue((Boolean) execute(search, a0));

				QueryExecutor search1 = QueryExecutor.compile(search(
					"name -> all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#name`) == $name)"));
				assertEquals(list(a0), search1.execute("A0"));
				assertEquals(set(a1, a2), asSet(search1.execute("A1")));
				assertEquals("Search must not fail using type-incompatible argument.", list(), search1.execute(list()));

				TLObject a3 = scenario.getObject("a3");
				assertNotNull(a3);
				assertEquals(list(a3), search1.execute("true"));
				assertEquals("Fuzzy match expected.", list(a3), execute(search(
					"all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#name`) == true)")));
				assertEquals("Fuzzy match expected.", list(a3), search1.execute(true));
			});
	}

	public void testReferenceKBSearch() {
		with("TestSearchExpression-testReferenceKBSearch.scenario.xml",
			scenario -> {
				TLObject a0 = scenario.getObject("a0");
				assertNotNull(a0);
				TLObject a1 = scenario.getObject("a1");
				assertNotNull(a1);
				TLObject a2 = scenario.getObject("a2");
				assertNotNull(a2);

				QueryExecutor search = QueryExecutor.compile(search(
					"other -> all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#other`) == $other)"));
				assertEquals(set(a1, a0), asSet(search.execute(a2)));
				assertEquals(set(a2), asSet(search.execute((TLObject) null)));

				SearchExpression searchNullAsLiteral = search(
					"all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#other`) == null)");
				assertEquals(set(a2), executeAsSet(searchNullAsLiteral));

				// Filter on an attribute of the referenced object, compared with a parameter.
				assertEquals(set(a0, a1), evalAsSet(
					"name -> all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#other`).get(`TestSearchExpression:WithDatabaseColumns#name`) == $name)",
					"A2"));

				// Same filter, but evaluated in memory, because the transient object cannot be passed
				// to the database.
				TLObject transientObject = (TLObject) execute(
					search("new(`TestSearchExpression:WithDatabaseColumns`, transient: true)"));
				assertEquals(set(a0, a1), evalAsSet(
					"name -> t -> all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#other`).get(`TestSearchExpression:WithDatabaseColumns#name`) == $name or $x.get(`TestSearchExpression:WithDatabaseColumns#other`) == $t)",
					"A2", transientObject));
			});
	}

	/**
	 * TLScript only uses {@link Double} values, the {@link KnowledgeBase} also uses
	 * {@link Integer}. This test tests usage of integer values together with {@link KBQuery}.
	 */
	public void testKBNumberTypes() {
		with("TestSearchExpression-testFuzzyKBSearch.scenario.xml",
			scenario -> {
				TLObject a4 = scenario.getObject("a4");
				assertNotNull(a4);
				TLObject a5 = scenario.getObject("a5");
				assertNotNull(a5);

				SearchExpression filterKB = search(
					"all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#int`) == 15)");
				assertEquals(list(a4), execute(filterKB));

				SearchExpression filterKBWithParam = search(
					"intVal -> all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#int`) == $intVal)");
				assertEquals(list(a4), execute(filterKBWithParam, 15));

				SearchExpression filterInMemory = search(
					"all -> $all.filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#int`) == 15)");
				assertEquals(list(a4), execute(filterInMemory, list(a4, a5)));

				SearchExpression filterInMemoryWithParam = search(
					"all -> intVal -> $all.filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#int`) == $intVal)");
				assertEquals(list(a4), execute(filterInMemoryWithParam, list(a4, a5), 15));

			});
		with("TestSearchExpression-testFuzzyKBSearch.scenario.xml",
			scenario -> {
				TLObject a4 = scenario.getObject("a4");
				assertNotNull(a4);
				TLObject a5 = scenario.getObject("a5");
				assertNotNull(a5);

				SearchExpression filterKB = search(
					"all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#double`) == 16)");
				assertEquals(list(a4), execute(filterKB));

				SearchExpression filterKBWithParam = search(
					"intVal -> all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#double`) == $intVal)");
				assertEquals(list(a4), execute(filterKBWithParam, 16));

				SearchExpression filterInMemory = search(
					"all -> $all.filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#double`) == 16)");
				assertEquals(list(a4), execute(filterInMemory, list(a4, a5)));

				SearchExpression filterInMemoryWithParam = search(
					"all -> intVal -> $all.filter(x -> $x.get(`TestSearchExpression:WithDatabaseColumns#double`) == $intVal)");
				assertEquals(list(a4), execute(filterInMemoryWithParam, list(a4, a5), 16));
			});
	}

	/**
	 * Order comparisons ({@code <}, {@code <=}, {@code >}, {@code >=}) on database columns are
	 * delegated to the database.
	 *
	 * <p>
	 * TL-Script normalizes numeric literals to {@link Double}; the literal is adapted back to the
	 * column type (see {@code CompiledLiteral}) so that the comparison can be pushed to SQL. This
	 * test verifies that the database-delegated comparison yields the same result as the in-memory
	 * evaluation, including the boundary case and a non-integral literal against an integer column
	 * (which is not value-preserving and therefore stays interpreted but must still be correct).
	 * </p>
	 */
	public void testKBCompareOp() {
		with("TestSearchExpression-testFuzzyKBSearch.scenario.xml",
			scenario -> {
				TLObject a4 = scenario.getObject("a4"); // int = 15, double = 16
				TLObject a5 = scenario.getObject("a5"); // int = 16, double = 18
				assertNotNull(a4);
				assertNotNull(a5);

				String intAttr = "`TestSearchExpression:WithDatabaseColumns#int`";
				String longAttr = "`TestSearchExpression:WithDatabaseColumns#long`";
				String doubleAttr = "`TestSearchExpression:WithDatabaseColumns#double`";

				// Integer column, integral literal: the Double literal is adapted to Integer and the
				// comparison is delegated to the database. a4.int = 15, a5.int = 16.
				assertCompareConsistent(set(a5), a4, a5, intAttr, "> 15");
				assertCompareConsistent(set(a4, a5), a4, a5, intAttr, ">= 15");
				assertCompareConsistent(set(a4), a4, a5, intAttr, "< 16");
				assertCompareConsistent(set(a4, a5), a4, a5, intAttr, "<= 16");

				// Long column: the literal is adapted to Long. a4.long = 100, a5.long = 200.
				assertCompareConsistent(set(a5), a4, a5, longAttr, "> 150");
				assertCompareConsistent(set(a4, a5), a4, a5, longAttr, ">= 100");

				// Double column (no conversion needed, TL-Script literals are already Double).
				assertCompareConsistent(set(a5), a4, a5, doubleAttr, "> 16");
				assertCompareConsistent(set(a4, a5), a4, a5, doubleAttr, ">= 16");
				assertCompareConsistent(set(a4), a4, a5, doubleAttr, "< 18");

				// Non-integral literal against an integer column: not value-preserving, so it stays
				// interpreted, but the result must still be correct.
				assertCompareConsistent(set(a5), a4, a5, intAttr, "> 15.5");
			});
	}

	/**
	 * Comparisons on a {@code long} column with literals around the boundary of what a
	 * {@code double} can represent exactly ({@code 2^53}).
	 *
	 * <p>
	 * TL-Script literals are {@link Double}s, so the interpreted comparison against a {@code long}
	 * column happens in {@code double}. {@code CompiledLiteral} only adapts a literal to an exact
	 * {@code long} (delegating to SQL) within the double-safe range ({@code |value| <= 2^53-1}); a
	 * larger literal would otherwise produce an exact SQL comparison that diverges from the
	 * interpreted (lossy) one. This test verifies compiled == interpreted at and beyond that
	 * boundary; in particular {@code == 2^53+1} must match both the {@code 2^53} and the
	 * {@code 2^53+1} row (both round to {@code 2^53} as {@code double}).
	 * </p>
	 */
	public void testLargeLongKBCompare() {
		with("TestSearchExpression-testLargeLongKBCompare.scenario.xml",
			scenario -> {
				TLObject b0 = scenario.getObject("b0"); // long = 2^53-1
				TLObject b1 = scenario.getObject("b1"); // long = 2^53
				TLObject b2 = scenario.getObject("b2"); // long = 2^53+1
				assertNotNull(b0);
				assertNotNull(b1);
				assertNotNull(b2);

				List<TLObject> all = list(b0, b1, b2);
				String longAttr = "`TestSearchExpression:WithDatabaseColumns#long`";

				// Literal within the double-safe range: adapted to Long and delegated to SQL.
				assertCompareConsistent(set(b0), all, longAttr, "== 9007199254740991");
				assertCompareConsistent(set(b1, b2), all, longAttr, "> 9007199254740991");

				// Literal beyond 2^53: not adapted, falls back to interpreted (double) evaluation.
				// 2^53+1 is not double-representable and rounds to 2^53, so it matches both 2^53 rows.
				assertCompareConsistent(set(b1, b2), all, longAttr, "== 9007199254740993");
				assertCompareConsistent(set(b0), all, longAttr, "< 9007199254740992");
			});
	}

	/**
	 * Asserts that a comparison predicate yields the given result both when delegated to the database
	 * (rooted in {@code all(...)}) and when evaluated in memory (rooted in a passed-in list).
	 */
	private void assertCompareConsistent(Set<?> expected, TLObject a4, TLObject a5, String attr, String op)
			throws ParseException {
		assertCompareConsistent(expected, list(a4, a5), attr, op);
	}

	/**
	 * Asserts that a comparison predicate yields the given result both when delegated to the database
	 * (rooted in {@code all(...)}) and when evaluated in memory (rooted in the given list).
	 */
	private void assertCompareConsistent(Set<?> expected, List<TLObject> all, String attr, String op)
			throws ParseException {
		Object kbResult = executeAsSet(search(
			"all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> $x.get(" + attr + ") " + op + ")"));
		assertEquals("Database-delegated result for '" + attr + " " + op + "'.", expected, kbResult);

		Object inMemoryResult = asSet(execute(search(
			"all -> $all.filter(x -> $x.get(" + attr + ") " + op + ")"), all));
		assertEquals("In-memory result for '" + attr + " " + op + "'.", expected, inMemoryResult);
	}

	/**
	 * Filters over objects of which some have no value in the tested database columns, and with
	 * script arguments that are <code>null</code>.
	 *
	 * <p>
	 * In TL-Script, an order comparison with a <code>null</code> operand yields <code>null</code>,
	 * which counts as <code>false</code> in a boolean context, and the negation of
	 * <code>null</code> is <code>true</code>. The database-delegated filter must produce exactly
	 * the result of the in-memory evaluation, although SQL treats a comparison with
	 * <code>NULL</code> as unknown and the negation of unknown as unknown.
	 * </p>
	 */
	public void testKBNullSemantics() {
		with("TestSearchExpression-testKBNullSemantics.scenario.xml",
			scenario -> {
				TLObject c0 = scenario.getObject("c0"); // long = 100
				TLObject c1 = scenario.getObject("c1"); // long = 200
				TLObject c2 = scenario.getObject("c2"); // long not set
				assertNotNull(c0);
				assertNotNull(c1);
				assertNotNull(c2);
				List<TLObject> all = list(c0, c1, c2);

				String l = "$x.get(`TestSearchExpression:WithDatabaseColumns#long`)";

				// Outer variable compared with a column.
				for (Object v : new Object[] { null, 150 }) {
					assertFilterConsistent(all, "$v >= " + l, v);
					assertFilterConsistent(all, "$v <= " + l, v);
					assertFilterConsistent(all, l + " < $v", v);
					assertFilterConsistent(all, "$v >= " + l + " && $v <= " + l, v);
					assertFilterConsistent(all, "!($v >= " + l + ")", v);
					assertFilterConsistent(all, "!($v >= " + l + ") && " + l + " > 0", v);
					assertFilterConsistent(all, "!($v >= " + l + " && " + l + " > 0)", v);
					assertFilterConsistent(all, "$v >= " + l + " || " + l + " > 150", v);
					assertFilterConsistent(all, "($v >= " + l + ") == false", v);
					assertFilterConsistent(all, "false == ($v >= " + l + ")", v);
					assertFilterConsistent(all, "($v >= " + l + ") == null", v);
					assertFilterConsistent(all, "!(($v >= " + l + ") == false)", v);
					assertFilterConsistent(all, l + " == $v", v);
					assertFilterConsistent(all, "!(" + l + " == $v)", v);
				}
				assertEquals(set(), assertFilterConsistent(all, "$v >= " + l, null));
				assertEquals(set(c0, c1, c2), assertFilterConsistent(all, "!($v >= " + l + ")", null));
				assertEquals(set(c0), assertFilterConsistent(all, "$v >= " + l, 150));

				// Boolean outer variable.
				for (Object v : new Object[] { null, true, false }) {
					assertFilterConsistent(all, "$v", v);
					assertFilterConsistent(all, "!$v", v);
					assertFilterConsistent(all, "$v && " + l + " > 150", v);
					assertFilterConsistent(all, "$v || " + l + " > 150", v);
					assertFilterConsistent(all, "!$v && " + l + " > 150", v);
					assertFilterConsistent(all, "!($v && " + l + " > 150)", v);
					assertFilterConsistent(all, "!($v || " + l + " > 150)", v);
					assertFilterConsistent(all, "(" + l + " > 150) == $v", v);
					assertFilterConsistent(all, "!((" + l + " > 150) == $v)", v);
				}
				assertEquals(set(), assertFilterConsistent(all, "$v && " + l + " > 0", null));
				assertEquals(set(c0, c1, c2), assertFilterConsistent(all, "!$v", null));

				// Negated comparisons with a column that is not set in some rows.
				assertEquals(set(c0, c2), assertFilterConsistent(all, "!(" + l + " >= 150)"));
				assertEquals(set(c1, c2), assertFilterConsistent(all, "!(" + l + " < 150)"));
				assertEquals(set(c0, c2), assertFilterConsistent(all, l + " < 150 || !(" + l + " >= 150)"));
				assertEquals(set(c0, c1), assertFilterConsistent(all, "!(!(" + l + " >= 0))"));
				assertEquals(set(c2), assertFilterConsistent(all, "!(" + l + " >= 0 || " + l + " < 0)"));
				assertEquals(set(c1, c2), assertFilterConsistent(all, "!(" + l + " == 100)"));
				assertEquals(set(c0, c1), assertFilterConsistent(all, "!(" + l + " == null)"));
				assertEquals(set(c0, c1), assertFilterConsistent(all, l + " != null"));
				assertEquals(set(c0, c2),
					assertFilterConsistent(all, "!(" + l + " > 150 && $x.get(`TestSearchExpression:WithDatabaseColumns#int`) > 0)"));

				// Comparison results used as values.
				assertEquals(set(c0), assertFilterConsistent(all, "(" + l + " >= 150) == false"));
				assertEquals(set(c2), assertFilterConsistent(all, "(" + l + " >= 150) == null"));
				assertEquals(set(c1, c2), assertFilterConsistent(all, "!((" + l + " >= 150) == false)"));
				assertEquals(set(c0, c1), assertFilterConsistent(all, "(" + l + " >= 0 && true) == (" + l + " >= 0)"));
			});
	}

	/**
	 * Asserts that the given filter predicate over the variable {@code x} yields the same result
	 * when delegated to the database (rooted in {@code all(...)}) and when evaluated in memory
	 * (rooted in the given list).
	 *
	 * @return The common result.
	 */
	private Set<?> assertFilterConsistent(List<TLObject> all, String predicate) throws ParseException {
		Set<?> kbResult = asSet(execute(search(
			"all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> " + predicate + ")")));
		Set<?> inMemoryResult = asSet(execute(search(
			"all -> $all.filter(x -> " + predicate + ")"), all));
		assertEquals("Database-delegated vs. in-memory result for '" + predicate + "'.", inMemoryResult, kbResult);
		return kbResult;
	}

	/**
	 * Asserts that the given filter predicate over the variable {@code x} and the outer variable
	 * {@code v} yields the same result when delegated to the database (rooted in {@code all(...)})
	 * and when evaluated in memory (rooted in the given list).
	 *
	 * @param v
	 *        The value of the outer variable {@code v}, may be <code>null</code>.
	 * @return The common result.
	 */
	private Set<?> assertFilterConsistent(List<TLObject> all, String predicate, Object v) throws ParseException {
		Set<?> kbResult = asSet(QueryExecutor.compile(search(
			"v -> all(`TestSearchExpression:WithDatabaseColumns`).filter(x -> " + predicate + ")")).execute(v));
		Set<?> inMemoryResult = asSet(execute(search(
			"all -> v -> $all.filter(x -> " + predicate + ")"), all, v));
		assertEquals("Database-delegated vs. in-memory result for '" + predicate + "' with v = " + v + ".",
			inMemoryResult, kbResult);
		return kbResult;
	}

	public void testSimpleSearch() {
		with("TestSearchExpression-testSimpleSearch.scenario.xml",
			scenario -> {
				TLObject a1 = scenario.getObject("a1");
				assertNotNull(a1);
				TLObject a2 = scenario.getObject("a2");
				assertNotNull(a2);
				Object context = value(a1, "context");
				assertEquals(scenario.getObject("context"), context);

				assertEquals(a1.tType(), execute(search("x -> $x.type()"), a1));
				assertEquals(a1.tType(), execute(search("x -> $x.type()"), list(a1)));
				assertEquals(a1.tType().getPart("name"), execute(search("t -> $t.attribute('name')"), a1.tType()));

				// Test that implicit flap-map semantics uses lists as intermediate collections.
				TLObject a0 = scenario.getObject("a0");
				TLObject a3 = scenario.getObject("a3");
				assertEquals(25.0,
					execute(search("x -> $x.get(`TestSearchExpression:A#int`).sum()"), list(a0, a1, a2, a3)));

				SearchExpression search1 = search(
					"context -> all(`TestSearchExpression:A`).filter(x -> $context.isEqual($x.get(`TestSearchExpression:A#context`)))");

				assertEquals(set(a1, a2), executeAsSet(search1, context));

				SearchExpression search2 = search(
					"context -> all(`TestSearchExpression:A`).filter(x -> $context.isEqual($x.get(`TestSearchExpression:A#context`)) and $x.get(`TestSearchExpression:A#str`).isEqual('foo'))");

				assertEquals(set(a1), executeInterpretedAsSet(search2, context));
				assertEquals(set(a1), executeAsSet(search2, context));

				SearchExpression search3 = search(
					"context -> val -> all(`TestSearchExpression:A`).filter(x -> $context.isEqual($x.get(`TestSearchExpression:A#context`)) and $x.get(`TestSearchExpression:A#str`).isEqual($val))");

				assertEquals(set(a1), executeAsSet(search3, context, "foo"));

				SearchExpression search4 = search(
					"context -> all(`TestSearchExpression:A`).filter(x -> $context.isEqual($x.get(`TestSearchExpression:A#context`)) and $x.get(`TestSearchExpression:A#name`).isEqual('A1'))");

				assertEquals(set(a1), executeInterpretedAsSet(search4, context));
				assertEquals(set(a1), executeAsSet(search4, context));

				SearchExpression search5 = search(
					"all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#name`) == 'A1').foreach(x -> {$x.set(`TestSearchExpression:A#str`, 'Hello world!'); $x.set(`TestSearchExpression:A#int`, 42);})");
				executeAsSet(search5, context);

				assertEquals("Hello world!", value(a1, "str"));
				assertEquals("bar", value(a2, "str"));
				assertEquals(42, value(a1, "int"));
				assertEquals(0, value(a2, "int"));

				SearchExpression test = search("x -> if($x.get(`TestSearchExpression:A#str`)=='Hello world!', 1, -1)");
				assertEquals(1.0, execute(test, a1));
				assertEquals(-1.0, execute(test, a2));

				SearchExpression search6 =
					search(
						"all(`TestSearchExpression:A`).filter(a -> $a.get(`TestSearchExpression:A#name`).stringEndsWith('2'))");
				assertEquals(set(a2), executeAsSet(search6, context));

				TLStructuredTypePart nameAttr = a1.tType().getPart("name");
				TLStructuredTypePart contextAttr = a1.tType().getPart("context");
				assertEquals(a1.tValue(nameAttr), eval("self -> attr -> $self.get($attr)", a1, nameAttr));
				assertEquals(a1.tValue(contextAttr), eval("self -> attr -> $self.get($attr)", a1, contextAttr));

				assertNotNull(a3);
				Object a3other = a3.tValueByName("other");
				assertNull(a3other);
				assertEquals(null, eval("self -> $self.get(`TestSearchExpression:A#other`)", a3));
				assertEquals("Accessing an attribute of 'null' must not fail.", null,
					eval("self -> $self.get(`TestSearchExpression:A#other`).get(`TestSearchExpression:A#name`)", a3));

				testRefereres(scenario);
				testNameBinding(scenario);
			});
	}

	/**
	 * Combinations of the objects of two searches, where the second one depends on the object found by
	 * the first one, are built with nested <code>map</code> calls.
	 */
	public void testCombinationsOfSearches() {
		with("TestSearchExpression-testSimpleSearch.scenario.xml",
			scenario -> {
				Object pairs = combinations("""
					all(`TestSearchExpression:A`).map(a ->
						all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#other`) == $a)
							.map(b -> {"a": $a, "b": $b})
					).flatten()
					""");

				TLObject a0 = scenario.getObject("a0");
				TLObject otherA1 = scenario.getObject("otherA1");
				assertEquals(
					set(
						list(a0, scenario.getObject("a4")),
						list(otherA1, scenario.getObject("a5")),
						list(otherA1, scenario.getObject("a6"))),
					pairs);
			});
	}

	/**
	 * Like {@link #testCombinationsOfSearches()}, but an object of the first search without a match in
	 * the second one is combined with <code>null</code>.
	 */
	public void testCombinationsOfSearchesWithOptionalPart() {
		with("TestSearchExpression-testSimpleSearch.scenario.xml",
			scenario -> {
				Object pairs = combinations("""
					all(`TestSearchExpression:A`).map(a -> {
						bs = all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#other`) == $a);
						if($bs.isEmpty(), list(null), $bs).map(b -> {"a": $a, "b": $b})
					}).flatten()
					""");

				TLObject a0 = scenario.getObject("a0");
				TLObject otherA1 = scenario.getObject("otherA1");
				assertEquals(
					set(
						list(a0, scenario.getObject("a4")),
						list(otherA1, scenario.getObject("a5")),
						list(otherA1, scenario.getObject("a6")),
						list(scenario.getObject("a1"), null),
						list(scenario.getObject("a2"), null),
						list(scenario.getObject("a3"), null),
						list(scenario.getObject("a4"), null),
						list(scenario.getObject("a5"), null),
						list(scenario.getObject("a6"), null)),
					pairs);
			});
	}

	/** The values of the keys <code>a</code> and <code>b</code> of the maps the given script delivers. */
	private Set<?> combinations(String script) throws ParseException {
		List<?> result = (List<?>) execute(search("(" + script + ").map(t -> [$t[\"a\"], $t[\"b\"]])"));
		Set<?> interpreted = evalAsSet("(" + script + ").map(t -> [$t[\"a\"], $t[\"b\"]])");
		assertEquals("Each combination is delivered once.", interpreted.size(), result.size());
		return interpreted;
	}

	/** The name <code>tuple</code> has no special meaning. */
	public void testTupleIsAnOrdinaryName() throws ParseException {
		assertEquals(3.0, eval("{ tuple = 1; $tuple + 2 }"));
		assertEquals(list(2.0, 3.0), eval("[1, 2].map(tuple -> $tuple + 1)"));

		assertUnknownFunction("tuple(1)");
		assertUnknownFunction("tuple(a -> [1], b -> [2])");
		try {
			search("tuple(a? -> [1])");
			fail("There is no special syntax for the arguments of a function.");
		} catch (ParseException ex) {
			// Expected.
		}
	}

	private static void assertUnknownFunction(String script) throws ParseException {
		try {
			search(script);
			fail("Expected an unknown function: " + script);
		} catch (ConfigurationError ex) {
			assertEquals(
				com.top_logic.model.search.expr.config.I18NConstants.ERROR_UNKNOWN_METHOD__NAME_EXPR,
				ex.getErrorKey().plain());
		}
	}

	private void testNameBinding(XMLInstanceImporter scenario) throws ParseException {
		TLObject a0 = scenario.getObject("a0");
		assertEquals(list(a0),
			eval(
				"{ a0 = all(`TestSearchExpression:A`).filter(x -> $x.get(`TestSearchExpression:A#name`) == 'A0'); $a0 }"));
		assertEquals(list(a0),
			eval(
				"{ a0 = all(true ? `TestSearchExpression:A` : null).filter(x -> $x.get(`TestSearchExpression:A#name`) == 'A0'); $a0; }"));
	}

	private void testRefereres(XMLInstanceImporter scenario) throws ParseException {
		TLObject target = scenario.getObject("childContext");
		TLObject a0 = scenario.getObject("a0");
		TLObject otherA1 = scenario.getObject("otherA1");
		TLObject a4 = scenario.getObject("a4");
		TLObject a5 = scenario.getObject("a5");
		TLObject a6 = scenario.getObject("a6");

		assertEquals(set(a0, otherA1),
			toSet((Iterable<?>) eval("self -> $self.referers(`TestSearchExpression:A#context`)", target)));
		assertEquals(set(a4),
			toSet((Iterable<?>) eval("self -> $self.referers(`TestSearchExpression:A#other`)", a0)));
		assertEquals(set(a4),
			toSet((Iterable<?>) eval("ref -> self -> $self.referers($ref)",
				TLModelUtil.findPart("TestSearchExpression:A#other"), a0)));
		assertEquals(set(a5, a6),
			toSet((Iterable<?>) eval("self -> $self.referers(`TestSearchExpression:A#other`)", otherA1)));
		assertEquals(set(a4, a5, a6),
			toSet((Iterable<?>) eval(
				"self -> $self.referers(`TestSearchExpression:A#context`).referers(`TestSearchExpression:A#other`)",
				target)));
		assertEquals(set(a4, a6),
			toSet((Iterable<?>) eval("self -> $self.referers(`TestSearchExpression:A#others`)", a0)));
		assertEquals(set(a5, a6),
			toSet((Iterable<?>) eval(
				"self -> $self.referers(`TestSearchExpression:A#others`).referers(`TestSearchExpression:A#others`)",
				a0)));
	}

	public void testContainer() {
		with("TestSearchExpression-testContainer.scenario.xml", scenario -> {
			TLObject root = scenario.getObject("root");
			TLObject b1 = scenario.getObject("b1");
			TLObject b2 = scenario.getObject("b2");
			TLObject b3 = scenario.getObject("b3");
			TLObject b4 = scenario.getObject("b4");

			assertEquals(root, eval("x -> $x.container()", b1));
			assertEquals(root, eval("x -> $x.container()", b2));
			assertEquals(root, eval("x -> $x.container()", b3));
			assertEquals(null, eval("x -> $x.container()", b4));

			assertEquals(root.tType().getPart("contents"), eval("x -> $x.containerReference()", b1));
			assertEquals(root.tType().getPart("contents"), eval("x -> $x.containerReference()", b2));
			assertEquals(root.tType().getPart("content"), eval("x -> $x.containerReference()", b3));
			assertEquals(null, eval("x -> $x.containerReference()", b4));
		});

	}

	public void testDynamicAll() {
		with("TestSearchExpression-testDynamicGet.scenario.xml",
			scenario -> {
				assertEquals(list("A0"), eval(
					"all("
						+ "`TestSearchExpression`"
						+ ".get(`tl.model:TLModule#types`)"
						+ ".filter(c -> $c.get(`tl.model:TLClass#name`) == 'A'))"
					+ ".filter(x -> $x.get(`TestSearchExpression:A#str`) == 'foo')"
					+ ".map(x -> $x.get(`TestSearchExpression:A#name`))"));
			});
	}

	public void testDynamicGet() {
		with("TestSearchExpression-testDynamicGet.scenario.xml",
			scenario -> {
				assertEquals(list("foo"), eval(
					"all(`TestSearchExpression:A`)" +
						".get(" +
						"   all(`tl.model:TLStructuredTypePart`)" +
						"   .filter(a -> " +
						"      $a.get(`tl.model:TLStructuredTypePart#name`) == 'str' and " +
						"      $a.get(`tl.model:TLStructuredTypePart#owner`) == `TestSearchExpression:A`).singleElement())"));

				TLTypePart part = TLModelUtil.findPart("TestSearchExpression:A#str");
				update("part -> all(`TestSearchExpression:A`).foreach(a -> $a.set($part, 'bar'))", part);
				assertEquals(list("bar"), eval("part -> all(`TestSearchExpression:A`).map(a -> $a.get($part))", part));
			});
	}

	public void testModelNavigation() {
		with("TestSearchExpression-testDynamicGet.scenario.xml",
			scenario -> {
				assertEquals("Ticket #24885: Model navigation failed.",
					list(TLModelUtil.findType("TestSearchExpression:A")), eval(
						"all(`tl.model:TLModule`)" +
							".filter(module -> " +
							"   $module.get(`tl.model:TLModule#name`) == 'TestSearchExpression')" +
							".referers(`tl.model:TLClass#module`)" +
							".filter(type -> " +
							"   $type.get(`tl.model:TLClass#name`) == 'A')"));
			});
	}

	public void testNextId() throws ParseException {
		assertEquals(1.0, update("nextId()"));
		assertEquals(2.0, update("nextId()"));
		assertEquals(3.0, update("nextId(null)"));

		assertEquals(1.0, update("nextId('foo')"));
		assertEquals(2.0, update("nextId('foo')"));

		assertEquals(1.0, update("nextId('foo', 'bar')"));
		assertEquals(2.0, update("nextId('foo', 'bar')"));

		assertEquals(1.0, update("nextId(`TestSearchExpression:A`)"));
		assertEquals(2.0, update("nextId(`TestSearchExpression:A`)"));
	}

	public void testNextIdWithoutTransaction() throws ParseException {
		try {
			eval("nextId()");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.config.operations.arithmetic.I18NConstants.ERROR_NO_TRANSACTION__EXPR,
				ex.getErrorKey().plain());
		}
	}

	public void testModelLiterals() throws ParseException {
		TLModel model = ModelService.getApplicationModel();
		assertNotNull(model);
		TLModule module = model.getModule("TestSearchExpression");
		assertNotNull(module);
		assertEquals(module, execute(search("`TestSearchExpression`")));
		TLStructuredType type = (TLStructuredType) module.getType("A");
		assertNotNull(type);
		assertEquals(type, execute(search("`TestSearchExpression:A`")));
		TLStructuredTypePart attribute = type.getPart("name");
		assertNotNull(attribute);
		assertEquals(attribute, execute(search("`TestSearchExpression:A#name`")));
		TLEnumeration classification = (TLEnumeration) module.getType("MyEnum");
		assertNotNull(classification);
		assertEquals(classification, execute(search("`TestSearchExpression:MyEnum`")));
		TLClassifier classifier = classification.getClassifier("A");
		assertNotNull(classifier);
		assertEquals(classifier, execute(search("`TestSearchExpression:MyEnum#A`")));
		TLObject singleton = module.getSingleton("ROOT");
		assertNotNull(singleton);
		assertEquals(singleton, execute(search("`TestSearchExpression#ROOT`")));
	}

	public void testAllClassifiers() throws ParseException {
		TLEnumeration classification = (TLEnumeration) TLModelUtil.findType("TestSearchExpression:MyEnum");
		assertEquals(classification.getClassifiers(), execute(search("all(`TestSearchExpression:MyEnum`)")));
		SearchExpression fun = search("x -> $x.instanceOf(`TestSearchExpression:MyEnum`)");
		assertTrue((Boolean) execute(fun, classification.getClassifiers().get(0)));
		assertFalse((Boolean) execute(fun, "foobar"));
	}

	public void testLocalType() {
		with("TestSearchExpression-testLocalType.scenario.xml",
			scenario -> {
				TLScope context = scenario.getObject("context");
				KnowledgeItem contextHandle = context.tHandle();
				String contextTable = contextHandle.tTable().getName();

				TLClass localType;
				TLClassProperty propertyX;
				KnowledgeBase kb = kb();
				try (Transaction tx = kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
					TLModel model = ModelService.getInstance().getModel();
					TLModule module = model.getModule("TestSearchExpression");
					localType = MetaElementFactory.getInstance().createMetaElement(module, context, "Local", kb);
					propertyX = MetaAttributeFactory.getInstance().createClassProperty(kb);
					propertyX.setName("x");
					propertyX.setType(model.getModule("tl.core").getType("Integer"));
					propertyX.setDefinition(propertyX);
					localType.getLocalClassParts().add(propertyX);
					TLClassProperty propertyName = MetaAttributeFactory.getInstance().createClassProperty(kb);
					propertyName.setName("name");
					propertyName.setType(model.getModule("tl.core").getType("String"));
					propertyName.setDefinition(propertyName);
					localType.getLocalClassParts().add(propertyName);
					tx.commit();
				}

				TLObject local;
				try (Transaction tx = kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
					local = ModelService.getInstance().getFactory().createObject(localType);
					local.tUpdateByName("name", "local");
					local.tUpdateByName("x", 42);
					tx.commit();
				}

				// Make sure, it is deleted with other object in the scenario. Otherwise, the
				// context object cannot be deleted, because it would delete its local type, which
				// cannot be done, because it is used in the allocated object.
				scenario.addObject("local", local);

				String contextBranch = Long.toString(contextHandle.getBranchContext());
				String contextId = contextHandle.getObjectName().toExternalForm();
				assertEquals(localType,
					execute(search("`" + contextTable + "/" + contextBranch + "/" + contextId + ":Local`")));
				assertEquals(propertyX,
					execute(search("`" + contextTable + "/" + contextBranch + "/" + contextId + ":Local#x`")));
				assertEquals(42.0,
					execute(
						search("x -> $x.get(`" + contextTable + "/" + contextBranch + "/" + contextId + ":Local#x`)"),
						local));
			});
	}

	public void testJavaBinding() {
		with("TestSearchExpression-testJavaBinding.scenario.xml", (scenario) -> {
			{
				ReferencesDerived obj = scenario.getObject("ReferencesDerivedSingleton");

				assertRef("A", obj.getRef());
				assertRef("A", obj.getRefMandatory());
				assertRefs(list("A"), obj.getRefMultiple());
				assertRefs(list("A"), obj.getRefMultipleMandatory());
				assertRefs(list("A"), obj.getRefOrdered());
				assertRefs(list("A"), obj.getRefOrderedBag());
				assertRefs(list("A"), obj.getRefBag());
				assertRefs(list("A"), obj.getRefOrderedBag());
			}

			{
				EnumsDerived obj = scenario.getObject("EnumsDerivedSingleton");

				assertEnum("A", obj.getRef());
				assertEnum("A", obj.getRefMandatory());
				assertEnums(list("A"), obj.getRefMultiple());
				assertEnums(list("A"), obj.getRefMultipleMandatory());
				assertEnums(list("A"), obj.getRefOrdered());
				assertEnums(list("A"), obj.getRefOrderedBag());
				assertEnums(list("A"), obj.getRefBag());
				assertEnums(list("A"), obj.getRefOrderedBag());
			}

			{
				ReferencesDerived obj = scenario.getObject("ReferencesDerivedMultiple");

				assertRefs(list("A", "B", "C"), obj.getRefMultiple());
				assertRefs(list("A", "B", "C"), obj.getRefMultipleMandatory());
				assertRefs(list("A", "B", "C"), obj.getRefOrdered());
				assertRefs(list("A", "B", "C"), obj.getRefOrderedBag());
				assertRefs(list("A", "B", "C"), obj.getRefBag());
				assertRefs(list("A", "B", "C"), obj.getRefOrderedBag());

				try {
					obj.getRef();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_RESULT_IS_COLLECTION__ATTR_VALUE,
						ex.getErrorKey().plain());
				}
				try {
					obj.getRefMandatory();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_RESULT_IS_COLLECTION__ATTR_VALUE,
						ex.getErrorKey().plain());
				}
			}

			{
				EnumsDerived obj = scenario.getObject("EnumsDerivedMultiple");

				assertEnums(list("A", "B", "C"), obj.getRefMultiple());
				assertEnums(list("A", "B", "C"), obj.getRefMultipleMandatory());
				assertEnums(list("A", "B", "C"), obj.getRefOrdered());
				assertEnums(list("A", "B", "C"), obj.getRefOrderedBag());
				assertEnums(list("A", "B", "C"), obj.getRefBag());
				assertEnums(list("A", "B", "C"), obj.getRefOrderedBag());

				try {
					obj.getRef();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_RESULT_IS_COLLECTION__ATTR_VALUE,
						ex.getErrorKey().plain());
				}
				try {
					obj.getRefMandatory();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_RESULT_IS_COLLECTION__ATTR_VALUE,
						ex.getErrorKey().plain());
				}
			}

			{
				ReferencesDerived obj = scenario.getObject("ReferencesDerivedEmpty");

				assertRefs(list(), obj.getRefMultiple());
				assertRefs(list(), obj.getRefOrdered());
				assertRefs(list(), obj.getRefOrderedBag());
				assertRefs(list(), obj.getRefBag());
				assertRefs(list(), obj.getRefOrderedBag());

				assertNull(obj.getRef());

				try {
					obj.getRefMultipleMandatory();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_DELIVERED_NO_RESULT_FOR_MANDATORY_ARRTIBUTE__ATTR_OBJ,
						ex.getErrorKey().plain());
				}

				try {
					obj.getRefMandatory();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_DELIVERED_NO_RESULT_FOR_MANDATORY_ARRTIBUTE__ATTR_OBJ,
						ex.getErrorKey().plain());
				}
			}

			{
				EnumsDerived obj = scenario.getObject("EnumsDerivedEmpty");

				assertEnums(list(), obj.getRefMultiple());
				assertEnums(list(), obj.getRefOrdered());
				assertEnums(list(), obj.getRefOrderedBag());
				assertEnums(list(), obj.getRefBag());
				assertEnums(list(), obj.getRefOrderedBag());

				assertNull(obj.getRef());

				try {
					obj.getRefMultipleMandatory();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_DELIVERED_NO_RESULT_FOR_MANDATORY_ARRTIBUTE__ATTR_OBJ,
						ex.getErrorKey().plain());
				}

				try {
					obj.getRefMandatory();
					fail("Expected error.");
				} catch (TopLogicException ex) {
					assertEquals(
						com.top_logic.model.search.providers.I18NConstants.ERROR_SCRIPT_DELIVERED_NO_RESULT_FOR_MANDATORY_ARRTIBUTE__ATTR_OBJ,
						ex.getErrorKey().plain());
				}
			}
		});
	}

	private void assertRef(String name, Primitives ref) {
		assertEquals(name, ref.getName());
	}

	private void assertEnum(String name, TLClassifier ref) {
		assertEquals(name, ref.getName());
	}

	private void assertRefs(List<String> names, Collection<? extends Primitives> ref) {
		List<String> seen = new ArrayList<>();
		for (Primitives p : ref) {
			seen.add(p.getName());
		}
		if (ref instanceof Set<?>) {
			assertEquals(new HashSet<>(names), new HashSet<>(seen));
		} else {
			assertEquals(names, seen);
		}
	}

	private void assertEnums(List<String> names, Collection<? extends TLClassifier> ref) {
		List<String> seen = new ArrayList<>();
		for (TLClassifier p : ref) {
			seen.add(p.getName());
		}
		if (ref instanceof Set<?>) {
			assertEquals(new HashSet<>(names), new HashSet<>(seen));
		} else {
			assertEquals(names, seen);
		}
	}

	public void testInt() throws ParseException {
		assertEquals(7.0, execute(search("7")));
		assertEquals(7.0, execute(search("7.0")));
		assertEquals(Double.valueOf(7_000_000_000_000_000L), execute(search("7_000_000_000_000_000")));
	}

	public void testDouble() throws ParseException {
		assertEquals(7.0, execute(search("7.0")));
	}

	public void testArithmetic() throws ParseException {
		assertEquals(7.0, execute(search("1+2*3")));
		assertEquals(3.0, execute(search("10%7")));
		assertEquals(2.5, execute(search("5/2")));
		assertEquals(2.0, execute(search("floor(5/2)")));
		assertEquals(3.0, execute(search("ceil(5/2)")));
		assertEquals(2.5, execute(search("x -> y -> $x / $y"), 5, 2));
		assertEquals(3.0, execute(search("5-2")));
	}

	public void testArithmeticList() throws ParseException {
		assertEquals(list(7.0, 5.0, 4.0, 3.0), execute(search("[5, 3, 2, 1] + 2")));
		assertEquals(list(3.0, 1.0, 0.0, -1.0), execute(search("[5, 3, 2, 1] - 2")));
		assertEquals(list(10.0, 6.0, 4.0, 2.0), execute(search("[5, 3, 2, 1] * 2")));
		assertEquals(list(2.5, 1.5, 1.0, 0.5), execute(search("[5, 3, 2, 1] / 2")));
		assertEquals(list(1.0, 1.0, 0.0, 1.0), execute(search("[5, 3, 2, 1] % 2")));
	}

	public void testArithmeticString() throws ParseException {
		assertEquals("HelloWorld", execute(search("'Hello' + 'World'")));
		assertEquals("Hello", execute(search("'Hello' + null")));
		assertEquals("Hello", execute(search("null + 'Hello'")));
		assertEquals("12", execute(search("1 + '2'")));
		assertEquals("12", execute(search("'1' + 2")));

		assertEquals(list("Hello!", "World!"), execute(search("['Hello', 'World'] + '!'")));
	}

	public void testArithmeticScenario() {
		with("TestSearchExpression-testArithmetic.scenario.xml", (scenario) -> {
			TLObject d = scenario.getObject("d");
			assertEquals(42.0, d.tValueByName("in"));

			assertEquals(43.0d, d.tValueByName("derivedDouble"));
			assertEquals(43, d.tValueByName("derivedInt"));

			assertEquals(43, d.tValueByName("derivedByte"));
			assertEquals(43, d.tValueByName("derivedShort"));
			assertEquals(43L, d.tValueByName("derivedLong"));
			assertEquals(43.0f, d.tValueByName("derivedFloat"));
		});
	}

	public void testArithmeticScenarioUpdate() {
		with("TestSearchExpression-testArithmetic.scenario.xml", (scenario) -> {
			TLObject d = scenario.getObject("d");

			update(d, 3.0);

			assertEquals(1.5d, d.tValueByName("double"));
			assertEquals(1, d.tValueByName("int"));
			assertEquals(1, d.tValueByName("byte"));
			assertEquals(1, d.tValueByName("short"));
			assertEquals(1L, d.tValueByName("long"));
			assertEquals(1.5f, d.tValueByName("float"));

			double large = ((double) Integer.MAX_VALUE) + 1;
			update(d, 2 * large);

			assertEquals(large, d.tValueByName("double"));
			assertEquals((long) large, d.tValueByName("long"));
			assertEquals((float) large, d.tValueByName("float"));
		});
	}

	private void update(TLObject d, double base) throws ParseException {
		Object result = update("d -> x -> $d" +
			"..set(`TestSearchExpression:D#double`, $x / 2) " +
			"..set(`TestSearchExpression:D#int`, $x / 2) " +
			"..set(`TestSearchExpression:D#byte`, $x / 2) " +
			"..set(`TestSearchExpression:D#short`, $x / 2) " +
			"..set(`TestSearchExpression:D#long`, $x / 2) " +
			"..set(`TestSearchExpression:D#float`, $x / 2) ", d, base);

		assertEquals(d, result);
	}

	private Object update(String expr, Object... args) throws ParseException {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			Object result = execute(search(expr), args);
			tx.commit();
			return result;
		}
	}

	public void testNullArithmetic() throws ParseException {
		assertEquals(null, execute(search("1+null")));
		assertEquals(null, execute(search("null+1")));
		assertEquals(null, execute(search("1-null")));
		assertEquals(null, execute(search("null-1")));
		assertEquals(null, execute(search("5/null")));
		assertEquals(null, execute(search("null/5")));
		assertEquals(null, execute(search("5*null")));
		assertEquals(null, execute(search("null*5")));
		assertEquals(null, execute(search("5%null")));
		assertEquals(null, execute(search("null%5")));

		assertEquals(null, execute(search("null+null")));
		assertEquals(null, execute(search("null-null")));
		assertEquals(null, execute(search("null*null")));
		assertEquals(null, execute(search("null/null")));
		assertEquals(null, execute(search("null%null")));
	}

	public void testSum() throws ParseException {
		assertEquals(3.0, execute(search("sum(3)")));
		assertEquals(7.0, execute(search("sum(3,5,-1)")));
		assertEquals(7.0, execute(search("list(3,5,-1).sum()")));
		assertEquals(8.0, execute(search("sum(3,5,null)")));
		assertEquals(6.0, execute(search("sum(list(3,3))")));
		assertEquals(6.0, execute(search("sum(3,3)")));

		assertEquals(0.0, execute(search("sum(list())")));
		assertEquals(0.0, execute(search("sum(list(null))")));
		assertEquals(0.0, execute(search("sum()")));
		assertEquals(0.0, execute(search("sum(null)")));
	}

	public void testMin() throws ParseException {
		assertEquals(3.0, execute(search("min(3)")));
		assertEquals(-1.0, execute(search("min(3,5,-1)")));
		assertEquals(-1.0, execute(search("list(3,5,-1).min()")));
		assertEquals(3.0, execute(search("min(3,5,null)")));
		assertEquals(3.0, execute(search("min(list(3,4))")));
		assertEquals(3.0, execute(search("min(3,4)")));

		assertEquals(null, execute(search("min(list())")));
		assertEquals(null, execute(search("min(list(null))")));
		assertEquals(null, execute(search("min()")));
		assertEquals(null, execute(search("min(null)")));
	}

	public void testMax() throws ParseException {
		assertEquals(3.0, execute(search("max(3)")));
		assertEquals(5.0, execute(search("max(3,5,-1)")));
		assertEquals(5.0, execute(search("list(3,5,-1).max()")));
		assertEquals(5.0, execute(search("max(3,5,null)")));
		assertEquals(4.0, execute(search("max(list(3,4))")));
		assertEquals(4.0, execute(search("max(3,4)")));

		assertEquals(null, execute(search("max(list())")));
		assertEquals(null, execute(search("max(list(null))")));
		assertEquals(null, execute(search("max()")));
		assertEquals(null, execute(search("max(null)")));
	}

	public void testAverage() throws ParseException {
		assertEquals(3.0, execute(search("average(3)")));
		assertEquals(3.0, execute(search("average(3,7,-1)")));
		assertEquals(3.0, execute(search("list(3,7,-1).average()")));
		assertEquals(4.0, execute(search("average(3,5)")));
		assertEquals(3.0, execute(search("average(list(3,3))")));
		assertEquals(3.0, execute(search("average(3,3)")));

		assertEquals(null, execute(search("average()")));
		assertEquals(null, execute(search("average(null)")));
		assertEquals(null, execute(search("average(null, null)")));
		assertEquals(null, execute(search("list(null, null).average()")));
		assertEquals(3.0, execute(search("average(null,3)")));
		assertEquals(3.0, execute(search("average(3, null)")));
		assertEquals(3.0, execute(search("average(null, list(null, 3), null)")));
	}

	public void testBooleanExpressions() throws ParseException {
		assertIsTrue(true);
		assertIsTrue("Hello world!");
		assertIsTrue(list(42));
		assertIsFalse(false);
		assertIsFalse(null);
		assertIsFalse("");
		assertIsFalse(list());

		assertEquals(Boolean.TRUE, execute(search("true")));
		assertEquals(Boolean.TRUE, execute(search("!false")));
		assertEquals(Boolean.TRUE, execute(search("false || true")));
		assertEquals(Boolean.TRUE, execute(search("false or true")));
		assertEquals(Boolean.TRUE, execute(search("true && true")));
		assertEquals(Boolean.TRUE, execute(search("true and true")));

		assertEquals(Boolean.TRUE, execute(search("toBoolean(true)")));
		assertEquals(Boolean.TRUE, execute(search("toBoolean('some value')")));
		assertEquals(Boolean.TRUE, execute(search("toBoolean(list(42))")));
		assertEquals(Boolean.TRUE, execute(search("toBoolean(list(0))")));
		assertEquals(Boolean.TRUE, execute(search("toBoolean(42)")));
		assertEquals(Boolean.TRUE, execute(search("toBoolean(0)")));
		assertEquals(Boolean.FALSE, execute(search("toBoolean(false)")));
		assertEquals(Boolean.FALSE, execute(search("toBoolean('')")));
		assertEquals(Boolean.FALSE, execute(search("toBoolean(null)")));
		assertEquals(Boolean.FALSE, execute(search("toBoolean(list())")));

		assertEquals(Boolean.TRUE, execute(search("null || true")));
		assertEquals(Boolean.TRUE, execute(search("true || null")));

		// This looks little asymmetric,...
		assertEquals(Boolean.FALSE, execute(search("null || false")));
		assertEquals(null, execute(search("false || null")));

		// ... but in a boolean context it behaves the same.
		assertEquals(Boolean.FALSE, execute(search("toBoolean(null || false)")));
		assertEquals(Boolean.FALSE, execute(search("toBoolean(false || null)")));

		assertEquals(null, execute(search("null || null")));
		assertEquals(Boolean.FALSE, execute(search("null && true")));
		assertEquals(Boolean.FALSE, execute(search("true && null")));
		assertEquals(Boolean.FALSE, execute(search("false && null")));
		assertEquals(Boolean.FALSE, execute(search("null && false")));
		assertEquals(Boolean.FALSE, execute(search("null && null")));
		assertEquals(Boolean.TRUE, execute(search("!null")));

		assertEquals(Boolean.FALSE, execute(search("true && (null || false)")));
		assertEquals(Boolean.FALSE, execute(search("true && (false || null)")));
		assertEquals(Boolean.TRUE, execute(search("true && (true || null)")));
		assertEquals(Boolean.TRUE, execute(search("true && (null || true)")));

		// Empty things are treated like null.
		assertEquals(Boolean.TRUE, execute(search("list() == null")));
		assertEquals(Boolean.TRUE, execute(search("'' == null")));

		assertEquals(null, execute(search("null")));
		assertEquals(list(), execute(search("list()")));
		assertEquals("", execute(search("''")));
	}

	public void testIfElse() throws ParseException {
		assertEquals("foo", execute(search("true ? 'foo' : 'bar'")));
		assertEquals("bar", execute(search("false ? 'foo' : 'bar'")));

		assertEquals("foo", execute(search("2 > 1 && 1 == 3 || 3 * 2 + 1 > 0 ? 'foo' : 'bar'")));
		assertEquals("bar", execute(search("2 > 1 && 1 == 3 || 3 * 2 + 1 < 0 ? 'foo' : 'bar'")));
	}

	public void testOrChains() throws ParseException {
		assertEquals("unknown", execute(search("null || 'unknown'")));

		SearchExpression firstNonEmpty = search("x -> y -> $x || $y || 'unknown'");
		assertEquals("unknown", execute(firstNonEmpty, null, ""));
		assertEquals("hello", execute(firstNonEmpty, list(), "hello"));
		assertEquals(list(1, 2), execute(firstNonEmpty, list(), list(1, 2)));
	}

	private void assertIsTrue(Object value) {
		assertTrue(SearchExpression.isTrue(value));
	}

	private void assertIsFalse(Object value) {
		assertTrue(!SearchExpression.isTrue(value));
	}

	public void testNumberFormat() throws ParseException {
		assertEquals("0042", execute(search("numberFormat('0000').format(42)")));
	}

	/**
	 * Test for {@link FormatFunctions#format(java.text.Format, Object...)} with null input.
	 *
	 * <p>
	 * Formatting null should return null instead of throwing an exception.
	 * </p>
	 *
	 * @see <a href="http://tl/trac/ticket/29053">Ticket #29053</a>
	 */
	public void testFormatNull() throws ParseException {
		assertNull(execute(search("numberFormat('0000').format(null)")));
		assertNull(execute(search("dateFormat('y/MM').format(null)")));
		assertNull(execute(search("messageFormat('Value: {0}').format(null)")));
	}

	/**
	 * Test for {@link FormatFunctions#format(java.text.Format, Object...)} with list/collection input.
	 *
	 * <p>
	 * For non-MessageFormat, formatting a list should format each element individually (flat-map
	 * semantics). For MessageFormat, the list elements are used as format arguments.
	 * </p>
	 *
	 * @see <a href="http://tl/trac/ticket/29053">Ticket #29053</a>
	 */
	public void testFormatList() throws ParseException {
		// Non-MessageFormat: format each element individually
		assertEquals(list("0001", "0002", "0003"),
			execute(search("numberFormat('0000').format(list(1, 2, 3))")));

		// Null elements in list are preserved as null
		assertEquals(list("0001", null, "0003"),
			execute(search("numberFormat('0000').format(list(1, null, 3))")));

		// Empty list returns empty list
		assertEquals(list(), execute(search("numberFormat('0000').format(list())")));

		// MessageFormat: list elements are used as format arguments
		assertEquals("a:X, b:Y",
			execute(search("messageFormat('a:{0}, b:{1}').format(list('X', 'Y'))")));

		// Multiple arguments: non-MessageFormat formats each individually
		assertEquals(list("0001", "0002", "0003"),
			execute(search("numberFormat('0000').format(1, 2, 3)")));

		// Multiple arguments: MessageFormat uses them as placeholders
		assertEquals("a:X, b:Y",
			execute(search("messageFormat('a:{0}, b:{1}').format('X', 'Y')")));
	}

	public void testDateFormat() throws ParseException {
		assertEquals("2019/08", execute(search("dateFormat('y/MM').format(dateTime(2019,8-1,1))")));
	}

	public void testMessageFormat() throws ParseException {
		assertEquals("Value: 05", execute(search("messageFormat('Value: {0,number,00}').format(5)")));
		assertEquals("Value: 05(a)", execute(search("messageFormat('Value: {0,number,00}({1})').format(5, 'a')")));
	}

	public void testParse() throws ParseException {
		assertEquals(42.0, execute(search("numberFormat('0000').parse('0042')")));
	}

	/**
	 * Test for {@link SearchExpressionNow}
	 */
	public void testNow() throws ParseException {
		Date before = new Date();
		Date now = (Date) execute(search("now()"));
		Date after = new Date();
		assertTrue(now.after(before) || now.equals(before));
		assertTrue(now.before(after) || now.equals(after));
	}

	/**
	 * Test for {@link SearchExpressionToday}
	 */
	public void testToday() throws ParseException {
		Date now = (Date) execute(search("today()"));

		Calendar userNow = CalendarUtil.createCalendarInUserTimeZone();
		Calendar systemNow = CalendarUtil.convertToSystemZone(userNow);
		systemNow.set(Calendar.HOUR_OF_DAY, 0);
		systemNow.set(Calendar.MINUTE, 0);
		systemNow.set(Calendar.SECOND, 0);
		systemNow.set(Calendar.MILLISECOND, 0);

		assertEquals(systemNow.getTime(), now);
	}

	/**
	 * Test for {@link DateFunctions#toDate}
	 */
	public void testToDate() throws ParseException, java.text.ParseException {
		assertEquals(XmlDateTimeFormat.INSTANCE.parseObject("1970-01-01T00:00:00.000"),
			execute(search("toDate(0)")));
		assertEquals(XmlDateTimeFormat.INSTANCE.parseObject("2019-08-05T15:38:52.123"),
			execute(search("toDate('2019-08-05T15:38:52.123')")));
		assertEquals(XmlDateTimeFormat.INSTANCE.parseObject("2019-08-05T15:38:52.123"),
			execute(search("toDate('2019-08-05T15:38:52.123').toSystemCalendar().toDate()")));
		assertEquals(XmlDateTimeFormat.INSTANCE.parseObject("2019-08-05T15:38:52.123"),
			execute(search("toDate('2019-08-05T15:38:52.123').toUserCalendar().toDate()")));
	}

	/**
	 * Test for {@link CalendarFunctions#era}
	 */
	public void testCalendarField() throws ParseException {
		ThreadContext context = ThreadContext.getThreadContext();

		TimeZone before = context.getCurrentTimeZone();
		try {
			TimeZone timeZone = TimeZone.getTimeZone("GMT+05:00");
			context.setCurrentTimeZone(timeZone);

			assertEquals("2019-08-05T15:38:52.123",
				execute(
					search(
						"{c=toDate('2019-08-05T15:38:52.123+05:00').toUserCalendar(); " +
							"f2=numberFormat('00'); " +
							"toString(numberFormat('#').format($c.year()), '-', $f2.format($c.month() + 1), '-', $f2.format($c.day()), 'T', $c.hour(), ':', $c.minute(), ':', $c.second(), '.', $c.millisecond());}")));
		} finally {
			context.setCurrentTimeZone(before);
		}
	}

	/**
	 * Test for {@link DateFunctions#toSystemCalendar}
	 */
	public void testSystemCalendar() throws ParseException {
		assertEquals("2019-8-5",
			execute(
				search(
					"{c=date(2019, 8 - 1, 5).toSystemCalendar(); " +
						"toString($c.year(), '-', $c.month() + 1, '-', $c.day());}")));
	}

	/**
	 * Test for {@link DateFunctions#toUserCalendar}
	 */
	public void testUserCalendar() throws ParseException {
		assertEquals("2019-8-5T15:38:52.123",
			execute(
				search(
					"{c=dateTime(" +
						"year: 2019, " +
						"month: 8 - 1, " +
						"day: 5, " +
						"hour: 15, " +
						"minute: 38, " +
						"second: 52, " +
						// Note: A single trailing comma is allowed in the argument list to make all
						// lines uniform in one-argument-per-line style.
						"millisecond: 123, " +
					").toUserCalendar(); " +
					"toString($c.year(), '-', $c.month() + 1, '-', $c.day(), 'T', $c.hour(), ':', $c.minute(), ':', $c.second(), '.', $c.millisecond());}")));
	}

	/**
	 * Test for {@link DateFunctions#toMillis}
	 */
	public void testToMillis() throws ParseException, java.text.ParseException {
		assertEquals(
			SearchExpression
				.toNumber(((Date) XmlDateTimeFormat.INSTANCE.parseObject("2019-08-05T15:38:52.123")).getTime()),
			execute(
				search(
					"toDate('2019-08-05T15:38:52.123').toMillis()")));
	}

	/**
	 * Test for {@link CalendarFunctions#withEra}
	 */
	public void testCalendarUpdate() throws ParseException, java.text.ParseException {
		assertEquals(
			SearchExpression.toNumber(CalendarUtil.convertToSystemZone(
				CalendarUtil.createCalendar(
					(Date) XmlDateTimeFormat.INSTANCE.parseObject("2019-08-05T15:38:52.123Z"), getTimeZone("GMT")))
				.getTimeInMillis()),
			execute(
				search(
					"now().toUserCalendar().withYear(2019).withMonth(8-1).withDay(5).withHour(15).withMinute(38).withSecond(52).withMillisecond(123).toDate().toMillis()")));
	}

	public void testListEquals() throws ParseException {
		toTestEq("==", Boolean.TRUE, Boolean.FALSE);
	}

	public void testListNotEquals() throws ParseException {
		toTestEq("!=", Boolean.FALSE, Boolean.TRUE);
	}

	private void toTestEq(String eq, Boolean isEqual, Boolean notEqual) throws ParseException {
		assertEquals(isEqual, execute(search("list('a', 'b') " + eq + " list('a', 'b')")));
		assertEquals(notEqual, execute(search("list('a', 'b') " + eq + " list('b', 'a')")));
		assertEquals(isEqual, execute(search("list('a', 'b') " + eq + " sort(list('b', 'a'))")));

		// Single element lists are identified with their element.
		assertEquals(isEqual, execute(search("list('a') " + eq + " 'a'")));
		assertEquals(isEqual, execute(search("'a' " + eq + " list('a')")));

		// Singleton sets are identified with their element.
		assertEquals(isEqual, execute(search("singleton('a') " + eq + " 'a'")));
		assertEquals(isEqual, execute(search("'a' " + eq + " singleton('a')")));

		// Singleton sets and lists are equal.
		assertEquals(isEqual, execute(search("singleton('a') " + eq + " list('a')")));
		assertEquals(isEqual, execute(search("list('a') " + eq + " singleton('a')")));

		// Lists and sets with more than one element are never equal
		assertEquals(notEqual, execute(search("list('a', 'b') " + eq + " union(singleton('a'), singleton('b'))")));

		assertEquals(isEqual,
			execute(search("union(singleton('a'), singleton('b')) " + eq + " union(singleton('b'), singleton('a'))")));
		assertEquals(notEqual,
			execute(search("union(singleton('a'), singleton('b')) " + eq + " union(singleton('a'), singleton('c'))")));

		// Empty lists and sets are identified with null
		assertEquals(isEqual, execute(search("null " + eq + " list()")));
		assertEquals(isEqual, execute(search("list() " + eq + " null")));
		assertEquals(isEqual, execute(search("null " + eq + " none()")));
		assertEquals(isEqual, execute(search("none() " + eq + " null")));
		assertEquals(isEqual, execute(search("list() " + eq + " none()")));
		assertEquals(isEqual, execute(search("none() " + eq + " list()")));

		assertEquals(notEqual, execute(search("'a' " + eq + " none()")));
		assertEquals(notEqual, execute(search("'a' " + eq + " list()")));
	}

	public void testSort() throws ParseException {
		assertEquals(list("A", "B", "C"), execute(search("sort(list('B', 'C', 'A'))")));
		assertEquals(list("A"), execute(search("sort(list('A'))")));
		assertEquals(list(), execute(search("sort(null)")));
	}

	public void testDescendingSort() throws ParseException {
		assertEquals(list("C", "B", "A"), execute(search("list('A','B','C').sort(desc(comparator(x -> $x)))")));
		assertEquals(list("A", "B", "C"), execute(search("list('A','B','C').sort(desc(desc(comparator(x -> $x))))")));
	}

	/** Texts in German order that is no order by character code. */
	private static final List<?> GERMAN_ORDER = list("apfel", "Arzt", "Ärzte", "Bank", "Öl", "Zoo");

	/** The {@link #GERMAN_ORDER} in a language that places "Ä" after "Z". */
	private static final List<?> SWEDISH_ORDER = list("apfel", "Arzt", "Bank", "Zoo", "Ärzte", "Öl");

	private static final Locale SWEDISH = Locale.forLanguageTag("sv");

	/** Texts are sorted by the rules of the user's language. */
	public void testSortTextsInLanguage() throws ParseException {
		List<?> reversed = reversed(GERMAN_ORDER);
		for (String sort : list("x -> $x.sort()", "x -> $x.sort(comparator(y -> $y))",
			"x -> $x.sort((y -> $y).comparator())", "x -> $x.sort(comparator(y -> [$y, 1]))",
			"x -> $x.sort(desc(desc(comparator(y -> $y))))", "x -> $x.sort(comparator(y -> desc(desc($y))))",
			"x -> $x.sort(a -> b -> compare($a, $b))")) {
			assertSorted(sort, GERMAN_ORDER, Locale.GERMAN);
			assertSorted(sort, GERMAN_ORDER, Locale.ENGLISH);
			assertSorted(sort, SWEDISH_ORDER, SWEDISH);
		}
		for (String sort : list("x -> $x.sort(desc(comparator(y -> $y)))", "x -> $x.sort(comparator(y -> desc($y)))",
			"x -> $x.sort(comparator(y -> [1, desc($y)]))")) {
			assertSorted(sort, reversed, Locale.GERMAN);
			assertSorted(sort, reversed(SWEDISH_ORDER), SWEDISH);
		}
		assertSorted("x -> $x.sort(x -> y -> if($x < $y, -1, if($x > $y, 1, 0)))",
			list("Arzt", "Bank", "Zoo", "apfel", "Ärzte", "Öl"), Locale.GERMAN);
	}

	/** A compiled script uses the language of the session executing it, also for constants. */
	public void testSortOfConstantsUsesSessionLocale() throws ParseException {
		QueryExecutor sort = compile(kb(), model(), search("['Zoo', 'Ärzte', 'Arzt'].sort()"));
		assertEquals(list("Arzt", "Ärzte", "Zoo"), executeIn(Locale.GERMAN, sort));
		assertEquals(list("Arzt", "Zoo", "Ärzte"), executeIn(SWEDISH, sort));

		for (String script : list("compare('Ärzte', 'Zoo')", "compare(['Ärzte'], ['Zoo'])")) {
			QueryExecutor compare = compile(kb(), model(), search(script));
			assertTrue(script, ((Number) executeIn(Locale.GERMAN, compare)).intValue() < 0);
			assertTrue(script, ((Number) executeIn(SWEDISH, compare)).intValue() > 0);
		}
	}

	/**
	 * A condition on constant classifiers, which are compared by their labels, is decided in the
	 * language of the session executing it. The same holds for the comparison with a text.
	 */
	public void testConditionOnConstantObjectsUsesSessionLocale() {
		TLModule module = TLModelUtil.addModule(new TLModelImpl(), "test.constantObjects");
		TLEnumeration places = TLModelUtil.addEnumeration(module, "Place");
		places.setAnnotation(TypedConfiguration.newConfigItem(UnorderedEnum.class));
		TLClassifier doctors = TLModelUtil.addClassifier(places, "Ärzte");
		TLClassifier zoo = TLModelUtil.addClassifier(places, "Zoo");

		for (Object[] operands : new Object[][] { { doctors, zoo }, { list(doctors), list(zoo) } }) {
			QueryExecutor less = compile(kb(), model(),
				SearchExpressionFactory.compareOp(CompareKind.LT, SearchExpressionFactory.literal(operands[0]), SearchExpressionFactory.literal(operands[1])));
			assertEquals(true, executeIn(Locale.GERMAN, less));
			assertEquals(false, executeIn(SWEDISH, less));
		}

		assertFalse(isFolded(SearchExpressionFactory.isEqual(
			SearchExpressionFactory.literal(doctors), SearchExpressionFactory.literal("Ärzte"))));
		assertTrue(isFolded(SearchExpressionFactory.isEqual(
			SearchExpressionFactory.literal("Zoo"), SearchExpressionFactory.literal("Ärzte"))));
		assertTrue(isFolded(SearchExpressionFactory.compareOp(CompareKind.LT,
			SearchExpressionFactory.literal("Zoo"), SearchExpressionFactory.literal("Ärzte"))));
	}

	private static boolean isFolded(SearchExpression condition) {
		return ConstantFolding.transform(condition) instanceof Literal;
	}

	/** Threads sorting for users of different languages do not influence each other. */
	public void testSortForConcurrentUsers() throws Exception {
		QueryExecutor sort = compile(kb(), model(), search("x -> $x.sort(comparator(y -> [$y, 1]))"));
		ExecutorService threads = Executors.newFixedThreadPool(4);
		try {
			List<Future<?>> jobs = new ArrayList<>();
			for (int n = 0; n < 200; n++) {
				boolean german = n % 2 == 0;
				jobs.add(threads.submit(() -> {
					ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
					user.setCurrentLocale(german ? Locale.GERMAN : SWEDISH);
					ThreadContextManager.inContext(user, () -> assertEquals(german ? GERMAN_ORDER : SWEDISH_ORDER,
						sort.executeWith(null, null, Args.some(reversed(GERMAN_ORDER)))));
				}));
			}
			for (Future<?> job : jobs) {
				job.get();
			}
		} finally {
			threads.shutdownNow();
		}
	}

	/** Conditions compare texts by character code, <code>compare</code> in the user's language. */
	public void testTextConditionsCompareByCode() throws ParseException {
		for (Locale locale : list(Locale.GERMAN, SWEDISH)) {
			assertIn(locale, false, "x -> y -> $x < $y", "Ä", "Z");
			assertIn(locale, false, "x -> y -> $x <= $y", "Ä", "Z");
			assertIn(locale, true, "x -> y -> $x > $y", "Ä", "Z");
			assertIn(locale, true, "x -> y -> $x >= $y", "Ä", "Z");
			assertIn(locale, true, "x -> y -> [$x] > [$y]", "Ä", "Z");
			assertIn(locale, true, "x -> y -> desc($x) < desc($y)", "Ä", "Z");
			assertIn(locale, true, "x -> y -> $x > $y", "a", "B");
			assertIn(locale, false, "x -> y -> $x == $y", "a", "A");
			assertIn(locale, false, "x -> y -> compare($x, $y) == 0", "a", "A");
			assertIn(locale, false, "x -> y -> compare($x, $y) == 0", "a", "a\u0001");
			assertIn(locale, true, "x -> y -> compare($x, $y) == 0", "a", "a");
		}
		assertIn(Locale.GERMAN, true, "x -> y -> compare($x, $y) < 0", "Ä", "Z");
		assertIn(Locale.GERMAN, true, "x -> y -> compare(desc($x), desc($y)) > 0", "Ä", "Z");
		assertIn(SWEDISH, true, "x -> y -> compare($x, $y) > 0", "Ä", "Z");
		assertEquals(false, execute(search("'Ä' < 'Z'")));
	}

	private void assertSorted(String sort, List<?> expected, Locale locale) throws ParseException {
		assertIn(locale, expected, sort, reversed(GERMAN_ORDER));
	}

	/** Evaluates the script interpreted and compiled in the given language. */
	private void assertIn(Locale locale, Object expected, String script, Object... args) throws ParseException {
		SearchExpression expr = search(script);
		QueryExecutor compiled = compile(kb(), model(), search(script));
		TLContextManager.getSubSession().withLocale(locale, () -> {
			assertEquals(script + " in " + locale, expected, execute(expr, args));
			assertEquals(script + " in " + locale, expected, compiled.executeWith(null, null, Args.some(args)));
			return null;
		});
	}

	private static List<?> reversed(List<?> list) {
		List<?> result = new ArrayList<>(list);
		Collections.reverse(result);
		return result;
	}

	/**
	 * A comparator function can be inverted before it is passed to <code>sort</code>.
	 */
	public void testDescendingSortWithFunctionValue() throws ParseException {
		assertEquals(list(3.0, 2.0, 1.0), eval("{cmp = a -> b -> $a - $b; list(1, 3, 2).sort(desc($cmp))}"));
		assertEquals(list(3.0, 2.0, 1.0), eval("{cmp = desc(comparator(x -> $x)); list(1, 3, 2).sort($cmp)}"));
		assertEquals(list(1.0, 2.0, 3.0), eval("{cmp = desc(comparator(x -> $x)); list(1, 3, 2).sort($cmp.desc())}"));
	}

	/**
	 * Persistent objects are sorted and compared by label.
	 */
	public void testSortPersistentObjects() throws ParseException {
		TLObject b = newObject("TestSearchExpression:A", "b");
		TLObject c = newObject("TestSearchExpression:A", "c");
		TLObject a = newObject("TestSearchExpression:A", "a");

		assertEquals(list(a, b, c), execute(search("x -> sort($x)"), list(b, c, a)));
		assertEquals(list(c, b, a), execute(search("x -> $x.sort(desc(comparator(y -> $y)))"), list(b, a, c)));
		assertEquals(Boolean.TRUE, execute(search("x -> y -> $x < $y"), a, b));
		assertEquals(Boolean.FALSE, execute(search("x -> y -> $x > $y"), a, b));
		assertEquals(Boolean.TRUE, execute(search("x -> y -> $x <= $y"), a, a));
	}

	/**
	 * Transient objects are sorted and compared by label, objects with equal labels keep their
	 * order.
	 */
	public void testSortTransientObjects() throws ParseException {
		SearchExpression create = search(
			"n -> {o = new(`TestSearchExpression:A`, transient: true); $o.set(`TestSearchExpression:A#name`, $n); $o;}");
		TLObject b = (TLObject) execute(create, "b");
		TLObject c = (TLObject) execute(create, "c");
		TLObject a = (TLObject) execute(create, "a");
		assertTrue(a.tTransient());

		assertEquals(list(a, b, c), execute(search("x -> sort($x)"), list(c, a, b)));
		assertEquals(Boolean.TRUE, execute(search("x -> y -> $x < $y"), a, c));
		assertEquals(Boolean.TRUE, execute(search("x -> y -> $x > $y"), c, b));

		TLObject persistentB = newObject("TestSearchExpression:A", "b");
		assertEquals(list(a, b, persistentB, c), execute(search("x -> sort($x)"), list(b, c, persistentB, a)));
		assertEquals(list(a, persistentB, b, c), execute(search("x -> sort($x)"), list(persistentB, c, b, a)));
	}

	/**
	 * Classifiers are sorted and compared within their enumeration.
	 */
	public void testSortClassifiers() throws ParseException {
		Object a = execute(search("`TestSearchExpression:MyEnum#A`"));
		Object b = execute(search("`TestSearchExpression:MyEnum#B`"));
		Object c = execute(search("`TestSearchExpression:MyEnum#C`"));

		assertEquals(list(a, b, c), execute(search("x -> sort($x)"), list(c, a, b)));
		assertEquals(Boolean.TRUE, execute(search("x -> y -> $x < $y"), a, b));
	}

	public void testRecursion() {
		with("TestSearchExpression-testRecursion.scenario.xml",
			scenario -> {
				SearchExpression search1 = search(
					"start -> recursion($start, x->$x.get(`TestSearchExpression:A#others`))");

				TLObject a1 = scenario.getObject("a1");
				TLObject a2 = scenario.getObject("a2");
				TLObject a3 = scenario.getObject("a3");
				TLObject a4 = scenario.getObject("a4");
				assertEquals(set(a1, a2, a3, a4), executeAsSet(search1, a1));
			});
	}

	public void testRecursionWithJson() throws ParseException {
		Object search1 = execute(
			search("{\"v\": 5}.recursion(x -> $x[\"v\"] > 0 ? {\"v\": $x[\"v\"] - 1} : {\"v\": $x[\"v\"]})"));
		assertEquals(6, ((Collection<?>) search1).size());
	}

	public void testTraversal() throws ParseException {
		SearchExpression treeSum =
			search("r -> $r.traverse(n -> $n['children'], n -> $n['value'], n -> r -> $n + $r.sum())");
		assertEquals(5.0, execute(treeSum, node(5)));
		assertEquals(11.0, execute(treeSum, node(5, node(3), node(2, node(1)))));
	}

	@SafeVarargs
	private static Map<String, Object> node(int value, Map<String, Object>... children) {
		HashMap<String, Object> result = new HashMap<>();
		result.put("value", value);
		result.put("children", children);
		return result;
	}

	public void testGeneration() throws ParseException {
		assertEquals(list(0.0, 1.0, 2.0, 3.0, 4.0, 5.0), execute(search("0.0.recursion(x -> $x + 1, 0, 5)")));
		assertEquals(list(0.0, 1.0, 2.0, 3.0, 4.0, 5.0), execute(search("0.recursion(x -> $x + 1, 0, 5)")));
	}

	public void testSubstraction() throws ParseException {
		assertEquals(-2.0, execute(search("1 - 3")));
		assertEquals(-2.0, execute(search("1-3")));
		// Note: "-3" must not be interpreted as the number "-3", but the operation "-" and the
		// number "3":
		assertEquals(-2.0, execute(search("1 -3")));
	}

	public void testNegativeNumber() throws ParseException {
		assertEquals(3.0, execute(search("-1+4")));
	}

	public void testNumberCompare() throws ParseException {
		assertEquals(true, execute(search("[1, 2].containsElement([\"a\", \"b\"].size())")));

		assertEquals(true, execute(search("[1, 2].containsElement(1)")));
		assertEquals(true, execute(search("[1, 2].containsElement(1.0)")));
		assertEquals(false, execute(search("[1, 2].containsElement(1.1)")));

		assertEquals(true, execute(search("[1.0, 2.0].containsElement(1)")));
		assertEquals(true, execute(search("[1.0, 2.0].containsElement(1.0)")));
		assertEquals(false, execute(search("[1.0, 2.0].containsElement(1.1)")));

		assertEquals(true, execute(search("[1, [\"a\", \"b\"].size()].containsElement([\"a\", \"b\"].size())")));

		assertEquals(true, execute(search("[1, 2].containsElement([\"a\", \"b\"].size()+0)")));
		assertEquals(true, execute(search("[1, [\"a\", \"b\"].size()].containsElement([\"a\", \"b\"].size()+0)")));

		assertEquals(true, execute(search("[\"a\", \"b\"].size() == 2")));
		assertEquals(true, execute(search("[\"a\", \"b\"].size() == 2.0")));

		assertEquals("b", execute(search("[\"a\", \"b\"][1]")));
		assertEquals("b", execute(search("[\"a\", \"b\"][1.0]")));

		assertEquals(true, execute(search("count(0, 3).containsElement(2)")));
		assertEquals(true, execute(search("count(0, 3).containsElement(2.0)")));
		assertEquals(true, execute(search("count(0, 3).containsElement(1 + 1)")));

		assertEquals(true, execute(search("100 == 1e2")));
		assertEquals(true, execute(search("157.6 == 1.576E2")));
	}

	public void testNullFragment() throws ParseException {
		assertEquals(true, execute(search("0.1 > 0.0")));
		assertEquals(true, execute(search("0 == 0.0")));
	}

	public void testCompare() throws ParseException {
		assertEquals(true, execute(search("1 > 0.5")));
		assertEquals(false, execute(search("1 > 1.0")));
		assertEquals(true, execute(search("1.0 >= 1")));
		String intExpression = "list('a', 'b').size()";
		String doubleExpression = "1.0";
		assertInstanceof(execute(search(intExpression)), Double.class);
		assertInstanceof(execute(search(doubleExpression)), Double.class);
		assertEquals(true, execute(search(intExpression + " >= " + doubleExpression)));
		assertEquals(true, execute(search(intExpression + " == " + intExpression)));
	}

	public void testTextWithEmbeddedExpressions() throws ParseException {
		assertEquals("{13 + 42} = 55", execute(textWithEmbeddedExpressions("\\{13 + {6 * 7}\\} = {13 + 42}")));
	}

	public void testHtml() {
		with("TestSearchExpression-testHtml.scenario.xml",
			scenario -> {
				SearchExpression renderer = search(
					"{{{" + "<table>"
						+ "{"
						+ "all(`TestSearchExpression:A`)"
						+ ".sort(comparator(x -> list($x.get(`TestSearchExpression:A#double`), desc($x.get(`TestSearchExpression:A#str`)))))"
						+ ".map(row -> {{{"
						+ "<tr class=\"{if($row.get(`TestSearchExpression:A#double`) > 10, 'critical')}\">"
						+ "<td>{$row.get(`TestSearchExpression:A#name`)}</td>"
						+ "<td>{$row.get(`TestSearchExpression:A#double`)}</td>"
						+ "<td>{$row.get(`TestSearchExpression:A#str`)}</td></tr>"
						+ "}}})"
						+ "}"
						+ "</table>"
						+ "}}}");

				String html = render(renderer);
				{
					assertEquals(
						"<table>" +
							"<tr><td>a4</td>" + "<td>8.9</td>" + "<td>D</td></tr>" +
							"<tr><td>a3</td>" + "<td>8.9</td>" + "<td>C</td></tr>" +
							"<tr><td>a5</td>" + "<td>8.9</td>" + "<td></td></tr>" +
							"<tr class=\"critical\"><td>a1</td>" + "<td>42.13</td>"
							+ "<td>A</td></tr>" +
							"<tr><td>a2</td>" + "<td></td>" + "<td>B</td></tr>" +
							"</table>",
						html);
				}
			});
	}

	public void testHtmlComment() throws ParseException {
		SearchExpression renderer = search(
			"{{{" +
				"<div>" +
				"<%-----------------------------------------------------------%>" +
				"<%-- JSP-like comment: Content is not shown in the output. --%>" +
				"<%-----------------------------------------------------------%>" +
				"<%--" +
				"<span ....>It's OK to have & arbitrary < content > within a comment" +
				"--%>" +

				"<!-- A regular HTML comment: Content is also not shown in the output. -->" +
				"<!--" +
				"<span ....>It's OK to have & arbitrary < content > within a comment" +
				"-->" +

				"Hello world!" +
				"</div>" +
				"}}}");

		String html = render(renderer);
		{
			assertEquals("<div>Hello world!</div>", html);
		}
	}

	private String render(SearchExpression renderer, Object... args) {
		TagWriter buffer = new TagWriter();
		execute(DummyDisplayContext.newInstance(), buffer, renderer, args);
		return buffer.toString();
	}

	public void testDynamicValuesInURL() throws ParseException {
		SearchExpression expr =
			search("x -> {{{<a href=\"{concat('http://', 'top-logic.com', '/', $x)}\">click</a>}}}");
		assertEquals("<a href=\"http://top-logic.com/dynamic\">click</a>", render(expr, "dynamic"));
	}

	public void testTree() {
		with("TestSearchExpression-testTree.scenario.xml",
			scenario -> {
				SearchExpression search1 = search(
					"start -> recursion($start, x->$x.get(`TestSearchExpression:A#others`), 1, 2)");

				TLObject r = scenario.getObject("root");
				TLObject n1 = scenario.getObject("n1");
				TLObject n2 = scenario.getObject("n2");
				TLObject n11 = scenario.getObject("n1.1");
				TLObject n21 = scenario.getObject("n2.1");
				TLObject n22 = scenario.getObject("n2.2");
				assertEquals(set(n1, n2, n11, n21, n22), executeAsSet(search1, r));
			});
	}

	public void testSwitch() throws ParseException {
		SearchExpression expr =
			search("x -> switch { $x == 1: 'one'; $x == 2: 'a group'; $x >= 3: 'a crowd'; default: 'unknown'; }");
		assertEquals("one", execute(expr, 1));
		assertEquals("a group", execute(expr, 2));
		assertEquals("a crowd", execute(expr, 3));
		assertEquals("a crowd", execute(expr, 100));
		assertEquals("unknown", execute(expr, 0));
	}

	public void testSwitchValue() throws ParseException {
		SearchExpression expr =
			search("x -> switch ($x) { 1: 'one'; 2: 'two'; 3: 'three'; default: 'unknown'; }");
		assertEquals("one", execute(expr, 1));
		assertEquals("two", execute(expr, 2));
		assertEquals("three", execute(expr, 3));
		assertEquals("unknown", execute(expr, 100));
		assertEquals("unknown", execute(expr, 0));
	}

	public void testSwitchWithoutDefault() throws ParseException {
		SearchExpression expr =
			search("x -> switch ($x) { 2: 'a group'; 3: 'a crowd'; }");
		assertEquals("a group", execute(expr, 2));
		assertEquals("a crowd", execute(expr, 3));
		assertEquals(null, execute(expr, 100));
		assertEquals(null, execute(expr, 0));
	}

	public void testSwitchLiteral() throws ParseException {
		SearchExpression expr = search(
			"""
			switch (1) {
				0: false;
				1: true;
			}
			""");
		assertEquals(Boolean.TRUE, execute(expr));
	}
	
	public void testBlockComment() throws ParseException {
		SearchExpression expr =
			search("x -> /********/ $x /* foobar */ + /*/*/ 3");
		assertEquals(4.0, execute(expr, 1));
	}

	public void testLineComment() throws ParseException {
		SearchExpression expr =
			search(
				"// A function adding three to its argument.\n" +
				"x -> $x + 3");
		assertEquals(4.0, execute(expr, 1));
	}

	public void testLineCommentCr() throws ParseException {
		SearchExpression expr =
				search(
					"// A function adding three to its argument.\r" +
					"x -> $x + 3");
		assertEquals(4.0, execute(expr, 1));
	}
	
	public void testLineCommentCrLf() throws ParseException {
		SearchExpression expr =
				search(
					"// A function adding three to its argument.\r\n" +
					"x -> $x + 3");
		assertEquals(4.0, execute(expr, 1));
	}
	
	public void testResKey() throws ParseException {
		SearchExpression search1 = search("'foo {0} bar'@en.fill('xxx')");

		assertEquals("foo xxx bar", Resources.getInstance().getString((ResKey) execute(search1)));
	}

	public void testCreate() throws ParseException {
		Object search1 = execute(search("new(`TestSearchExpression:A`)"));
		assertNotNull(search1);
		assertEquals("TestSearchExpression:A", ((TLObject) search1).tType().toString());

		assertTrue(((TLObject) search1).tValid());
		execute(search("x -> $x.delete()"), search1);
		assertFalse(((TLObject) search1).tValid());

		execute(search("null.delete()"));
	}

	public void testCreateSwitch() throws ParseException {
		SearchExpression search = search(
			"x -> switch($x) {" +
				"'A': new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#name`, 'foo');" +
				"'B': new(`TestSearchExpression:B`);" +
			"}" + 
			"..map(y -> if ($y.instanceOf(`TestSearchExpression:B`), $y.set(`TestSearchExpression:B#name`, 'foo-b')))"
		);
		Object newB = execute(search, "B");
		assertNotNull(newB);
		assertEquals("foo-b", ((TLObject) newB).tValueByName("name"));
		Object newA = execute(search, "A");
		assertNotNull(newA);
		assertEquals("foo", ((TLObject) newA).tValueByName("name"));
		Object newC = execute(search, "C");
		assertNull(newC);
	}

	public void testInstanceOf() throws ParseException {
		assertTrue(SearchExpression.asBoolean(
			execute(search("new(`TestSearchExpression:A`).instanceOf(`TestSearchExpression:A`)"))));
		assertFalse(SearchExpression.asBoolean(
			execute(search("new(`TestSearchExpression:A`).instanceOf(`TestSearchExpression:B`)"))));
		assertTrue(SearchExpression.asBoolean(
			execute(search("new(`TestSearchExpression:C`).instanceOf(`TestSearchExpression:B`)"))));
		assertFalse(SearchExpression.asBoolean(
			execute(search("new(`TestSearchExpression:B`).instanceOf(`TestSearchExpression:C`)"))));

		assertTrue(SearchExpression.asBoolean(
			execute(search("(t -> new(`TestSearchExpression:A`).instanceOf($t))(`TestSearchExpression:A`)"))));
		assertFalse(SearchExpression.asBoolean(
			execute(search("(t -> new(`TestSearchExpression:A`).instanceOf($t))(`TestSearchExpression:B`)"))));
		assertTrue(SearchExpression.asBoolean(
			execute(search("(t -> new(`TestSearchExpression:C`).instanceOf($t))(`TestSearchExpression:B`)"))));
		assertFalse(SearchExpression.asBoolean(
			execute(search("(t -> new(`TestSearchExpression:B`).instanceOf($t))(`TestSearchExpression:C`)"))));

		assertTrue(SearchExpression.asBoolean(
			execute(search("t -> new(`TestSearchExpression:A`).instanceOf($t)"),
				execute(search("`TestSearchExpression:A`")))));
		assertFalse(SearchExpression.asBoolean(
			execute(search("t -> new(`TestSearchExpression:A`).instanceOf($t)"),
				execute(search("`TestSearchExpression:B`")))));
		assertTrue(SearchExpression.asBoolean(
			execute(search("t -> new(`TestSearchExpression:C`).instanceOf($t)"),
				execute(search("`TestSearchExpression:B`")))));
		assertFalse(SearchExpression.asBoolean(
			execute(search("t -> new(`TestSearchExpression:B`).instanceOf($t)"),
				execute(search("`TestSearchExpression:C`")))));
	}

	/**
	 * A deleted object read through TL-Script counts as a missing value: it is an instance of no
	 * type, its attributes read as empty values, and it has no referrers.
	 */
	public void testDeletedObjectAsMissingValue() throws ParseException {
		TLObject deleted = newObject("TestSearchExpression:A", "a1");
		TLObject valid = newObject("TestSearchExpression:A", "a2");
		try (Transaction tx =
			kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			deleted.tUpdateByName("others", Collections.singleton(valid));
			valid.tUpdateByName("other", deleted);
			tx.commit();
		}

		SearchExpression instanceOf = search("x -> $x.instanceOf(`TestSearchExpression:A`)");
		SearchExpression dynamicInstanceOf = search("x -> t -> $x.instanceOf($t)");
		SearchExpression getName = search("x -> $x.get(`TestSearchExpression:A#name`)");
		SearchExpression dynamicGet = search("x -> p -> $x.get($p)");
		SearchExpression atName = search("x -> $x[\"name\"]");
		SearchExpression getOthers = search("x -> $x.get(`TestSearchExpression:A#others`)");
		SearchExpression referers = search("x -> $x.referers(`TestSearchExpression:A#other`)");
		SearchExpression dynamicReferers = search("x -> r -> $x.referers($r)");
		Object typeA = execute(search("`TestSearchExpression:A`"));
		Object nameAttr = execute(search("`TestSearchExpression:A#name`"));
		Object otherRef = execute(search("`TestSearchExpression:A#other`"));

		// A valid object answers with its type, values and referrers.
		assertTrue(SearchExpression.asBoolean(execute(instanceOf, deleted)));
		assertEquals("a1", execute(getName, deleted));
		assertEquals(Collections.singleton(valid), asSet(execute(getOthers, deleted)));
		assertEquals(Collections.singleton(valid), asSet(execute(referers, deleted)));

		delete(deleted);
		assertFalse(deleted.tValid());

		assertFalse(SearchExpression.asBoolean(execute(instanceOf, deleted)));
		assertFalse(SearchExpression.asBoolean(execute(dynamicInstanceOf, deleted, typeA)));
		assertNull(execute(getName, deleted));
		assertNull(execute(dynamicGet, deleted, nameAttr));
		assertNull(execute(atName, deleted));
		Object others = execute(getOthers, deleted);
		assertTrue(others instanceof Collection<?>);
		assertTrue(((Collection<?>) others).isEmpty());
		assertEquals(Collections.emptySet(), asSet(execute(referers, deleted)));
		assertEquals(Collections.emptySet(), asSet(execute(dynamicReferers, deleted, otherRef)));

		// The valid object is unaffected.
		assertTrue(SearchExpression.asBoolean(execute(instanceOf, valid)));
		assertTrue(SearchExpression.asBoolean(execute(dynamicInstanceOf, valid, typeA)));
		assertEquals("a2", execute(getName, valid));
		assertEquals("a2", execute(dynamicGet, valid, nameAttr));
		assertEquals("a2", execute(atName, valid));
	}

	public void testBulkDelete() throws ParseException {
		List<?> search = (List<?>) execute(search(
			"list('a1', 'a2').map(n -> new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#name`, $n))"));
		assertNotNull(search);
		assertEquals(2, search.size());

		for (var x : search) {
			assertTrue(((TLObject) x).tValid());
		}

		execute(search("x -> $x.delete()"), search);
		for (var x : search) {
			assertFalse(((TLObject) x).tValid());
		}
	}

	public void testCreateWithContext() throws ParseException {
		Object context = execute(search(
			"new(`TestSearchExpression:DefaultProvidingContext`)..set(`TestSearchExpression:DefaultProvidingContext#contextValue`, 'my-context')"));
		assertNotNull(context);

		Object withDefault =
			execute(search("context -> new(`TestSearchExpression:WithContextDependingDefault`, $context)"), context);
		assertNotNull(withDefault);

		Object defaultValue = execute(
			search("withDefault -> $withDefault.get(`TestSearchExpression:WithContextDependingDefault#withDefault`)"),
			withDefault);
		assertEquals("my-context by default", defaultValue);
	}

	public void testCopy() {
		if (!kb().getHistoryManager().hasHistory()) {
			// Test uses historic objects
			return;
		}
		with("TestSearchExpression-testCopy.scenario.xml",
			scenario -> {
				TLObject orig = scenario.getObject("a1");

				TLObject copy = (TLObject) execute(search("x -> $x.copy()"), orig);
				checkCopyA(orig, copy);

				TLObject stable = stabilize(orig);

				// The result must be the same, when using the stable version of the current
				// original as input to the copy operation.
				TLObject stableCopy = (TLObject) execute(search("x -> $x.copy()"), stable);
				checkCopyA(orig, stableCopy);
			});
	}

	private TLObject stabilize(TLObject orig) {
		HistoryManager historyManager = orig.tKnowledgeBase().getHistoryManager();
		TLObject stable =
			WrapperHistoryUtils.getWrapper(historyManager.getRevision(historyManager.getLastRevision()), orig);
		return stable;
	}

	private void checkCopyA(TLObject orig, TLObject copy) {
		assertNotNull(copy);
		assertNotEquals(orig, copy);
		assertDifferent(orig, copy, "b");
		assertDifferent(orig, copy, "b", "contents", 0);
		assertDifferent(orig, copy, "b", "contents", 1);
		assertDifferent(orig, copy, "b", "contents", 2);

		assertNotNull(value(orig, "b", "contents", 0, "other"));
		assertNotNull(value(copy, "b", "contents", 0, "other"));

		assertEquals(value(copy, "b", "contents", 1), value(copy, "b", "contents", 0, "other"));
		assertEquals(value(orig, "b", "name"), value(copy, "b", "name"));
	}

	public void testCopyToSupertype() {
		with("TestSearchExpression-testCopy.scenario.xml",
			scenario -> {
				// Object of type BSpecial
				TLObject orig = scenario.getObject("b11");
				assertTrue((Boolean) execute(search("x -> $x.type() == `TestSearchExpression:BSpecial`"), orig));

				TLObject copy = (TLObject) execute(search(
					"x -> $x.copy(constructor: orig -> $orig.instanceOf(`TestSearchExpression:BSpecial`) ? new(`TestSearchExpression:B`) : null)"),
					orig);
				assertTrue((Boolean) execute(search("x -> $x.type() == `TestSearchExpression:B`"), copy));

				checkCopyFlat(orig, copy);
			});
	}

	private void checkCopyFlat(TLObject orig, TLObject copy) {
		for (TLStructuredTypePart part : orig.tType().getAllParts()) {
			TLStructuredTypePart copyPart = copy.tType().getPart(part.getName());
			if (copyPart == null || copyPart.isDerived()) {
				continue;
			}

			assertEquals(orig.tValue(part), copy.tValue(copyPart));
		}
	}

	public void testCopyFilter() {
		if (!kb().getHistoryManager().hasHistory()) {
			// Test uses historic objects
			return;
		}
		with("TestSearchExpression-testCopy.scenario.xml",
			scenario -> {
				TLObject orig = scenario.getObject("a1");
				TLObject copy =
					(TLObject) execute(
						search("x -> $x.copy(null, filter: part -> $part != `TestSearchExpression:B#others`)"),
						orig);
				checkCopyFilter(orig, copy);

				TLObject stable = stabilize(orig);

				TLObject stableCopy =
					(TLObject) execute(search(
						"x -> $x.copy(null, filter: part -> !$part.equalsUnversioned(`TestSearchExpression:B#others`))"),
						stable);
				checkCopyFilter(orig, stableCopy);
			});
	}

	private void checkCopyFilter(TLObject orig, TLObject copy) {
		assertNotNull(value(orig, "b", "contents", 0, "other"));
		assertNotNull(value(copy, "b", "contents", 0, "other"));
		assertDifferent(orig, copy, "b", "contents", 0, "other");

		assertNotEmpty(value(orig, "b", "contents", 1, "others"));
		assertEmpty(value(copy, "b", "contents", 1, "others"));
	}

	public void testCopyConstructor() {
		if (!kb().getHistoryManager().hasHistory()) {
			// Test uses historic objects
			return;
		}
		with("TestSearchExpression-testCopy.scenario.xml",
			scenario -> {
				TLObject orig = scenario.getObject("a1");
				TLObject origB = (TLObject) orig.tValueByName("b");
				origB.tUpdateByName("value", 42);

				TLObject copy =
					(TLObject) execute(search(
						"x -> $x.copy(constructor: orig -> "  + 
							"if ($orig.instanceOf(`TestSearchExpression:B`), " +
								"new(`TestSearchExpression:C`) " + 
								"..set(`TestSearchExpression:C#orig`, $orig) " +
							"))"),
						orig);

				checkCopyConstructor(orig, copy);

				TLObject copyB = (TLObject) copy.tValueByName("b");
				assertEquals(42, copyB.tValueByName("value"));

				// Check that updates are visible in copy through derived attribute.
				origB.tUpdateByName("value", 13);
				assertEquals(13, copyB.tValueByName("value"));

				TLObject stable = stabilize(orig);

				TLObject stableCopy =
					(TLObject) execute(search(
						"x -> $x.copy(constructor: orig -> " +
							"if ($orig.instanceOf(`TestSearchExpression:B`), " +
								"new(`TestSearchExpression:C`) " +
								"..set(`TestSearchExpression:C#orig`, $orig.inCurrent()) " +
							"))"),
						stable);

				checkCopyConstructor(orig, stableCopy);
			});
	}

	private void checkCopyConstructor(TLObject orig, TLObject copy) {
		assertEquals(value(orig, "b", "contents", 0), value(copy, "b", "contents", 0, "orig"));
		assertNull(value(copy, "b", "contents", 0, "special"));
	}

	private void assertEmpty(Object value) {
		assertTrue(value == null || ((Collection<?>) value).isEmpty());
	}

	private void assertNotEmpty(Object value) {
		assertTrue(value != null && !((Collection<?>) value).isEmpty());
	}

	private void assertDifferent(TLObject orig, TLObject copy, Object... attrs) {
		Object origValue = value(orig, attrs);
		assertNotNull(origValue);
		Object copyValue = value(copy, attrs);
		assertNotNull(copyValue);
		assertNotEquals(origValue, copyValue);
	}

	private Object value(TLObject obj, Object... attrs) {
		Object result = obj;
		for (Object attr : attrs) {
			assertNotNull("Cannot access '" + attr + "' on null.", result);
			if (attr instanceof String) {
				result = ((TLObject) result).tValueByName((String) attr);
			} else {
				result = ((List<?>) result).get((int) attr);
			}
		}
		return result;
	}

	public void testDeleteAll() throws ParseException {
		Object result = execute(search("count(0, 10).map(x -> new(`TestSearchExpression:A`))"));
		assertTrue(result instanceof List<?>);
		List<?> list = (List<?>) result;
		assertEquals(10, list.size());

		for (Object x : list) {
			assertEquals("TestSearchExpression:A", ((TLObject) x).tType().toString());
			assertTrue(((TLObject) x).tValid());
		}

		execute(search("x -> $x.delete()"), result);

		for (Object x : list) {
			assertFalse(((TLObject) x).tValid());
		}
	}

	public void testAdd() throws ParseException {
		TLObject a = (TLObject) execute(search(
			"new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#list`, list(new(`TestSearchExpression:A`), new(`TestSearchExpression:A`)))"));
		List<?> list = (List<?>) value(a, "list");
		assertEquals(2, list.size());

		execute(search(
			"a -> $a.add(`TestSearchExpression:A#list`, new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#name`, 'A3'))"),
			a);
		List<?> list1 = (List<?>) value(a, "list");
		assertEquals(3, list1.size());
		TLObject a3 = (TLObject) list1.get(2);
		assertEquals("A3", value(a3, "name"));

		execute(search(
			"a -> $a.add(`TestSearchExpression:A#list`, 1, list("
				+ "new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#name`, 'A4'), "
				+ "new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#name`, 'A5')))"),
			a);
		List<?> list2 = (List<?>) value(a, "list");
		assertEquals(5, list2.size());
		TLObject a4 = (TLObject) list2.get(1);
		TLObject a5 = (TLObject) list2.get(2);
		assertEquals("A4", value(a4, "name"));
		assertEquals("A5", value(a5, "name"));
		TLObject a3x = (TLObject) list2.get(4);
		assertEquals(a3, a3x);
	}

	/**
	 * Test for Ticket #29766: Adding to an empty multi-reference of a transient object.
	 */
	public void testAddToEmptyTransient() throws ParseException {
		TLObject a = (TLObject) execute(search("new(`TestSearchExpression:A`, transient: true)"));
		assertTrue(a.tTransient());

		execute(search(
			"a -> $a.add(`TestSearchExpression:A#others`, new(`TestSearchExpression:A`, transient: true))"),
			a);
		assertEquals(1, ((Collection<?>) value(a, "others")).size());

		execute(search(
			"a -> $a.add(`TestSearchExpression:A#list`, new(`TestSearchExpression:A`, transient: true))"),
			a);
		assertEquals(1, ((Collection<?>) value(a, "list")).size());
	}

	public void testAssign() throws ParseException {
		Object search1 = execute(
			search(
				"new(`TestSearchExpression:A`)" +
					"..set(`TestSearchExpression:A#name`, 'Hello world!')" +
					"..set(`TestSearchExpression:A#other`, new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#name`, 'Other object'))"));
		assertNotNull(search1);
		assertEquals("TestSearchExpression:A", ((TLObject) search1).tType().toString());
		assertEquals("Hello world!", ((TLObject) search1).tValueByName("name"));
		assertEquals("Other object", ((TLObject) ((TLObject) search1).tValueByName("other")).tValueByName("name"));
	}

	public void testApply() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; plus3 = $add(3); $plus3($plus3(2)); }"));
		assertEquals(8.0, search1);
	}

	/**
	 * Test case for Ticket #26223.
	 */
	public void testNesteFunctionDefinition() throws ParseException {
		Object search1 = execute(
			search(
				"a -> {add = x -> y -> z -> $x + ', ' + $y + ', ' + $z; $add($a, 'b', 'c')}"),
			"a", "unused");
		assertEquals("a, b, c", search1);
	}

	public void testApplyDirect() throws ParseException {
		Object search1 = execute(
			search(
				"(x -> y -> $x + $y)(3)(5)"));
		assertEquals(8.0, search1);
	}

	public void testApplyDirectMultiple() throws ParseException {
		Object search1 = execute(
			search(
				"(x -> y -> $x + $y)(3, 5)"));
		assertEquals(8.0, search1);
	}

	public void testApplyMultipleArgs() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; $add(3, 5); }"));
		assertEquals(8.0, search1);
	}

	public void testApplyUnusedArg() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; $add(3, 5, 'unused'); }"));
		assertEquals(8.0, search1);
	}

	public void testApplyExplicit() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; plus3 = $add.apply(3); $plus3.apply($plus3.apply(2)); }"));
		assertEquals(8.0, search1);
	}

	public void testApplyExplicitMultipleArgs() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; $add.apply(3, 5); }"));
		assertEquals(8.0, search1);
	}

	public void testApplyExplicitUnusedArg() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; $add.apply(3, 5, 'unused'); }"));
		assertEquals(8.0, search1);
	}

	public void testFunctionAsArgument() throws ParseException {
		Object search1 = execute(
			search(
				"{plus3 = x -> $x + 3; op = fun -> $fun(3) * $fun(4); $op($plus3); }"));
		assertEquals(42.0, search1);
	}

	public void testMultipleApply() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; $add(6)(7); }"));
		assertEquals(13.0, search1);
	}

	public void testMultipleApplyShortcut() throws ParseException {
		Object search1 = execute(
			search(
				"{add = x -> y -> $x + $y; $add(6, 7); }"));
		assertEquals(13.0, search1);
	}

	/**
	 * <code>map</code> applies a function value in the same way as <code>flatMap</code>.
	 */
	public void testMapFunctionValue() throws ParseException {
		assertEquals(list("b!", "a!"), eval("{ f = t -> $t + \"!\"; [\"b\", \"a\"].map($f); }"));
		assertEquals(list("b", "b", "a", "a"), eval("{ f = t -> [$t, $t]; [\"b\", \"a\"].flatMap($f); }"));
		assertEquals(list("b", "b", "a", "a"), eval("{ f = t -> [$t, $t]; [\"b\", \"a\"].map($f).flatten(); }"));

		// Function from a map entry.
		assertEquals(list(2.0, 3.0), eval("{fs = {\"x\": x -> $x + 1}; list(1, 2).map($fs[\"x\"])}"));
		// Function from a curried call.
		assertEquals(list(2.0, 3.0), eval("{g = n -> x -> $x + $n; list(1, 2).map($g(1))}"));
		// Function chosen by a condition.
		String choice = "c -> list(1, 2).map(if($c, x -> $x + 1, x -> $x * 10))";
		assertEquals(list(2.0, 3.0), eval(choice, true));
		assertEquals(list(10.0, 20.0), eval(choice, false));
		// Function using a variable of its definition context.
		assertEquals(list(11.0, 12.0), eval("n -> {f = x -> $x + $n; list(1, 2).map($f)}", 10.0));
	}

	/**
	 * A function that is the result of the applied function is not applied to the element again.
	 */
	public void testMapToFunction() throws ParseException {
		for (Object fun : (List<?>) execute(search("list(1, 2).map(x -> y -> $x + $y)"))) {
			assertTrue("Not a function: " + fun, fun instanceof SearchExpression);
		}
		for (Object fun : (List<?>) execute(search("{f = x -> y -> $x + $y; list(1, 2).map($f)}"))) {
			assertTrue("Not a function: " + fun, fun instanceof SearchExpression);
		}
		assertEquals(list(11.0, 12.0), eval("list(1, 2).map(x -> y -> $x + $y).map(g -> $g(10))"));
		assertEquals(list(11.0, 12.0), eval("{f = x -> y -> $x + $y; list(1, 2).map($f).map(g -> $g(10))}"));
	}

	/**
	 * A value that is no function is a constant function, the expression computing it is evaluated
	 * once.
	 */
	public void testConstantAsFunction() throws ParseException {
		assertEquals(list("x", "x"), eval("list(1, 2).map(\"x\")"));
		assertEquals(list("x", "x"), eval("list(1, 2).flatMap(list(\"x\"))"));
		assertEquals(list("x", "x"), eval("v -> list(1, 2).flatMap($v)", list("x")));
		assertEquals(Map.of("x", list(1.0, 2.0)), eval("list(1, 2).groupBy(\"x\")"));
		assertEquals(list(1.0, 2.0), eval("c -> list(1, 2).filter($c)", true));
		assertEquals(list(), eval("c -> list(1, 2).filter($c)", false));

		List<?> objects =
			(List<?>) execute(search("count(1, 4).map(new(`TestSearchExpression:A`, transient: true))"));
		assertEquals(3, objects.size());
		assertInstanceof(objects.get(0), TLObject.class);
		assertSame(objects.get(0), objects.get(1));
		assertSame(objects.get(0), objects.get(2));
	}

	/**
	 * A constant as filter of <code>copy</code> decides for all attributes.
	 */
	public void testCopyWithConstantFilter() throws ParseException {
		String script = "c -> {o = new(`TestSearchExpression:A`, transient: true); "
			+ "$o.set(`TestSearchExpression:A#name`, 'n'); "
			+ "$o.copy(filter: $c, transient: true).get(`TestSearchExpression:A#name`);}";
		assertEquals("n", execute(search(script), true));
		assertEquals("n", execute(search(script), (Object) null));
		assertNull(execute(search(script), false));
	}

	/**
	 * A mapping function <code>null</code> means that no mapping is given.
	 */
	public void testGroupByWithoutMapping() throws ParseException {
		assertEquals(Map.of("x", list(1.0, 2.0)), eval("list(1, 2).groupBy(x -> \"x\", null)"));
	}

	/**
	 * The literal argument of a call is only bound by the function being called, not by another
	 * function occurring in the expression that delivers the called function.
	 */
	public void testCallComputedFunctionWithLiteral() throws ParseException {
		assertEquals(6.0, eval("{g = f -> n -> $f($n); $g(x -> $x + 1)(5)}"));
		assertEquals(6.0, eval("(f -> n -> $f($n))(x -> $x + 1)(5)"));

		String choice = "c -> (if($c, x -> $x + 1, y -> $y * 10))(2)";
		assertEquals(3.0, eval(choice, true));
		assertEquals(20.0, eval(choice, false));

		String search = "fs -> ($fs.filter(k -> $k != null).firstElement())(5)";
		assertEquals("v", eval(search, list("v")));
		assertEquals(list(2.0, 3.0), eval("l -> (x -> $l.map(k -> $k + 1))(1)(2)", list(1.0, 2.0)));
	}

	public void testForeachFunctionValue() throws ParseException {
		assertEquals(list(2.0, 3.0), eval("{f = x -> $x + 1; list(1, 2).foreach($f)}"));
	}

	public void testFilterFunctionValue() throws ParseException {
		assertEquals(list(3.0, 4.0), eval("{f = x -> $x > 2; list(1, 3, 2, 4).filter($f)}"));
		assertEquals(list(), eval("{f = x -> $x > 9; list(1, 3, 2, 4).filter($f)}"));
	}

	public void testSortFunctionValue() throws ParseException {
		assertEquals(list(3.0, 2.0, 1.0), eval("{cmp = a -> b -> $b - $a; list(1, 3, 2).sort($cmp)}"));
		assertEquals(list(3.0, 2.0, 1.0), eval("{f = x -> 0 - $x; list(1, 3, 2).sort(comparator($f))}"));
	}

	public void testRecursionFunctionValue() throws ParseException {
		assertEquals(list(3.0, 2.0, 1.0, 0.0),
			eval("{f = x -> if($x > 0, $x - 1, null); recursion(3, $f)}"));
	}

	public void testCatchFunctionValue() throws ParseException {
		assertEquals("caught", eval("{f = msg -> 'caught'; try(throw('Error'), $f)}"));
		assertEquals("payload",
			eval("{f = msg -> value -> $value; try(throw('Error', 'Detail', 'payload'), $f)}"));
	}

	/**
	 * A filter of a database query, whose function is a value, has the same result as with the
	 * function written in place.
	 */
	public void testKBFilterFunctionValue() throws ParseException {
		TLObject o1 = newObject("TestSearchExpression:A", "fv1");
		TLObject o2 = newObject("TestSearchExpression:A", "fv2");
		newObject("TestSearchExpression:A", "fv3");

		String name = "$x.get(`TestSearchExpression:A#name`)";
		String function = "x -> " + name + " == 'fv1' or " + name + " == 'fv2'";
		String compiled = ".filter(x -> " + name + " == 'fv2')";

		assertFilterFunctionValue(set(o1, o2), "", function, "");
		assertFilterFunctionValue(set(o2), "", function, compiled);
		assertFilterFunctionValue(set(o2), compiled, function, "");
		assertFilterFunctionValue(set(o2), compiled, function, compiled);

		// Function using a variable of a block.
		String inBlock = "n -> all(`TestSearchExpression:A`).filter({ y = $n; x -> " + name + " == $y })";
		assertEquals(set(o2), evalAsSet(inBlock, "fv2"));
		assertEquals(set(), evalAsSet(inBlock + compiled, "fv1"));
		assertEquals(set(o2), evalAsSet(inBlock + compiled, "fv2"));
	}

	private void assertFilterFunctionValue(Set<?> expected, String before, String function, String after)
			throws ParseException {
		String all = "all(`TestSearchExpression:A`)" + before;
		assertEquals(expected, evalAsSet(all + ".filter(" + function + ")" + after));
		assertEquals(expected, evalAsSet("{f = " + function + "; " + all + ".filter($f)" + after + "}"));
	}

	/**
	 * Test case for Ticket #30961.
	 */
	public void testInlineFunctionAsFirstArgument() throws ParseException {
		assertEquals(3.0, eval("{ g = k -> list -> $k($list.size()); $g(z -> $z + 1, ['b', 'a']); }"));
	}

	/**
	 * Test case for Ticket #30961.
	 */
	public void testInlineFunctionWithinArgument() throws ParseException {
		assertEquals(list(2.0, 3.0),
			eval("{ first = list -> n -> $list.subList(0, $n); $first([1, 2, 3].map(c -> $c + 1), 2); }"));
	}

	/**
	 * Test case for Ticket #30961.
	 */
	public void testInlineFunctionArgumentAccessingAttribute() throws ParseException {
		TLObject a0 = newObject("TestSearchExpression:A", "A0");
		assertEquals(list("A0!"), eval(
			"objects -> { "
				+ "labels = key -> suffix -> list -> $list.map(o -> $key($o) + $suffix); "
				+ "$labels(o -> $o.get(`TestSearchExpression:A#name`), '!', $objects); }",
			list(a0)));
	}

	/**
	 * Test case for Ticket #30961.
	 */
	public void testInlineFunctionArgumentsInAllPositions() throws ParseException {
		assertEquals(12.0, eval(
			"{ h = f -> a -> g -> b -> k -> $k($g($f($a)) + $b); "
				+ "$h(x -> $x * 2, 3, y -> $y + 1, 10, z -> $z - 5); }"));
	}

	/**
	 * Test case for Ticket #30961.
	 */
	public void testApplyConditionalFunction() throws ParseException {
		String script = "cond -> (if ($cond, x -> $x + 1, y -> $y + 2))(3)";
		assertEquals(4.0, eval(script, true));
		assertEquals(5.0, eval(script, false));
	}

	/**
	 * The call of a function with literal arguments is computed at compile time.
	 */
	public void testConstantFoldingOfCall() throws ParseException {
		assertFoldsTo(8.0, "(x -> y -> $x + $y)(3, 5)");
		assertFoldsTo(8.0, "(x -> y -> $x + $y)(3)(5)");
		assertFoldsTo(9.0, "(x -> y -> $x + $y)((z -> $z + 1)(3), 5)");
	}

	private static void assertFoldsTo(Object expected, String script) throws ParseException {
		SearchExpression compiled = compileExpr(search(script));
		assertInstanceof(compiled, Literal.class);
		assertEquals(expected, ((Literal) compiled).getValue());
	}

	public void testReduce() throws ParseException {
		Object search1 = execute(
			search(
				"list(3, 7, 30, 2).reduce(0, x -> y-> $x + $y)"));
		assertEquals(42.0, search1);
	}

	public void testCreateReduce() throws ParseException {
		TLObject a = (TLObject) execute(
			search(
				"{l=list(3, 7, 30, 2); a=new(`TestSearchExpression:A`); others=$l.map(val -> new(`TestSearchExpression:A`)..set(`TestSearchExpression:A#int`, $val)); $a.set(`TestSearchExpression:A#others`, $others); $a; }"));
		Collection<?> others = (Collection<?>) a.tValueByName("others");
		assertEquals(4, others.size());
		assertNotNull(((TLObject) others.iterator().next()).tValueByName("int"));

		Object result = execute(search(
			"a -> $a.get(`TestSearchExpression:A#others`).map(o -> $o.get(`TestSearchExpression:A#int`)).reduce(0, x -> y -> $x + $y)"),
			a);
		assertEquals(42.0, result);
	}

	public void testLength() throws ParseException {
		assertEquals(5.0, eval("'Hello'.length()"));
		assertEquals(0.0, eval("''.length()"));
		assertEquals(0.0, eval("null.length()"));
		assertEquals(null, eval("(3).length()"));
		assertEquals(null, eval("length(3)"));
		assertEquals(null, eval("list(3, 'foo', 5).length()"));
	}

	public void testList() throws ParseException {
		assertEquals(list("Hello", "world", "!"), eval("list('Hello', 'world', '!')"));
	}

	public void testListLiteral() throws ParseException {
		assertEquals(list("Hello", "world", "!"), eval("['Hello', 'world', '!']"));
	}

	public void testListAccess() throws ParseException {
		assertEquals("world", eval("list('Hello', 'world', '!')[1]"));
	}

	public void testListLiteralAccess() throws ParseException {
		assertEquals("world", eval("['Hello', 'world', '!'][1]"));
	}

	public void testListAccessWithString() throws ParseException {
		assertEquals("world", eval("list('Hello', 'world', '!')['1']"));
	}

	public void testListWithNull() throws ParseException {
		// null is equivalent to the empty list.
		assertEquals(0.0, eval("null.size()"));
		assertEquals(0.0, eval("list().size()"));
		assertEquals(1.0, eval("list(42).size()"));
		assertEquals(1.0, eval("list(list()).size()"));

		// list() does not filter out null values.
		assertEquals(1.0, eval("x -> list($x).size()", new Object[] { null }));
		assertEquals(1.0, eval("list(null).size()"));
		assertEquals(2.0, eval("list(null, null).size()"));

		// In contrast, singleton() collapses null values to empty lists.
		assertEquals(0.0, eval("singleton(null).size()"));
		assertEquals(1.0, eval("singleton(42).size()"));

		assertEquals(-1.0, eval("null.elementIndex(null)"));
		assertEquals(-1.0, eval("list().elementIndex(null)"));
		assertEquals(0.0, eval("list(null).elementIndex(null)"));
		assertEquals(0.0, eval("list(null, null).elementIndex(null)"));
	}

	public void testListAccessWithInvalidString() throws ParseException {
		try {
			assertEquals("world", eval("list('Hello', 'world', '!')['foo']"));
			fail("Error expected.");
		} catch (I18NRuntimeException ex) {
			assertEquals(ex.getErrorKey().plain(),
				com.top_logic.model.search.expr.I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR);
		}
	}

	public void testMap() throws ParseException {
		assertEquals(
			new MapBuilder<>().put("foo", 42.0).put("bar", "Hello").toMap(),
			eval("structType('foo', 'bar').newStruct(42.0, 'Hello')"));
	}

	public void testStructTypeFromKeyList() throws ParseException {
		assertEquals(
			new MapBuilder<>().put("foo", 42.0).put("bar", "Hello").toMap(),
			eval("structType(list('foo', 'bar')).newStruct(42.0, 'Hello')"));
		assertEquals(
			new MapBuilder<>().put("foo", 42.0).put("bar", "Hello").toMap(),
			eval("structType(list('foo', 'bar')).newStruct(list(42.0, 'Hello'))"));
		assertEquals(
			List.of("foo", "bar", "baz"),
			eval("structType(list('foo', list('bar', 'baz')).flatten())"
				+ ".newStruct(list(1, 2, 3)).keySet().toList()"));
	}

	public void testStructTypeFromKeyListSingleKey() throws ParseException {
		assertEquals(
			new MapBuilder<>().put("foo", 42.0).toMap(),
			eval("structType(list('foo')).newStruct(list(42.0))"));
		assertEquals(
			new MapBuilder<>().put("foo", List.of(42.0)).toMap(),
			eval("structType(list('foo')).newStruct(list(list(42.0)))"));
	}

	public void testStructTypeSetIsSingleKey() throws ParseException {
		assertEquals(
			new MapBuilder<>().put(Set.of("foo", "bar"), 42.0).toMap(),
			eval("structType(list('foo', 'bar').toSet()).newStruct(42.0)"));
	}

	public void testStructTypeWithKeyArgumentsKeepsListValue() throws ParseException {
		assertEquals(
			new MapBuilder<>().put("foo", List.of(1.0, 2.0)).toMap(),
			eval("structType('foo').newStruct(list(1.0, 2.0))"));
	}

	public void testStructTypeFromKeyListDuplicateKeys() throws ParseException {
		try {
			eval("structType(list('foo', 'bar', 'foo'))");
			fail("Error expected.");
		} catch (TopLogicException ex) {
			assertContains("duplicated", ex.getMessage());
		}
	}

	public void testStructTypeFromKeyListValueCountMismatch() throws ParseException {
		try {
			eval("structType(list('foo', 'bar')).newStruct(list(1, 2, 3))");
			fail("Error expected.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.config.operations.struct.I18NConstants.ERROR_ARGUMENT_COUNT_MISMATCH__EXPECTED_ACTUAL_EXPR,
				ex.getErrorKey().plain());
		}
	}

	public void testMapLiteral() throws ParseException {
		assertEquals(
			new MapBuilder<>().put("foo", 42.0).put("bar", "Hello").toMap(),
			eval("{toString('f', 'oo'): 42.0, 'bar': 'Hello'}"));
	}

	public void testInvalidMapLiteral() throws ParseException {
		try {
			eval("{'foo': 42.0, toString('f', 'oo'): 'Hello'}");
			fail("Error expected.");
		} catch (TopLogicException ex) {
			assertContains("duplicated", ex.getMessage());
		}
	}

	public void testStructIteration() throws ParseException {
		assertEquals(
			"foo=>42, bar=>Hello",
			eval(
				"{'foo': 42, 'bar': 'Hello'}" +
					".map(e -> toString($e.getKey(), '=>', $e.getValue()))" +
					".reduce(null, a->b-> $a == null ? $b : toString($a, ', ', $b))"));
	}

	public void testStructKeys() throws ParseException {
		assertEquals(
			"foo, bar",
			eval(
				"{'foo': 42, 'bar': 'Hello'}" +
					".keySet()" +
					".reduce(null, a->b-> $a == null ? $b : toString($a, ', ', $b))"));
	}

	public void testStructValues() throws ParseException {
		assertEquals(
			"42, Hello",
			eval(
				"{'foo': 42, 'bar': 'Hello'}" +
					".values()" +
					".reduce(null, a->b-> $a == null ? $b : toString($a, ', ', $b))"));
	}

	public void testMapAccess() throws ParseException {
		assertEquals("Hello", eval("{'foo': 42, 'bar': 'Hello'}['bar']"));
	}

	public void testNestedMap() throws ParseException {
		assertEquals("Hello",
			eval("{'foo': 42, 'bar': {'baz': 'Hello'}}['bar']['baz']"));
	}

	public void testIndex() throws ParseException {
		assertEquals(new MapBuilder<>().put("f", "foo").put("b", "bar").toMap(),
			eval("list('foo', 'bar').indexBy(s -> $s.subString(0, 1))"));
	}

	public void testIndexEquality() throws ParseException {
		assertEquals(Boolean.TRUE,
			eval("['foo', 'bar'].indexBy(s -> $s.subString(0, 1)) == {'f': 'foo', 'b': 'bar'}"));
	}

	public void testIndexUsage() throws ParseException {
		assertEquals("foofoobar",
			eval(
				"{" + 
					"index = list('foo', 'bar').indexBy(s -> $s.subString(0, 1));" + 
					"list('f', 'f', 'b').map(x -> $index[$x]).toString();" + 
				"}"));
	}

	public void testIndexClashResolve() throws ParseException {
		assertEquals(new MapBuilder<>().put("f", "foo").put("b", "bar-bazz").toMap(),
			eval("list('foo', 'bar', 'bazz').indexBy(s -> $s.subString(0, 1), a -> b -> toString($a, '-', $b))"));
	}

	public void testIndexReduce() throws ParseException {
		assertEquals(new MapBuilder<>().put("f", 1.0).put("b", 2.0).toMap(),
			eval("list('foo', 'bar', 'bazz').indexReduce(s -> $s.subString(0, 1), 0, a -> b -> $a + 1)"));
	}
	
	public void testIndexAsCollection() throws ParseException {
		assertEquals(list("F", "B"),
			eval(
				"list('foo', 'bar', 'bazz')" +
					".indexBy(s -> $s.subString(0, 1), a -> b -> $a)" +
					".keySet()" +
					".map(s -> $s.toUpperCase())"));
	}

	public void testGroup() throws ParseException {
		assertEquals(new MapBuilder<>().put("f", list("foo")).put("b", list("bar", "bazz")).toMap(),
			eval("list('foo', 'bar', 'bazz').groupBy(s -> $s.subString(0, 1))"));
	}

	public void testGroupNested() throws ParseException {
		assertEquals(
			new MapBuilder<>(true)
				.put("f",
					new MapBuilder<>().put("o", list("foo")).toMap())
				.put("b",
					new MapBuilder<>(true).put("a", list("bar")).put("i", list("bizz")).toMap())
				.toMap(),
			eval(
				"list('foo', 'bar', 'bizz')" +
					".groupBy(s -> $s.subString(0, 1), l -> $l.groupBy(s -> $s.subString(1, 2)))"));
	}

	public void testStringQuote() throws ParseException {
		assertEquals("\t\b\n\r\f\'\"\\", eval("'\\t\\b\\n\\r\\f\\'\\\"\\\\'"));
	}

	public void testTextBlock() throws ParseException {
		assertEquals(
			"	A\n" + 
			"		B\n" +
			"	C", 
			(String) eval(
			"	\"\"\"\n" +
			"		A\n" + 
			"			B\n" + 
			"		C\n" + 
			"	\"\"\""
		));
	}

	public void testToJson() throws ParseException {
		assertEquals(true, eval(
			"{" +
				"  testMap = {'name': 'John', 'city': 'New York'};" +
				"  json = $testMap.toJson();" +
				"  parsed = parseJson($json);" +
				"  $parsed['name'] == 'John' && $parsed['city'] == 'New York';" +
				"}"));

		assertEquals(true, eval(
			"{" +
				"  testMap = {" +
				"    'person': {" +
				"      'name': 'Alice'," +
				"      'details': {" +
				"        'age': 28," +
				"        'address': {" +
				"          'street': '123 Main St'," +
				"          'city': 'Boston'" +
				"        }" +
				"      }" +
				"    }" +
				"  };" +
				"  json = $testMap.toJson();" +
				"  parsed = parseJson($json);" +
				"  $parsed['person']['details']['address']['city'] == 'Boston';" +
				"}"));

		assertEquals(true, eval(
			"{" +
				"  testMap = {" +
				"    'fruits': ['apple', 'banana', 'orange']," +
				"    'numbers': [1, 2, 3, 4, 5]" +
				"  };" +
				"  json = $testMap.toJson();" +
				"  parsed = parseJson($json);" +
				"  $parsed['fruits'][2] == 'orange' && $parsed['numbers'][3] == 4;" +
				"}"));

		assertEquals(null, eval(
			"{" +
				"  testMap = null;" +
				"  $testMap.toJson();" +
				"}"));

		assertEquals(true, eval(
			"{" +
				"  testMap = null;" +
				"  json = $testMap.toJson();" +
				"  parsed = parseJson($json);" +
				"  $parsed == null;" +
				"}"));

		assertEquals(true, eval(
			"{" +
				"  people = [" +
				"    {'name': 'Alice', 'age': 28}," +
				"    {'name': 'Bob', 'age': 32}," +
				"    {'name': 'Charlie', 'age': 25}" +
				"  ];" +
				"  peopleByName = $people.indexBy(person -> $person['name']);" +
				"  json = $peopleByName.toJson();" +
				"  parsed = parseJson($json);" +
				"  $parsed['Charlie']['age'] == 25 && $parsed['Alice']['age'] == 28;" +
				"}"));
	
		assertEquals("\"Wert\"", eval(
			"{" +
				"  'Wert'.toJson();" +
				"}"));

		assertEquals("42", eval(
			"{" +
				"  42.toJson();" +
				"}"));
	}

	public void testSubString() throws ParseException {
		assertEquals("Bar", eval("'FooBar'.subString(3)"));
		assertEquals("Bar", eval("'FooBar'.subString(from: 3)"));
		assertEquals("Foo", eval("'FooBar'.subString(0, 3)"));
		assertEquals("Foo", eval("'FooBar'.subString(from: 0, to: 3)"));
		assertEquals("Foo", eval("'FooBar'.subString(to: 3, from: 0)"));
		assertEquals("789", eval("'123456789'.subString(-3)"));
		assertEquals("678", eval("'123456789'.subString(-4, -1)"));
		assertEquals("6789", eval("'123456789'.subString(-4, 0)"));
	}

	public void testToLowerCase() throws ParseException {
		assertEquals("foobar", eval("'FooBar'.toLowerCase()"));
	}

	public void testToUpperCase() throws ParseException {
		assertEquals("FOOBAR", eval("'FooBar'.toUpperCase()"));
	}

	public void testTrim() throws ParseException {
		assertEquals("Foo  Bar", eval("'  Foo  Bar  '.trim()"));
		assertEquals("Foo  Bar", eval("trim('  Foo  Bar  ')"));
		assertEquals("Foo\tBar", eval("s -> $s.trim()", " \t\r\nFoo\tBar\n\t "));
		assertEquals("Foo", eval("s -> $s.trim()", " 　Foo  "));
		assertEquals("", eval("' \t '.trim()"));
		assertEquals("", eval("''.trim()"));
		assertNull(eval("null.trim()"));
		assertNull(eval("trim(null)"));
		assertNull(eval("list().trim()"));
		assertEquals("42", eval("42.trim()"));
	}

	public void testTrimStart() throws ParseException {
		assertEquals("Foo  Bar  ", eval("'  Foo  Bar  '.trimStart()"));
		assertEquals("Foo  Bar  ", eval("trimStart('  Foo  Bar  ')"));
		assertEquals("Foo\tBar\n\t ", eval("s -> $s.trimStart()", " \t\r\nFoo\tBar\n\t "));
		assertEquals("Foo ", eval("s -> $s.trimStart()", " 　Foo "));
		assertEquals("", eval("' \t '.trimStart()"));
		assertNull(eval("null.trimStart()"));
		assertNull(eval("trimStart(null)"));
	}

	public void testTrimEnd() throws ParseException {
		assertEquals("  Foo  Bar", eval("'  Foo  Bar  '.trimEnd()"));
		assertEquals("  Foo  Bar", eval("trimEnd('  Foo  Bar  ')"));
		assertEquals(" \t\r\nFoo\tBar", eval("s -> $s.trimEnd()", " \t\r\nFoo\tBar\n\t "));
		assertEquals(" Foo", eval("s -> $s.trimEnd()", " Foo  "));
		assertEquals("", eval("' \t '.trimEnd()"));
		assertNull(eval("null.trimEnd()"));
		assertNull(eval("trimEnd(null)"));
	}

	public void testConcat() throws ParseException {
		assertEquals(list(1.0, 2.0, "Hello", "world", "!"), eval("concat(list(1, 2), list('Hello', 'world'), '!')"));
	}

	public void testConcatWithSelf() throws ParseException {
		assertEquals(list(1.0, 2.0, "Hello", "world", "!"), eval("list(1, 2).concat(list('Hello', 'world'), '!')"));
	}

	public void testFlatten() throws ParseException {
		assertEquals(list(1.0, 2.0, "Hello", "world", "!"),
			eval("list(list(1, 2), list('Hello', 'world'), null, '!').flatten()"));
	}

	public void testSubList() throws ParseException {
		assertEquals(list(2.0, "Hello"), eval("list(1, 2, 'Hello', 'world', '!').subList(1, 3)"));
		assertEquals(list("Hello", "world", "!"), eval("list(1, 2, 'Hello', 'world', '!').subList(2, 10)"));
		assertEquals(list(), eval("list(1, 2, 'Hello', 'world', '!').subList(10, 20)"));
		assertEquals(list(1.0, 2.0), eval("list(1, 2, 'Hello', 'world', '!').subList(-10, -3)"));
		assertEquals(list(1.0, 2.0), eval("list(1, 2, 3).subList(0, -1)"));
		assertEquals(list(2.0), eval("list(1, 2, 3).subList(1, -1)"));
		assertEquals(list(2.0, 3.0), eval("list(1, 2, 3).subList(1, 0)"));
	}

	public void testReverse() throws ParseException {
		assertEquals(list(3.0, 2.0, 1.0), eval("list(1, 2, 3).reverse()"));
		assertEquals(list(1.0), eval("list(1).reverse()"));
		assertEquals(list(), eval("list().reverse()"));
	}

	public void testSize() throws ParseException {
		assertEquals(1.0, eval("'Hello'.size()"));
		assertEquals(1.0, eval("''.size()"));
		assertEquals(0.0, eval("null.size()"));
		assertEquals(1.0, eval("(3).size()"));
		assertEquals(1.0, eval("size(3)"));
		assertEquals(3.0, eval("list(3, 'foo', 5).size()"));
	}

	public void testFirstElement() throws ParseException {
		assertEquals(3.0, eval("list(3, 7, 30, 2).firstElement()"));
		assertEquals(3.0, eval("3.firstElement()"));
		assertEquals(null, eval("list().firstElement()"));
		assertEquals(null, eval("null.firstElement()"));
	}

	public void testLastElement() throws ParseException {
		assertEquals(2.0, eval("list(3, 7, 30, 2).lastElement()"));
		assertEquals(2.0, eval("(2).lastElement()"));
		assertEquals(2.0, eval("lastElement(2)"));
		assertEquals(null, eval("list().lastElement()"));
		assertEquals(null, eval("null.lastElement()"));
	}

	public void testElementAt() throws ParseException {
		assertEquals(30.0, eval("list(3, 7, 30, 2).elementAt(2)"));
		assertEquals(3.0, eval("list(3, 7, 30, 2).elementAt(0)"));
		assertEquals(2.0, eval("list(3, 7, 30, 2).elementAt(3)"));
		assertEquals(42.0, eval("(42).elementAt(0)"));
		assertEquals(42.0, eval("elementAt(42, 0)"));
		assertEquals(null, eval("(42).elementAt(4)"));
		assertEquals(null, eval("list(3, 7, 30, 2).elementAt(-1)"));
		assertEquals(null, eval("list(3, 7, 30, 2).elementAt('foobar')"));
		assertEquals(null, eval("list(3, 7, 30, 2).elementAt(4)"));
		assertEquals(null, eval("list().elementAt(4)"));
		assertEquals(null, eval("null.elementAt(4)"));
	}

	public void testElementIndex() throws ParseException {
		assertEquals(3.0, eval("list(3, 7, 30, 2).elementIndex(2)"));
		assertEquals(-1.0, eval("list(3, 7, 30, 2).elementIndex(10)"));
		assertEquals(1.0, eval("list(3, 'foobar', 30, 2).elementIndex('foobar')"));
		assertEquals(-1.0, eval("list(3, 'foobar', 30, 2).elementIndex('xxx')"));
		assertEquals(0.0, eval("list(3, 'foobar', 30, 2).elementIndex(3)"));
		assertEquals(0.0, eval("list(3).elementIndex(3)"));
		assertEquals(0.0, eval("(3).elementIndex(3)"));
		assertEquals(-1.0, eval("list().elementIndex(3)"));
		assertEquals(-1.0, eval("null.elementIndex(3)"));
		assertEquals(-1.0, eval("null.elementIndex(null)"));
	}

	public void testCount() throws ParseException {
		assertEquals(list(3.0, 4.0, 5.0), execute(search("count(3, 6)")));
		assertEquals(list(3.0, 4.0, 5.0), execute(search("count(3, 6, 0)")));
		assertEquals(list(), execute(search("count(3, 3)")));
		assertEquals(list(3.0), execute(search("count(3, 2)")));
		assertEquals(list(3.0), execute(search("count(3, 4)")));
		assertEquals(list(3.0, 7.0, 11.0), execute(search("count(3, 15, 4)")));
		assertEquals(list(11.0, 7.0, 3.0), execute(search("count(11, 2, -4)")));
		assertEquals(list(5.0, 4.0, 3.0), execute(search("count(5, 2)")));
		assertEquals(list(0.0, 1.0, 2.0), execute(search("count(3)")));
	}

	public void testToList() throws ParseException {
		assertEquals(list(), execute(search("null.toList()")));
		assertEquals(list("a"), execute(search("'a'.toList()")));
		assertEquals(list("a"), execute(search("singleton('a').toList()")));
	}

	public void testSingletonUnion() throws ParseException {
		assertEquals(true, execute(search("union(list(1, 2, 2, 4, 3)) == list(1, 2, 3, 4).toSet()")));
	}

	public void testToSet() throws ParseException {
		assertEquals(set(), execute(search("null.toSet()")));
		assertEquals(set("a"), execute(search("'a'.toSet()")));
		assertEquals(set("a"), execute(search("list('a').toSet()")));
		assertEquals(set("a", "b", "c"), execute(search("list('a', 'b', 'c').toSet()")));
		assertEquals(set("a"), execute(search("list('a', 'a').toSet()")));
	}

	/** Files with equal content and another name are different elements of a set. */
	public void testFilesToSet() throws ParseException {
		assertEquals(list("one.txt", "two.txt"), fileNames("a -> b -> c -> list($a, $b, $c).toSet()"));

		assertFalse(((Set<?>) execute(search("a -> $a.toSet()"), file("one.txt"))).contains(file("two.txt")));
	}

	/** Files with equal content and another name are different elements of a union. */
	public void testFileUnion() throws ParseException {
		// A union has no order.
		assertEquals(set("one.txt", "two.txt"), new HashSet<>(fileNames("a -> b -> c -> union(list($a, $b), $c)")));
		assertEquals(set("one.txt", "two.txt"),
			new HashSet<>(fileNames("a -> b -> c -> union(list($a), list($b, $c))")));
		assertEquals(set("one.txt", "two.txt"),
			new HashSet<>(names(execute(search("union(" + LITERAL_ONE + ", " + LITERAL_TWO + ")")))));
	}

	/** Two binary literals are equal, if they have the same name, content type and content. */
	public void testBinaryLiteralEquality() throws ParseException {
		assertEquals(Boolean.TRUE, execute(search("binary(name: 'a.txt', data: 'x', encoding: 'utf-8') "
			+ "== binary(name: 'a.txt', data: 'x', encoding: 'utf-8')")));
		assertEquals(Boolean.FALSE, execute(search("binary(name: 'a.txt', data: 'x', encoding: 'utf-8') "
			+ "== binary(name: 'b.txt', data: 'x', encoding: 'utf-8')")));
	}

	private static final String LITERAL_ONE = "binary(name: 'one.txt', data: 'content', encoding: 'utf-8')";

	private static final String LITERAL_TWO = "binary(name: 'two.txt', data: 'content', encoding: 'utf-8')";

	/** A file with equal content and another name is not common to two sets. */
	public void testFileIntersection() throws ParseException {
		assertEquals(list("one.txt"), fileNames("a -> b -> c -> intersection(list($a, $c), $b)"));
		assertEquals(list(), fileNames("a -> b -> c -> intersection($a, $c)"));
	}

	/** A recursion reaching several files with equal content and another name visits each of them once. */
	public void testFileRecursion() throws ParseException {
		assertEquals(list("one.txt", "two.txt"),
			fileNames("a -> b -> c -> recursion(list($a, $b), x -> list($c, $x))"));
	}

	/** The last result given to a traversal is the one of the same file. */
	public void testFileTraversal() throws ParseException {
		Object result = execute(search("a -> b -> c -> 'root'.traverse("
			+ "n -> p -> $p == null ? list($a, $c, $b) : list(), "
			+ "n -> p -> last -> $last == null ? 'first' : 'again', "
			+ "r -> results -> n -> p -> $p == null ? $results : $r)"), file("one.txt"), file("one.txt"),
			file("two.txt"));
		assertEquals(list("first", "first", "again"), result);
	}

	/**
	 * A file with another name is added to an attribute without duplicates, also if its content is
	 * already there, the same file is not.
	 */
	public void testAddFile() throws ParseException {
		TLObject object = (TLObject) execute(search("new(`TestSearchExpression:WithFiles`)"));
		String add = "o -> f -> $o.add(`TestSearchExpression:WithFiles#files`, $f)";

		execute(search(add), object, file("one.txt"));
		execute(search(add), object, file("one.txt"));
		assertEquals(list("one.txt"), names(value(object, "files")));

		execute(search(add), object, file("two.txt"));
		assertEquals(list("one.txt", "two.txt"), names(value(object, "files")));

		execute(search(add), object, list(file("two.txt"), file("three.txt"), file("three.txt")));
		assertEquals(list("one.txt", "two.txt", "three.txt"), names(value(object, "files")));

		execute(search("o -> f -> $o.remove(`TestSearchExpression:WithFiles#files`, $f)"), object, file("two.txt"));
		assertEquals(list("one.txt", "three.txt"), names(value(object, "files")));
	}

	/**
	 * The names of the files the script delivers for two copies of the same file and a file with
	 * equal content and another name.
	 */
	private List<String> fileNames(String script) throws ParseException {
		return names(execute(search(script), file("one.txt"), file("one.txt"), file("two.txt")));
	}

	private static List<String> names(Object files) {
		List<String> result = new ArrayList<>();
		for (Object file : (Collection<?>) files) {
			result.add(((BinaryDataSource) file).getName());
		}
		return result;
	}

	private static BinaryData file(String name) {
		return BinaryDataFactory.createBinaryData(new byte[] { 1, 2 }, "text/plain", name);
	}

	public void testEquals() throws ParseException {
		assertEquals(true, execute(search("'x' == 'x'")));
		assertEquals(false, execute(search("'x' == 'y'")));
		assertEquals(true, execute(search("null == null")));
		assertEquals(false, execute(search("null == 'x'")));
		assertEquals(false, execute(search("'x' == null")));
		assertEquals(true, execute(search("null == list()")));
		assertEquals(true, execute(search("list() == null")));
		assertEquals(false, execute(search("list('x') == null")));
		assertEquals(false, execute(search("null == list('x')")));
		assertEquals(true, execute(search("list('x') == 'x'")));
		assertEquals(false, execute(search("list('x') == 'y'")));
	}

	public void testRegexEquals() throws ParseException {
		assertEquals(true, execute(search("regex('x').regexSearch('x').singleElement().regexGroup() == 'x'")));
		assertEquals(true, execute(search("regex('x').regexSearch('x').regexGroup() == 'x'")));
		assertEquals(true, execute(search("regex('x').regexSearch('x') == list('x')")));
		assertEquals(true, execute(search("regex('x').regexSearch('x') == 'x'")));
		assertEquals(false, execute(search("regex('x').regexSearch('x') == 'y'")));
	}

	public void testRegex() throws ParseException {
		assertEquals(list("ab", "a", "a", "ab"),
			execute(search("regex('ab?').regexSearch('abcaxyaabcd').map(m -> $m.regexGroup())")));
		assertEquals(list(0.0, 2.0, 3.0, 4.0, 6.0, 7.0, 7.0, 9.0),
			execute(search(
				// -----------------------01234567890
				"regex('ab?').regexSearch('abcaxyaabcd').map(m -> list($m.regexStart(), $m.regexEnd())).flatten()")));
		assertEquals(list("xxb", null, "xb"),
			execute(search("regex('a(x*b)?').regexSearch('axxbccaxcaxb').map(m -> $m.regexGroup(1))")));
		assertEquals(list("abc", "ac", "acx"),
			execute(search("l -> $l.filter(x -> regex('ab?c').regexSearch($x))"), list("ab", "abc", "ac", "acx")));
		assertEquals(list("abc", "ac"),
			execute(search("l -> $l.filter(x -> regex('ab?c').regexSearch($x) == $x)"),
				list("ab", "abc", "ac", "acx")));
		assertEquals(list("ab"),
			execute(search("l -> $l.filter(x -> !(regex('ab?c').regexSearch($x)))"), list("ab", "abc", "ac")));
		assertEquals("x_y_z",
			execute(search("regex('a(b)?c').regexReplace('xacyabcz', '_')")));
		assertEquals("x__y_bb_z",
			execute(search("regex('a(b+)?c').regexReplace('xacyabbcz', '_$1_')")));
		assertEquals("x-y+bb+z",
			execute(
				search("regex('a(b+)?c').regexReplace('xacyabbcz', m -> if($m.regexGroup(1) == null, '-', '+$1+'))")));
		assertEquals("XXX3YYY",
			execute(search("regex('a(b+)').regexReplace('XXXabbbYYY', m -> $m.regexGroup(1).length())")));
	}

	public void testRegexNull() throws ParseException {
		assertNull(execute(search("regex('foo').regexSearch(null)")));
		assertNull(execute(search("regex('foo').regexReplace(null, 'bar')")));
		assertNull(execute(search("null.regexGroup()")));
		assertNull(execute(search("null.regexStart()")));
		assertNull(execute(search("null.regexEnd()")));
	}

	public void testRegexNotNull() throws ParseException {
		try {
			execute(search("regex(null).regexSearch('foobar')"));
			fail("Must deliver failure.");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_UNEXPECTED_NULL_VALUE__EXPR, ex.getErrorKey().plain());
		}
	}

	public void testIsCompatible() throws ParseException {
		assertTrue((Boolean) execute(search("`TestSearchExpression:A`.isCompatible(`TestSearchExpression:A`)")));
		assertTrue((Boolean) execute(search("`TestSearchExpression:R`.isCompatible(`TestSearchExpression:S`)")));
		assertFalse((Boolean) execute(search("`TestSearchExpression:S`.isCompatible(`TestSearchExpression:R`)")));
	}

	public void testConstantFolding() throws ParseException {
		try {
			compile(search("list('a', 'b').singleElement()"));
			fail("Must fail due to constant folding.");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.ERROR_MORE_THAN_A_SINGLE_ELEMENT__VAL_EXPR, ex.getErrorKey().plain());
		}

		SearchExpression toStringExpression = compileExpr(search("toString(#('foo'@de, 'bar'@en))"));
		assertInstanceof(toStringExpression, TLScriptMethod.class);
		SearchExpression literalExpression = compileExpr(search("toString('foo' + 'bar')"));
		assertInstanceof(literalExpression, Literal.class);
		assertEquals("foobar", interpret(kb(), model(), literalExpression).execute());
	}

	public void testInternationalize() throws ParseException {
		assertTrue((Boolean) execute(search(
			"{'en': 'Hello world!', 'de': 'Hallo Welt!'}.internationalize() == #('Hello world!'@en, 'Hallo Welt!'@de)")));
	}

	public void testResolveAlias() throws ParseException {
		String alias1 = "%TEST.COM.TOP_LOGIC.MODEL.SEARCH.EXPR.TESTSEARCHEXPRESSION__RESOLVE_ALIAS1%";
		String resolvedAlias1 = "resolved value 1";
		assertEquals("Setup of alias incorrect.", resolvedAlias1, AliasManager.getInstance().replace(alias1));
		String alias2 = "%TEST.COM.TOP_LOGIC.MODEL.SEARCH.EXPR.TESTSEARCHEXPRESSION__RESOLVE_ALIAS2%";
		String resolvedAlias2 = "resolved value 2";
		assertEquals("Setup of alias incorrect.", resolvedAlias2, AliasManager.getInstance().replace(alias2));

		assertEquals(resolvedAlias1, eval("resolveAlias('" + alias1 + "')"));
		assertEquals(resolvedAlias2, eval("resolveAlias('" + alias2 + "')"));
		assertEquals("ab" + resolvedAlias2 + resolvedAlias1 + "cd",
			eval("resolveAlias('ab" + alias2 + alias1 + "cd')"));

		assertEquals("NoAlias", eval("resolveAlias('NoAlias')"));
		assertEquals("", eval("resolveAlias('')"));
	}

	public void testMathFunctions() throws ParseException {
		// Test mathAbs function
		assertEquals(5.0, execute(search("mathAbs(-5)")));
		assertEquals(5.0, execute(search("mathAbs(5)")));
		assertEquals(0.0, execute(search("mathAbs(0)")));
		assertEquals(3.14, execute(search("mathAbs(3.14)")));
		assertEquals(3.14, execute(search("mathAbs(-3.14)")));

		// Test mathAcos function
		assertEquals(0.0, execute(search("mathAcos(1)")));
		assertEquals(Math.PI, execute(search("mathAcos(-1)")));
		assertEquals(Math.PI / 2, execute(search("mathAcos(0)")));

		// Test mathAsin function
		assertEquals(0.0, execute(search("mathAsin(0)")));
		assertEquals(Math.PI / 2, execute(search("mathAsin(1)")));
		assertEquals(-Math.PI / 2, execute(search("mathAsin(-1)")));

		// Test mathAtan function
		assertEquals(0.0, execute(search("mathAtan(0)")));
		assertEquals(Math.PI / 4, (double) execute(search("mathAtan(1)")), 0.0001);
		assertEquals(-Math.PI / 4, (double) execute(search("mathAtan(-1)")), 0.0001);

		// Test mathAtan2 function
		assertEquals(Math.PI / 4, (double) execute(search("mathAtan2(1, 1)")), 0.0001);
		assertEquals(Math.PI / 2, execute(search("mathAtan2(1, 0)")));
		assertEquals(0.0, execute(search("mathAtan2(0, 1)")));

		// Test mathCbrt function
		assertEquals(2.0, execute(search("mathCbrt(8)")));
		assertEquals(3.0, execute(search("mathCbrt(27)")));
		assertEquals(-2.0, execute(search("mathCbrt(-8)")));

		// Test mathCopySign function
		assertEquals(5.0, execute(search("mathCopySign(5, 1)")));
		assertEquals(-5.0, execute(search("mathCopySign(5, -1)")));
		assertEquals(-5.0, execute(search("mathCopySign(-5, -1)")));
		assertEquals(5.0, execute(search("mathCopySign(-5, 1)")));

		// Test mathCos function
		assertEquals(1.0, execute(search("mathCos(0)")));
		assertEquals(-1.0, (double) execute(search("mathCos(" + Math.PI + ")")), 0.0001);
		assertEquals(0.0, (double) execute(search("mathCos(" + (Math.PI / 2) + ")")), 0.0001);

		// Test mathCosh function
		assertEquals(1.0, execute(search("mathCosh(0)")));
		assertEquals(Math.cosh(1), execute(search("mathCosh(1)")));
		assertEquals(Math.cosh(2), execute(search("mathCosh(2)")));

		// Test mathExp function
		assertEquals(1.0, execute(search("mathExp(0)")));
		assertEquals(Math.E, execute(search("mathExp(1)")));
		assertEquals(Math.exp(2), execute(search("mathExp(2)")));

		// Test mathExpm1 function
		assertEquals(0.0, execute(search("mathExpm1(0)")));
		assertEquals(Math.E - 1, execute(search("mathExpm1(1)")));
		assertEquals(Math.expm1(0.1), execute(search("mathExpm1(0.1)")));

		// Test mathGetExponent function
		assertEquals(3.0, execute(search("mathGetExponent(8)")));
		assertEquals(4.0, execute(search("mathGetExponent(16)")));
		assertEquals(0.0, execute(search("mathGetExponent(1)")));

		// Test mathHypot function
		assertEquals(5.0, execute(search("mathHypot(3, 4)")));
		assertEquals(13.0, execute(search("mathHypot(5, 12)")));
		assertEquals(0.0, execute(search("mathHypot(0, 0)")));

		// Test mathIEEEremainder function
		assertEquals(1.0, execute(search("mathIEEEremainder(5, 2)")));
		assertEquals(0.0, execute(search("mathIEEEremainder(10, 5)")));
		assertEquals(Math.IEEEremainder(7, 3), execute(search("mathIEEEremainder(7, 3)")));

		// Test mathLog function
		assertEquals(0.0, execute(search("mathLog(1)")));
		assertEquals(1.0, execute(search("mathLog(" + Math.E + ")")));
		assertEquals(Math.log(10), execute(search("mathLog(10)")));

		// Test mathLog10 function
		assertEquals(0.0, execute(search("mathLog10(1)")));
		assertEquals(1.0, execute(search("mathLog10(10)")));
		assertEquals(2.0, execute(search("mathLog10(100)")));

		// Test mathLog1p function
		assertEquals(0.0, execute(search("mathLog1p(0)")));
		assertEquals(Math.log1p(0.1), execute(search("mathLog1p(0.1)")));
		assertEquals(Math.log1p(1), execute(search("mathLog1p(1)")));

		// Test mathNextAfter function
		assertEquals(Math.nextAfter(1.0, 2.0), execute(search("mathNextAfter(1, 2)")));
		assertEquals(Math.nextAfter(1.0, 0.0), execute(search("mathNextAfter(1, 0)")));

		// Test mathNextUp function
		assertEquals(Math.nextUp(1.0), execute(search("mathNextUp(1)")));
		assertEquals(Math.nextUp(0.0), execute(search("mathNextUp(0)")));

		// Test mathNextDown function
		assertEquals(Math.nextDown(1.0), execute(search("mathNextDown(1)")));
		assertEquals(Math.nextDown(0.0), execute(search("mathNextDown(0)")));

		// Test mathPow function
		assertEquals(8.0, execute(search("mathPow(2, 3)")));
		assertEquals(1.0, execute(search("mathPow(5, 0)")));
		assertEquals(25.0, execute(search("mathPow(5, 2)")));
		assertEquals(0.25, execute(search("mathPow(2, -2)")));
		assertEquals(2.0, execute(search("mathPow(4, 0.5)")));

		// Test mathRandom function by testing that it returns a value in the expected range
		Object randomValue = execute(search("mathRandom()"));
		assertNotNull(randomValue);
		assertTrue(randomValue instanceof Double);
		double rand = (Double) randomValue;
		assertTrue(rand >= 0.0 && rand < 1.0);
		// Test that random can be used in expressions
		Object scaledRandom = execute(search("mathRandom() * 100"));
		assertNotNull(scaledRandom);
		assertTrue(scaledRandom instanceof Double);
		double scaled = (Double) scaledRandom;
		assertTrue(scaled >= 0.0 && scaled < 100.0);
		// Test random with offset
		Object offsetRandom = execute(search("mathRandom() * 50 + 25"));
		assertNotNull(offsetRandom);
		assertTrue(offsetRandom instanceof Double);
		double offset = (Double) offsetRandom;
		assertTrue(offset >= 25.0 && offset < 75.0);

		// Test mathRint function
		assertEquals(2.0, execute(search("mathRint(2.3)")));
		assertEquals(3.0, execute(search("mathRint(2.7)")));
		assertEquals(2.0, execute(search("mathRint(2.5)")));
		assertEquals(-2.0, execute(search("mathRint(-2.5)")));

		// Test mathSignum function
		assertEquals(1.0, execute(search("mathSignum(5)")));
		assertEquals(-1.0, execute(search("mathSignum(-5)")));
		assertEquals(0.0, execute(search("mathSignum(0)")));

		// Test mathSin function
		assertEquals(0.0, execute(search("mathSin(0)")));
		assertEquals(1.0, (double) execute(search("mathSin(" + (Math.PI / 2) + ")")), 0.0001);
		assertEquals(0.0, (double) execute(search("mathSin(" + Math.PI + ")")), 0.0001);

		// Test mathSinh function
		assertEquals(0.0, execute(search("mathSinh(0)")));
		assertEquals(Math.sinh(1), execute(search("mathSinh(1)")));
		assertEquals(Math.sinh(2), execute(search("mathSinh(2)")));

		// Test mathSqrt function
		assertEquals(4.0, execute(search("mathSqrt(16)")));
		assertEquals(0.0, execute(search("mathSqrt(0)")));
		assertEquals(1.0, execute(search("mathSqrt(1)")));
		assertEquals(2.0, execute(search("mathSqrt(4)")));
		assertEquals(3.0, execute(search("mathSqrt(9)")));
		// Test that sqrt returns NaN for negative inputs
		assertEquals("NaN", execute(search("mathSqrt(-1)")).toString());

		// Test mathTan function
		assertEquals(0.0, execute(search("mathTan(0)")));
		assertEquals(1.0, (double) execute(search("mathTan(" + (Math.PI / 4) + ")")), 0.0001);
		assertEquals(0.0, (double) execute(search("mathTan(" + Math.PI + ")")), 0.0001);

		// Test mathTanh function
		assertEquals(0.0, execute(search("mathTanh(0)")));
		assertEquals(Math.tanh(1), execute(search("mathTanh(1)")));
		assertEquals(Math.tanh(2), execute(search("mathTanh(2)")));

		// Test mathToDegrees function
		assertEquals(0.0, execute(search("mathToDegrees(0)")));
		assertEquals(180.0, (double) execute(search("mathToDegrees(" + Math.PI + ")")), 0.0001);
		assertEquals(90.0, (double) execute(search("mathToDegrees(" + (Math.PI / 2) + ")")), 0.0001);

		// Test mathToRadians function
		assertEquals(0.0, execute(search("mathToRadians(0)")));
		assertEquals(Math.PI, (double) execute(search("mathToRadians(180)")), 0.0001);
		assertEquals(Math.PI / 2, (double) execute(search("mathToRadians(90)")), 0.0001);

		// Test mathUlp function
		assertEquals(Math.ulp(1.0), execute(search("mathUlp(1)")));
		assertEquals(Math.ulp(10.0), execute(search("mathUlp(10)")));
		assertEquals(Math.ulp(0.0), execute(search("mathUlp(0)")));

		// Test mathPi function
		assertEquals(Math.PI, execute(search("mathPi()")));

		// Test mathE function
		assertEquals(Math.E, execute(search("mathE()")));
	}

	/**
	 * Test for the <code>gzip()</code> function compressing binary data.
	 */
	public void testGzip() throws Exception {
		Object result = execute(
			search("binary(name: \"hello.txt\", data: \"Hello world!\", encoding: \"utf-8\").gzip()"));

		assertInstanceof(result, BinaryDataSource.class);
		BinaryDataSource data = (BinaryDataSource) result;
		assertEquals("hello.txt.gz", data.getName());
		assertEquals("application/gzip", data.getContentType());

		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		data.deliverTo(buffer);
		try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
			assertEquals("Hello world!", StreamUtilities.readAllFromStream(in, StandardCharsets.UTF_8));
		}

		// Explicit result name.
		BinaryDataSource named = (BinaryDataSource) execute(search(
			"binary(name: \"hello.txt\", data: \"Hello world!\", encoding: \"utf-8\").gzip(name: \"custom.gz\")"));
		assertEquals("custom.gz", named.getName());

		// A null input results in a null value.
		assertNull(execute(search("gzip(null)")));
	}

	/**
	 * Test for the <code>gunzip()</code> function decompressing GZIP-compressed binary data.
	 */
	public void testGunzip() throws Exception {
		Object result = execute(search(
			"binary(name: \"hello.txt\", data: \"Hello world!\", encoding: \"utf-8\").gzip().gunzip()"));

		assertInstanceof(result, BinaryData.class);
		BinaryData data = (BinaryData) result;
		assertEquals("hello.txt", data.getName());
		assertEquals(MimeTypesModule.getInstance().getMimeType("hello.txt"), data.getContentType());

		try (InputStream in = data.getStream()) {
			assertEquals("Hello world!", StreamUtilities.readAllFromStream(in, StandardCharsets.UTF_8));
		}

		// Explicit result name and content type.
		BinaryDataSource named = (BinaryDataSource) execute(search(
			"binary(name: \"hello.txt\", data: \"Hello world!\", encoding: \"utf-8\")"
				+ ".gzip().gunzip(name: \"custom.data\", contentType: \"application/octet-stream\")"));
		assertEquals("custom.data", named.getName());
		assertEquals("application/octet-stream", named.getContentType());

		// A null input results in a null value.
		assertNull(execute(search("gunzip(null)")));
	}

	/**
	 * Test for the <code>unzip()</code> function: an entry has the content type of its name.
	 */
	public void testUnzipContentType() throws Exception {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
			zip.putNextEntry(new ZipEntry("dir/hello.txt"));
			zip.write("Hello world!".getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
		}
		BinaryData zipData = BinaryDataFactory.createBinaryData(buffer.toByteArray(), "application/zip", "hello.zip");

		List<?> entries = (List<?>) execute(search("x -> $x.unzip()"), zipData);
		assertEquals(1, entries.size());
		BinaryData data = (BinaryData) ((Map<?, ?>) entries.get(0)).get("data");
		assertEquals("dir/hello.txt", data.getName());
		assertEquals(MimeTypesModule.getInstance().getMimeType("hello.txt"), data.getContentType());
		assertEquals("text/plain", data.getContentType());
		try (InputStream in = data.getStream()) {
			assertEquals("Hello world!", StreamUtilities.readAllFromStream(in, StandardCharsets.UTF_8));
		}
	}

	@FunctionalInterface
	interface TestFun {
		void accept(XMLInstanceImporter scenario) throws Exception;
	}

	/**
	 * Test for ticket #29069: A derived attribute of type "General search expression"
	 * (tl.model.search:Expr) can return a computed function (closure) with bound values.
	 *
	 * <p>
	 * This test verifies that accessing a derived attribute that returns a closure works without
	 * ClassCastException.
	 * </p>
	 */
	public void testDerivedAttributeReturningClosure() {
		with("TestSearchExpression-testDerivedClosure.scenario.xml", scenario -> {
			TLObject e1 = scenario.getObject("e1");
			assertNotNull(e1);
			TLObject e2 = scenario.getObject("e2");
			assertNotNull(e2);

			// Get the derived attribute that returns a closure (function with bound 'factor')
			Object multiplier1 = e1.tValueByName("multiplier");
			assertNotNull("Derived attribute returning closure should not be null", multiplier1);
			assertTrue("Derived attribute should return a SearchExpression (closure)",
				multiplier1 instanceof SearchExpression);

			Object multiplier2 = e2.tValueByName("multiplier");
			assertNotNull("Derived attribute returning closure should not be null", multiplier2);
			assertTrue("Derived attribute should return a SearchExpression (closure)",
				multiplier2 instanceof SearchExpression);

			// Apply the closures and verify they work correctly
			// e1 has factor=3, so multiplier1(7) should return 21
			Object result1 = eval("fun -> arg -> $fun.apply($arg)", multiplier1, 7.0);
			assertEquals(21.0, result1);

			// e2 has factor=5, so multiplier2(7) should return 35
			Object result2 = eval("fun -> arg -> $fun.apply($arg)", multiplier2, 7.0);
			assertEquals(35.0, result2);

			// Test accessing the attribute via TL-Script expression
			assertEquals(21.0, eval("e -> $e.get(`TestSearchExpression:E#multiplier`).apply(7)", e1));
			assertEquals(35.0, eval("e -> $e.get(`TestSearchExpression:E#multiplier`).apply(7)", e2));
		});
	}

	/**
	 * Test for ticket #29198: An attribute of type tl.model.search:Expr is set from TL-Script with
	 * the source code of a function.
	 */
	public void testSetExprAttributeFromSource() {
		with("TestSearchExpression-testDerivedClosure.scenario.xml", scenario -> {
			TLObject e1 = scenario.getObject("e1");

			try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				eval("e -> $e.set(`TestSearchExpression:E#formula`, 'a -> $a * 10')", e1);
				tx.commit();
			}

			Object formula = e1.tValueByName("formula");
			assertTrue(formula instanceof AnnotatedSearchExpression);
			assertEquals("a -> $a * 10", ((AnnotatedSearchExpression) formula).getSource());
			assertEquals(70.0, eval("e -> $e.get(`TestSearchExpression:E#formula`).apply(7)", e1));

			// The empty source clears the attribute.
			try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				eval("e -> $e.set(`TestSearchExpression:E#formula`, '')", e1);
				tx.commit();
			}
			assertNull(e1.tValueByName("formula"));

			// Source code that cannot be compiled is rejected.
			try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				try {
					eval("e -> $e.set(`TestSearchExpression:E#formula`, 'a -> $a *')", e1);
					fail("Invalid source code must not be stored.");
				} catch (TopLogicException ex) {
					assertErrorCause(com.top_logic.model.search.persistency.attribute.I18NConstants.ERROR_INVALID_SOURCE__MSG,
						ex);
				}
			}
		});
	}

	/**
	 * Test for ticket #29198: An attribute of type tl.model.search:Expr of a transient object is
	 * set from TL-Script with the source code of a function.
	 */
	public void testSetTransientExprAttributeFromSource() throws ParseException {
		assertEquals(70.0, execute(search(
			"{ e = new(`TestSearchExpression:E`, transient: true); "
				+ "$e.set(`TestSearchExpression:E#formula`, 'a -> $a * 10'); "
				+ "$e.get(`TestSearchExpression:E#formula`).apply(7); }")));
	}

	private static void assertErrorCause(ResKeyTemplate expectedKey, Throwable ex) {
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			if (cause instanceof I18NRuntimeException i18n && expectedKey.equals(i18n.getErrorKey().plain())) {
				return;
			}
		}
		throw new AssertionError("No cause with error key '" + expectedKey + "'.", ex);
	}

	public void testEnumLiteralAccess() throws ParseException {
		SearchExpression search = search("`TestSearchExpression:MyEnum#A`.singleton()");
		Set<?> result = asSet(executeAsSet(search));
		assertEquals(1, result.size());
		assertEquals(TLModelUtil.findPart("TestSearchExpression:MyEnum#A"), result.iterator().next());
	}

	/** Test for {@link DisplayFunctions#label}. */
	public void testLabel() throws ParseException {
		// The test uses floating point numbers as objects, as this is easiest to test.
		assertLabel("1.1", "1.1", "en");
		assertLabel("1,1", "1.1", "de");
	}

	private void assertLabel(String expected, String object, String locale) throws ParseException {
		SearchExpression labelExpression = search("label(" + object + ", \"" + locale + "\")");
		Object label = execute(labelExpression);
		assertEquals(expected, label);
	}

	/** Test that {@link DisplayFunctions#label} of a constant is resolved in the locale of the executing session. */
	public void testLabelOfConstantUsesSessionLocale() throws ParseException {
		QueryExecutor executor = compile(kb(), model(), search("label(#(\"Offen\"@de, \"Pending\"@en))"));

		assertEquals("Offen", executeIn(Locale.GERMAN, executor));
		assertEquals("Pending", executeIn(Locale.ENGLISH, executor));
	}

	/**
	 * Test that {@link TextFunctions#localize} of a constant is resolved in the locale of the executing session.
	 */
	public void testLocalizeOfConstantUsesSessionLocale() throws ParseException {
		QueryExecutor executor = compile(kb(), model(), search("localize(#(\"Offen\"@de, \"Pending\"@en))"));

		assertEquals("Offen", executeIn(Locale.GERMAN, executor));
		assertEquals("Pending", executeIn(Locale.ENGLISH, executor));
	}

	/**
	 * Test that {@link FormatFunctions#fill(Object, Object...)} of a constant pattern formats in the locale of the executing session.
	 */
	public void testFillOfConstantUsesSessionLocale() throws ParseException {
		QueryExecutor executor = compile(kb(), model(), search("fill(\"{0,number,#.#}\", 1.5)"));

		assertEquals("1,5", executeIn(Locale.GERMAN, executor));
		assertEquals("1.5", executeIn(Locale.ENGLISH, executor));
	}

	private Object executeIn(Locale locale, QueryExecutor executor) {
		return TLContextManager.getSubSession()
			.withLocale(locale, () -> executor.executeWith(null, null, Args.none()));
	}

	private void with(String scenarioName, TestFun test) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		long startRev = kb.getHistoryManager().getLastRevision();
		try {
			XMLInstanceImporter scenario = scenario(scenarioName);
			Throwable outer = null;
			try {
				test.accept(scenario);
			} catch (Throwable e1) {
				outer = e1;
				throw e1;
			} finally {
				try {
					// Roll back any implicitly started (and potentially failed) transactions.
					kb.rollback();
				} catch (Throwable e2) {
					if (outer != null) {
						outer.addSuppressed(e2);
					}
				}

				try {
					long stopRev = kb.getHistoryManager().getLastRevision();
					if (stopRev > startRev) {
						Collection<ChangeSet> changes = new ChangeLogBuilder(kb, ModelService.getApplicationModel())
							.setStartRev(kb.getHistoryManager().getRevision(startRev + 1))
							.setStopRev(kb.getHistoryManager().getRevision(stopRev)).build();

						drop(changes);
					}
				} catch (Throwable e2) {
					if (outer != null) {
						outer.addSuppressed(e2);
					} else {
						throw e2;
					}
				}
			}
		} catch (I18NRuntimeException ex) {
			// Ensure that the message can be read (it may require a valid thread context to be
			// rendered). A valid thread context is not available at the time the exception is
			// displayed by JUnit.
			throw new RuntimeException(Resources.getInstance().getString(ex.getErrorKey()), ex);
		} catch (RuntimeException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	private void drop(Collection<ChangeSet> changes) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			ArrayList<ChangeSet> ordered = new ArrayList<>(changes);
			Collections.sort(ordered,
				Comparator.<ChangeSet> comparingLong(cs -> cs.getRevision().getCommitNumber()).reversed());
			for (ChangeSet cs : ordered) {
				cs.revert().apply();
			}
			tx.commit();
		}
	}

	public void testXMLValid() throws ParseException {
		// Valid well-formed XML
		search("{{{<div><span>Hello</span></div>}}}");
		search("{{{<div><p>Test</p><p>Test2</p></div>}}}");
		search("{{{<div><span><b>Nested</b></span></div>}}}");
		search("{{{<br/>}}}");
		search("{{{<img src=\"test.png\"/>}}}");
	}

	public void testXMLMismatchedTags() throws ParseException {
		try {
			search("{{{<div><span>Hello</div></span>}}}");
			fail("Expected error for mismatched tags.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.config.dom.I18NConstants.ERROR_MISMATCHED_TAGS__EXPECTED_ACTUAL,
				Location.detail(ex.getErrorKey()).plain());
		}
	}

	public void testXMLNoMatchingStartTag() throws ParseException {
		try {
			search("{{{<div>Hello</div></span>}}}");
			fail("Expected error for end tag without start tag.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.config.dom.I18NConstants.ERROR_NO_MATCHING_START_TAG__NAME,
				Location.detail(ex.getErrorKey()).plain());
		}
	}

	public void testXMLMultipleUnclosedTags() throws ParseException {
		try {
			search("{{{<div><span><p>Hello}}}");
			fail("Expected error for unclosed tag.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.config.dom.I18NConstants.ERROR_UNCLOSED_TAG__NAME,
				Location.detail(ex.getErrorKey()).plain());
		}
	}

	public void testXMLEmptyTags() throws ParseException {
		// Empty tags should not require closing
		search("{{{<div><br/><hr/>Text</div>}}}");
		search("{{{<div><input type=\"text\"/></div>}}}");
	}

	public void testXMLNestedStructure() throws ParseException {
		// Complex nested structure
		search("{{{<div><ul><li><a href=\"#\">Link</a></li></ul></div>}}}");
		search("{{{<table><tr><td>Cell1</td><td>Cell2</td></tr></table>}}}");
	}

	private Object value(TLObject obj, String name) {
		return obj.tValue(obj.tType().getPart(name));
	}

	public static Test suite() {
		return suite(TestSearchExpression.class,
			SafeHTML.Module.INSTANCE);
	}

}
