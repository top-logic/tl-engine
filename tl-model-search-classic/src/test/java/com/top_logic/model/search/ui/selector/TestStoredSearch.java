/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui.selector;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.ExprPrinter;

/**
 * Test case for {@link StoredSearch}.
 */
@SuppressWarnings("javadoc")
public class TestStoredSearch extends AbstractSearchExpressionTest {

	private static final String VALID_SCRIPT = "[1, 2].size()";

	/** Cannot be parsed. */
	private static final String UNREADABLE_SCRIPT = "tuple(a -> [1], b? -> [2])";

	public void testReadableScript() throws ConfigurationException {
		SearchAndReportConfig config = TypedConfiguration.newConfigItem(SearchAndReportConfig.class);
		config.setSearchType(SearchType.EXPERT);
		config.setExpertSearch(ExprFormat.INSTANCE.getValue(SearchAndReportConfig.EXPERT_SEARCH, VALID_SCRIPT));

		StoredSearch search = StoredSearch.parse(TypedConfiguration.toString(config));

		assertNull(search.getUnreadableScript());
		assertEquals(SearchType.EXPERT, search.getConfig().getSearchType());
		assertEquals(VALID_SCRIPT, ExprPrinter.toString(search.getConfig().getExpertSearch()));
	}

	public void testUnreadableScriptInAttribute() throws ConfigurationException {
		assertUnreadable(UNREADABLE_SCRIPT,
			search(" expert-search=\"" + UNREADABLE_SCRIPT.replace(">", "&gt;") + "\"", ""));
	}

	/** A script with line breaks or quotes is stored in an element. */
	public void testUnreadableScriptInElement() throws ConfigurationException {
		String script = "// \"All\" & <more>\n" + UNREADABLE_SCRIPT;
		assertUnreadable(script, search("", "<expert-search><![CDATA[" + script + "]]></expert-search>"));
	}

	/** A problem outside of the script is reported. */
	public void testUnreadableSearch() {
		String unknown = "<search><unions><union config:interface=\"com.top_logic.Removed\"/></unions></search>";
		assertError(search("", unknown));
		assertError(search("", unknown + "<expert-search>" + UNREADABLE_SCRIPT + "</expert-search>"));
		assertError("no XML");
	}

	private static void assertUnreadable(String script, String xml) throws ConfigurationException {
		StoredSearch search = StoredSearch.parse(xml);
		assertEquals(script, search.getUnreadableScript());
		assertEquals(SearchType.EXPERT, search.getConfig().getSearchType());
		assertNull(search.getConfig().getExpertSearch());
	}

	private static void assertError(String xml) {
		try {
			StoredSearch.parse(xml);
			fail("Must not be readable: " + xml);
		} catch (ConfigurationException ex) {
			// Expected.
		}
	}

	private static String search(String attributes, String content) {
		return "<config config:interface=\"" + SearchAndReportConfig.class.getName()
			+ "\" xmlns:config=\"http://www.top-logic.com/ns/config/6.0\" type=\"EXPERT\"" + attributes + ">" + content
			+ "</config>";
	}

	public static Test suite() {
		return suite(TestStoredSearch.class);
	}

}
