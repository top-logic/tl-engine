/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.SelectAllArguments;
import com.top_logic.layout.react.control.table.SelectRowArguments;
import com.top_logic.layout.react.control.table.SelectSubtreeArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Row;
import com.top_logic.util.model.ModelService;

/**
 * Tests the selection of subtrees in a {@code <tree-table selection-mode="multi">}: the checkbox of
 * a row selecting the row and its subtree, the state each row shows, the checkbox of the header,
 * and the {@link TreeTableElement.Config#getSubtreeSelectionFilter() filter} and
 * {@link TreeTableElement.Config#getSubtreeSelectionStop() stop rows} restricting a subtree.
 *
 * <p>
 * The tree: the top-level rows {@link #W} and {@link #V}; {@link #W} holds the row {@link #REJ}
 * the filter rejects, the stop row {@link #STOP} and the {@link #LEAF}; {@link #REJ} holds
 * {@link #REJ1} and {@link #REJ2}; {@link #STOP} holds {@link #S1} and {@link #S2}; {@link #S1}
 * holds {@link #S11} and {@link #S12}; {@link #V} holds {@link #V1}. The top-level rows are open,
 * {@link #REJ} and {@link #STOP} closed.
 * </p>
 */
public class TestTreeTableSubtreeSelection extends BasicTestCase {

	private static final String W = "w";

	private static final String REJ = "rej";

	private static final String REJ1 = "rej1";

	private static final String REJ2 = "rej2";

	private static final String STOP = "stop";

	private static final String S1 = "s1";

	private static final String S11 = "s11";

	private static final String S12 = "s12";

	private static final String S2 = "s2";

	private static final String LEAF = "leaf";

	private static final String V = "v";

	private static final String V1 = "v1";

	/** Name of the selection channel. */
	private static final String SELECTED = "selected";

	/** Name of the channel holding the object the tree is built from. */
	private static final String INPUT = "input";

	/** Name of the views given inline. */
	private static final String INLINE_VIEW = "inline-subtree-selection.view.xml";

	/**
	 * The tree table, its attributes and its scripts filled in.
	 */
	private static final String VIEW = """
		<view>
			<tree-table selection="selected" %s>
				<inputs>
					<input channel="input"/>
				</inputs>
				<root>$input</root>
				<children>if($node == "root", ["w", "v"],
					if($node == "w", ["rej", "stop", "leaf"],
					if($node == "rej", ["rej1", "rej2"],
					if($node == "stop", ["s1", "s2"],
					if($node == "s1", ["s11", "s12"],
					if($node == "v", ["v1"], []))))))</children>
				%s
				<columns>
					<computed-column name="value" type="tl.core:String">
						<value>$row</value>
					</computed-column>
				</columns>
			</tree-table>
		</view>
		""";

	/** The scripts rejecting {@link #REJ} and stopping at {@link #STOP}. */
	private static final String SCRIPTS = """
		<subtree-selection-filter>$row != "rej"</subtree-selection-filter>
		<subtree-selection-stop>$row == "stop"</subtree-selection-stop>
		""";

	/** A flat table selecting several rows. */
	private static final String FLAT_VIEW = """
		<view>
			<table selection="selected" selection-mode="multi" rows='["w", "v"]'>
				<columns>
					<computed-column name="value" type="tl.core:String">
						<value>$row</value>
					</computed-column>
				</columns>
			</table>
		</view>
		""";

	/** The attribute selecting several rows. */
	private static final String MULTI = "selection-mode=\"multi\"";

	/**
	 * State key of how completely the subtrees of the rows sent are selected.
	 *
	 * @implNote Restated here because {@link TableViewControl} keeps it private.
	 */
	private static final String SUBTREE_SELECTION = "subtreeSelection";

	/**
	 * Key of the index of the row of an entry of {@link #SUBTREE_SELECTION}.
	 *
	 * @implNote Restated here because {@link TableViewControl} keeps it private.
	 */
	private static final String ROW_INDEX = "index";

	/**
	 * State key of the indexes of the selected rows among the rows sent.
	 *
	 * @implNote Restated here because {@link TableViewControl} keeps it private.
	 */
	private static final String SELECTED_ROWS = "selectedRows";

	/**
	 * Key of how completely the subtree below a row is selected, in an entry of
	 * {@link #SUBTREE_SELECTION}.
	 *
	 * @implNote Restated here because {@link TableViewControl} keeps it private.
	 */
	private static final String DESCENDANTS = "descendants";

	/**
	 * State key of what the checkbox of the header shows.
	 *
	 * @implNote Restated here because {@link TableViewControl} keeps it private.
	 */
	private static final String SELECT_ALL_STATE = "selectAllState";

	/** State value: nothing selected. */
	private static final String NONE = "none";

	/** State value: partially selected. */
	private static final String SOME = "some";

	/** State value: completely selected. */
	private static final String ALL = "all";

	private DefaultViewChannel _selected;

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_selected = register(SELECTED);
		register(INPUT).set("root");
	}

	private DefaultViewChannel register(String name) {
		DefaultViewChannel channel = new DefaultViewChannel(name);
		_context.registerChannel(name, channel);
		return channel;
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_selected = null;
		super.tearDown();
	}

	/**
	 * (a) The subtree of the root leaves out the rejected row, but not its children, and the rows
	 * below the stop row, but not the stop row - also below closed rows; the channel holds exactly
	 * these objects. (b) The root is then completely selected.
	 */
	public void testSubtreeRespectsFilterAndStop() throws Exception {
		TableViewControl<?> control = control(MULTI, SCRIPTS);
		assertEquals(List.of(W, REJ, STOP, LEAF, V, V1), rows(control));

		selectSubtree(control, W, true);

		Set<Object> expected = Set.of(W, REJ1, REJ2, STOP, LEAF);
		assertEquals(expected, control.getSelectedKeys());
		assertEquals(expected, channelObjects());
		assertState(control, W, true, ALL);
	}

	/**
	 * (c) The rejected row and a row below the stop row are selected on their own, and the root
	 * stays completely selected. (d) The subtree of a row below the stop row is selected as
	 * anywhere else. (f) Deselecting the subtree of the root takes everything below it out of the
	 * selection, the rows selected on their own and below the stop row included.
	 */
	public void testSingleRowsAndDeselection() throws Exception {
		TableViewControl<?> control = control(MULTI, SCRIPTS);
		selectSubtree(control, W, true);

		toggleRow(control, REJ);
		expand(control, STOP);
		toggleRow(control, S1);
		assertEquals(Set.of(W, REJ, REJ1, REJ2, STOP, S1, LEAF), control.getSelectedKeys());
		assertState(control, W, true, ALL);

		selectSubtree(control, S1, true);
		assertEquals(Set.of(W, REJ, REJ1, REJ2, STOP, S1, S11, S12, LEAF), control.getSelectedKeys());
		assertEquals(control.getSelectedKeys(), channelObjects());
		assertState(control, S1, true, ALL);
		assertState(control, W, true, ALL);

		selectSubtree(control, W, false);
		assertEquals(Set.of(), control.getSelectedKeys());
		assertEquals(Set.of(), channelObjects());
		assertState(control, W, false, NONE);
	}

	/**
	 * (e) The subtree of the stop row is the stop row alone.
	 */
	public void testSubtreeOfStopRow() throws Exception {
		TableViewControl<?> control = control(MULTI, SCRIPTS);

		selectSubtree(control, STOP, true);

		assertEquals(Set.of(STOP), control.getSelectedKeys());
		assertEquals(Set.of(STOP), channelObjects());
		assertState(control, STOP, true, ALL);
		assertState(control, W, false, SOME);
	}

	/**
	 * (g) The checkbox of the root cycles through selecting the row, its subtree, deselecting the
	 * row and its subtree; a row without counting rows below it - the stop row, a leaf - is
	 * completely selected with its first click and deselected with its second.
	 */
	public void testClickCycle() throws Exception {
		TableViewControl<?> control = control(MULTI, SCRIPTS);
		assertState(control, W, false, NONE);

		clickCheckbox(control, W);
		assertEquals(Set.of(W), control.getSelectedKeys());
		assertState(control, W, true, NONE);

		clickCheckbox(control, W);
		assertEquals(Set.of(W, REJ1, REJ2, STOP, LEAF), control.getSelectedKeys());
		assertState(control, W, true, ALL);

		clickCheckbox(control, W);
		assertEquals(Set.of(REJ1, REJ2, STOP, LEAF), control.getSelectedKeys());
		assertState(control, W, false, ALL);

		clickCheckbox(control, W);
		assertEquals(Set.of(), control.getSelectedKeys());
		assertState(control, W, false, NONE);

		for (String row : List.of(STOP, LEAF)) {
			clickCheckbox(control, row);
			assertEquals(Set.of(row), control.getSelectedKeys());
			assertState(control, row, true, ALL);

			clickCheckbox(control, row);
			assertEquals(Set.of(), control.getSelectedKeys());
			assertState(control, row, false, NONE);
		}
	}

	/**
	 * (h) The checkbox of the header selects what the subtree selections of the top-level rows
	 * select, and then shows all of them selected; deselecting clears the selection.
	 */
	public void testHeaderSelectsTheTree() throws Exception {
		TableViewControl<?> control = control(MULTI, SCRIPTS);
		assertEquals(NONE, state(control).get(SELECT_ALL_STATE));

		selectAll(control, true);
		assertEquals(Set.of(W, REJ1, REJ2, STOP, LEAF, V, V1), control.getSelectedKeys());
		assertEquals(control.getSelectedKeys(), channelObjects());
		assertEquals(ALL, state(control).get(SELECT_ALL_STATE));

		toggleRow(control, V1);
		assertEquals(SOME, state(control).get(SELECT_ALL_STATE));

		expand(control, STOP);
		toggleRow(control, S1);
		selectAll(control, false);
		assertEquals(Set.of(), control.getSelectedKeys());
		assertEquals(NONE, state(control).get(SELECT_ALL_STATE));
	}

	/**
	 * (i) Without the scripts, every row counts.
	 */
	public void testEveryRowWithoutScripts() throws Exception {
		TableViewControl<?> control = control(MULTI, "");

		selectSubtree(control, W, true);

		assertEquals(Set.of(W, REJ, REJ1, REJ2, STOP, S1, S11, S12, S2, LEAF), control.getSelectedKeys());
		assertState(control, W, true, ALL);
	}

	/**
	 * In a tree that cannot be expanded completely, a closed row counts as a leaf: the subtree of a
	 * row ends there, and the state of a row reflects the rows loaded and opened.
	 */
	public void testClosedRowOfNonFiniteTreeIsALeaf() throws Exception {
		TableViewControl<?> control = control(MULTI + " canExpandAll=\"false\"", "");

		selectSubtree(control, W, true);
		assertEquals(Set.of(W, REJ, STOP, LEAF), control.getSelectedKeys());
		assertState(control, W, true, ALL);
		assertState(control, REJ, true, ALL);

		expand(control, REJ);
		assertState(control, REJ, true, NONE);
		assertState(control, W, true, SOME);

		selectAll(control, true);
		assertEquals(Set.of(W, REJ, REJ1, REJ2, STOP, LEAF, V, V1), control.getSelectedKeys());
	}

	/**
	 * (j) A tree table selecting one row and a flat table offer no subtree selection.
	 */
	public void testNoSubtreeSelectionElsewhere() throws Exception {
		TableViewControl<?> single = control("", SCRIPTS);
		assertFalse(single.hasSubtreeSelection());
		assertNull(state(single).get(SUBTREE_SELECTION));
		selectSubtree(single, W, true);
		assertEquals(Set.of(), single.getSelectedKeys());

		TableViewControl<?> flat = (TableViewControl<?>) element(FLAT_VIEW).createControl(_context);
		assertFalse(flat.hasSubtreeSelection());
		assertNull(state(flat).get(SUBTREE_SELECTION));
		selectSubtree(flat, W, true);
		assertEquals(Set.of(), flat.getSelectedKeys());
	}

	/**
	 * Clicks the checkbox of the row of the given object, as the client does: with some of the rows
	 * below it selected, the click toggles the row; with none, it selects the row - or its subtree
	 * where the row is selected already; with all, it deselects the row - or its subtree where the
	 * row is not selected.
	 */
	private void clickCheckbox(TableViewControl<?> control, String object) {
		String descendants = (String) entry(control, object).get(DESCENDANTS);
		boolean selected = control.getSelectedKeys().contains(object);
		if (NONE.equals(descendants) && selected) {
			selectSubtree(control, object, true);
		} else if (ALL.equals(descendants) && !selected) {
			selectSubtree(control, object, false);
		} else {
			toggleRow(control, object);
		}
	}

	/**
	 * Asserts what the client learns about the row of the given object to draw its checkbox:
	 * whether the row is selected itself, and how completely the rows of its subtree below it are
	 * selected.
	 */
	private static void assertState(TableViewControl<?> control, String object, boolean selected,
			String descendants) {
		Map<?, ?> entry = entry(control, object);
		List<?> selectedRows = (List<?>) state(control).get(SELECTED_ROWS);
		assertNotNull("No selected rows.", selectedRows);
		assertEquals("Selection of " + object, selected,
			selectedRows.stream().anyMatch(index -> ((Number) index).intValue() == rows(control).indexOf(object)));
		assertEquals("Descendants of " + object, descendants, entry.get(DESCENDANTS));
	}

	/** The entry of {@link #SUBTREE_SELECTION} of the displayed row of the given object. */
	private static Map<?, ?> entry(TableViewControl<?> control, String object) {
		int index = rows(control).indexOf(object);
		assertTrue("No row displayed for " + object, index >= 0);
		List<?> entries = (List<?>) state(control).get(SUBTREE_SELECTION);
		assertNotNull("No subtree selection state.", entries);
		for (Object entry : entries) {
			Map<?, ?> map = (Map<?, ?>) entry;
			if (((Number) map.get(ROW_INDEX)).intValue() == index) {
				return map;
			}
		}
		throw new AssertionError("No subtree selection state of " + object);
	}

	private static void toggleRow(TableViewControl<?> control, String object) {
		control.executeCommand(TableViewControl.CMD_SELECT,
			Map.of(SelectRowArguments.ROW_ID, rowId(control, object),
				SelectRowArguments.CTRL_KEY, Boolean.TRUE,
				SelectRowArguments.SHIFT_KEY, Boolean.FALSE));
	}

	private static void selectSubtree(TableViewControl<?> control, String object, boolean selected) {
		control.executeCommand(TableViewControl.CMD_SELECT_SUBTREE,
			Map.of(SelectSubtreeArguments.ROW_ID, rowId(control, object),
				SelectSubtreeArguments.SELECTED, Boolean.valueOf(selected)));
	}

	private static void selectAll(TableViewControl<?> control, boolean selected) {
		control.executeCommand(TableViewControl.CMD_SELECT_ALL,
			Map.of(SelectAllArguments.SELECTED, Boolean.valueOf(selected)));
	}

	private static void expand(TableViewControl<?> control, String object) {
		control.executeCommand(TableViewControl.CMD_EXPAND,
			Map.of(ExpandArguments.ROW_ID, rowId(control, object), ExpandArguments.EXPANDED, Boolean.TRUE));
	}

	/** The id the table displays the row of the given object under. */
	private static String rowId(TableViewControl<?> control, String object) {
		int index = rows(control).indexOf(object);
		assertTrue("No row displayed for " + object, index >= 0);
		return control.rowIdAt(index);
	}

	/** The objects of the displayed rows, in display order. */
	private static List<Object> rows(TableViewControl<?> control) {
		List<Object> result = new ArrayList<>();
		for (Row<?> row : control.getView().rows(0, control.getView().rowCount())) {
			result.add(row.data());
		}
		return result;
	}

	/** The objects the selection channel holds. */
	private Set<Object> channelObjects() {
		Object value = _selected.get();
		if (value == null) {
			return Set.of();
		}
		if (value instanceof Collection<?> collection) {
			return Set.copyOf(collection);
		}
		return Set.of(value);
	}

	/** The control of the tree table with the given attributes and scripts. */
	private TableViewControl<?> control(String attributes, String scripts) throws ConfigurationException {
		return (TableViewControl<?>) element(VIEW.formatted(attributes, scripts)).createControl(_context);
	}

	/** The element of the given view. */
	private static UIElement element(String view) throws ConfigurationException {
		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, INLINE_VIEW)));
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTreeTableSubtreeSelection.class);
		UIElement result = (UIElement) context.getInstance((PolymorphicConfiguration<?>) config.getContent());
		context.checkErrors();
		return result;
	}

	/** The state of the given control as the client parses it. */
	private static Map<?, ?> state(TableViewControl<?> control) {
		String json = control.stateAsJSON();
		try {
			return (Map<?, ?>) JSON.fromString(json);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + json, ex);
		}
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The tree, the columns and the scripts are TL-Script expressions, whose compilation
	 *           and evaluation need the application model and the
	 *           {@link com.top_logic.knowledge.service.KnowledgeBase} they are executed against.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTreeTableSubtreeSelection.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE));
	}

}
