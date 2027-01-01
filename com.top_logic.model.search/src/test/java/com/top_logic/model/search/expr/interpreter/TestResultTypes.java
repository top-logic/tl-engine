/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.model.TLClass;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Test for {@link ResultTypes}.
 */
public class TestResultTypes extends AbstractSearchExpressionTest {

	private static final String MODULE = "TestScriptDueDates:";

	private static final String ORDERS = "all(`TestScriptDueDates:Order`)";

	private static final String OTHERS = "all(`TestScriptDueDates:Other`)";

	/** Operations that do not change the type. */
	public void testSingleType() throws Exception {
		assertTypes(ORDERS, "Order");
		assertTypes(ORDERS + ".filter(x -> $x.get(`TestScriptDueDates:Dated#done`) != true)", "Order");
		assertTypes(ORDERS + ".filter(x -> $x.get(`TestScriptDueDates:Dated#name`) == 'a')", "Order");
		assertTypes(ORDERS + ".sort(x -> $x.get(`TestScriptDueDates:Dated#name`)).firstElement()", "Order");
		assertTypes(ORDERS + ".toSet()", "Order");
		assertTypes("all(`TestScriptDueDates:Dated`)", "Dated");
		assertTypes("a -> b -> " + ORDERS, "Order");
	}

	/** Navigation delivers the type of the reference. */
	public void testNavigation() throws Exception {
		assertTypes(ORDERS + ".map(x -> $x.get(`TestScriptDueDates:Dated#related`)).flatten()", "Other");
		assertTypes(ORDERS + ".map(x -> list($x, $x.get(`TestScriptDueDates:Dated#related`)))", "Order", "Other");
	}

	/** All branches are considered. */
	public void testBranches() throws Exception {
		assertTypes("if (1 == now(), " + ORDERS + ", " + OTHERS + ")", "Order", "Other");
		assertTypes("(1 == now() ? null : " + OTHERS + ").filter(x -> $x != null)", "Other");
		assertTypes("(1 == now() ? " + ORDERS + " : " + OTHERS + ").toSet()", "Order", "Other");
		assertTypes("switch { now() == 1: " + ORDERS + "; now() == 2: null; default: " + OTHERS + "; }", "Order",
			"Other");
		assertTypes("switch (now()) { 1: null; 2: " + ORDERS + "; default: " + OTHERS + "; }", "Order", "Other");
		assertTypes("try(" + ORDERS + ", message -> value -> " + OTHERS + ")", "Order", "Other");
		assertTypes("try(" + ORDERS + ")", "Order");
	}

	/** Combinations of several sets. */
	public void testCombination() throws Exception {
		assertTypes(ORDERS + ".union(" + OTHERS + ")", "Order", "Other");
		assertTypes("list(" + ORDERS + ", " + OTHERS + ").flatten()", "Order", "Other");
		assertTypes(ORDERS + ".intersection(all(`TestScriptDueDates:Dated`))", "Order");
	}

	/** Variables are followed to their values. */
	public void testVariables() throws Exception {
		assertTypes("{ x = " + ORDERS + "; y = " + OTHERS + "; now() == 1 ? $x : $y; }", "Order", "Other");
		assertTypes("(x -> $x)(" + ORDERS + ")", "Order");
	}

	/** Without objects of a class, the result is empty. */
	public void testNoClass() throws Exception {
		assertTypes("now()");
		assertTypes("null");
		assertTypes("x -> $x");
		assertTypes("list()");
	}

	private static void assertTypes(String script, String... expected) throws Exception {
		Set<String> expectedTypes =
			Arrays.stream(expected).map(name -> MODULE + name).collect(Collectors.toCollection(TreeSet::new));
		Set<String> types = ResultTypes.of(model(), QueryExecutor.compile(parse(script)).getSearch()).stream()
			.map(TestResultTypes::qualifiedName).collect(Collectors.toCollection(TreeSet::new));
		assertEquals(script, expectedTypes, types);
	}

	private static String qualifiedName(TLClass type) {
		return type.getModule().getName() + ":" + type.getName();
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestResultTypes.class);
	}

}
