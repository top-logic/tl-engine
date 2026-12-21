/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TextElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests how the view layer displays the result of a script that reads a value the user must not
 * read ({@link ReadDenied}): a script column holds the {@link ColumnProviderService#UNREADABLE}
 * marker and is not edited, and a text shows the {@link MaskedValues#placeholder()}.
 *
 * <p>
 * The denied read is a real one: the attribute {@value #CLASSIFIED} of a project may be read by no
 * role, so the {@link #_responsible} user of the {@link #_project} is denied, while the super-user
 * reads it.
 * </p>
 */
public class TestColumnFunctionsReadDenied extends AbstractModelAccessTest {

	private static final String TABLE = "table";

	private static final String TEXT = "text";

	private static final String CHANNEL = "selected";

	/** The value of {@value #CLASSIFIED} of the {@link #_project}. */
	private static final String CLASSIFIED_VALUE = "classified-of-project";

	/** A script reading the {@value #CLASSIFIED} attribute of the row. */
	private static final String READ_CLASSIFIED = "$row.get(`" + qualified(PROJECT) + "#" + CLASSIFIED + "`)";

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CLASSIFIED, CLASSIFIED_VALUE);
			tx.commit();
		}
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		super.tearDown();
	}

	/**
	 * A script column whose value script reads a value the user may not read holds the
	 * {@link ColumnProviderService#UNREADABLE} marker, so that its cell shows the placeholder and
	 * is not edited, like the cell of an attribute the user may not read.
	 */
	public void testScriptColumnDeniedIsUnreadable() throws Exception {
		ColumnSetup column = column("<computed-column name='c' type='tl.core:String' value=\""
			+ READ_CLASSIFIED + "\" update=\"$row.set(`" + qualified(PROJECT) + "#" + NAME + "`, $value)\"/>");

		assertEquals("The super-user reads the value.", CLASSIFIED_VALUE, column.value().apply(_project));
		assertTrue(column.editing().canEdit(_project));

		becomeUser(_responsible);
		assertSame(ColumnProviderService.UNREADABLE, column.value().apply(_project));
		assertFalse("A cell the user may not read is not edited.", column.editing().canEdit(_project));
	}

	/**
	 * An edit condition reading a value the user may not read does not offer the edit.
	 */
	public void testCanUpdateDeniedIsNotEditable() throws Exception {
		ColumnSetup column = column("<computed-column name='c' type='tl.core:String' value=\"$row.get(`"
			+ qualified(PROJECT) + "#" + NAME + "`)\" update=\"$row.set(`" + qualified(PROJECT) + "#" + NAME
			+ "`, $value)\" can-update=\"" + READ_CLASSIFIED + " != null\"/>");

		assertTrue(column.editing().canEdit(_project));

		becomeUser(_responsible);
		assertFalse(column.editing().canEdit(_project));
	}

	/**
	 * The name of a dynamic column is computed without the rights of the user, so that the column
	 * keeps its name, and the user's arrangement of it, whatever the user may read.
	 */
	public void testDynamicColumnNameIgnoresRights() throws Exception {
		DefaultViewChannel channel = new DefaultViewChannel(CHANNEL);
		_context.registerChannel(CHANNEL, channel);
		channel.set(_project);
		String declaration = "<dynamic-columns name='d' column-as='m' type='tl.core:String'>"
			+ "<inputs><input channel='" + CHANNEL + "'/></inputs>"
			+ "<columns>[$" + CHANNEL + "]</columns>"
			+ "<column-name>$m.get(`" + qualified(PROJECT) + "#" + CLASSIFIED + "`)</column-name>"
			+ "<value>null</value>"
			+ "</dynamic-columns>";
		assertEquals("d." + CLASSIFIED_VALUE, column(declaration).name());

		becomeUser(_responsible);
		assertEquals("The name does not depend on the rights of the user.", "d." + CLASSIFIED_VALUE,
			column(declaration).name());
	}

	/**
	 * The heading role of a dynamic column is computed without the rights of the user, like the
	 * heading label.
	 */
	public void testDynamicColumnHeaderRoleIgnoresRights() throws Exception {
		DefaultViewChannel channel = new DefaultViewChannel(CHANNEL);
		_context.registerChannel(CHANNEL, channel);
		channel.set(_project);
		String declaration = "<dynamic-columns name='d' column-as='m' type='tl.core:String'>"
			+ "<inputs><input channel='" + CHANNEL + "'/></inputs>"
			+ "<columns>[$" + CHANNEL + "]</columns>"
			+ "<header-role>if($m.get(`" + qualified(PROJECT) + "#" + CLASSIFIED + "`) != null, 'info', null)"
			+ "</header-role>"
			+ "<value>null</value>"
			+ "</dynamic-columns>";

		becomeUser(_responsible);
		assertEquals(ValueColor.INFO, column(declaration).header().role());
	}

	/**
	 * A text whose tooltip reads a value the user may not read shows the placeholder as tooltip.
	 */
	public void testTextElementDeniedShowsPlaceholder() throws Exception {
		becomeUser(_responsible);
		DefaultViewChannel channel = new DefaultViewChannel(CHANNEL);
		_context.registerChannel(CHANNEL, channel);
		channel.set(_project);

		ReactTextControl control = text("input='" + CHANNEL + " as row' tooltip=\"" + READ_CLASSIFIED + "\"");

		TooltipContent tooltip = control.getTooltipContent("tooltip");
		assertNotNull("The text has a tooltip.", tooltip);
		assertEquals(MaskedValues.placeholder(), tooltip.getHtml());
	}

	private ColumnSetup column(String column) throws ConfigurationException {
		TableElement.Config table = (TableElement.Config) read(TABLE, TableElement.Config.class,
			"<table rows='[]'><columns>" + column + "</columns></table>");
		PolymorphicConfiguration<? extends ColumnDeclaration> declaration = table.getColumns().getColumns().get(0);
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestColumnFunctionsReadDenied.class);
		ColumnDeclaration instance = context.getInstance(declaration);
		context.checkErrors();
		List<ColumnSetup> setups = instance.resolve(new ColumnResolution(type(PROJECT), _context));
		assertEquals(1, setups.size());
		return setups.get(0);
	}

	private ReactTextControl text(String attributes) throws ConfigurationException {
		TextElement.Config config =
			(TextElement.Config) read(TEXT, TextElement.Config.class, "<" + TEXT + " " + attributes + "/>");
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestColumnFunctionsReadDenied.class);
		TextElement element = (TextElement) context.getInstance(config);
		context.checkErrors();
		return (ReactTextControl) element.createControl(_context);
	}

	private static ConfigurationItem read(String tag, Class<? extends ConfigurationItem> type, String xml)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestColumnFunctionsReadDenied.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type)));
		reader.setSource(CharacterContents.newContent(xml));
		ConfigurationItem result = reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the scripting the columns and the text are computed with and the
	 * services the columns are built with.
	 */
	public static Test suite() {
		return suiteWith(TestColumnFunctionsReadDenied.class, TypeIndex.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE, LabelProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
