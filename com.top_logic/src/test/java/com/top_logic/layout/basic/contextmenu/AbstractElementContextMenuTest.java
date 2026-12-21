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
import java.util.function.Supplier;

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
import com.top_logic.layout.tree.model.DefaultTreeTableModel.DefaultTreeTableNode;
import com.top_logic.layout.tree.model.DefaultTreeTableModel;
import com.top_logic.mig.html.DefaultMultiSelectionModel;
import com.top_logic.mig.html.DefaultResourceProvider;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Base class for tests of context menus of table rows and tree nodes.
 */
@SuppressWarnings("javadoc")
public abstract class AbstractElementContextMenuTest extends TestControl {

	protected static final String VIEW_VARIABLE = "contextMenuView";

	protected static final ResKey DISABLED_REASON = com.top_logic.layout.basic.I18NConstants.ERROR_BUTTON_INACTIVE;

	protected static final String OPEN = "Open";

	protected static final String DELETE = "Delete";

	protected static final String SECRET = "Secret";

	protected static final String LOCKED = "Locked";

	protected static final ResourceProvider SAME_LABEL = new DefaultResourceProvider() {
		@Override
		public String getLabel(Object object) {
			return "same";
		}
	};

	protected record Execution(String entry, Object directTarget, Object target) {
		// Pure data.
	}

	protected final List<Execution> _executions = new ArrayList<>();

	protected final TestProvider _provider = new TestProvider();

	protected List<String> _entries = List.of(OPEN, DELETE);

	protected List<String> _hidden = List.of();

	protected List<String> _disabled = List.of();

	protected Object _withoutMenu;

	/** Creates the entries of the menu, <code>null</code> for {@link #_entries}. */
	protected Supplier<List<CommandModel>> _menu;

	@Override
	protected void tearDown() throws Exception {
		GlobalVariableStore.getElseCreateFromSession().clear();
		super.tearDown();
	}

	/** Opens the context menu and names the button with the given label. */
	protected ModelName entryName(AbstractControlBase control, String contextId, String label) {
		Maybe<? extends ModelName> name =
			ModelResolver.buildModelNameIfAvailable(button(control, contextId, label).getModel());
		assertTrue("The entry has no name.", name.hasValue());
		assertInstanceof(name.get(), PopupCommandNaming.Name.class);
		return reload(name.get());
	}

	protected ButtonControl button(AbstractControlBase control, String contextId, String label) {
		for (ButtonControl button : buttons(control, contextId)) {
			if (label.equals(button.getModel().getLabel())) {
				return button;
			}
		}
		throw fail("No entry '" + label + "'.", null);
	}

	protected List<ButtonControl> buttons(AbstractControlBase control, String contextId) {
		ContextMenuOwner owner = (ContextMenuOwner) control;
		PopupMenuModel popup = owner.createContextMenuModel(contextId, owner.createContextMenu(contextId));
		BlockControl content =
			PopupMenuButtonControl.createPopupMenuContent(popup, context -> HandlerResult.DEFAULT_RESULT);
		return buttons(content, new ArrayList<>());
	}

	protected static List<ButtonControl> buttons(BlockControl block, List<ButtonControl> result) {
		for (Object child : block.getChildren()) {
			if (child instanceof BlockControl group) {
				buttons(group, result);
			} else if (child instanceof ButtonControl button) {
				result.add(button);
			}
		}
		return result;
	}

	protected static ModelName reload(ModelName name) {
		try {
			return (ModelName) TypedConfiguration.fromString(TypedConfiguration.toString(name));
		} catch (Exception ex) {
			throw fail("Cannot load name.", ex);
		}
	}

	protected CommandModel locate(ModelName name) {
		ActionContext context = new LiveActionContext(null, null, displayContext());
		return (CommandModel) ModelResolver.locateModel(context, name);
	}

	protected void execute(ModelName name) {
		assertTrue(locate(name).executeCommand(displayContext()).isSuccess());
	}

	protected void assertNotResolved(ModelName name, String missing) {
		try {
			locate(name);
		} catch (ApplicationAssertion | AssertionError ex) {
			assertContains(missing, ex.getMessage());
			return;
		}
		fail("Must not be resolved.");
	}

	/** An object that has a name independent of a context. */
	protected static Object globalObject(String name) {
		Object result = new Object();
		GlobalVariableStore.getElseCreateFromSession().set(name, result);
		return result;
	}

	protected TableData table(String... rows) {
		return table(null, Arrays.asList(rows));
	}

	protected TableData table(ResourceProvider labels, List<?> rows) {
		TableConfiguration config = TableConfiguration.table();
		if (labels != null) {
			config.setRowObjectResourceProvider(labels);
		}
		config.setContextMenu(_provider);
		TestOwner owner = new TestOwner();
		TableModel model = new ObjectTableModel(List.of(), config, new ArrayList<>(rows));
		owner._table = DefaultTableData.createTableData(owner, model, ConfigKey.none());
		owner._table.setSelectionModel(new DefaultMultiSelectionModel(SelectionModelOwner.NO_OWNER));
		return owner._table;
	}

	protected TreeTableData treeTable() {
		return treeTable(Map.of("root", List.of("a", "b"), "a", List.of("a1", "a2")), null);
	}

	protected TreeTableData treeTable(Map<?, ? extends List<?>> children, ResourceProvider labels) {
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

	protected TreeData tree(TreeRenderer renderer, Object... children) {
		DefaultMutableTLTreeModel model = new DefaultMutableTLTreeModel("root");
		for (Object child : children) {
			model.getRoot().createChild(child);
		}
		TestOwner owner = new TestOwner();
		owner._tree = new DefaultTreeData(Maybe.some(owner), new DefaultStructureTreeUIModel<>(model, true),
			new DefaultMultiSelectionModel(SelectionModelOwner.NO_OWNER), renderer);
		return owner._tree;
	}

	protected static DefaultMutableTLTreeNode root(TreeData tree) {
		return (DefaultMutableTLTreeNode) tree.getTreeModel().getRoot();
	}

	protected TableControl control(TableData table) {
		TableControl result = new TableControl(table, DefaultTableRenderer.newInstance());
		result.fetchID(displayContext().getExecutionScope().getFrameScope());
		return result;
	}

	protected TreeControl control(TreeData tree) {
		TreeControl result = new TreeControl(tree);
		result.setContextMenuProvider(_provider);
		writeControl(result);
		return result;
	}

	protected static String rowId(Control control, int row) {
		return control.getID() + "." + row;
	}

	/** Owner that is accessible in the test through a global variable. */
	protected static class TestOwner implements TableDataOwner, TreeDataOwner {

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

	protected class TestProvider implements ContextMenuProvider {

		@Override
		public boolean hasContextMenu(Object obj) {
			return !obj.equals(_withoutMenu);
		}

		@Override
		public Menu getContextMenu(Object directTarget, Object model) {
			if (_menu != null) {
				return Menu.create(_menu.get().toArray(CommandModel[]::new));
			}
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

	/** The tests of the given class with the services for naming context menus. */
	protected static Test contextMenuSetup(Class<? extends Test> testClass) {
		return ServiceTestSetup.createSetup(new TestSuite(testClass),
			ModelResolver.Module.INSTANCE, ScriptingRecorder.Module.INSTANCE,
			ValueNamingSchemeRegistry.Module.INSTANCE);
	}

}
