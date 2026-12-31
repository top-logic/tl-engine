/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.model.search.expr.supplier.PredefinedValue;
import com.top_logic.model.search.expr.supplier.SearchExpressionCurrentPerson;
import com.top_logic.model.search.expr.supplier.SearchExpressionNow;
import com.top_logic.model.search.expr.supplier.SearchExpressionToday;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the {@link PredefinedValue}s offered in a {@link ModelBasedSearch}.
 */
@SuppressWarnings("javadoc")
public class TestPredefinedParameters extends AbstractSearchExpressionTest {

	private static final String SEARCH = "developer";

	public void testValuesOfAllSearches() {
		Set<Class<?>> classes = new HashSet<>();
		for (PredefinedValue value : values()) {
			classes.add(value.getClass());
			assertFalse(value.isMultiple());
			assertEquals("The test runs without a user.", value instanceof SearchExpressionCurrentPerson,
				value.getValue() == null);
		}
		assertEquals(
			set(SearchExpressionNow.class, SearchExpressionToday.class, SearchExpressionCurrentPerson.class), classes);
	}

	public void testTypes() {
		for (PredefinedValue value : values()) {
			String expected = value instanceof SearchExpressionNow ? "tl.core:DateTime"
				: value instanceof SearchExpressionToday ? "tl.core:Date" : "tl.accounts:Person";
			assertEquals(expected, TLModelUtil.qualifiedName(value.getType()));
		}
	}

	private static List<PredefinedValue> values() {
		return ModelBasedSearch.getInstance().getPredefinedParameters(SEARCH);
	}

	/**
	 * The test suite, run against the default database only, because no test accesses the database.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestPredefinedParameters.class,
			getModules(ModelBasedSearch.Module.INSTANCE)));
	}

}
