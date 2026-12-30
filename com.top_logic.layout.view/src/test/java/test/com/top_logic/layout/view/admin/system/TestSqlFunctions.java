/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.admin.system;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.layout.view.admin.system.I18NConstants;
import com.top_logic.layout.view.admin.system.SqlConsolePage;
import com.top_logic.layout.view.admin.system.SqlFunctions;
import com.top_logic.layout.view.admin.system.SqlHistoryEntry;
import com.top_logic.layout.view.admin.system.SqlResult;
import com.top_logic.layout.view.admin.system.SqlResult.Column;
import com.top_logic.layout.view.admin.system.SqlResult.Row;
import com.top_logic.layout.view.admin.system.SqlStatementKind;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionValues;
import com.top_logic.layout.view.form.ScriptSuggestionSource;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link SqlFunctions} and {@link SqlConsolePage}.
 */
@SuppressWarnings("javadoc")
public class TestSqlFunctions extends BasicTestCase {

	private static final String TABLE = "TEST_SQL_CONSOLE";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SqlFunctions.update("CREATE TABLE " + TABLE + " (ID INTEGER, NAME VARCHAR(20), AMOUNT DECIMAL(10, 2))");
		for (int n = 1; n <= 5; n++) {
			SqlFunctions.update("INSERT INTO " + TABLE + " VALUES (" + n + ", 'name" + n + "', " + n + ".5)");
		}
	}

	@Override
	protected void tearDown() throws Exception {
		SqlFunctions.update("DROP TABLE " + TABLE);
		super.tearDown();
	}

	public void testQuery() {
		SqlResult result = SqlFunctions.query("SELECT ID, NAME, AMOUNT, NAME FROM " + TABLE + " ORDER BY ID", 100);

		assertTrue(SqlFunctions.isQuery(result));
		assertFalse(result.truncated());

		List<Column> columns = SqlFunctions.columns(result);
		assertEquals(4, columns.size());
		assertEquals("ID", SqlConsolePage.columnLabel(InputValues.NONE, columns.get(0)));
		assertEquals("NAME", SqlConsolePage.columnLabel(InputValues.NONE, columns.get(1)));
		// Two columns of the same label still have distinct names.
		assertEquals(SqlConsolePage.columnLabel(InputValues.NONE, columns.get(1)), SqlConsolePage.columnLabel(InputValues.NONE, columns.get(3)));
		assertFalse(SqlFunctions.columnName(columns.get(1)).equals(SqlFunctions.columnName(columns.get(3))));

		assertEquals(TypeSpec.LONG_TYPE, columns.get(0).typeSpec());
		assertEquals(TypeSpec.STRING_TYPE, columns.get(1).typeSpec());
		// A decimal number with fraction digits is read exactly.
		assertEquals(TypeSpec.STRING_TYPE, columns.get(2).typeSpec());

		List<Row> rows = SqlFunctions.rows(result);
		assertEquals(5, rows.size());
		assertEquals(Double.valueOf(1), SqlFunctions.value(rows.get(0), columns.get(0)));
		assertEquals("name1", SqlFunctions.value(rows.get(0), columns.get(1)));
		assertEquals("1.50", SqlFunctions.value(rows.get(0), columns.get(2)));
		assertEquals(Double.valueOf(5), SqlFunctions.value(rows.get(4), columns.get(0)));

		assertNotNull(SqlFunctions.message(result));
	}

	public void testTruncation() {
		SqlResult result = SqlFunctions.query("SELECT * FROM " + TABLE, 3);
		assertEquals(3, SqlFunctions.rows(result).size());
		assertTrue(result.truncated());

		SqlResult exact = SqlFunctions.query("SELECT * FROM " + TABLE, 5);
		assertEquals(5, SqlFunctions.rows(exact).size());
		assertFalse(exact.truncated());
	}

	public void testUpdate() {
		SqlResult result = SqlFunctions.update("UPDATE " + TABLE + " SET NAME = 'changed' WHERE ID <= 2");
		assertFalse(SqlFunctions.isQuery(result));
		assertEquals(SqlStatementKind.UPDATE, result.kind());
		assertEquals(2, result.updateCount());
		assertNotNull(SqlFunctions.message(result));

		assertEquals(2, countChanged());
	}

	public void testSimulateRollsBack() {
		SqlResult result = SqlFunctions.simulate("UPDATE " + TABLE + " SET NAME = 'changed'");
		assertEquals(SqlStatementKind.SIMULATION, result.kind());
		assertEquals(5, result.updateCount());

		assertEquals(0, countChanged());
	}

	public void testSyntaxError() {
		try {
			SqlFunctions.query("SELEC * FROM " + TABLE, 10);
			fail("Syntax error not reported.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SQL_REJECTED__MESSAGE.fill("x").plain(), ex.getErrorKey().plain());
			assertTrue(ex.getMessage(), ex.getMessage().contains("SELEC"));
			assertFalse("A message to the user, no malfunction.", ErrorReporting.isInternalError(ex));
		}

		// The connection of the failed statement does not disturb the next one.
		assertEquals(5, SqlFunctions.rows(SqlFunctions.query("SELECT * FROM " + TABLE, 10)).size());
	}

	public void testConstraintViolation() {
		try {
			SqlFunctions.update("INSERT INTO " + TABLE + " VALUES (6, 'a name much longer than twenty characters', 1)");
			fail("Constraint violation not reported.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SQL_REJECTED__MESSAGE.fill("x").plain(), ex.getErrorKey().plain());
			assertFalse("A message to the user, no malfunction.", ErrorReporting.isInternalError(ex));
		}
		assertEquals(5, SqlFunctions.rows(SqlFunctions.query("SELECT * FROM " + TABLE, 10)).size());
	}

	public void testNoStatement() {
		try {
			SqlFunctions.query("  ", 10);
			fail("Empty statement accepted.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SQL_NO_STATEMENT, ex.getErrorKey());
		}
	}

	public void testHistory() {
		List<SqlHistoryEntry> history = remember(null, "SELECT 1", SqlStatementKind.QUERY);
		history = remember(history, " UPDATE X SET A = 1 ", SqlStatementKind.SIMULATION);
		history = remember(history, "", SqlStatementKind.QUERY);

		assertEquals(2, history.size());
		assertEquals("UPDATE X SET A = 1", SqlConsolePage.historyStatement(InputValues.NONE, history.get(0)));
		assertEquals(SqlStatementKind.SIMULATION, SqlConsolePage.historyKind(InputValues.NONE, history.get(0)));
		assertEquals(Double.valueOf(2), SqlConsolePage.historyNumber(InputValues.NONE, history.get(0)));
		assertEquals("SELECT 1", SqlConsolePage.historyStatement(InputValues.NONE, history.get(1)));

		for (int n = 0; n < SqlConsolePage.MAX_HISTORY; n++) {
			history = remember(history, "SELECT " + n, SqlStatementKind.QUERY);
		}
		assertEquals(SqlConsolePage.MAX_HISTORY, history.size());
		assertEquals("SELECT " + (SqlConsolePage.MAX_HISTORY - 1), SqlConsolePage.historyStatement(InputValues.NONE, history.get(0)));
	}

	public void testHistoryWithoutRepetition() {
		List<SqlHistoryEntry> history = remember(null, "SELECT 1", SqlStatementKind.QUERY);
		history = remember(history, "SELECT 2", SqlStatementKind.QUERY);
		history = remember(history, " SELECT 1", SqlStatementKind.SIMULATION);

		assertEquals(2, history.size());
		assertEquals("SELECT 1", SqlConsolePage.historyStatement(InputValues.NONE, history.get(0)));
		assertEquals(SqlStatementKind.SIMULATION, SqlConsolePage.historyKind(InputValues.NONE, history.get(0)));
		assertEquals(Double.valueOf(3), SqlConsolePage.historyNumber(InputValues.NONE, history.get(0)));
		assertEquals("SELECT 2", SqlConsolePage.historyStatement(InputValues.NONE, history.get(1)));
	}

	public void testActivatedStatement() {
		SqlHistoryEntry entry = remember(null, "SELECT 1", SqlStatementKind.QUERY).get(0);
		assertEquals("SELECT 1", SqlConsolePage.activatedStatement(row(entry)));
		assertNull(SqlConsolePage.activatedStatement(row(null)));
	}

	private static ActionValues row(SqlHistoryEntry entry) {
		return ActionValues.of(null, ActionArguments.of(SqlConsolePage.ROW, entry), List.of());
	}

	private static List<SqlHistoryEntry> remember(List<SqlHistoryEntry> history, String statement,
			SqlStatementKind kind) {
		ActionValues values = ActionValues.of(null,
			ActionArguments.of(SqlConsolePage.HISTORY, history).with(SqlConsolePage.STATEMENT, statement), List.of());
		return switch (kind) {
			case QUERY -> SqlConsolePage.rememberQuery(values);
			case UPDATE -> SqlConsolePage.rememberUpdate(values);
			case SIMULATION -> SqlConsolePage.rememberSimulation(values);
		};
	}

	public void testText() {
		assertEquals("1793297509597", SqlConsolePage.text(InputValues.NONE, Double.valueOf(1793297509597L)));
		assertEquals("-3", SqlConsolePage.text(InputValues.NONE, Double.valueOf(-3)));
		assertFalse(SqlConsolePage.text(InputValues.NONE, Double.valueOf(1.5)).equals("1"));
		assertEquals("name1", SqlConsolePage.text(InputValues.NONE, "name1"));
		assertNull(SqlConsolePage.text(InputValues.NONE, null));
	}

	public void testTables() {
		assertTrue(SqlFunctions.tables().contains(TABLE));
	}

	/** The tables are ordered in the language of the user. */
	public void testTableOrder() {
		String prefix = "TEST_ORDER_";
		List<String> names = List.of(prefix + "apfel", prefix + "Arzt", prefix + "Ärzte", prefix + "Zoo");
		names.forEach(name -> SqlFunctions.update("CREATE TABLE \"" + name + "\" (ID INTEGER)"));
		try {
			assertEquals(names, SqlFunctions.tables().stream().filter(name -> name.startsWith(prefix)).toList());
		} finally {
			names.forEach(name -> SqlFunctions.update("DROP TABLE \"" + name + "\""));
		}
	}

	public void testTableSuggestions() {
		String text = "SELECT * FROM test_sql_c";
		List<Map<String, Object>> suggestions = SqlConsolePage.tableSuggestions(null, text, text.length());
		Map<String, Object> suggestion = suggestions.stream()
			.filter(entry -> TABLE.equals(entry.get(ScriptSuggestionSource.LABEL)))
			.findFirst().orElseThrow();
		assertTrue(((String) suggestion.get(ScriptSuggestionSource.TEXT)).contains(TABLE));
		assertEquals(Integer.valueOf("SELECT * FROM ".length()), suggestion.get(ScriptSuggestionSource.FROM));
		assertEquals(Integer.valueOf(text.length()), suggestion.get(ScriptSuggestionSource.TO));
		for (Map<String, Object> entry : suggestions) {
			assertTrue(((String) entry.get(ScriptSuggestionSource.LABEL)).toUpperCase().startsWith("TEST_SQL_C"));
		}

		String quoted = "SELECT * FROM A JOIN \"TEST_SQL";
		Map<String, Object> afterQuote = SqlConsolePage.tableSuggestions(null, quoted, quoted.length()).get(0);
		assertEquals(Integer.valueOf(quoted.indexOf('"')), afterQuote.get(ScriptSuggestionSource.FROM));

		// No table name is expected at the caret.
		assertEquals(List.of(), SqlConsolePage.tableSuggestions(null, "SELECT * FROM X WHERE ", 22));
		assertEquals(List.of(), SqlConsolePage.tableSuggestions(null, "SELECT TEST_SQL", 15));
	}

	private static int countChanged() {
		SqlResult changed = SqlFunctions.query("SELECT ID FROM " + TABLE + " WHERE NAME = 'changed'", 10);
		return SqlFunctions.rows(changed).size();
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestSqlFunctions.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE, ModelService.Module.INSTANCE));
	}
}
