/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Tests that a script computing the rows or options of a view element that reads a value the user
 * must not read ({@link ReadDenied}) yields no rows or options instead of failing the display, see
 * {@link InputScript#valueOrNone(InputFunction, InputValues)}.
 *
 * <p>
 * The denied read is a real one: the attribute {@value #CLASSIFIED} of a project may be read by no
 * role, so the {@link #_responsible} user of the {@link #_project} is denied, while the super-user
 * reads it.
 * </p>
 */
public class TestRowSourcesReadDenied extends AbstractModelAccessTest {

	private static final String INPUT = "p";

	/** A condition reading the {@value #CLASSIFIED} attribute of the input. */
	private static final String CLASSIFIED_SET =
		"$p.get(`" + qualified(PROJECT) + "#" + CLASSIFIED + "`) != null";

	private DefaultViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CLASSIFIED, "classified-of-project");
			tx.commit();
		}
		DefaultViewChannel input = new DefaultViewChannel(INPUT);
		_context.registerChannel(INPUT, input);
		input.set(_project);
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
	 * The rows script of a table that reads a value the user must not read shows no rows.
	 */
	public void testTableRowsDeniedAreEmpty() throws Exception {
		String xml = "<table inputs='" + INPUT + "' types='" + qualified(PROJECT) + "'"
			+ " rows=\"if(" + CLASSIFIED_SET + ", [$p], [])\"/>";

		assertEquals("The super-user sees the row.", 1, rowCount(table(xml)));

		becomeUser(_responsible);
		assertEquals("A denied read shows no rows.", 0, rowCount(table(xml)));
	}

	/**
	 * The options script of a select that reads a value the user must not read offers no options.
	 */
	public void testOptionsDeniedAreEmpty() throws Exception {
		QueryExecutor script = QueryExecutor.compile(
			parse("p -> if(" + CLASSIFIED_SET + ", all(`" + qualified(CATEGORY) + "`), [])"));
		Supplier<Object> options = () -> script.execute(_project);

		assertFalse("The super-user is offered the categories.",
			AttributeOptions.optionsFor(type(CATEGORY), options).isEmpty());

		becomeUser(_responsible);
		List<?> denied = AttributeOptions.optionsFor(type(CATEGORY), options);
		assertTrue("A denied read offers no options: " + denied, denied.isEmpty());
	}

	private int rowCount(TableElement element) {
		return ((TableViewControl<?>) element.createControl(_context)).getView().rowCount();
	}

	private static TableElement table(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowSourcesReadDenied.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap("table",
				TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		ConfigurationItem config = reader.read();
		context.checkErrors();
		TableElement result = (TableElement) context.getInstance((PolymorphicConfiguration<?>) config);
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the services the table needs for its columns and cells, and the
	 * scripting.
	 */
	public static Test suite() {
		return suiteWith(TestRowSourcesReadDenied.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
