/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.basic.AbstractCommandModel;
import com.top_logic.layout.basic.AbstractControlBase;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.basic.DefaultPopupMenuModel;
import com.top_logic.layout.basic.PopupMenuModel;
import com.top_logic.layout.basic.contextmenu.ElementContextMenuNaming.ContextMenuName;
import com.top_logic.layout.basic.contextmenu.menu.Menu;
import com.top_logic.layout.form.control.ButtonControl;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.form.popupmenu.PopupCommandNaming;
import com.top_logic.layout.scripting.action.CommandExecution;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.recorder.ref.TreeLabelPathNaming.TreeLabelPathName;
import com.top_logic.layout.scripting.recorder.ref.ui.FuzzyComponentNaming;
import com.top_logic.layout.scripting.recorder.ref.ui.form.DefaultFormMemberNaming;
import com.top_logic.layout.scripting.recorder.ref.ui.table.LabeledTableRowNaming;
import com.top_logic.layout.scripting.recorder.ref.value.object.CompactLabelPath;
import com.top_logic.layout.scripting.runtime.GlobalVariableStore;
import com.top_logic.layout.scripting.runtime.action.CommandExecutionOp;
import com.top_logic.layout.scripting.util.ActionResourceProvider;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.component.DefaultTableDataName;
import com.top_logic.layout.table.control.TableControl;
import com.top_logic.layout.table.model.ObjectTableModel;
import com.top_logic.layout.table.tree.TreeTableData;
import com.top_logic.layout.tree.TreeControl;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.layout.tree.TreeDataName;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeNode;
import com.top_logic.layout.tree.model.DefaultTreeTableModel.DefaultTreeTableNode;
import com.top_logic.layout.tree.renderer.ConfigurableTreeContentRenderer;
import com.top_logic.layout.tree.renderer.ConfigurableTreeRenderer;
import com.top_logic.layout.tree.renderer.DefaultTreeImageProvider;
import com.top_logic.layout.tree.renderer.DefaultTreeRenderer;
import com.top_logic.mig.html.DefaultResourceProvider;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.util.TLContext;

/**
 * Tests that an entry of the context menu of a table row or a tree node has a name that is resolved
 * to the same entry.
 * 
 * @see ElementContextMenuNaming
 * @see PopupCommandNaming
 */
@SuppressWarnings("javadoc")
public class TestElementContextMenuNaming extends AbstractElementContextMenuTest {

	public void testTable() {
		TableData table = table("first", "second", "third");
		TableControl control = control(table);

		assertReplayed(control, table, rowId(control, 1), "second");
	}

	public void testTreeTable() {
		TreeTableData table = treeTable();
		TableControl control = control(table);
		DefaultTreeTableNode root = (DefaultTreeTableNode) table.getTree().getRoot();
		DefaultTreeTableNode a = root.getChildAt(0);
		a.setExpanded(true);
		DefaultTreeTableNode a2 = a.getChildAt(1);

		assertReplayed(control, table, rowId(control, table.getTableModel().getRowOfObject(a2)), a2);
	}

	public void testTree() {
		TreeData tree = tree(DefaultTreeRenderer.INSTANCE, "a", "b");
		TreeControl control = control(tree);
		DefaultMutableTLTreeNode node = root(tree).getChildAt(1);

		assertReplayed(control, tree, control.getNodeId(node), node);
	}

	/** Nodes with the same label are distinguished by their business objects. */
	public void testNodesWithSameLabel() {
		Object first = globalObject("first");
		Object second = globalObject("second");

		TreeData tree = tree(new ConfigurableTreeRenderer(HTMLConstants.DIV, HTMLConstants.DIV,
			new ConfigurableTreeContentRenderer(SAME_LABEL, DefaultTreeImageProvider.INSTANCE)), first, second);
		TreeControl control = control(tree);
		DefaultMutableTLTreeNode node = root(tree).getChildAt(1);
		assertReplayed(control, tree, control.getNodeId(node), node);

		TreeTableData table = treeTable(Map.of("root", List.of(first, second)), SAME_LABEL);
		TableControl tableControl = control(table);
		DefaultTreeTableNode row = ((DefaultTreeTableNode) table.getTree().getRoot()).getChildAt(1);
		assertReplayed(tableControl, table, rowId(tableControl, table.getTableModel().getRowOfObject(row)), row);
	}

	/** The rows of a grid are the form groups with the fields of the row. */
	public void testFormRows() {
		FormContext form = new FormContext("grid", ResPrefix.forTest("grid"));
		List<FormGroup> rows = new ArrayList<>();
		for (String name : List.of("first", "second")) {
			FormGroup row = new FormGroup(name, ResPrefix.forTest("row"));
			form.addMember(row);
			rows.add(row);
		}
		TableData table = table(new DefaultResourceProvider() {
			@Override
			public String getLabel(Object object) {
				return ((FormGroup) object).getName();
			}
		}, rows);
		TableControl control = control(table);

		assertReplayed(control, table, rowId(control, 1), rows.get(1));
	}

	/** Only the entry that is found by its label has a name. */
	public void testSameEntryLabels() {
		TableControl control = control(table("first", "second"));
		List<CommandModel> entries = List.of(new TestCommand("first"), new TestCommand("second"));
		_menu = () -> entries;
		List<ButtonControl> buttons = buttons(control, rowId(control, 1));

		ModelName name = ModelResolver.buildModelNameIfAvailable(buttons.get(0).getModel()).get();
		execute(name);
		assertEquals(list(new Execution("first", null, null)), _executions);
		assertFalse(ModelResolver.buildModelNameIfAvailable(buttons.get(1).getModel()).hasValue());

		// The script does not find entries that are not displayed.
		entries.get(0).setVisible(false);
		_executions.clear();
		execute(ModelResolver.buildModelNameIfAvailable(buttons.get(1).getModel()).get());
		assertEquals(list(new Execution("second", null, null)), _executions);
	}

	public void testSameLabelsInPopupMenu() {
		TestCommand first = new TestCommand("first");
		TestCommand second = new TestCommand("second");
		PopupMenuModel popup = new DefaultPopupMenuModel(null, Menu.create(first, second));
		GlobalVariableStore.getElseCreateFromSession().set("popup", popup);
		first.set(PopupCommandNaming.POPUP, popup);
		second.set(PopupCommandNaming.POPUP, popup);

		assertSame(first, locate(ModelResolver.buildModelNameIfAvailable(first).get()));
		assertFalse(ModelResolver.buildModelNameIfAvailable(second).hasValue());
	}

	/** Entry whose label is the same for all instances. */
	private class TestCommand extends AbstractCommandModel {

		private final String _id;

		TestCommand(String id) {
			_id = id;
			setLabel(DELETE);
		}

		@Override
		protected HandlerResult internalExecuteCommand(DisplayContext context) {
			_executions.add(new Execution(_id, null, null));
			return HandlerResult.DEFAULT_RESULT;
		}
	}

	/** The menu works on the selection that exists when it is opened. */
	public void testMultiSelection() {
		TableData table = table("first", "second", "third");
		TableControl control = control(table);
		table.getSelectionModel().setSelected("first", true);

		ModelName name = entryName(control, rowId(control, 1), DELETE);
		execute(name);
		assertEquals(list(new Execution(DELETE, "second", "second")), _executions);

		_executions.clear();
		table.getSelectionModel().setSelected("second", true);
		execute(name);
		assertEquals(list(new Execution(DELETE, "second", set("first", "second"))), _executions);
	}

	public void testMissingRow() {
		TableData table = table("first", "second", "third");
		TableControl control = control(table);
		ModelName name = entryName(control, rowId(control, 1), OPEN);

		((ObjectTableModel) table.getTableModel()).removeRowObject("second");
		assertNotResolved(name, "The view has no element to open the context menu for: second.");
	}

	public void testMissingTreeTableRow() {
		TreeTableData table = treeTable();
		TableControl control = control(table);
		DefaultTreeTableNode root = (DefaultTreeTableNode) table.getTree().getRoot();
		ModelName name =
			entryName(control, rowId(control, table.getTableModel().getRowOfObject(root.getChildAt(1))), OPEN);

		root.removeChild(1);
		assertNotResolved(name, "b");
	}

	/** The row of a tree table is not available, until its parent is expanded. */
	public void testCollapsedTreeTableRow() {
		TreeTableData table = treeTable();
		TableControl control = control(table);
		DefaultTreeTableNode a = ((DefaultTreeTableNode) table.getTree().getRoot()).getChildAt(0);
		a.setExpanded(true);
		int row = table.getTableModel().getRowOfObject(a.getChildAt(1));
		ModelName name = entryName(control, rowId(control, row), OPEN);

		a.setExpanded(false);
		assertNotResolved(name, "The view has no element to open the context menu for: a2."
			+ " In a table, a row below a collapsed one must be expanded first.");

		a.setExpanded(true);
		execute(name);
	}

	public void testMissingNode() {
		TreeData tree = tree(DefaultTreeRenderer.INSTANCE, "a", "b");
		TreeControl control = control(tree);
		ModelName name = entryName(control, control.getNodeId(root(tree).getChildAt(1)), OPEN);

		root(tree).removeChild(1);
		assertNotResolved(name, "b");
	}

	public void testMissingEntry() {
		TableControl control = control(table("first", "second"));
		ModelName name = entryName(control, rowId(control, 1), DELETE);

		_entries = List.of(OPEN);
		assertNotResolved(name, DELETE);
	}

	public void testWithoutMenu() {
		TableControl control = control(table("first", "second"));
		ModelName name = entryName(control, rowId(control, 1), OPEN);

		_withoutMenu = "second";
		assertNotResolved(name, "second");
	}

	/** An entry that is not displayed to the user does not exist for the script. */
	public void testHiddenEntry() {
		TableControl control = control(table("first", "second"));
		_entries = List.of(OPEN, SECRET);
		ModelName name = entryName(control, rowId(control, 1), SECRET);

		_hidden = List.of(SECRET);
		assertNotResolved(name, SECRET);
		assertEquals(list(), _executions);
	}

	/** An entry the user cannot press cannot be executed by the script. */
	public void testDisabledEntry() {
		TableControl control = control(table("first", "second"));
		_entries = List.of(OPEN, LOCKED);
		ModelName name = entryName(control, rowId(control, 1), LOCKED);

		_disabled = List.of(LOCKED);
		CommandModel entry = locate(name);
		assertFalse(entry.isExecutable());
		HandlerResult result = entry.executeCommand(displayContext());
		assertFalse(result.isSuccess());
		assertTrue(result.getEncodedErrors().contains(DISABLED_REASON));
		assertEquals(list(), _executions);
	}

	private void assertReplayed(AbstractControlBase control, ElementContextMenuOwner view, String contextId,
			Object element) {
		assertTrue(view.containsElement(element));
		for (String entry : _entries) {
			_executions.clear();
			execute(entryName(control, contextId, entry));
			assertEquals(list(new Execution(entry, element, element)), _executions);
		}
	}

	/** The label of a recorded step tells the entry, the element and the view. */
	public void testStepLabelTableRow() {
		String view = tableData(component("default-table-data-owner", "table#Table"));
		String row = "<element config:interface='" + LabeledTableRowNaming.Name.class.getName() + "' name='R'/>";

		assertStepLabel(view, row,
			"Klicke Kommando 'Open' in Kontextmenü von Zeile 'R' in Komponente 'A : B : table#Table'.",
			"Click Command 'Open' in context menu of Row 'R' in Component 'A : B : table#Table'.");
	}

	public void testStepLabelTreeNode() {
		String view = "<view config:interface='" + TreeDataName.class.getName() + "'>"
			+ component("tree-data-owner", "tree#Tree") + "</view>";
		String node = "<element config:interface='" + CompactLabelPath.class.getName() + "' label-path='R &gt; Q'/>";

		assertStepLabel(view, node,
			"Klicke Kommando 'Open' in Kontextmenü von Element 'R > Q' in Komponente 'A : B : tree#Tree'.",
			"Click Command 'Open' in context menu of element 'R > Q' in Component 'A : B : tree#Tree'.");
	}

	public void testStepLabelGridRow() {
		String view = "<view config:interface='" + DefaultFormMemberNaming.Name.class.getName() + "'>"
			+ component("form", "grid#Grid") + "<path><named-member name='fieldTable'/></path></view>";
		String row = "<element config:interface='" + TreeLabelPathName.class.getName() + "' path='P &gt; P1'/>";

		assertStepLabel(view, row,
			"Klicke Kommando 'Open' in Kontextmenü von Element 'P > P1'"
				+ " in Feld mit ID 'fieldTable'.",
			"Click Command 'Open' in context menu of Element 'P > P1'"
				+ " in Field with ID 'fieldTable'.");
	}

	private static String tableData(String owner) {
		return "<view config:interface='" + DefaultTableDataName.class.getName() + "'>" + owner + "</view>";
	}

	private static String component(String property, String name) {
		return "<" + property + " config:interface='" + FuzzyComponentNaming.Name.class.getName()
			+ "' tab-path='A &gt; B' name='" + name + "'/>";
	}

	private static void assertStepLabel(String view, String element, String german, String english) {
		CommandExecution step;
		try {
			step = (CommandExecution) TypedConfiguration.fromString(
				"<action xmlns:config='" + ConfigurationSchemaConstants.CONFIG_NS + "' config:interface='"
					+ CommandExecution.class.getName() + "' class='" + CommandExecutionOp.class.getName() + "'>"
					+ "<model-name config:interface='" + PopupCommandNaming.Name.class.getName() + "' label='" + OPEN
					+ "'><popup config:interface='" + ContextMenuName.class.getName() + "'>" + view + element
					+ "</popup></model-name></action>");
		} catch (ConfigurationException ex) {
			throw fail("Cannot load step.", ex);
		}
		assertEquals(german, stepLabel(step, Locale.GERMAN));
		assertEquals(english, stepLabel(step, Locale.ENGLISH));
	}

	private static String stepLabel(CommandExecution step, Locale locale) {
		TLContext context = TLContext.getContext();
		Locale before = context.getCurrentLocale();
		context.setCurrentLocale(locale);
		try {
			return ActionResourceProvider.newInstance().getLabel(step);
		} finally {
			context.setCurrentLocale(before);
		}
	}

	public static Test suite() {
		return TestControl.suite(contextMenuSetup(TestElementContextMenuNaming.class));
	}

}
