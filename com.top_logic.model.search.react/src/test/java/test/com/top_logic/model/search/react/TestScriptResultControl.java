/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.util.ResKey;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.I18NConstants;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.react.ScriptResultControl;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.util.Resources;

/**
 * Tests the columns of the table a {@link ScriptResultControl} shows for a result: the type of the
 * objects and their label are displayed where the result holds objects of more than one type.
 */
public class TestScriptResultControl extends AbstractSearchExpressionTest {

	private static final String ITEM = "TestScriptActions:Item";

	private static final String MEMO = "TestScriptActions:Memo";

	/** A type with an attribute {@link #SUBJECT} that has a label of its own. */
	private static final String LETTER = "TestScriptActions:Letter";

	/** A type declaring its attribute {@link #SUBJECT} as ID column. */
	private static final String TITLED = "TestScriptActions:Titled";

	private static final String NAME = "name";

	/** An attribute of a {@link #MEMO} and of a {@link #LETTER}. */
	private static final String SUBJECT = "subject";

	private static final String RESULT = ScriptResultControl.RESULT_COLUMN;

	private DefaultViewChannel _data;

	private ScriptResultControl _control;

	private TLObject _item;

	private TLObject _memo;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_item = newObject(ITEM, "item");
		_memo = newObject(MEMO, "memo");
		_data = new DefaultViewChannel("data");
		_control = new ScriptResultControl(new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"))), _data);
	}

	@Override
	protected void tearDown() throws Exception {
		_control.cleanupTree();
		_control = null;
		_data = null;
		_item = null;
		_memo = null;
		super.tearDown();
	}

	/** Objects of two types are introduced by their label and type, followed by their attributes. */
	public void testObjectsOfTwoTypes() {
		TableView<?> view = show(List.of(_memo, _item));

		assertEquals(List.of(RESULT, TLObject.T_TYPE_ATTR, NAME, SUBJECT), shown(view).subList(0, 4));
		assertEquals(List.of(), offered(view));

		assertEquals(_memo, view.rows(0, 1).get(0).data());
		assertEquals(MetaLabelProvider.INSTANCE.getLabel(_memo), cell(view, RESULT, 0));
		assertEquals(MetaLabelProvider.INSTANCE.getLabel(_item), cell(view, RESULT, 1));
		assertEquals(_memo.tType(), cell(view, TLObject.T_TYPE_ATTR, 0));
		assertEquals(_item.tType(), cell(view, TLObject.T_TYPE_ATTR, 1));
	}

	/** Objects of a single type show their attributes only. */
	public void testObjectsOfOneType() {
		TableView<?> view = show(List.of(_memo, newObject(MEMO, "other")));

		assertEquals(List.of(NAME, SUBJECT), shown(view));
		assertEquals(List.of(), offered(view));
	}

	/**
	 * A column showing different attributes of the types of the result is labelled by all their
	 * labels, whether the result consists of objects only or not.
	 */
	public void testLabelOfAttributesOfTwoTypes() {
		TLObject letter = newObject(LETTER, "letter");
		String memoLabel = text(TLModelI18N.getI18NKey(_memo.tType().getPart(SUBJECT)));
		String letterLabel = text(I18NConstants.SUBSESSION_LOAD);

		assertEquals(memoLabel + TLModelI18N.LABEL_SEPARATOR + letterLabel,
			label(show(List.of(_memo, letter)), SUBJECT));
		assertEquals(letterLabel + TLModelI18N.LABEL_SEPARATOR + memoLabel,
			label(show(List.of("text", letter, _memo)), SUBJECT));
		assertEquals(memoLabel, label(show(List.of(_memo, _item)), SUBJECT));
		assertEquals(letterLabel, label(show(List.of(letter)), SUBJECT));
	}

	private static String label(TableView<?> view, String column) {
		return text(view.column(column).label());
	}

	private static String text(ResKey label) {
		return Resources.getInstance(Locale.ENGLISH).getString(label);
	}

	/**
	 * The result does not request a height of its own: it follows its table, which fills where a
	 * height is offered, and shows all its rows in a scrolling column.
	 */
	public void testFollowsTable() {
		assertNull(_control.scriptingScalarState().get(ReactPanelControl.FILL));
		show(List.of(_memo, _item));
		assertNull(_control.scriptingScalarState().get(ReactPanelControl.FILL));
	}

	/** Among primitive values, the type is displayed as well; a primitive value has an empty cell. */
	public void testObjectsAndPrimitives() {
		TableView<?> view = show(List.of("text", _memo, _item));

		assertEquals(List.of(RESULT, TLObject.T_TYPE_ATTR, NAME, SUBJECT), shown(view).subList(0, 4));
		assertEquals(List.of(), offered(view));

		assertNull(cell(view, TLObject.T_TYPE_ATTR, 0));
		assertEquals(_memo.tType(), cell(view, TLObject.T_TYPE_ATTR, 1));
		assertEquals(_item.tType(), cell(view, TLObject.T_TYPE_ATTR, 2));

		TableView<?> oneType = show(List.of("text", _memo));
		assertEquals(List.of(RESULT, NAME, SUBJECT), shown(oneType));
		assertEquals(List.of(), offered(oneType));
	}

	/** Primitive values are shown in a single column. */
	public void testPrimitivesOnly() {
		TableView<?> view = show(List.of("text", Integer.valueOf(1)));

		assertEquals(List.of(RESULT), shown(view));
		assertEquals(List.of(), offered(view));
	}

	/**
	 * The columns showing the name of an object or a value are wider than the others, in every kind of
	 * result. The name of a type is the attribute it declares as its ID column.
	 */
	public void testWidthOfMainColumns() {
		TLObject titled = newObject(TITLED, "titled");
		int main = ScriptResultControl.MAIN_COLUMN_WIDTH;
		int text = ColumnProviderService.getInstance().defaultWidth(ColumnType.of(_memo.tType().getPart(SUBJECT)));
		assertTrue(text < main);

		for (Object result : List.of(List.of(_memo), List.of(_memo, _item), List.of("text", _memo),
			List.of("text", _memo, _item))) {
			TableView<?> view = show(result);
			assertEquals(main, width(view, NAME));
			assertEquals(text, width(view, SUBJECT));
			if (shown(view).contains(RESULT)) {
				assertEquals(main, width(view, RESULT));
			}
		}
		assertEquals(main, width(show(List.of("text", Integer.valueOf(1))), RESULT));

		TableView<?> declared = show(List.of(titled));
		assertEquals(main, width(declared, SUBJECT));
		assertEquals(text, width(declared, NAME));

		TableView<?> mixed = show(List.of(titled, _memo));
		assertEquals(main, width(mixed, SUBJECT));
		assertEquals(main, width(mixed, NAME));
	}

	private static int width(TableView<?> view, String column) {
		return view.column(column).defaultWidth();
	}

	private TableView<?> show(Object result) {
		_data.set(result);
		for (ReactControl child : _control.displayedChildren()) {
			if (child instanceof TableViewControl<?> table) {
				return table.getView();
			}
		}
		throw new AssertionError("No table is shown.");
	}

	/** The value of the given column in the given row, {@code null} for an empty cell. */
	private static <R> Object cell(TableView<R> view, String column, int index) {
		Row<R> row = view.rows(index, index + 1).get(0);
		return view.column(column).value(row.data());
	}

	private static List<String> shown(TableView<?> view) {
		return view.columns().stream().map(ColumnView::name).toList();
	}

	private static List<String> offered(TableView<?> view) {
		return view.columnOptions().stream().filter(option -> !option.visible()).map(ColumnOption::name).toList();
	}

	/**
	 * Test suite with the model of the displayed objects and the services the table needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestScriptResultControl.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(FieldControlService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, ThemeFactory.Module.INSTANCE)));
	}

}
