/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.tiles;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the functions configured in {@link TableContentProvider}: reading scripts in the forms
 * used by persisted layouts, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestTableContentProviderFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "content-preview";

	private static final String PERSON_TYPE = "tl.accounts:Person";

	private static final String ROWS_SCRIPT = "x -> list($x)";

	private static final String TITLE_SCRIPT = "x -> 'Rows of ' + $x.get(`tl.accounts:Person#name`)";

	/**
	 * {@link TableContentProvider.TableConfig.RowsProvider} configured by its class name.
	 */
	public static class NoRows implements TableContentProvider.TableConfig.RowsProvider {
		@Override
		public List<? extends TLObject> getRows(Object model) {
			return List.of();
		}
	}

	public void testScripts() throws ConfigurationException {
		Person root = root();
		TableContentProvider.Config config = readTable(
			attribute(TableContentProvider.TableConfig.ROWS, ROWS_SCRIPT)
				+ attribute(TableContentProvider.TableConfig.TITLE, TITLE_SCRIPT));
		assertEquals(List.of(root), instance(config.getRows()).getRows(root));
		assertEquals(ResKey.text("Rows of " + root.getName()), instance(config.getTitle()).getTitle(root));
	}

	/**
	 * Script forms found in persisted layouts: a single object as rows, a plain text as title, and
	 * a script as element content.
	 */
	public void testPersistedScriptForms() throws ConfigurationException {
		Person root = root();
		TableContentProvider.Config single = readTable(
			attribute(TableContentProvider.TableConfig.ROWS, "x -> $x")
				+ attribute(TableContentProvider.TableConfig.TITLE, "'Plain'"));
		assertEquals(List.of(root), instance(single.getRows()).getRows(root));
		assertEquals(ResKey.text("Plain"), instance(single.getTitle()).getTitle(root));

		TableContentProvider.Config element = read(TAG, TableContentProvider.Config.class,
			"<" + TAG + attribute(TableContentProvider.TableConfig.ROWS, ROWS_SCRIPT)
				+ attribute(TableContentProvider.TableConfig.TYPE, PERSON_TYPE) + ">"
				+ "<" + TableContentProvider.TableConfig.TITLE + "><![CDATA[x -> #(\n"
				+ "       \"Element {0}\"@de,\n"
				+ "       \"Element {0}\"@en\n"
				+ "    ).fill($x.toString())]]></" + TableContentProvider.TableConfig.TITLE + ">"
				+ "</" + TAG + ">");
		ResKey elementTitle = instance(element.getTitle()).getTitle(root);
		assertNotNull(elementTitle);
		assertFalse("Internationalized title is no literal text.", elementTitle.isLiteral());
		assertNull(readTable(attribute(TableContentProvider.TableConfig.ROWS, ROWS_SCRIPT)).getTitle());
	}

	public void testInstantiateProvider() throws ConfigurationException {
		TableContentProvider.Config config = readTable(
			attribute(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, TableContentProvider.class.getName())
				+ attribute(TableContentProvider.TableConfig.ROWS, ROWS_SCRIPT)
				+ attribute(TableContentProvider.TableConfig.TITLE, TITLE_SCRIPT));
		assertTrue(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config) instanceof TableContentProvider);
	}

	public void testRoundTrip() throws Exception {
		TableContentProvider.Config config = readTable(
			attribute(TableContentProvider.TableConfig.ROWS, ROWS_SCRIPT)
				+ attribute(TableContentProvider.TableConfig.TITLE, TITLE_SCRIPT));
		String xml = toXML(TAG, TableContentProvider.Config.class, config);
		assertAttribute(xml, TableContentProvider.TableConfig.ROWS, ROWS_SCRIPT);
		assertAttribute(xml, TableContentProvider.TableConfig.TITLE, TITLE_SCRIPT);
		assertEquals(config, read(TAG, TableContentProvider.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		TableContentProvider.Config config =
			readTable(attribute(TableContentProvider.TableConfig.ROWS, NoRows.class.getName()));
		TableContentProvider.TableConfig.RowsProvider rows = instance(config.getRows());
		assertTrue(rows instanceof NoRows);
		assertEquals(List.of(), rows.getRows(root()));

		TableContentProvider.Config copy =
			read(TAG, TableContentProvider.Config.class, toXML(TAG, TableContentProvider.Config.class, config));
		assertTrue(instance(copy.getRows()) instanceof NoRows);
	}

	public void testNonImplementingClass() {
		String className = NoRows.class.getName();
		try {
			readTable(attribute(TableContentProvider.TableConfig.ROWS, ROWS_SCRIPT)
				+ attribute(TableContentProvider.TableConfig.TITLE, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readTable(attribute(TableContentProvider.TableConfig.ROWS, "x -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static TableContentProvider.Config readTable(String attributes) throws ConfigurationException {
		return read(TAG, TableContentProvider.Config.class,
			"<" + TAG + attributes + attribute(TableContentProvider.TableConfig.TYPE, PERSON_TYPE) + "/>");
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestTableContentProviderFunctions.class, getModules()));
	}

}
