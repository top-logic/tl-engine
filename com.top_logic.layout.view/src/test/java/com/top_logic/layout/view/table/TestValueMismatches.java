/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.table.CellContentReactAdapter;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.element.ResourceDisplayByExpression;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.Group;
import com.top_logic.table.GroupKey;
import com.top_logic.table.filter.RegexpOptionsFilter;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.util.TLContextManager;

/**
 * Tests a column whose script computes values that do not fit the declared type: the log names the
 * declaration once, a {@code <display>} of the column is given the value, and everything else
 * treats the cell as empty.
 */
public class TestValueMismatches extends AbstractModelAccessTest {

	private static final String TABLE = "table";

	private static final String RESOURCE = "mismatch.view.xml";

	private static final String NUMBER = "tl.core:Double";

	private static final String DATE = "tl.core:Date";

	private static final String TEXT = "tl.core:String";

	/** A value that must not appear in the log. */
	private static final String CONFIDENTIAL = "confidential-17";

	private static final String OTHER_VALUE = "confidential-18";

	/** A display writing a text around the value. */
	private static final String MARKING = "<display class='" + ResourceDisplayByExpression.class.getName()
		+ "' label=\"'[' + $value + ']'\"/>";

	private static final String FAILING = "<display class='" + FailingDisplay.class.getName() + "'/>";

	private static final String REGEXP_FILTER =
		"<filter class='" + RegexpOptionsFilter.class.getName() + "'><pattern regexp='x'/></filter>";

	private static final String SCRIPTED_FILTER =
		"<filter class='" + ScriptedFilter.class.getName() + "' model='" + MODULE + ":" + PROJECT + "' match='true'/>";

	private ViewContext _context;

	private CollectingLogListener _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_log = new CollectingLogListener(Set.of(Level.WARN, Level.ERROR, Level.FATAL), true);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		_log = null;
		_context = null;
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/** Each kind of typed column shows empty cells and logs a single warning for several rows. */
	public void testOneWarningPerKindOfColumn() throws Exception {
		assertEmptyAndReported(NUMBER, CONFIDENTIAL, OTHER_VALUE);
		assertEmptyAndReported("tl.core:Integer", CONFIDENTIAL, OTHER_VALUE);
		assertEmptyAndReported(DATE, CONFIDENTIAL, OTHER_VALUE);
		assertEmptyAndReported("tl.core:Boolean", CONFIDENTIAL, OTHER_VALUE);
		assertEmptyAndReported("tl.core:Tristate", CONFIDENTIAL, OTHER_VALUE);
		assertEmptyAndReported(TEXT, Double.valueOf(17), Double.valueOf(18));
	}

	private void assertEmptyAndReported(String type, Object... rows) throws ConfigurationException {
		Column<Object, ?> column = resolve(computed(type, "$row", "")).get(0).buildColumn();
		for (Object row : rows) {
			assertNull(type, column.value(row));
			assertFalse(type, shown(column, row).contains(row.toString()));
		}
		String warning = theWarning();
		assertHas(warning, "'c'");
		assertHas(warning, RESOURCE);
		assertHas(warning, "line 3");
		assertHas(warning, "'" + type + "'");
		assertHas(warning, "'" + rows[0].getClass().getName() + "'");
		assertFalse(warning, warning.contains(rows[0].toString()));
	}

	/** No value and a value of the type are nothing to report. */
	public void testFittingValuesAreNotReported() throws Exception {
		Column<Object, ?> column = resolve(computed(NUMBER, "$row", "")).get(0).buildColumn();
		assertNull(column.value(null));
		assertNull("An empty list is no value.", column.value(List.of()));
		assertEquals(Double.valueOf(3), column.value(Double.valueOf(3)));
		column = resolve(computed(null, "$row", "")).get(0).buildColumn();
		assertEquals(CONFIDENTIAL, column.value(CONFIDENTIAL));
		assertNoWarning();
	}

	/** The columns of all users opening the view share the warning; another declaration has its own. */
	public void testOncePerDeclaration() throws Exception {
		ColumnDeclaration declaration = declaration(computed(NUMBER, "$row", ""));
		for (int n = 0; n < 3; n++) {
			resolve(declaration).get(0).buildColumn().value(CONFIDENTIAL);
		}
		theWarning();

		resolve(computed(NUMBER, "$row", "")).get(0).buildColumn().value(CONFIDENTIAL);
		theWarning();
	}

	/** Several threads displaying the same declaration log a single warning. */
	public void testOnceForSeveralThreads() throws Exception {
		ValueMismatches mismatches = ValueMismatches.undeclared();
		ColumnType type = ColumnType.of(TLModelUtil.findType(NUMBER), false);
		int threads = 16;
		CountDownLatch start = new CountDownLatch(1);
		List<Thread> running = new ArrayList<>();
		for (int n = 0; n < threads; n++) {
			Thread thread = new Thread(() -> {
				try {
					start.await();
				} catch (InterruptedException ex) {
					return;
				}
				TLContextManager.inPersonContext(_root,
					() -> mismatches.report("c", type, CONFIDENTIAL));
			});
			thread.start();
			running.add(thread);
		}
		start.countDown();
		for (Thread thread : running) {
			thread.join();
		}
		theWarning();
	}

	/** The warning about dynamic columns names the first column concerned. */
	public void testDynamicColumns() throws Exception {
		List<ColumnSetup> setups = resolve("<dynamic-columns name='d' type='" + NUMBER
			+ "' columns=\"['a', 'b', 'c']\" value=\"$column == 'a' ? 1.0 : $row\"/>");
		List<String> names = new ArrayList<>();
		for (ColumnSetup setup : setups) {
			names.add(setup.name());
			setup.buildColumn().value(CONFIDENTIAL);
		}
		String warning = theWarning();
		assertHas(warning, "'" + names.get(1) + "'");
		assertHas(warning, RESOURCE);
	}

	/** An embedded column is reported at its own declaration, by the name it has in the table. */
	public void testEmbeddedColumns() throws Exception {
		Column<Object, ?> column = resolve(embedded(computed(NUMBER, "'" + CONFIDENTIAL + "'", MARKING), false))
			.get(0).buildColumn();
		assertNull(column.value(_project));
		assertHas(shown(column, _project), "[" + CONFIDENTIAL + "]");
		assertHas(theWarning(), "'e.c'");
	}

	/** A cell with several values shows each of them, whatever its class is. */
	public void testSeveralValues() throws Exception {
		Column<Object, ?> column = resolve(computed(NUMBER, "[1.0, $row]", "", "multiple='true'")).get(0).buildColumn();
		assertHas(shown(column, CONFIDENTIAL), "1, " + CONFIDENTIAL);

		column = resolve(embedded(computed(DATE, "'" + CONFIDENTIAL + "'", ""), true)).get(0).buildColumn();
		assertHas(shown(column, _project), CONFIDENTIAL);
		assertNoWarning();
	}

	/** A column with a filter of its own displays its values by their type as well. */
	public void testDeclaredFilter() throws Exception {
		for (String filter : List.of(REGEXP_FILTER, SCRIPTED_FILTER)) {
			ColumnSetup setup = resolve(computed(DATE, "$row", filter)).get(0);
			assertFalse(shown(setup.buildColumn(), CONFIDENTIAL).contains(CONFIDENTIAL));
			theWarning();

			setup = resolve(computed(DATE, "$row", filter + MARKING)).get(0);
			assertHas(shown(setup.buildColumn(), CONFIDENTIAL), "[" + CONFIDENTIAL + "]");
			assertNoWarning();
		}
	}

	/** The aggregate of a group is displayed by the type of the column. */
	public void testAggregate() throws Exception {
		String aggregate = "<aggregate>'" + CONFIDENTIAL + "'</aggregate>";
		assertFalse(shown(aggregated(computed(NUMBER, "null", aggregate))).contains(CONFIDENTIAL));
		theWarning();

		assertHas(shown(aggregated(computed(NUMBER, "null", aggregate + MARKING))), "[" + CONFIDENTIAL + "]");
		assertHas(shown(aggregated(computed(TEXT, "null", "<aggregate>17</aggregate>"))), "17");
		assertNoWarning();

		assertEquals("", shown(aggregated(computed(NUMBER, "null", aggregate + FAILING))));
		theWarning();
	}

	private CellContent aggregated(String declaration) throws ConfigurationException {
		return resolve(declaration).get(0).buildColumn().aggregate().get().over(new Group<>() {
			@Override
			public GroupKey key() {
				return null;
			}

			@Override
			public int size() {
				return 1;
			}

			@Override
			public List<Object> members() {
				return Collections.singletonList(CONFIDENTIAL);
			}
		});
	}

	/** The input of an edited cell does not show the value either. */
	public void testEditedCell() throws Exception {
		ColumnSetup setup = resolve(computed(NUMBER, "$row", "<update>null</update>")).get(0);
		ReactControl control =
			setup.createEditControl(_context, CONFIDENTIAL, setup.editing().createModel(CONFIDENTIAL, null, null));
		assertFalse(control.stateAsJSON(), control.stateAsJSON().contains(CONFIDENTIAL));
		theWarning();
	}

	/**
	 * The display of the column is given the value computed for the cell, while the value of the
	 * column stays empty for sorting, filtering, searching, grouping and exporting, and for the
	 * tooltip and the class of the cell.
	 */
	public void testDisplayIsGivenTheValue() throws Exception {
		for (String type : List.of(NUMBER, DATE, "tl.core:Boolean", TEXT)) {
			Object row = type.equals(TEXT) ? (Object) Integer.valueOf(17) : CONFIDENTIAL;
			assertDisplayed(resolve(computed(type, "$row", MARKING
				+ "<tooltip>$value == null ? 'none' : 'some'</tooltip><cell-class>$value == null ? 'none' : 'some'</cell-class>"))
					.get(0).buildColumn(),
				row);
			theWarning();
		}
	}

	private <V> void assertDisplayed(Column<Object, V> column, Object row) {
		assertHas(shown(column, row), "[" + row + "]");
		assertEquals("none", column.renderCell(row).tooltip());
		assertEquals("none", column.cssClass(row));

		V value = column.value(row);
		assertNull("The value rows are grouped by.", value);
		assertTrue(column.sort().get().isTrailing(value));
		assertEquals("", column.searchText(row));
		assertNull(column.exportValue(row));
		column.filter(ColumnFilter.KIND_TEXT)
			.ifPresent(filter -> assertFalse(filter.predicate(TextFilterState.contains("1")).test(value)));
		assertFalse(shown(column.renderer().render(value)).contains(row.toString()));
	}

	/** A cell is computed again for its display only if its typed value is empty. */
	public void testNumberOfEvaluations() {
		AtomicInteger evaluations = new AtomicInteger();
		ReactControlProvider display = (context, value) -> new ReactTextControl(context, "[" + value + "]");
		Column<Object, ?> column = numberColumn(row -> {
			evaluations.incrementAndGet();
			return row;
		}, display).buildColumn();

		assertHas(shown(column, Double.valueOf(3)), "[3.0]");
		assertEquals(1, evaluations.getAndSet(0));
		assertHas(shown(column, CONFIDENTIAL), "[" + CONFIDENTIAL + "]");
		assertEquals(2, evaluations.get());
	}

	/**
	 * A display failing for a value that does not fit leaves the cell empty. The warning tells where
	 * it failed, but quotes neither the value nor the messages of the exception and its cause.
	 */
	public void testFailingDisplay() throws Exception {
		ColumnDeclaration declaration = declaration(computed(NUMBER, "$row", FAILING));
		Column<Object, ?> column = resolve(declaration).get(0).buildColumn();
		assertEquals("", shown(column, CONFIDENTIAL));
		assertEquals("", shown(resolve(declaration).get(0).buildColumn(), OTHER_VALUE));

		List<LogEntry> entries = _log.getAndClearLogEntries();
		assertEquals("The mismatch and the failure, once each.", 2, entries.size());
		for (LogEntry entry : entries) {
			assertFalse(fullText(entry), fullText(entry).contains("confidential"));
		}
		String failure = fullText(entries.get(1));
		assertHas(failure, RESOURCE);
		assertHas(failure, IllegalArgumentException.class.getName());
		assertHas(failure, NumberFormatException.class.getName());
		assertHas(failure, FailingDisplay.class.getName() + ".createControl");
	}

	/** A display failing for a value of the type is an error of the view, as in every column. */
	public void testFailureForAFittingValueIsThrown() throws Exception {
		Column<Object, ?> column = resolve(computed(NUMBER, "$row", FAILING)).get(0).buildColumn();
		CellContent content = column.renderCell(Double.valueOf(3));
		try {
			CellContentReactAdapter.toControl(_context, content);
		} catch (IllegalArgumentException ex) {
			assertNoWarning();
			return;
		}
		fail("The failure is hidden.");
	}

	/** A value the script must not read for the user is no mismatch and is not given to the display. */
	public void testUnreadableValue() throws Exception {
		becomeUser(_responsible);
		String value = "$row.get(`" + qualified(PROJECT) + "#" + CLASSIFIED + "`)";
		Column<Object, ?> column = resolve(computed(NUMBER, value, FAILING)).get(0).buildColumn();
		assertTrue(ColumnProviderService.isUnreadable(column.value(_project)));
		assertHas(shown(column, _project), "*****");
		assertNoWarning();
	}

	/** An object the user may not discover is no mismatch and is not given to the display. */
	public void testMaskedValue() throws Exception {
		becomeUser(_responsible);
		ColumnDeclaration plain = declaration(computed(NUMBER, "$row", ""));
		assertNull(resolve(plain).get(0).buildColumn().value(_hiddenCategory));
		assertNoWarning();

		for (String value : List.of("$row", "[$row]")) {
			Column<Object, ?> column = resolve(computed(NUMBER, value, FAILING)).get(0).buildColumn();
			column.value(_hiddenCategory);
			CellContentReactAdapter.toControl(_context, column.renderCell(_hiddenCategory));
			assertNoWarning();
		}

		resolve(plain).get(0).buildColumn().value(_category);
		assertFalse(theWarning().contains("*****"));
	}

	/**
	 * The same for an object a value function hands out without checking the rights of the user, alone
	 * or among others: a script does not get so far, since it does not see the object.
	 */
	public void testMaskedValueOfFunction() {
		becomeUser(_responsible);
		for (Object value : List.of(_hiddenCategory, List.of(_hiddenCategory))) {
			Column<Object, ?> column = numberColumn(row -> value, new FailingDisplay()).buildColumn();
			assertNull(column.value(_project));
			assertHas(shown(column, _project), "*****");
			assertNoWarning();
		}

		assertNull(numberColumn(row -> _category, null).buildColumn().value(_project));
		theWarning();
	}

	private ColumnSetup numberColumn(Function<Object, Object> value, ReactControlProvider display) {
		return new ColumnSetup("c", ResKey.text("c"), ColumnType.of(TLModelUtil.findType(NUMBER), false), value,
			_context, ColumnBinding.TYPE_DERIVED, 0, null, null, null, false, ColumnExport.DEFAULT, null, null, display);
	}

	/** A column no configuration declares is reported by its attribute, once for all tables. */
	public void testDerivedColumn() {
		ColumnType type = ColumnType.of(part(PROJECT, NAME));
		for (int n = 0; n < 2; n++) {
			Column<Object, ?> column = ColumnProviderService.getInstance().createColumn(NAME, ResKey.text(NAME), type,
				row -> new Date(0));
			assertNull(column.value(_project));
		}
		assertHas(theWarning(), "'" + qualified(PROJECT) + "#" + NAME + "'");
	}

	/** {@link ReactControlProvider} that fails with messages quoting the value. */
	public static class FailingDisplay implements ReactControlProvider {
		@Override
		public ReactControl createControl(ReactContext context, Object model) {
			throw new IllegalArgumentException("Cannot show " + model, new NumberFormatException("Input: " + model));
		}
	}

	private static String computed(String type, String value, String content, String... attributes) {
		return "<computed-column name='c' " + (type == null ? "" : "type='" + type + "' ")
			+ String.join(" ", Arrays.asList(attributes)) + "><value>" + value + "</value>" + content
			+ "</computed-column>";
	}

	private static String embedded(String columns, boolean multiple) {
		return "<embedded-columns name='e' type='" + qualified(PROJECT) + "' multiple='" + multiple + "' object='"
			+ (multiple ? "[$row, $row]" : "$row") + "'><label><en>Embedded</en></label><columns>" + columns
			+ "</columns></embedded-columns>";
	}

	private List<ColumnSetup> resolve(String declaration) throws ConfigurationException {
		return resolve(declaration(declaration));
	}

	private List<ColumnSetup> resolve(ColumnDeclaration declaration) {
		return declaration.resolve(new ColumnResolution(type(PROJECT), _context));
	}

	private static ColumnDeclaration declaration(String declaration) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestValueMismatches.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(TABLE, TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(
			"<table rows='[]'>\n<columns>\n" + declaration + "</columns></table>", RESOURCE));
		TableElement.Config table = (TableElement.Config) reader.read();
		context.checkErrors();
		ColumnDeclaration result = context.getInstance(table.getColumns().getColumns().get(0));
		context.checkErrors();
		return result;
	}

	/** What the client is sent for the cell of the given row. */
	private String shown(Column<Object, ?> column, Object row) {
		return shown(column.renderCell(row));
	}

	private String shown(CellContent content) {
		ReactControl control = CellContentReactAdapter.toControl(_context, content);
		if (control instanceof ReactTextControl && !(content instanceof CellContent.Raw)) {
			return ((CellContent.Text) content).text();
		}
		return control instanceof ReactTextControl text && text.stateAsJSON().contains("\"text\":\"\"") ? ""
			: control.stateAsJSON();
	}

	private String theWarning() {
		List<LogEntry> entries = _log.getAndClearLogEntries();
		assertEquals(entries.stream().map(LogEntry::getMessage).toList().toString(), 1, entries.size());
		return entries.get(0).getMessage();
	}

	private void assertNoWarning() {
		assertEquals(List.of(), _log.getAndClearLogEntries().stream().map(LogEntry::getMessage).toList());
	}

	private static void assertHas(String text, String part) {
		assertTrue("'" + part + "' expected in: " + text, text.contains(part));
	}

	/** The message of the entry and its exception as the log writes it. */
	private static String fullText(LogEntry entry) {
		StringWriter result = new StringWriter();
		result.append(entry.getMessage()).append('\n');
		if (entry.getException().hasValue()) {
			entry.getException().get().printStackTrace(new PrintWriter(result, true));
		}
		return result.toString();
	}

	/** The test suite, starting the services the columns are built with. */
	public static Test suite() {
		return suiteWith(TestValueMismatches.class, TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
