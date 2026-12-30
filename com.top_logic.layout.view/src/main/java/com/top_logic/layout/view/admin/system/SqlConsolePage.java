/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.basic.sql.DBHelper;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.view.admin.system.SqlResult.Column;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.command.ActionValues;
import com.top_logic.layout.view.form.ScriptSuggestionSource;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.SearchExpression;

/**
 * The functions of the page <code>admin/system/sql-console.view.xml</code>: the suggestions of its
 * statement input, the history of its statements and the display of a query result.
 *
 * <p>
 * The statements themselves are run by the {@link SqlFunctions}.
 * </p>
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: every view referencing them demands the
 *           operation <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class SqlConsolePage {

	/** Name of the input holding the statement entered. */
	public static final String STATEMENT = "statement";

	/** Name of the input holding the history, a list of {@link SqlHistoryEntry}. */
	public static final String HISTORY = "history";

	/** Name of the argument holding the activated row of the history. */
	public static final String ROW = "row";

	/**
	 * Number of statements {@link #remember(List, String, SqlStatementKind)} keeps in a history.
	 */
	public static final int MAX_HISTORY = 256;

	/**
	 * The greatest whole number a {@link Double} represents exactly, and with it every smaller one.
	 */
	private static final double MAX_EXACT_WHOLE_NUMBER = 1L << 53;

	/**
	 * The end of a statement where a table name is expected: a word introducing a table, followed
	 * by what is typed of the name (group 1), which is an optional opening quote and the start of
	 * the name itself (group 2).
	 */
	private static final Pattern TABLE_NAME_POSITION =
		Pattern.compile("\\b(?:FROM|JOIN)\\s+([\"`\\[]?([\\w$]*))$", Pattern.CASE_INSENSITIVE);

	/**
	 * Suggestions for a table name completing an SQL statement being typed.
	 *
	 * <p>
	 * A table name is suggested where one is expected: after the word <code>FROM</code> or
	 * <code>JOIN</code>, ignoring case. The suggestions are the {@link SqlFunctions#tables()
	 * tables} whose name starts with what is typed of it, ignoring case and an opening quote. A
	 * suggestion replaces what is typed of the name by the name quoted for the database.
	 * </p>
	 *
	 * @param self
	 *        The edited object, which is not used: the statement is a value of the page.
	 * @param text
	 *        The statement typed so far.
	 * @param caret
	 *        The position of the caret in the statement.
	 * @return The suggestions as expected by the suggestions of a text input, empty where no
	 *         table name is expected.
	 */
	public static List<Map<String, Object>> tableSuggestions(TLObject self, String text, int caret) {
		if (text == null || caret < 0 || caret > text.length()) {
			return List.of();
		}
		Matcher matcher = TABLE_NAME_POSITION.matcher(text.substring(0, caret));
		if (!matcher.find()) {
			return List.of();
		}
		String prefix = matcher.group(2);
		DBHelper sqlDialect;
		try {
			sqlDialect = SqlFunctions.pool().getSQLDialect();
		} catch (SQLException ex) {
			throw SqlFunctions.failed(ex);
		}
		List<Map<String, Object>> result = new ArrayList<>();
		for (String table : SqlFunctions.tables()) {
			if (table.regionMatches(true, 0, prefix, 0, prefix.length())) {
				Map<String, Object> suggestion = new HashMap<>();
				suggestion.put(ScriptSuggestionSource.LABEL, table);
				suggestion.put(ScriptSuggestionSource.TEXT, sqlDialect.tableRef(table));
				suggestion.put(ScriptSuggestionSource.FROM, Integer.valueOf(matcher.start(1)));
				suggestion.put(ScriptSuggestionSource.TO, Integer.valueOf(caret));
				result.add(suggestion);
			}
		}
		return result;
	}

	/**
	 * The name the database gives a column of the query result.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param column
	 *        A {@link Column} of a query result.
	 * @return The label of the column in the query.
	 */
	public static String columnLabel(InputValues inputs, Object column) {
		return ((Column) column).label();
	}

	/**
	 * The text a cell of the query result shows for its value.
	 *
	 * <p>
	 * A whole number is written with its digits alone, since the columns of a query hold keys,
	 * revisions and time stamps in milliseconds as often as amounts, and a grouped key is hard to
	 * compare and to copy into the next statement. Every other value is written as its type writes
	 * it.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param value
	 *        The value of a cell, see {@link SqlFunctions#value(SqlResult.Row, Column)}.
	 * @return The text, <code>null</code> for an SQL <code>NULL</code>.
	 */
	public static String text(InputValues inputs, Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof Double number && isWhole(number.doubleValue())) {
			return Long.toString(number.longValue());
		}
		return MetaLabelProvider.INSTANCE.getLabel(value);
	}

	/**
	 * Whether the given number is a whole number a {@link Double} represents exactly.
	 */
	private static boolean isWhole(double number) {
		return number == Math.rint(number) && Math.abs(number) <= MAX_EXACT_WHOLE_NUMBER;
	}

	/**
	 * The history with the entered statement in front, which is run as query.
	 *
	 * @param values
	 *        The inputs of the command, of which {@link #HISTORY} and {@link #STATEMENT} are read.
	 * @return The new history, see {@link #remember(List, String, SqlStatementKind)}.
	 */
	public static List<SqlHistoryEntry> rememberQuery(ActionValues values) {
		return remember(values, SqlStatementKind.QUERY);
	}

	/**
	 * The history with the entered statement in front, which is run as update.
	 *
	 * @param values
	 *        The inputs of the command, of which {@link #HISTORY} and {@link #STATEMENT} are read.
	 * @return The new history, see {@link #remember(List, String, SqlStatementKind)}.
	 */
	public static List<SqlHistoryEntry> rememberUpdate(ActionValues values) {
		return remember(values, SqlStatementKind.UPDATE);
	}

	/**
	 * The history with the entered statement in front, which is run as update and rolled back.
	 *
	 * @param values
	 *        The inputs of the command, of which {@link #HISTORY} and {@link #STATEMENT} are read.
	 * @return The new history, see {@link #remember(List, String, SqlStatementKind)}.
	 */
	public static List<SqlHistoryEntry> rememberSimulation(ActionValues values) {
		return remember(values, SqlStatementKind.SIMULATION);
	}

	private static List<SqlHistoryEntry> remember(ActionValues values, SqlStatementKind kind) {
		return remember((List<?>) values.get(HISTORY), (String) values.get(STATEMENT), kind);
	}

	/**
	 * Adds a statement to a history of statements.
	 *
	 * @param history
	 *        The statements run so far, the newest first, <code>null</code> for none.
	 * @param statement
	 *        The statement to add.
	 * @param kind
	 *        How the statement is run.
	 * @return The history with the statement in front, holding at most the {@link #MAX_HISTORY}
	 *         newest statements. A statement run before is taken out of its old place, so that
	 *         the history holds each statement once. The given history unchanged, if no statement
	 *         is given.
	 */
	static List<SqlHistoryEntry> remember(List<?> history, String statement, SqlStatementKind kind) {
		List<SqlHistoryEntry> entries = new ArrayList<>();
		if (history != null) {
			for (Object entry : history) {
				entries.add((SqlHistoryEntry) entry);
			}
		}
		if (statement == null || statement.isBlank()) {
			return entries;
		}
		int number = entries.isEmpty() ? 1 : entries.get(0).number() + 1;
		String sql = statement.strip();
		entries.removeIf(entry -> entry.statement().equals(sql));
		entries.add(0, new SqlHistoryEntry(number, kind, sql));
		while (entries.size() > MAX_HISTORY) {
			entries.remove(entries.size() - 1);
		}
		return entries;
	}

	/**
	 * The running number of a statement in the history.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link SqlHistoryEntry}.
	 * @return The number.
	 */
	public static Double historyNumber(InputValues inputs, Object row) {
		return SearchExpression.toNumber(((SqlHistoryEntry) row).number());
	}

	/**
	 * How a statement of the history was run.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link SqlHistoryEntry}.
	 * @return The kind.
	 */
	public static SqlStatementKind historyKind(InputValues inputs, Object row) {
		return ((SqlHistoryEntry) row).kind();
	}

	/**
	 * The text of a statement of the history.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A {@link SqlHistoryEntry}.
	 * @return The statement.
	 */
	public static String historyStatement(InputValues inputs, Object row) {
		return ((SqlHistoryEntry) row).statement();
	}

	/**
	 * The text of the activated statement of the history.
	 *
	 * @param values
	 *        The arguments of the activation, of which {@link #ROW} is read.
	 * @return The statement, <code>null</code> without a row.
	 */
	public static String activatedStatement(ActionValues values) {
		SqlHistoryEntry entry = (SqlHistoryEntry) values.get(ROW);
		return entry == null ? null : entry.statement();
	}

}
