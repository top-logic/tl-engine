/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.util.ResKey;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactRenderedHtmlControl;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AttributeViewEditing;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.DialogCellModel;
import com.top_logic.layout.view.form.EditLevel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FunctionFieldModel;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.react.EvaluatedHtmlControlProvider;
import com.top_logic.model.search.react.ScriptResultControl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.table.filter.TextFilterState;

/**
 * Tests that a macro attribute ({@link EvaluatedHtmlControlProvider#MACRO_TYPE}) is displayed by
 * the HTML its expression computes for the object owning it, in a form field and in a table cell
 * alike, and never by the expression itself.
 */
public class TestEvaluatedHtmlControlProvider extends AbstractSearchExpressionTest {

	private static final String ITEM = "TestScriptActions:Item";

	private static final String SUMMARY = "summary";

	private static final String UNSAFE_SUMMARY = "unsafeSummary";

	private static final String VIEWED_SUMMARY = "viewedSummary";

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		super.tearDown();
	}

	/**
	 * The form field of a macro shows the HTML computed for the object of the form, different for
	 * each object, and never the source of the macro.
	 */
	public void testFormFieldShowsHtmlOfItsObject() {
		TLObject first = newObject(ITEM, "first");
		TLObject second = newObject(ITEM, "second");

		String firstHtml = html(formField(first, SUMMARY));
		String secondHtml = html(formField(second, SUMMARY));

		assertContains("<b>first</b>", firstHtml);
		assertContains("<b>second</b>", secondHtml);
		assertNoSource(firstHtml);
		assertNoSource(secondHtml);
	}

	/**
	 * A table cell of a macro column shows the first line of the HTML computed for the object of the
	 * row, and its dialog the full HTML.
	 */
	public void testCellPreviewsHtmlOfItsRow() {
		TLObject first = newObject(ITEM, "first");
		TLObject second = newObject(ITEM, "second");
		Column<Object, ?> column = column(SUMMARY);

		ReactCompactFieldControl firstCell = cell(column, first);
		ReactCompactFieldControl secondCell = cell(column, second);

		assertEquals("Item first", firstCell.getPreviewText());
		assertEquals("Item second", secondCell.getPreviewText());
	}

	/**
	 * A cell of an editable table hands the object of the row to the display as well.
	 */
	public void testEditableCellPreviewsHtmlOfItsRow() {
		TLObject item = newObject(ITEM, "edited");
		ReactControl control = FieldControlService.getInstance()
			.createCellControl(_context, part(SUMMARY), new AttributeFieldModel(item, part(SUMMARY)));

		assertTrue("Got " + control.getClass().getName(), control instanceof ReactCompactFieldControl);
		assertEquals("Item edited", ((ReactCompactFieldControl) control).getPreviewText());
	}

	/**
	 * A cell of a macro attribute whose value is shown in a view of its own (an
	 * {@link TLAttributeView}) previews the HTML computed for the object of the row, in a read-only
	 * table and in an edited one.
	 */
	public void testAttributeViewCellPreviewsHtmlOfItsRow() {
		TLObject first = newObject(ITEM, "first");
		TLObject second = newObject(ITEM, "second");
		Column<Object, ?> column = column(VIEWED_SUMMARY);

		assertEquals("Viewed first", cell(column, first).getPreviewText());
		assertEquals("Viewed second", cell(column, second).getPreviewText());

		TLStructuredTypePart part = part(VIEWED_SUMMARY);
		ReactControl edited = AttributeViewEditing.createControl(_context,
			new DialogCellModel(first, part, null, new EditLevel(), false), part, part.getAnnotation(TLAttributeView.class));
		assertEquals("Viewed first", ((ReactCompactFieldControl) edited).getPreviewText());
	}

	/**
	 * HTML the safety check rejects is not shown: the display reports the rejection instead.
	 */
	public void testUnsafeHtmlIsReported() {
		TLObject item = newObject(ITEM, "unsafe");

		ReactControl control = formField(item, UNSAFE_SUMMARY);

		assertEquals("", html(control));
		assertNotNull("The rejection must be shown.",
			control.scriptingScalarState().get(ReactHtmlControl.ERROR));
	}

	/**
	 * Without an object owning the value, there is nothing to compute the HTML for: the display is
	 * empty, and so is its preview.
	 */
	public void testNoOwnerShowsNothing() {
		TLObject item = newObject(ITEM, "owner");
		Object macro = item.tValueByName(SUMMARY);

		ReactControl control = FieldControlService.getInstance()
			.createFieldControl(_context, part(SUMMARY), new AbstractFieldModel(macro));

		assertEquals("", html(control));
		assertNull(control.scriptingScalarState().get(ReactHtmlControl.ERROR));
		ReactControl cell =
			FieldControlService.getInstance().createDisplayControl(_context, ColumnType.of(part(SUMMARY)), macro);
		assertTrue("Got " + cell.getClass().getName(), cell instanceof ReactCompactFieldControl);
		assertEquals("", ((ReactCompactFieldControl) cell).getPreviewText());
	}

	/**
	 * The display is computed again when the value of the field changes.
	 */
	public void testDisplayFollowsTheValue() {
		TLObject item = newObject(ITEM, "changing");
		Object summary = item.tValueByName(SUMMARY);
		Object unsafe = item.tValueByName(UNSAFE_SUMMARY);
		Object[] value = { summary };
		FunctionFieldModel model = new FunctionFieldModel(item, object -> value[0], (object, newValue) -> {
			value[0] = newValue;
		});

		ReactControl control = FieldControlService.getInstance().createFieldControl(_context, part(SUMMARY), model);
		assertContains("<b>changing</b>", html(control));

		model.setValue(unsafe);
		assertEquals("", html(control));
		assertNotNull(control.scriptingScalarState().get(ReactHtmlControl.ERROR));
	}

	/**
	 * The display of a script result shows a macro attribute of each object by the HTML computed for
	 * that object, in a result of objects only and in a result mixing objects and other values; the
	 * column is neither sorted, filtered nor grouped by, and a search does not find the computed
	 * text.
	 */
	public void testScriptResultShowsHtmlOfEachObject() {
		TLObject first = newObject(ITEM, "first");
		TLObject second = newObject(ITEM, "second");

		assertResultTable(List.of(first, second), List.of("Item first", "Item second"));
		assertResultTable(List.of(first, second, "other"), List.of("Item first", "Item second", ""));
	}

	private void assertResultTable(List<Object> result, List<String> previews) {
		DefaultViewChannel channel = new DefaultViewChannel("result");
		channel.set(result);
		ScriptResultControl display = new ScriptResultControl(new DefaultViewContext(_context), channel);
		@SuppressWarnings("unchecked")
		TableView<Object> view = (TableView<Object>) ((TableViewControl<?>) display.displayedChildren().get(0)).getView();

		List<String> shown = new ArrayList<>();
		for (Row<Object> row : view.allRows()) {
			CellContent content = view.cell(row, SUMMARY);
			shown.add(content instanceof CellContent.Raw raw
				? ((ReactCompactFieldControl) ((CellControlFactory) raw.payload()).create(_context)).getPreviewText()
				: "");
		}
		assertEquals(previews, shown);

		Column<Object, ?> column = view.column(SUMMARY);
		assertTrue(column.sort().isEmpty());
		assertEquals(List.of(), column.filters());
		assertFalse(column.groupable());
		view.group(new GroupSpec(List.of(SUMMARY)));
		assertEquals(GroupSpec.NONE, view.state().getGrouping());
		view.search(TextFilterState.contains("Second line"));
		assertEquals(0, view.rowCount());
	}

	private ReactControl formField(TLObject item, String attribute) {
		ReactControl control = FieldControlService.getInstance()
			.createFieldControl(_context, part(attribute), new AttributeFieldModel(item, part(attribute)));
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactRenderedHtmlControl);
		return control;
	}

	private ReactCompactFieldControl cell(Column<Object, ?> column, TLObject row) {
		CellContent content = column.renderCell(row);
		assertTrue("Got " + content, content instanceof CellContent.Raw);
		ReactControl control = ((CellControlFactory) ((CellContent.Raw) content).payload()).create(_context);
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactCompactFieldControl);
		return (ReactCompactFieldControl) control;
	}

	private static Column<Object, ?> column(String attribute) {
		return ColumnProviderService.getInstance().createColumn(attribute, ResKey.text(attribute),
			ColumnType.of(part(attribute)), row -> ((TLObject) row).tValueByName(attribute));
	}

	private static String html(ReactControl control) {
		return (String) control.scriptingScalarState().get(ReactHtmlControl.HTML);
	}

	private static void assertNoSource(String html) {
		assertFalse("The source of the macro must not be shown: " + html, html.contains("->"));
		assertFalse("The source of the macro must not be shown: " + html, html.contains("$x"));
	}

	private static TLStructuredTypePart part(String attribute) {
		return TLModelUtil.findPart(ITEM + TLModelUtil.QUALIFIED_NAME_PART_SEPARATOR + attribute);
	}

	/**
	 * Test suite with the model of the displayed attributes and the services resolving the
	 * controls and columns.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestEvaluatedHtmlControlProvider.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(FieldControlService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, ThemeFactory.Module.INSTANCE)));
	}

}
