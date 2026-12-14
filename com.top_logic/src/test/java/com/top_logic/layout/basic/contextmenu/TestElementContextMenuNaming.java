/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.mig.html.DefaultResourceProvider;
import com.top_logic.layout.basic.AbstractCommandModel;
import com.top_logic.layout.basic.AbstractControlBase;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.basic.PopupMenuModel;
import com.top_logic.layout.basic.contextmenu.control.ContextMenuOwner;
import com.top_logic.layout.basic.contextmenu.menu.Menu;
import com.top_logic.layout.form.control.BlockControl;
import com.top_logic.layout.form.control.ButtonControl;
import com.top_logic.layout.form.control.PopupMenuButtonControl;
import com.top_logic.layout.form.popupmenu.PopupCommandNaming;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.recorder.ref.ValueNamingSchemeRegistry;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.GlobalVariableStore;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;
import com.top_logic.layout.table.ConfigKey;
import com.top_logic.layout.table.DefaultTableData;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.TableDataOwner;
import com.top_logic.layout.table.TableModel;
import com.top_logic.layout.table.control.TableControl;
import com.top_logic.layout.table.model.ObjectTableModel;
import com.top_logic.layout.table.model.TableConfiguration;
import com.top_logic.layout.table.renderer.DefaultTableRenderer;
import com.top_logic.layout.table.tree.DefaultTreeTableData;
import com.top_logic.layout.table.tree.TreeTableData;
import com.top_logic.layout.tree.DefaultTreeData;
import com.top_logic.layout.tree.TreeControl;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.layout.tree.TreeDataOwner;
import com.top_logic.layout.tree.TreeRenderer;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeNode;
import com.top_logic.layout.tree.model.DefaultStructureTreeUIModel;
import com.top_logic.layout.tree.model.DefaultTreeTableModel.DefaultTreeTableBuilder;
import com.top_logic.layout.tree.model.DefaultTreeTableModel;
import com.top_logic.layout.tree.model.DefaultTreeTableModel.DefaultTreeTableNode;
import com.top_logic.layout.tree.renderer.ConfigurableTreeContentRenderer;
import com.top_logic.layout.tree.renderer.ConfigurableTreeRenderer;
import com.top_logic.layout.tree.renderer.DefaultTreeImageProvider;
import com.top_logic.layout.tree.renderer.DefaultTreeRenderer;
import com.top_logic.mig.html.DefaultMultiSelectionModel;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Tests that an entry of the context menu of a table row or a tree node has a name that is resolved
 * to the same entry.
 * 
 * @see ElementContextMenuNaming
 * @see PopupCommandNaming
 */
@SuppressWarnings("javadoc")
public class TestElementContextMenuNaming extends TestControl {

	private static final String VIEW_VARIABLE = "contextMenuView";

	private static final ResKey DISABLED_REASON = com.top_logic.layout.basic.I18NConstants.ERROR_BUTTON_INACTIVE;

	private static final String OPEN = "Open";

	private static final String DELETE = "Delete";

	private static final String SECRET = "Secret";

	private static final String LOCKED = "Locked";

	private static final ResourceProvider SAME_LABEL = new DefaultResourceProvider() {
		@Override
		public String getLabel(Object object) {
			return "same";
		}
	};

	private record Execution(String entry, Object directTarget, Object target) {
		// Pure data.
	}

	private final List<Execution> _executions = new ArrayList<>();

	private final TestProvider _provider = new TestProvider();

	private List<String> _entries = List.of(OPEN, DELETE);

	private List<String> _hidden = List.of();

	private List<String> _disabled = List.of();

	private Object _withoutMenu;

	@Override
	protected void tearDown() throws Exception {
		GlobalVariableStore.getElseCreateFromSession().clear();
		super.tearDown();
	}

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
		assertNotResolved(name, "second");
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

	/** Opens the context menu and names the button with the given label. */
	private ModelName entryName(AbstractControlBase control, String contextId, String label) {
		Maybe<? extends ModelName> name =
			ModelResolver.buildModelNameIfAvailable(button(control, contextId, label).getModel());
		assertTrue("The entry has no name.", name.hasValue());
		assertInstanceof(name.get(), PopupCommandNaming.Name.class);
		return reload(name.get());
	}

	private ButtonControl button(AbstractControlBase control, String contextId, String label) {
		ContextMenuOwner owner = (ContextMenuOwner) control;
		PopupMenuModel popup = owner.createContextMenuModel(contextId, owner.createContextMenu(contextId));
		BlockControl content =
			PopupMenuButtonControl.createPopupMenuContent(popup, context -> HandlerResult.DEFAULT_RESULT);
		for (ButtonControl button : buttons(content, new ArrayList<>())) {
			if (label.equals(button.getModel().getLabel())) {
				return button;
			}
		}
		throw fail("No entry '" + label + "'.", null);
	}

	private static List<ButtonControl> buttons(BlockControl block, List<ButtonControl> result) {
		for (Object child : block.getChildren()) {
			if (child instanceof BlockControl group) {
				buttons(group, result);
			} else if (child instanceof ButtonControl button) {
				result.add(button);
			}
		}
		return result;
	}

	private static ModelName reload(ModelName name) {
		try {
			return (ModelName) TypedConfiguration.fromString(TypedConfiguration.toString(name));
		} catch (Exception ex) {
			throw fail("Cannot load name.", ex);
		}
	}

	private CommandModel locate(ModelName name) {
		ActionContext context = new LiveActionContext(null, null, displayContext());
		return (CommandModel) ModelResolver.locateModel(context, name);
	}

	private void execute(ModelName name) {
		assertTrue(locate(name).executeCommand(displayContext()).isSuccess());
	}

	private void assertNotResolved(ModelName name, String missing) {
		try {
			locate(name);
		} catch (ApplicationAssertion | AssertionError ex) {
			assertContains(missing, ex.getMessage());
			return;
		}
		fail("Must not be resolved.");
	}

	/** An object that has a name independent of a context. */
	private static Object globalObject(String name) {
		Object result = new Object();
		GlobalVariableStore.getElseCreateFromSession().set(name, result);
		return result;
	}

	private TableData table(String... rows) {
		TableConfiguration config = TableConfiguration.table();
		config.setContextMenu(_provider);
		TestOwner owner = new TestOwner();
		TableModel model = new ObjectTableModel(List.of(), config, new ArrayList<>(Arrays.asList(rows)));
		owner._table = DefaultTableData.createTableData(owner, model, ConfigKey.none());
		owner._table.setSelectionModel(new DefaultMultiSelectionModel(SelectionModelOwner.NO_OWNER));
		return owner._table;
	}

	private TreeTableData treeTable() {
		return treeTable(Map.of("root", List.of("a", "b"), "a", List.of("a1", "a2")), null);
	}

	private TreeTableData treeTable(Map<?, ? extends List<?>> children, ResourceProvider labels) {
		TableConfiguration config = TableConfiguration.table();
		config.setContextMenu(_provider);
		if (labels != null) {
			config.setRowObjectResourceProvider(labels);
		}
		DefaultTreeTableBuilder builder = new DefaultTreeTableBuilder() {
			@Override
			public List<DefaultTreeTableNode> createChildList(DefaultTreeTableNode node) {
				List<DefaultTreeTableNode> result = new ArrayList<>();
				List<?> childObjects = children.get(node.getBusinessObject());
				if (childObjects != null) {
					for (Object child : childObjects) {
						result.add(createNode(node.getModel(), node, child));
					}
				}
				return result;
			}
		};
		TestOwner owner = new TestOwner();
		DefaultTreeTableModel model = new DefaultTreeTableModel(builder, "root", List.of(), config);
		model.getRoot().setExpanded(true);
		TreeTableData result = new DefaultTreeTableData(owner, ConfigKey.none());
		result.setTree(model);
		result.setSelectionModel(new DefaultMultiSelectionModel(SelectionModelOwner.NO_OWNER));
		owner._table = result;
		return result;
	}

	private TreeData tree(TreeRenderer renderer, Object... children) {
		DefaultMutableTLTreeModel model = new DefaultMutableTLTreeModel("root");
		for (Object child : children) {
			model.getRoot().createChild(child);
		}
		TestOwner owner = new TestOwner();
		owner._tree = new DefaultTreeData(Maybe.some(owner), new DefaultStructureTreeUIModel<>(model, true),
			new DefaultMultiSelectionModel(SelectionModelOwner.NO_OWNER), renderer);
		return owner._tree;
	}

	private static DefaultMutableTLTreeNode root(TreeData tree) {
		return (DefaultMutableTLTreeNode) tree.getTreeModel().getRoot();
	}

	private TableControl control(TableData table) {
		TableControl result = new TableControl(table, DefaultTableRenderer.newInstance());
		result.fetchID(displayContext().getExecutionScope().getFrameScope());
		return result;
	}

	private TreeControl control(TreeData tree) {
		TreeControl result = new TreeControl(tree);
		result.setContextMenuProvider(_provider);
		writeControl(result);
		return result;
	}

	private static String rowId(Control control, int row) {
		return control.getID() + "." + row;
	}

	/** Owner that is accessible in the test through a global variable. */
	private static class TestOwner implements TableDataOwner, TreeDataOwner {

		TableData _table;

		TreeData _tree;

		TestOwner() {
			GlobalVariableStore variables = GlobalVariableStore.getElseCreateFromSession();
			variables.del(VIEW_VARIABLE);
			variables.set(VIEW_VARIABLE, this);
		}

		@Override
		public ModelName getModelName() {
			return ModelResolver.buildModelName(this);
		}

		@Override
		public TableData getTableData() {
			return _table;
		}

		@Override
		public TreeData getTreeData() {
			return _tree;
		}
	}

	private class TestProvider implements ContextMenuProvider {

		@Override
		public boolean hasContextMenu(Object obj) {
			return !obj.equals(_withoutMenu);
		}

		@Override
		public Menu getContextMenu(Object directTarget, Object model) {
			return Menu.create(_entries.stream()
				.map(label -> entry(label, directTarget, model))
				.toArray(CommandModel[]::new));
		}

		private CommandModel entry(String label, Object directTarget, Object model) {
			AbstractCommandModel result = new AbstractCommandModel() {
				@Override
				protected HandlerResult internalExecuteCommand(DisplayContext context) {
					_executions.add(new Execution(label, directTarget, model));
					return HandlerResult.DEFAULT_RESULT;
				}
			};
			result.setLabel(label);
			result.setVisible(!_hidden.contains(label));
			if (_disabled.contains(label)) {
				result.setNotExecutable(DISABLED_REASON);
			}
			return result;
		}
	}

	public static Test suite() {
		return TestControl.suite(ServiceTestSetup.createSetup(new TestSuite(TestElementContextMenuNaming.class),
			ModelResolver.Module.INSTANCE, ScriptingRecorder.Module.INSTANCE,
			ValueNamingSchemeRegistry.Module.INSTANCE));
	}

}
