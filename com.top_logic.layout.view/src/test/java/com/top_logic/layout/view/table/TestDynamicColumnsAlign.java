/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;

/**
 * Tests the {@code align} a table configuration declares for its columns, in particular the
 * {@link DynamicColumns.Config#getAlign() expression} deciding it for each of the
 * {@code <dynamic-columns>}.
 */
public class TestDynamicColumnsAlign extends AbstractModelAccessTest {

	private static final String TABLE = "table";

	private static final String CHANNEL = "selected";

	private static final String TEXT = "tl.core:String";

	private static final String NUMBER = "tl.core:Integer";

	/** The objects the columns stand for: the first one is to end at the end of its cells. */
	private static final String COLUMNS = "['a', 'b']";

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/** The expression sees the object of the column, so that two columns can stand on different sides. */
	public void testDecidedPerColumn() throws Exception {
		assertAlignment(dynamic(TEXT, COLUMNS, "$column == 'a' ? 'end' : 'start'"),
			ColumnAlignment.END, ColumnAlignment.START);
	}

	/** A constant is the side of every column, whatever the type of its values. */
	public void testConstant() throws Exception {
		assertAlignment(dynamic(TEXT, COLUMNS, "'end'"), ColumnAlignment.END, ColumnAlignment.END);
		assertAlignment(dynamic(NUMBER, COLUMNS, "'start'"), ColumnAlignment.START, ColumnAlignment.START);
	}

	/** Without an expression, and where it yields nothing, the type of the values decides. */
	public void testTypeDecidesByDefault() throws Exception {
		assertAlignment(dynamic(NUMBER, COLUMNS, null), ColumnAlignment.END, ColumnAlignment.END);
		assertAlignment(dynamic(TEXT, COLUMNS, null), ColumnAlignment.START, ColumnAlignment.START);
		assertAlignment(dynamic(NUMBER, COLUMNS, "$column == 'a' ? 'start' : null"),
			ColumnAlignment.START, ColumnAlignment.END);
		assertAlignment(dynamic(TEXT, COLUMNS, "$column == 'a' ? 'end' : null"),
			ColumnAlignment.END, ColumnAlignment.START);
	}

	/** The report about a wrong result names the columns, the result and what is allowed. */
	public void testUnknownValueIsReported() throws Exception {
		try {
			resolve(dynamic(TEXT, COLUMNS, "'right'"));
		} catch (IllegalStateException ex) {
			assertEquals("The columns of 'd' compute the alignment 'right', which is none of: start, end.",
				ex.getMessage());
			return;
		}
		fail("The result names no side.");
	}

	/** Where the user must not read what the expression reads, the type of the values decides. */
	public void testDeniedReadLeavesItToTheType() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CLASSIFIED, "end");
			tx.commit();
		}
		DefaultViewChannel channel = new DefaultViewChannel(CHANNEL);
		_context.registerChannel(CHANNEL, channel);
		channel.set(_project);
		String declaration = "<dynamic-columns name='d' type='" + TEXT + "' inputs='" + CHANNEL + "'"
			+ " columns=\"[$" + CHANNEL + "]\" align=\"$column.get(`" + qualified(PROJECT) + "#" + CLASSIFIED
			+ "`)\" value='null'/>";
		assertAlignment(declaration, ColumnAlignment.END);

		becomeUser(_responsible);
		assertAlignment(declaration, ColumnAlignment.START);
	}

	/** A single column names its side as the results of the expression do. */
	public void testSingleColumn() throws Exception {
		assertAlignment("<computed-column name='c' type='" + TEXT + "' align='end' value='null'/>",
			ColumnAlignment.END);
		assertAlignment("<computed-column name='c' type='" + NUMBER + "' align='start' value='null'/>",
			ColumnAlignment.START);
		assertAlignment("<column attribute='" + NAME + "' align='end'/>", ColumnAlignment.END);
	}

	/** An embedded column stands on the side it declares, also below another embedding. */
	public void testEmbeddedColumns() throws Exception {
		String columns = "<column attribute='" + NAME + "' align='end'/>" + dynamic(TEXT, "['a']", "'end'");
		assertEquals(List.of(ColumnAlignment.END, ColumnAlignment.END),
			alignments(embedded(columns)).subList(0, 2));
		assertEquals(List.of(ColumnAlignment.END, ColumnAlignment.END),
			alignments(embedded(embedded(columns))).subList(0, 2));
	}

	/** The columns of a computed object of the type of the rows. */
	private static String embedded(String columns) {
		return "<embedded-columns name='e' type='" + qualified(PROJECT) + "' object='$row'>"
			+ "<label><en>Embedded</en></label><columns>" + columns + "</columns></embedded-columns>";
	}

	private static String dynamic(String type, String columns, String align) {
		return "<dynamic-columns name='d' type='" + type + "' columns=\"" + columns + "\""
			+ (align == null ? "" : " align=\"" + align + "\"") + " value='null'/>";
	}

	private void assertAlignment(String declaration, ColumnAlignment... expected) throws ConfigurationException {
		assertEquals(Arrays.asList(expected), alignments(declaration));
	}

	/** The sides the built columns of the given declaration report. */
	private List<ColumnAlignment> alignments(String declaration) throws ConfigurationException {
		Stream<Column<Object, ?>> columns = resolve(declaration).stream().map(ColumnSetup::buildColumn);
		return columns.map(Column::alignment).toList();
	}

	private List<ColumnSetup> resolve(String declaration) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestDynamicColumnsAlign.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(TABLE, TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class)));
		reader.setSource(
			CharacterContents.newContent("<table rows='[]'><columns>" + declaration + "</columns></table>"));
		TableElement.Config table = (TableElement.Config) reader.read();
		context.checkErrors();
		ColumnDeclaration instance = context.getInstance(table.getColumns().getColumns().get(0));
		context.checkErrors();
		return instance.resolve(new ColumnResolution(type(PROJECT), _context));
	}

	/**
	 * The test suite, starting the scripting the sides are computed with and the services the
	 * columns are built with.
	 */
	public static Test suite() {
		return suiteWith(TestDynamicColumnsAlign.class, TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
