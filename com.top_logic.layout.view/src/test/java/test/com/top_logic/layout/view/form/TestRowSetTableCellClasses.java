/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.CssClassFixture;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.TLContextManager;

/**
 * Tests that the CSS classes and the color roles of the cells of a row being edited in a
 * {@link RowSetTableControl} follow the edited values, while the inputs of the row stay the ones
 * they are: the class a {@link TLCssClass} annotation computes for the {@link #NUMBER} of a task,
 * the role the {@code cell-role} of that column computes, and the class the {@code cell-class} of
 * the column computes for its {@link #NAME}.
 */
@SuppressWarnings("javadoc")
public class TestRowSetTableCellClasses extends AbstractModelAccessTest {

	/** The tag a column declaration is read from. */
	private static final String COLUMN = "column";

	/** Name of the numeric attribute of a task. */
	private static final String NUMBER = "number";

	/** State key of the rows of a table. */
	private static final String ROWS = "rows";

	/** State key of the CSS classes of the cells of a row, by column name. */
	private static final String CELL_CLASSES = "cellClasses";

	/** State key of the color roles of the cells of a row, by column name. */
	private static final String CELL_ROLES = "cellRoles";

	/** The name the cell class of the {@link #NAME} column marks with {@link #LONG}. */
	private static final String LONG_NAME = "a task with a long name";

	/** The class the cell class of the {@link #NAME} column computes for a long name. */
	private static final String LONG = "long";

	private ReactContext _reactContext;

	private FormControl _form;

	private RowSetTableControl _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		ColumnDeclaration name = column("<column attribute='" + NAME + "'"
			+ " cell-class=\"$value.length() > 10 ? '" + LONG + "' : null\"/>");
		ColumnDeclaration number = column("<column attribute='" + NUMBER + "'"
			+ " cell-role=\"$value > " + CssClassFixture.LIMIT + " ? 'warning' : null\"><annotations>"
			+ "<css-class value='" + CssClassFixture.MARKED + "'>"
			+ "<dynamic-css-class class='" + CssClassFixture.Threshold.class.getName() + "'/>"
			+ "</css-class></annotations></column>");
		TLContextManager.inPersonContext(_responsible, () -> {
			_form = new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
			_table = new RowSetTableControl(new DefaultViewContext(_reactContext), _form,
				new AttributeRowSetBinding(TASKS), List.of(name, number), RowEditPolicy.ALL);
			_table.init();
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_table = null;
		_form = null;
		_reactContext = null;
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _responsible;
	}

	/**
	 * The class the annotation of the attribute computes follows the value entered in the cell,
	 * before the form is saved, and the inputs of the row are not built again.
	 */
	public void testAnnotatedClassFollowsEditedValue() {
		assertTrue(_form.enterEditMode());
		TLObject row = editedRow();
		assertEquals(CssClassFixture.MARKED, cellClasses().get(NUMBER));
		List<ReactControl> inputs = rowControls();

		model(row, NUMBER).setValue(Long.valueOf(CssClassFixture.LIMIT + 1));

		assertEquals(CssClassFixture.MARKED + " " + CssClassFixture.HIGH, cellClasses().get(NUMBER));
		assertSameControls(inputs, rowControls());
		assertFalse("Not saved yet.",
			Long.valueOf(CssClassFixture.LIMIT + 1).equals(_task.tValueByName(NUMBER)));

		model(row, NUMBER).setValue(Long.valueOf(CssClassFixture.LIMIT));

		assertEquals("The class is dropped again with the value calling for it.", CssClassFixture.MARKED,
			cellClasses().get(NUMBER));
		assertSameControls(inputs, rowControls());
	}

	/**
	 * The class the cell class of a column computes follows the value entered in the cell, and
	 * the inputs of the row are not built again.
	 */
	public void testCellClassFollowsEditedValue() {
		assertTrue(_form.enterEditMode());
		TLObject row = editedRow();
		assertNull(cellClasses().get(NAME));
		List<ReactControl> inputs = rowControls();

		model(row, NAME).setValue(LONG_NAME);

		assertEquals(LONG, cellClasses().get(NAME));
		assertEquals("The class of another cell of the row stays.", CssClassFixture.MARKED,
			cellClasses().get(NUMBER));
		assertSameControls(inputs, rowControls());
		assertEquals("Not saved yet.", "task", _task.tValueByName(NAME));

		model(row, NAME).setValue("short");

		assertNull(cellClasses().get(NAME));
		assertSameControls(inputs, rowControls());
	}

	/**
	 * The role the cell role of a column computes follows the value entered in the cell, and the
	 * inputs of the row are not built again.
	 */
	public void testCellRoleFollowsEditedValue() {
		assertTrue(_form.enterEditMode());
		TLObject row = editedRow();
		assertNull(cellRoles().get(NUMBER));
		List<ReactControl> inputs = rowControls();

		model(row, NUMBER).setValue(Long.valueOf(CssClassFixture.LIMIT + 1));

		assertEquals(ValueColor.WARNING.getExternalName(), cellRoles().get(NUMBER));
		assertNull("A cell without a role stays without one.", cellRoles().get(NAME));
		assertSameControls(inputs, rowControls());

		model(row, NUMBER).setValue(Long.valueOf(CssClassFixture.LIMIT));

		assertNull("The role is dropped again with the value calling for it.", cellRoles().get(NUMBER));
		assertSameControls(inputs, rowControls());
	}

	/** The classes of the edited values stay with the saved row. */
	public void testClassesAfterSave() {
		assertTrue(_form.enterEditMode());
		TLObject row = editedRow();
		model(row, NUMBER).setValue(Long.valueOf(CssClassFixture.LIMIT + 1));
		model(row, NAME).setValue(LONG_NAME);

		_form.executeSave();

		assertEquals(LONG_NAME, _task.tValueByName(NAME));
		assertEquals(CssClassFixture.MARKED + " " + CssClassFixture.HIGH, cellClasses().get(NUMBER));
		assertEquals(LONG, cellClasses().get(NAME));
	}

	/** The row of the task as the table edits it, with the inputs of its cells built. */
	private TLObject editedRow() {
		List<TLObject> rows = _table.session().currentRows();
		assertEquals(1, rows.size());
		// The inputs of a row are built with the cells the table sends.
		rowState();
		return rows.get(0);
	}

	private BoundFieldModel model(TLObject row, String column) {
		BoundFieldModel result = _table.session().findRowModel(row).getColumnModels().get(column);
		assertNotNull("No input for column '" + column + "'.", result);
		return result;
	}

	/** The cell controls of the single row, as the table holds them. */
	private List<ReactControl> rowControls() {
		List<ScriptingItem> items = _table.getTableControl().scriptingItems();
		assertEquals(1, items.size());
		return items.get(0).controls();
	}

	private static void assertSameControls(List<ReactControl> expected, List<ReactControl> actual) {
		assertEquals(expected.size(), actual.size());
		for (int n = 0; n < expected.size(); n++) {
			assertSame("Cell " + n + " was built again.", expected.get(n), actual.get(n));
		}
	}

	/** The CSS classes of the cells of the single row as the client receives them, by column name. */
	private Map<?, ?> cellClasses() {
		Object result = rowState().get(CELL_CLASSES);
		return result == null ? Map.of() : (Map<?, ?>) result;
	}

	/** The color roles of the cells of the single row as the client receives them, by column name. */
	private Map<?, ?> cellRoles() {
		Object result = rowState().get(CELL_ROLES);
		return result == null ? Map.of() : (Map<?, ?>) result;
	}

	/** The state of the single row as the client receives it. */
	private Map<?, ?> rowState() {
		String json = _table.getTableControl().stateAsJSON();
		try {
			List<?> rows = (List<?>) ((Map<?, ?>) JSON.fromString(json)).get(ROWS);
			assertEquals(json, 1, rows.size());
			return (Map<?, ?>) rows.get(0);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + json, ex);
		}
	}

	/** The column declaration read from the given {@value #COLUMN} tag. */
	private static ColumnDeclaration column(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestRowSetTableCellClasses.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(COLUMN,
			TypedConfiguration.getConfigurationDescriptor(AttributeColumn.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		ColumnDeclaration result =
			(ColumnDeclaration) context.getInstance((PolymorphicConfiguration<?>) reader.read());
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the theme and resources the table needs for its icons, the services
	 * building its data columns and their cells, and the scripting the column computes with.
	 */
	public static Test suite() {
		return suiteWith(TestRowSetTableCellClasses.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
