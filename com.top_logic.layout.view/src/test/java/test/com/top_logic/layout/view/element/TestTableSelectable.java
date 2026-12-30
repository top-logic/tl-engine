/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.command.ArgumentsProbe;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.table.SelectAllArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.element.AbstractTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@link AbstractTableElement.Config#getSelectable() condition} which rows of a read-only
 * {@code <table>} and {@code <tree-table>} can be selected: a locked row is neither selected nor
 * activated and has no activation button, its row commands stay, and the selection follows the
 * inputs the condition reads.
 *
 * <p>
 * The table displays the rows {@link #A}, {@link #B} and {@link #C}. In the tree, {@link #A} holds
 * the rows {@link #A1} and {@link #A2}, beside {@link #B}.
 * </p>
 */
public class TestTableSelectable extends BasicTestCase {

	private static final String A = "a";

	private static final String A1 = "a1";

	private static final String A2 = "a2";

	private static final String B = "b";

	private static final String C = "c";

	private static final String FOREIGN = "foreign";

	/** Name of the selection channel. */
	private static final String SELECTED = "selected";

	/** Name of the input the condition reads: the row that is locked. */
	private static final String LOCKED = "locked";

	/** Name of the views given inline. */
	private static final String INLINE_VIEW = "inline-selectable.view.xml";

	/** The condition locking the row named by the input. */
	private static final String CONDITION = "<selectable>$row != $locked</selectable>";

	private static final String MULTI = "selection-mode=\"multi\"";

	private static final String CONTENT = """
				<inputs>
					<input channel="locked"/>
					<input channel="selected"/>
				</inputs>
				%s
				<columns>
					<computed-column name="value" type="tl.core:String">
						<value>$row</value>
					</computed-column>
				</columns>
				<row-commands>
					<command class="COMMAND" tooltip-expr='"row"'><action class="PROBE"/></command>
				</row-commands>
				<on-activate class="COMMAND" tooltip-expr='"activate"'><action class="PROBE"/></on-activate>
		""".replace("COMMAND", GenericViewCommand.class.getName()).replace("PROBE", ArgumentsProbe.class.getName());

	private static final String TABLE_VIEW = """
		<view>
			<table selection="selected" rows='["a", "b", "c"]' %s>
		""" + CONTENT + """
			</table>
		</view>
		""";

	private static final String TREE_VIEW = """
		<view>
			<tree-table selection="selected" root='"root"' %s>
				<children>if($node == "root", ["a", "b"], if($node == "a", ["a1", "a2"], []))</children>
		""" + CONTENT + """
			</tree-table>
		</view>
		""";

	private static final String PRESETS = """
		<presets>
			<preset name="all"><label><en>All</en></label></preset>
		</presets>
		""";

	/**
	 * State key of the rows sent.
	 *
	 * @implNote Restated here because {@link TableViewControl} keeps it private.
	 */
	private static final String ROWS = "rows";

	/**
	 * Key of the cells of a row in {@link #ROWS}.
	 *
	 * @implNote Restated here because {@link TableViewControl} keeps it private.
	 */
	private static final String CELLS = "cells";

	private DefaultViewChannel _selected;

	private DefaultViewChannel _locked;

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ArgumentsProbe.reset();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_selected = register(SELECTED);
		_locked = register(LOCKED);
	}

	private DefaultViewChannel register(String name) {
		DefaultViewChannel channel = new DefaultViewChannel(name);
		_context.registerChannel(name, channel);
		return channel;
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		_context = null;
		_selected = null;
		_locked = null;
		super.tearDown();
	}

	/**
	 * Without a condition, every row is selected; with one, a locked row is left out, also of
	 * everything selected at once.
	 */
	public void testLockedRowNotSelected() throws Exception {
		_locked.set(B);
		TableViewControl<?> free = attached(TABLE_VIEW, MULTI, "");
		selectAll(free);
		assertEquals(Set.of(A, B, C), _selected.get());
		free.detach();
		free.cleanupTree();

		_selected.set(null);
		TableViewControl<?> table = attached(TABLE_VIEW, MULTI, CONDITION);
		selectAll(table);
		assertEquals(Set.of(A, C), _selected.get());
		table.selectRow(B);
		assertNull(_selected.get());
	}

	/**
	 * The condition names the row as {@code row-as} says.
	 */
	public void testRowAs() throws Exception {
		TableViewControl<?> table =
			attached("""
				<view>
					<table selection="selected" rows='["a", "b"]' row-as="item" selectable='$item != "a"'>
						<columns>
							<computed-column name="value" type="tl.core:String">
								<value>$item</value>
							</computed-column>
						</columns>
					</table>
				</view>
				""");
		table.selectRow(A);
		assertNull(_selected.get());
		table.selectRow(B);
		assertEquals(B, _selected.get());
	}

	/**
	 * The value the channel holds when the table is created is reduced at once.
	 */
	public void testInitialValueReduced() throws Exception {
		_locked.set(A);
		for (String view : List.of(TABLE_VIEW, TREE_VIEW)) {
			_selected.set(Set.of(A, B, FOREIGN));
			TableViewControl<?> table = attached(view, MULTI, CONDITION);
			assertEquals(Set.of(B, FOREIGN), _selected.get());
			assertEquals(Set.of(B), table.getSelectedKeys());
			table.detach();
			table.cleanupTree();
		}
	}

	/**
	 * A change of the input locks a selected row, which leaves the channel, and gives another one
	 * back.
	 */
	public void testInputChange() throws Exception {
		doTestInputChange("");
	}

	/**
	 * As {@link #testInputChange()} for a table with presets, which are resolved again with every
	 * change of an input.
	 */
	public void testInputChangeWithPresets() throws Exception {
		doTestInputChange(PRESETS);
	}

	private void doTestInputChange(String further) throws Exception {
		for (String view : List.of(TABLE_VIEW, TREE_VIEW)) {
			_locked.set(null);
			_selected.set(null);
			TableViewControl<?> table = attached(view, "", CONDITION + further);
			table.selectRow(A);
			assertEquals(A, _selected.get());

			_locked.set(B);
			assertEquals("Another row is locked.", A, _selected.get());
			assertEquals(Set.of(A), table.getSelectedKeys());

			_locked.set(A);
			assertNull(_selected.get());
			assertEquals(Set.of(), table.getSelectedKeys());

			table.selectRow(B);
			assertEquals("The row is unlocked.", B, _selected.get());
			table.detach();
			table.cleanupTree();
		}
	}

	/**
	 * An input written between building and displaying the table locks a selected row, though the
	 * rows are the same.
	 */
	public void testInputChangedBeforeDisplay() throws Exception {
		for (String view : List.of(TABLE_VIEW, TREE_VIEW)) {
			for (String presets : List.of("", PRESETS)) {
				_locked.set(null);
				TableViewControl<?> table = created(view.formatted("", CONDITION + presets));
				table.selectRow(A);
				String activation = commandColumn(table, 1);
				String button = module(table, A, activation);

				_locked.set(A);
				table.attach();
				assertNull(_selected.get());
				assertEquals(Set.of(), table.getSelectedKeys());
				assertFalse("No activation button.", button.equals(module(table, A, activation)));
				assertEquals(button, module(table, B, activation));
				table.detach();
				table.cleanupTree();
			}
		}
	}

	/**
	 * An input only a column reads, written between building and displaying the table, builds the
	 * cells again.
	 */
	public void testColumnInputChangedBeforeDisplay() throws Exception {
		String content = """
				<columns>
					<computed-column name="value" type="tl.core:String" inputs="locked">
						<value>if($row == $locked, "locked", "free")</value>
					</computed-column>
				</columns>
			""";
		for (String view : List.of(
			"<view><table rows='[\"a\"]'>" + content + "</table></view>",
			"<view><tree-table root='\"root\"'><children>if($node == \"root\", [\"a\"], [])</children>" + content
				+ "</tree-table></view>")) {
			_locked.set(null);
			TableViewControl<?> table = created(view);
			Object before = cell(table, A, "value").get(ChildControl.CONTROL_ID__PROP);
			_locked.set(A);
			table.attach();
			assertFalse("The cell is built again.",
				before.equals(cell(table, A, "value").get(ChildControl.CONTROL_ID__PROP)));
			table.detach();
			table.cleanupTree();
		}
	}

	/**
	 * A condition reading the selection of the table itself comes to rest: a row that is locked
	 * while it is selected cannot be selected.
	 */
	public void testConditionReadingTheOwnSelection() throws Exception {
		for (String view : List.of(TABLE_VIEW, TREE_VIEW)) {
			TableViewControl<?> table =
				attached(view, "", "<selectable>$row != \"a\" || $selected != \"a\"</selectable>");
			table.selectRow(A);
			assertNull(_selected.get());
			assertEquals(Set.of(), table.getSelectedKeys());

			table.selectRow(B);
			assertEquals(B, _selected.get());
			_selected.set(null);
			table.detach();
			table.cleanupTree();
		}
	}

	/**
	 * A locked row shows no activation button, but its row commands; the button appears and
	 * vanishes as the row is unlocked and locked, while the other cells of a table are kept.
	 * Activating a locked row does nothing.
	 */
	public void testActivationButton() throws Exception {
		for (String view : List.of(TABLE_VIEW, TREE_VIEW)) {
			_locked.set(A);
			TableViewControl<?> table = attached(view, "", CONDITION);
			String rowCommand = commandColumn(table, 0);
			String activation = commandColumn(table, 1);
			String button = module(table, B, activation);
			assertFalse(button.equals(module(table, A, activation)));
			assertEquals(button, module(table, A, rowCommand));
			assertEquals(button, module(table, B, rowCommand));

			activate(table, A);
			assertEquals(List.of(), ArgumentsProbe.SEEN);
			assertNull(_selected.get());
			activate(table, B);
			assertEquals(1, ArgumentsProbe.SEEN.size());
			assertEquals(B, _selected.get());

			Object kept = cell(table, A, rowCommand).get(ChildControl.CONTROL_ID__PROP);
			_locked.set(B);
			assertEquals(button, module(table, A, activation));
			assertFalse(button.equals(module(table, B, activation)));
			if (view.equals(TABLE_VIEW)) {
				// A tree is built anew with every change of an input, and its cells with it.
				assertEquals("Other cells stay.", kept,
					cell(table, A, rowCommand).get(ChildControl.CONTROL_ID__PROP));
			}

			ArgumentsProbe.reset();
			_selected.set(null);
			table.detach();
			table.cleanupTree();
		}
	}

	/**
	 * In a tree, a locked row is skipped by the selection of the whole tree, which reaches the rows
	 * below it, and an object below a closed row is not revealed when it is locked.
	 */
	public void testTree() throws Exception {
		_locked.set(A);
		TableViewControl<?> table = attached(TREE_VIEW, MULTI, CONDITION);
		selectAll(table);
		assertEquals(Set.of(A1, A2, B), _selected.get());

		table.getView().setExpanded(A, false);
		_locked.set(A1);
		assertEquals(Set.of(A2, B), _selected.get());
		_selected.set(A1);
		assertNull(_selected.get());
		assertEquals("The locked row is not revealed.", 2, table.getView().rowCount());
	}

	private static void selectAll(TableViewControl<?> control) {
		control.executeCommand(TableViewControl.CMD_SELECT_ALL, Map.of(SelectAllArguments.SELECTED, Boolean.TRUE));
	}

	@SuppressWarnings("unchecked")
	private static void activate(TableViewControl<?> table, String row) {
		((TableViewControl<Object>) table).activate(row);
	}

	private static String commandColumn(TableViewControl<?> table, int index) {
		return table.getView().columns().stream().filter(ColumnView::pinnedEnd).map(ColumnView::name).toList()
			.get(index);
	}

	private static String module(TableViewControl<?> table, String object, String column) throws Exception {
		return (String) cell(table, object, column).get(ChildControl.MODULE__PROP);
	}

	/** The cell of the row of the given object as the client receives it. */
	private static Map<?, ?> cell(TableViewControl<?> table, String object, String column) throws Exception {
		List<Object> objects = table.getView().rows(0, table.getView().rowCount()).stream()
			.<Object> map(Row::data).toList();
		Map<?, ?> state = (Map<?, ?>) JSON.fromString(table.stateAsJSON());
		Map<?, ?> row = (Map<?, ?>) ((List<?>) state.get(ROWS)).get(objects.indexOf(object));
		return (Map<?, ?>) ((Map<?, ?>) row.get(CELLS)).get(column);
	}

	/** The displayed control of the given view with the given attributes and further elements. */
	private TableViewControl<?> attached(String view, String attributes, String elements) throws Exception {
		return attached(view.formatted(attributes, elements));
	}

	private TableViewControl<?> attached(String view) throws Exception {
		TableViewControl<?> result = created(view);
		result.attach();
		return result;
	}

	/** The control of the given view, built and not displayed. */
	private TableViewControl<?> created(String view) throws Exception {
		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, INLINE_VIEW)));
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTableSelectable.class);
		UIElement element = (UIElement) context.getInstance((PolymorphicConfiguration<?>) config.getContent());
		context.checkErrors();
		return (TableViewControl<?>) element.createControl(_context);
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The rows, the columns and the condition are TL-Script expressions, whose compilation
	 *           and evaluation need the application model and the
	 *           {@link com.top_logic.knowledge.service.KnowledgeBase} they are executed against.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTableSelectable.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

}
