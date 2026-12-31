/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.layout.ToolbarOverflow;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests how the toolbar in the title bar of a {@link RowSetTableControl} gives way where its
 * commands do not fit: from its {@link ToolbarOverflow#TRAILING trailing} end as the toolbar of a
 * panel, whichever way the table is created, and also after its commands were built anew.
 */
public class TestRowSetTableToolbar extends AbstractModelAccessTest {

	private ReactContext _reactContext;

	private FormControl _form;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_form = new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_form.isEditMode()) {
			_form.executeCancel();
		}
		_form = null;
		_reactContext = null;
		super.tearDown();
	}

	/** The tests run as the super-user, so that only the table and the model decide. */
	@Override
	protected Person initialUser() {
		return _root;
	}

	/**
	 * The table of a composition in a form: its commands are built when the edit starts and dropped
	 * when it ends.
	 */
	public void testTableInForm() {
		RowSetTableControl table = tableInForm(STEPS);
		assertTrue("No commands in view mode.", table.getToolbar().isEmpty());
		assertGivesWay("Before the first command.", table);

		assertTrue(_form.enterEditMode());
		assertFalse("The commands of the edit.", table.getToolbar().isEmpty());
		assertGivesWay("With the commands of the edit.", table);

		_form.executeCancel();
		assertTrue(table.getToolbar().isEmpty());
		assertTrue(_form.enterEditMode());
		assertGivesWay("With the commands of the next edit.", table);
	}

	/** The table of an ordinary reference, whose command opens the choice of its rows. */
	public void testTableOfReference() {
		RowSetTableControl table = tableInForm(CATEGORIES);
		assertTrue(_form.enterEditMode());
		assertTrue(table.offersRowChoice());
		assertFalse(table.getToolbar().isEmpty());
		assertGivesWay("With the choice of the rows.", table);
	}

	/** A table that edits its rows one by one without a form. */
	public void testTableEditedRowByRow() {
		RowSetTableControl table = RowSetTableControl.forTable(new DefaultViewContext(_reactContext),
			NoTokenHandling.INSTANCE, new QueryRowSetBinding(() -> List.of(_project), type(PROJECT),
				List.of(type(PROJECT)), RowSetBinding.RemoveMode.DELETE),
			List.of(), RowEditPolicy.ALL);
		table.setFramed(true);
		table.init();
		try {
			assertFalse("The commands of the rows.", table.getToolbar().isEmpty());
			assertGivesWay("With the commands of the rows.", table);
		} finally {
			table.cleanupTree();
		}
	}

	/** A table displaying a running session, as the one in the dialog of a cell. */
	public void testTableOfSession() {
		RowSetTableControl source = tableInForm(STEPS);
		assertTrue(_form.enterEditMode());

		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext), source.session(),
			List.of(), RowEditPolicy.ALL);
		table.setFramed(true);
		table.init();
		assertFalse(table.getToolbar().isEmpty());
		assertGivesWay("With the commands of the session.", table);
	}

	private static void assertGivesWay(String message, RowSetTableControl table) {
		ReactToolbarControl toolbar = table.getToolbar();
		assertEquals(message, ToolbarOverflow.TRAILING, toolbar.getOverflow());
	}

	private RowSetTableControl tableInForm(String attribute) {
		RowSetTableControl table = new RowSetTableControl(new DefaultViewContext(_reactContext), _form,
			new AttributeRowSetBinding(attribute), List.of(), RowEditPolicy.ALL);
		table.setFramed(true);
		table.init();
		return table;
	}

	/**
	 * The test suite, starting the theme and resources the table needs for its icons, the services
	 * building its data columns and their cells, and the scripting the columns compute with.
	 */
	public static Test suite() {
		return suiteWith(TestRowSetTableToolbar.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
