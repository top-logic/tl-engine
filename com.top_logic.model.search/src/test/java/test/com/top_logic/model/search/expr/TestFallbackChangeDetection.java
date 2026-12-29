/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.search.providers.AttributeByExpression;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test that {@link TLChangeHandlers} are rejected on an attribute with
 * {@link AttributeWithFallbackStorage}, whose fallback is an {@link AttributeByExpression}.
 */
@SuppressWarnings("javadoc")
public class TestFallbackChangeDetection extends AbstractSearchExpressionTest {

	private static final String ITEM = "TestReferersSupported:Item";

	public void testComputedFallback() {
		assertNotNull(problem("computed"));
		assertNotNull(problem("fallbackComputed"));
		assertNull(problem("fallback"));
	}

	private static String problem(String attribute) {
		return TypedConfiguration.newConfigItem(TLChangeHandlers.class)
			.checkTarget(TLModelUtil.findPart(ITEM + "#" + attribute));
	}

	public static Test suite() {
		return KBSetup.getKBTest(TestFallbackChangeDetection.class,
			ServiceTestSetup.createStarterFactoryForModules(
				(testCase, suiteName) -> {
					TestSuite suite = new TestSuite(testCase);
					suite.setName(suiteName);
					return TestReferersSupported.setupModel(suite);
				},
				getModules()));
	}
}
