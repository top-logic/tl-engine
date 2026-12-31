/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.model.CommittedModelChanges.ScopedReactContext;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Row;

/**
 * Tests that a table or tree table never draws the row of a deleted object, whichever of the
 * channels computed from the same objects is declared first: the one of the rows or the one only
 * the cells read.
 */
public class TestDeletedRowRedraw extends AbstractModelAccessTest {

	/** Name of the view under test. */
	private static final String INLINE_VIEW = "test-deleted-row.view.xml";

	private static final String FIRST = "first";

	private static final String SECOND = "second";

	private static final String THIRD = "third";

	/** Name of the channel read by nothing but the feature under test. */
	private static final String TERM = "term";

	private static final String INDEX_CHANNEL = "<derived-channel name='index' inputs='lines'"
		+ " expr=\"$lines.indexBy(line -> $line['row'])\"/>";

	private static final String ROWS_CHANNEL = "<derived-channel name='rows' inputs='lines'"
		+ " expr=\"$lines.map(line -> $line['row'])\"/>";

	/** Expression yielding the projects of the test. */
	private static final String PROJECTS = "all(`" + qualified(PROJECT) + "`).filter(p -> ['" + FIRST + "', '"
		+ SECOND + "', '" + THIRD + "'].containsElement($p.get(`" + qualified(PROJECT) + "#" + NAME + "`)))";

	/** Column that exists while there are all projects of the test. */
	private static final String OPTIONAL_COLUMN = "<computed-column name='optional' type='tl.core:String'"
		+ " exists-if=\"" + PROJECTS + ".size() == 3\"><value>$row.get(`" + qualified(PROJECT) + "#" + NAME
		+ "`)</value></computed-column>";

	/** Declaration of the channel {@link #TERM} yielding one value before the deletion, another after it. */
	private static final String TERM_CHANNEL = "<channel name='" + TERM + "' inputs='lines'"
		+ " init=\"if($lines.size() == 3, '%s', '%s')\"/>";

	/** Column whose existence reads a channel no cell reads. */
	private static final String CHANNEL_COLUMN = "<computed-column name='conditional' type='tl.core:String'"
		+ " exists-if=\"$" + TERM + " == '%s'\" inputs='" + TERM + "'><value>$row.get(`" + qualified(PROJECT) + "#"
		+ NAME + "`)</value></computed-column>";

	/** Drag source following a channel the table does not read. */
	private static final String DRAG = "<drag kind='x' inputs='" + TERM + "'><executability>"
		+ "<disabled-if expr=\"if($" + TERM + " == 'before', #('no'@en), null)\"/></executability></drag>";

	private static final String COLUMNS = "<columns><column attribute='" + NAME + "'/>"
		+ "<computed-column name='balance' type='tl.core:String' inputs='index'>"
		+ "<value>$index[$row]['balance'] + ' ' + $row.get(`" + qualified(PROJECT) + "#" + NAME + "`)</value>"
		+ "</computed-column></columns>";

	private static final String TABLE =
		"<table inputs='rows' rows='$rows' selection='selected'>" + COLUMNS + "</table>";

	private static final String TREE_TABLE = "<tree-table types='" + qualified(PROJECT)
		+ "' inputs='rows' root='0' selection='selected'>"
		+ "<children>if($node == 0, $rows, [])</children>" + COLUMNS + "</tree-table>";

	private static final String ROW_EDIT_TABLE =
		withAttributes(TABLE, "types='" + qualified(PROJECT) + "' row-edit='SELECTED'");

	private static final String ROW_EDIT_TREE_TABLE = withAttributes(TREE_TABLE, "row-edit='SELECTED'");

	/** The children of the root object are read from a channel, none is computed for any other object. */
	private static final String ROOT_AND_CHILDREN =
		"<root>$root</root><children>if($root != null &amp;&amp; $node == $root, $children, [])</children>";

	private static final String ROOT_TREE_TABLE = "<tree-table types='" + qualified(ITEM)
		+ "' inputs='root, children' selection='selected'>" + ROOT_AND_CHILDREN
		+ "<columns><column attribute='" + NAME + "'/></columns></tree-table>";

	private GlobalModelEventForwarder _scope;

	private List<TLObject> _projects;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = CommittedModelChanges.modelScope();
		_projects = new ArrayList<>();
		for (String name : List.of(FIRST, SECOND, THIRD)) {
			_projects.add(newObject(qualified(PROJECT), name));
		}
		_scope.synthesizeModelEvents();
	}

	@Override
	protected void tearDown() throws Exception {
		_projects = null;
		_scope = null;
		super.tearDown();
	}

	/**
	 * Tests a table whose cell channel is declared before the channel of its rows.
	 */
	public void testTableCellChannelFirst() throws Exception {
		checkDeletion(INDEX_CHANNEL + ROWS_CHANNEL, TABLE);
	}

	/**
	 * Tests a table whose cell channel is declared after the channel of its rows.
	 */
	public void testTableRowChannelFirst() throws Exception {
		checkDeletion(ROWS_CHANNEL + INDEX_CHANNEL, TABLE);
	}

	/**
	 * Tests a tree table whose cell channel is declared before the channel its nodes are read from.
	 */
	public void testTreeTableCellChannelFirst() throws Exception {
		checkDeletion(INDEX_CHANNEL + ROWS_CHANNEL, TREE_TABLE);
	}

	/**
	 * Tests a tree table whose cell channel is declared after the channel its nodes are read from.
	 */
	public void testTreeTableRowChannelFirst() throws Exception {
		checkDeletion(ROWS_CHANNEL + INDEX_CHANNEL, TREE_TABLE);
	}

	/**
	 * Tests a table and a tree table one of whose columns ceases to exist with the deletion: the
	 * change of the columns, which draws the cells anew as well, finds the deleted row gone.
	 */
	public void testColumnCeasesToExist() throws Exception {
		for (String element : List.of(TABLE, TREE_TABLE)) {
			checkDeletion(INDEX_CHANNEL + ROWS_CHANNEL,
				element.replace("</columns>", OPTIONAL_COLUMN + "</columns>"));
			_projects.set(1, newObject(qualified(PROJECT), SECOND));
			_scope.synthesizeModelEvents();
		}
	}

	/**
	 * Tests a table and a tree table whose rows are computed from both channels, so that the change of
	 * the first one reads them from the second one still holding the deleted object.
	 */
	public void testRowsReadBothChannels() throws Exception {
		for (String element : List.of(TABLE, TREE_TABLE)) {
			checkDeletion(INDEX_CHANNEL + ROWS_CHANNEL, element.replace("inputs='rows'", "inputs='index, rows'"));
			_projects.set(1, newObject(qualified(PROJECT), SECOND));
			_scope.synthesizeModelEvents();
		}
	}

	/**
	 * Tests a table and a tree table whose rows are edited one by one, while no row is being edited.
	 */
	public void testRowEditTable() throws Exception {
		checkDeletion(INDEX_CHANNEL + ROWS_CHANNEL, ROW_EDIT_TABLE);
		_projects.set(1, newObject(qualified(PROJECT), SECOND));
		_scope.synthesizeModelEvents();
		checkDeletion(INDEX_CHANNEL + ROWS_CHANNEL, ROW_EDIT_TREE_TABLE);
	}

	/**
	 * Tests tables whose search term changes with the deletion.
	 */
	public void testSearchTerm() throws Exception {
		// The first term finds all projects, the second one the remaining projects.
		checkRedraw(TERM_CHANNEL.formatted("balance", "r"),
			element -> withAttributes(element, "filter-bar='true' search-term='" + TERM + "'"));
	}

	/**
	 * Tests tables whose active preset changes with the deletion.
	 */
	public void testActivePreset() throws Exception {
		checkRedraw(TERM_CHANNEL.formatted("before", "after"),
			element -> withContent(withAttributes(element, "filter-bar='true' active-preset='" + TERM + "'"),
				"<presets><preset name='before'/><preset name='after'>"
					+ "<criterion column='" + NAME + "' expr=\"'r'\"/></preset></presets>"));
	}

	/**
	 * Tests tables with a column that begins or ceases to exist with the change of a channel no cell
	 * reads.
	 */
	public void testColumnExistence() throws Exception {
		for (String value : List.of("before", "after")) {
			checkRedraw(TERM_CHANNEL.formatted("before", "after"),
				element -> element.replace("</columns>", CHANNEL_COLUMN.formatted(value) + "</columns>"));
		}
	}

	/**
	 * Tests tables whose rows become draggable with the deletion.
	 */
	public void testDrag() throws Exception {
		for (String element : List.of(TABLE, TREE_TABLE)) {
			checkOrders(TERM_CHANNEL.formatted("before", "after"), withContent(element, DRAG));
		}
	}

	/**
	 * Checks a table and a tree table, read-only and editing its rows one by one.
	 *
	 * @param termChannel
	 *        The declaration of the channel {@link #TERM}.
	 * @param feature
	 *        Lets the given table read the channel.
	 */
	private void checkRedraw(String termChannel, UnaryOperator<String> feature) throws Exception {
		for (String element : List.of(TABLE, TREE_TABLE, ROW_EDIT_TABLE, ROW_EDIT_TREE_TABLE)) {
			checkOrders(termChannel, feature.apply(element));
		}
	}

	/**
	 * Checks the deletion with the given channel changing before and after the one of the rows.
	 */
	private void checkOrders(String termChannel, String element) throws Exception {
		for (String channels : List.of(termChannel + INDEX_CHANNEL + ROWS_CHANNEL,
			ROWS_CHANNEL + INDEX_CHANNEL + termChannel)) {
			checkDeletion(channels, element);
			_projects.set(1, newObject(qualified(PROJECT), SECOND));
			_scope.synthesizeModelEvents();
		}
	}

	/**
	 * Tests tree tables and a tree whose root object is deleted, while each of the channels deciding
	 * about columns, filters and dragging changes before and after the one of the root object.
	 */
	public void testRootDeleted() throws Exception {
		checkRootDeleted(withAttributes(ROOT_TREE_TABLE, "filter-bar='true' search-term='" + TERM + "'"), "i", "r");
		checkRootDeleted(
			withContent(withAttributes(ROOT_TREE_TABLE, "filter-bar='true' active-preset='" + TERM + "'"),
				"<presets><preset name='before'/><preset name='after'>"
					+ "<criterion column='" + NAME + "' expr=\"'r'\"/></preset></presets>"),
			"before", "after");
		for (String value : List.of("before", "after")) {
			checkRootDeleted(
				ROOT_TREE_TABLE.replace("</columns>", CHANNEL_COLUMN.formatted(value).replace(qualified(PROJECT), qualified(ITEM))
					+ "</columns>"),
				"before", "after");
		}
		checkRootDeletions(withContent(ROOT_TREE_TABLE, DRAG), "before", "after");
		// The channel only the cells read.
		checkRootDeleted(ROOT_TREE_TABLE.replace("</columns>", "<computed-column name='cell' type='tl.core:String'"
			+ " inputs='" + TERM + "'><value>$" + TERM + "</value></computed-column></columns>"), "before", "after");
	}

	/**
	 * Tests a <code>tree</code> whose nodes become draggable with the deletion of its root object.
	 */
	public void testRootOfTreeDeleted() throws Exception {
		checkRootDeletions("<tree inputs='root, children' selection='selected'>" + ROOT_AND_CHILDREN
			+ DRAG.replace("</drag>", "<node-executability><disabled-if expr=\"if($node.get(`" + qualified(ITEM) + "#"
				+ NAME + "`) == 'none', #('no'@en), null)\"/></node-executability></drag>")
			+ "</tree>", "before", "after");
	}

	/**
	 * Tests a <code>data-grid</code> whose cards become draggable with the deletion of the object
	 * naming them and of a card.
	 */
	public void testDragOfCards() throws Exception {
		checkRootDeletions("<data-grid inputs='root, children' items='if($root != null, $children, [])'"
			+ " columns=\"['x']\" column=\"'x'\" element-as='p' element-channel='element' selection='selected'>"
			+ "<card><text input='element'/></card>" + DRAG + "</data-grid>", "before", "after");
	}

	private void checkRootDeleted(String element, String before, String after) throws Exception {
		checkRootDeletions(element, before, after);
		checkRootDeletions(withAttributes(element, "row-edit='SELECTED'"), before, after);
	}

	/**
	 * Checks the deletion of the root object, with and without a part and a living object below it.
	 */
	private void checkRootDeletions(String element, String before, String after) throws Exception {
		for (boolean termFirst : new boolean[] { true, false }) {
			for (boolean parts : new boolean[] { true, false }) {
				for (boolean living : new boolean[] { true, false }) {
					if (parts || living) {
						checkRootDeletion(element, before, after, termFirst, parts, living);
					}
				}
			}
		}
	}

	private void checkRootDeletion(String element, String before, String after, boolean termFirst, boolean parts,
			boolean living) throws Exception {
		String message = "term first: " + termFirst + ", parts: " + parts + ", living: " + living + ": " + element;
		becomeUser(_root);
		TLObject rootObject = newObject(qualified(STEP), "root");
		TLObject part = newObject(qualified(ITEM), "first");
		TLObject other = newObject(qualified(ITEM), "third");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			rootObject.tUpdateByName(ITEMS, List.of(part));
			tx.commit();
		}
		_scope.synthesizeModelEvents();

		DefaultViewContext context = new DefaultViewContext(new ScopedReactContext(_scope));
		List<TLObject> children = new ArrayList<>();
		if (parts) {
			children.add(part);
		}
		if (living) {
			children.add(other);
		}
		DefaultViewChannel root = channel(context, "root", rootObject);
		channel(context, "children", children);
		DefaultViewChannel term = channel(context, TERM, before);
		DefaultViewChannel selected = channel(context, "selected", null);

		ReactControl control = (ReactControl) parseView("<view>" + element + "</view>").createControl(context);
		AssertNoErrorLogListener errors = new AssertNoErrorLogListener(false);
		errors.activate();
		control.attach();
		try {
			assertEquals(message, children, objects(control));
			selected.set(children.get(0));

			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				rootObject.tDelete();
				tx.commit();
			}
			assertFalse(part.tValid());

			if (termFirst) {
				term.set(after);
				control.stateAsJSON();
				if (!element.contains("row-edit")) {
					assertEquals(message, living ? List.of(other) : List.of(), objects(control));
				}
				assertEquals(message, parts ? null : other, selected.get());
				if (!element.contains("row-edit") && element.startsWith("<tree-table")) {
					assertEquals(message, parts ? 0 : 1, find(control).getSelectedKeys().size());
				}
				root.set(null);
			} else {
				root.set(null);
				control.stateAsJSON();
				assertEquals(message, List.of(), objects(control));
				term.set(after);
			}
			_scope.synthesizeModelEvents();

			control.stateAsJSON();
			assertEquals(message, List.of(), objects(control));
			errors.assertNoErrorLogged(message);
		} finally {
			errors.deactivate();
			control.cleanupTree();
		}
	}

	private static DefaultViewChannel channel(DefaultViewContext context, String name, Object value) {
		DefaultViewChannel result = new DefaultViewChannel(name);
		result.set(value);
		context.registerChannel(name, result);
		return result;
	}

	/** The objects displayed by the table or the tree in the given control. */
	private static List<Object> objects(ReactControl control) {
		List<Object> result = new ArrayList<>();
		if (control instanceof ReactTreeControl tree) {
			tree.scriptingItems().forEach(item -> result.add(item.object()));
			return result;
		}
		if (control instanceof ReactDataGridControl grid) {
			grid.scriptingItems().forEach(item -> result.add(item.object()));
			return result;
		}
		if (control instanceof TableViewControl<?> table) {
			for (Row<?> row : table.getView().rows(0, table.getView().rowCount())) {
				result.add(TLObjectOverlay.originalObject(row.data()));
			}
			return result;
		}
		control.displayedChildren().forEach(child -> result.addAll(objects(child)));
		return result;
	}

	private static ViewElement parseView(String view) throws Exception {
		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, INLINE_VIEW)));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestDeletedRowRedraw.class);
		ViewElement result = (ViewElement) instantiation.getInstance(config);
		instantiation.checkErrors();
		return result;
	}

	private static String withAttributes(String element, String attributes) {
		return element.replaceFirst(" ", " " + attributes + " ");
	}

	private static String withContent(String element, String content) {
		int end = element.lastIndexOf("</");
		return element.substring(0, end) + content + element.substring(end);
	}

	private void checkDeletion(String channels, String element) throws Exception {
		becomeUser(_root);
		String view = "<view><channels><channel name='selected'/>"
			+ "<derived-channel name='lines' observed-types='" + qualified(PROJECT) + "'"
			+ " expr=\"" + PROJECTS
			+ ".sort(comparator(p -> $p.get(`" + qualified(PROJECT) + "#" + NAME + "`)))"
			+ ".map(p -> {'row': $p, 'balance': 'balance'})\"/>"
			+ channels + "</channels>" + element + "</view>";
		ViewElement viewElement = parseView(view);

		DefaultViewContext context = new DefaultViewContext(new ScopedReactContext(_scope));
		DefaultViewChannel selected = new DefaultViewChannel("selected");
		context.registerChannel("selected", selected);
		ReactControl root = (ReactControl) viewElement.createControl(context);
		AssertNoErrorLogListener errors = new AssertNoErrorLogListener(false);
		errors.activate();
		root.attach();
		try {
			TableViewControl<?> table = find(root);
			assertEquals(List.of(FIRST, SECOND, THIRD), names(table));
			root.stateAsJSON();
			selected.set(_projects.get(1));
			assertEquals(1, table.getSelectedKeys().size());

			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				_projects.get(1).tDelete();
				tx.commit();
			}
			_scope.synthesizeModelEvents();

			// A table editing its rows is built anew.
			table = find(root);
			assertEquals(List.of(FIRST, THIRD), names(table));
			assertEquals("The deleted row left the selection.", Set.of(), table.getSelectedKeys());
			assertNull(selected.get());
			root.stateAsJSON();
			errors.assertNoErrorLogged("Displaying the rows after a deletion: " + channels + element);
		} finally {
			errors.deactivate();
			root.cleanupTree();
		}
	}

	private static List<Object> names(TableViewControl<?> table) {
		List<Object> result = new ArrayList<>();
		for (Row<?> row : table.getView().rows(0, table.getView().rowCount())) {
			Object object = row.data();
			result.add(((TLObject) object).tValueByName(NAME));
		}
		return result;
	}

	private static TableViewControl<?> find(ReactControl control) {
		TableViewControl<?>[] result = { null };
		visit(control, result);
		assertNotNull("The view displays a table.", result[0]);
		return result[0];
	}

	private static void visit(ReactControl control, TableViewControl<?>[] result) {
		if (control instanceof TableViewControl<?> table) {
			result[0] = table;
			return;
		}
		control.displayedChildren().forEach(child -> visit(child, result));
	}

	/**
	 * Test suite with the test model of {@link AbstractModelAccessTest} and the services building
	 * the columns of a table and their cells.
	 */
	public static Test suite() {
		return suiteWith(TestDeletedRowRedraw.class, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
