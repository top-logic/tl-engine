/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.StringServices;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLType;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.compile.eval.CompiledValue;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.expr.visit.DefaultDescendingVisitor;
import com.top_logic.model.util.TLModelUtil;

/**
 * Compares the compiled form of a collection of scripts with a recorded one.
 *
 * <p>
 * The scripts and their compiled forms are in the resource with the name of this class. A script is a
 * line without prefix, the lines following it describe its compiled form:
 * </p>
 *
 * <dl>
 * <dt>{@value #TREE}</dt>
 * <dd>The text of the compiled {@link SearchExpression}.</dd>
 * <dt>{@value #DYNAMIC}</dt>
 * <dd>A condition of a database query that depends on variables of the script, built for the values in
 * {@link #VALUES}.</dd>
 * <dt>{@value #SECURED}</dt>
 * <dd>How many of the nodes checking access rights {@link WithSecurityCheck#usesSecurity() do so}.</dd>
 * </dl>
 *
 * <p>
 * A line starting with {@value #COMMENT} is a comment. It names the simplification rule or the
 * construct the following script is an example for.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestCompiledScripts extends AbstractSearchExpressionTest {

	/** Name of the system property with the name of a file the current compiled forms are written to. */
	public static final String RECORD_PROPERTY = "tl_test_recordCompiledScripts";

	private static final String COMMENT = "#";

	private static final String RESULT = "  ";

	private static final String TREE = RESULT + "=> ";

	private static final String DYNAMIC = RESULT + "dynamic: ";

	private static final String SECURED = RESULT + "secured: ";

	/**
	 * Values of the variables of a script by their names, for building the database conditions that
	 * depend on them. A variable with another name has no value.
	 */
	private static final Map<String, Object> VALUES = Map.of(
		"text", "foo",
		"number", Double.valueOf(150),
		"limit", Integer.valueOf(150));

	/** A list of identifiers in the text of a database query. */
	private static final Pattern IDENTIFIERS = Pattern.compile("\\{(ID\\(\\d+\\)(?:, ID\\(\\d+\\))*)\\}");

	/** The identity of an object without a text of its own. */
	private static final Pattern IDENTITY = Pattern.compile("(?<=[\\w$])@[0-9a-f]+");

	public void testCompiledScripts() throws Exception {
		List<String> recorded = read();
		List<String> current = new ArrayList<>();
		for (String line : recorded) {
			if (line.startsWith(RESULT)) {
				continue;
			}
			current.add(line);
			if (!line.isBlank() && !line.startsWith(COMMENT)) {
				current.addAll(describe(line));
			}
		}
		record(current);
		assertEquals(String.join("\n", recorded), String.join("\n", current));
	}

	private static List<String> describe(String script) throws Exception {
		SearchExpression compiled = QueryExecutor.compileExpr(kb(), model(), search(script));
		Description description = new Description();
		compiled.visit(description, null);

		List<String> result = new ArrayList<>();
		result.add(TREE + text(compiled));
		for (String condition : description._conditions) {
			result.add(DYNAMIC + text(condition));
		}
		result.add(SECURED + description._secured + " of " + description._checking);
		return result;
	}

	/**
	 * The text of the given object without what differs from one execution to the next: types are named
	 * instead of identified.
	 */
	private static String text(Object object) {
		String text = object.toString().replace("\r", "\\r").replace("\n", "\\n");
		text = IDENTITY.matcher(text).replaceAll("");
		return IDENTIFIERS.matcher(text).replaceAll(match -> Matcher.quoteReplacement(typeNames(match.group(1))));
	}

	/** The sorted names of the types with the given comma separated identifiers. */
	private static String typeNames(String identifiers) {
		Map<String, String> nameById = new HashMap<>();
		for (TLModule module : model().getModules()) {
			for (TLType type : module.getTypes()) {
				nameById.put(type.tIdLocal().toString(), TLModelUtil.qualifiedName(type));
			}
		}
		return Arrays.stream(identifiers.split(", "))
			.map(id -> Objects.requireNonNull(nameById.get(id), id))
			.sorted()
			.collect(Collectors.joining(", ", "{", "}"));
	}

	private static List<String> read() throws IOException {
		try (InputStream in = TestCompiledScripts.class.getResourceAsStream("TestCompiledScripts.txt");
				BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			return reader.lines().toList();
		}
	}

	/** Writes the given lines to the file named by {@link #RECORD_PROPERTY}, if the property is set. */
	private static void record(List<String> lines) throws IOException {
		String file = System.getProperty(RECORD_PROPERTY);
		if (!StringServices.isEmpty(file)) {
			Files.write(Path.of(file), lines);
		}
	}

	/**
	 * Collects what the text of a {@link SearchExpression} does not show.
	 */
	private static class Description extends DefaultDescendingVisitor<Void, Void> {

		final List<String> _conditions = new ArrayList<>();

		int _checking;

		int _secured;

		private final EvalContext _context = new EvalContext(kb(), model(), null, null);

		@Override
		public Void visitLambda(Lambda expr, Void arg) {
			_context.defineVar(expr.getKey(), VALUES.get(expr.getName()));
			return super.visitLambda(expr, arg);
		}

		@Override
		public Void visitKBQuery(KBQuery expr, Void arg) {
			for (CompiledValue condition : expr.getDynamicFilters()) {
				_conditions.add(build(condition));
			}
			return super.visitKBQuery(expr, arg);
		}

		private String build(CompiledValue condition) {
			try {
				return condition.buildExpression(_context).toString();
			} catch (CompiledValue.IncompatibleTypes ex) {
				return "incompatible types";
			}
		}

		@Override
		protected Void compose(SearchExpression expr, Void arg, Void result) {
			if (expr instanceof WithSecurityCheck checking) {
				_checking++;
				if (checking.usesSecurity()) {
					_secured++;
				}
			}
			return super.compose(expr, arg, result);
		}
	}

	public static Test suite() {
		return suite(TestCompiledScripts.class);
	}

}
