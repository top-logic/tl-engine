/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.control;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.ControlScope;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.FrameScope;
import com.top_logic.layout.basic.AbstractControlBase;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.dnd.DnD;
import com.top_logic.layout.dnd.DropActionOp.DropAction;
import com.top_logic.layout.dnd.TableDropActionOp.TableDropAction;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.component.TableComponent;
import com.top_logic.layout.table.control.TableControl;
import com.top_logic.layout.table.dnd.TableDropEvent;
import com.top_logic.layout.table.dnd.TableDropTarget;
import com.top_logic.layout.table.renderer.DefaultTableRenderer;
import com.top_logic.layout.table.tree.TreeTableComponent;
import com.top_logic.layout.tree.TreeControl;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.layout.tree.component.TreeComponent;
import com.top_logic.layout.tree.dnd.TreeDropEvent;
import com.top_logic.layout.tree.dnd.TreeDropTarget;
import com.top_logic.layout.tree.model.TLTreeNode;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutContainer;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.providers.OntoTreeDropByExpression;
import com.top_logic.model.search.providers.OrderedTreeDropActionOp.OrderedTreeDropAction;
import com.top_logic.model.search.providers.OrderedTreeDropByExpression;
import com.top_logic.model.search.providers.TableDropTargetByExpression;
import com.top_logic.model.search.providers.TreeDropActionOp.TreeDropAction;
import com.top_logic.model.search.providers.TreeTableDropTargetByExpression;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Test that a recorded drop is replayed by the same drop target that has handled the drop of the
 * user, if the table or tree has several drop targets.
 * 
 * <p>
 * The drops are requested in the way the client does it. The drop targets accept all objects and
 * log their calls.
 * </p>
 * 
 * @see TableDropTarget#select(List, TableDropEvent)
 * @see TreeDropTarget#select(List, TreeDropEvent)
 */
@SuppressWarnings("javadoc")
public class TestDropTargetSelection extends AbstractFlowChartRecordingTest {

	private static final String ORDERED = "ordered";

	private static final String ONTO = "onto";

	private static final String POSITION_PARAM = "pos";

	private static final String ID_PARAM = "id";

	private static final String TREE_DROP_COMMAND = "dndTreeDrop";

	/** What the drop targets received: The kind of the target followed by the position arguments. */
	static final List<List<Object>> _drops = new ArrayList<>();

	private List<TLObject> _rows;

	@Override
	protected void setUp() throws Exception {
		_drops.clear();
		super.setUp();
		_rows = List.of(_allowed, _denied);
		TestDragSourceRecording._rows = _rows;
	}

	@Override
	protected void tearDown() throws Exception {
		TestDragSourceRecording._rows = List.of();
		super.tearDown();
	}

	/** The target for ordered drops is configured first. */
	public void testTable() {
		displayComponents();

		TableData table = table("table");
		assertTableDrop(table, 1, "above", TableDropTarget.DropType.ORDERED, _rows.get(1));
		assertTableDrop(table, 1, "onto", TableDropTarget.DropType.ROW, _rows.get(1));
		assertTableDrop(table, 0, "below", TableDropTarget.DropType.ORDERED, _rows.get(1));
		// After the last row.
		assertTableDrop(table, 1, "below", TableDropTarget.DropType.ORDERED, null);
		// On the table itself.
		assertTableDrop(table, -1, "onto", TableDropTarget.DropType.ORDERED, null);
	}

	/** The target for drops onto a row is configured first. */
	public void testTreeTable() {
		displayComponents();

		TableData table = treeTable();
		assertTableDrop(table, 1, "above", TableDropTarget.DropType.ORDERED, "a");
		assertTableDrop(table, 1, "onto", TableDropTarget.DropType.ROW, "a");
		assertTableDrop(table, 2, "below", TableDropTarget.DropType.ORDERED, null);
		assertTableDrop(table, -1, "onto", TableDropTarget.DropType.ROW, null);
	}

	/** Without type, the first target that accepts the drop is used, whatever its type is. */
	public void testTableDropWithoutType() {
		displayComponents();

		assertFirstTargetWithoutType(table("table"), "onto", ONTO, ORDERED, _rows.get(1));
		assertFirstTargetWithoutType(treeTable(), "above", ORDERED, ONTO, "a");
	}

	private void assertFirstTargetWithoutType(TableData table, String position, String kind, String firstKind,
			Object reference) {
		TableDropAction action = (TableDropAction) dropOnTable(table, 1, position);
		assertPerformed(kind, reference);

		action.setDropType(null);
		replayDrop(action);
		assertPerformed(firstKind, reference);

		// A script that does not mention the type at all.
		action.reset(action.descriptor().getProperty(TableDropAction.DROP_TYPE));
		assertNull(action.getDropType());
		assertFalse(TypedConfiguration.toString(action).contains(TableDropAction.DROP_TYPE));
		replayDrop(action);
		assertPerformed(firstKind, reference);
	}

	public void testTableWithoutTargetOfType() {
		displayComponents();

		TableDropAction action = (TableDropAction) dropOnTable(table("table"), 1, "onto");
		action.setDropView(dropOnTable(table("orderedTable"), 1, "above").getDropView());
		assertNoTarget(action, "ROW");
	}

	/** The target for drops onto a node is configured first. */
	public void testTree() {
		displayComponents();

		TreeData tree = tree("tree");
		assertTreeDrop(tree, child(tree, 1), "above", OrderedTreeDropAction.class, ORDERED, "root", "b");
		assertTreeDrop(tree, child(tree, 1), "onto", TreeDropAction.class, ONTO, "b");
		assertTreeDrop(tree, child(tree, 0), "below", OrderedTreeDropAction.class, ORDERED, "root", "b");
		// After the last child.
		assertTreeDrop(tree, child(tree, 1), "below", OrderedTreeDropAction.class, ORDERED, "root", null);
		// Accepted by both kinds.
		assertTreeDrop(tree, child(tree, 1), "within", TreeDropAction.class, ONTO, "b");
	}

	/** The target for ordered drops is configured first. */
	public void testTreeOrderedFirst() {
		displayComponents();

		TreeData tree = tree("orderedFirstTree");
		assertTreeDrop(tree, child(tree, 1), "above", OrderedTreeDropAction.class, ORDERED, "root", "b");
		assertTreeDrop(tree, child(tree, 1), "onto", TreeDropAction.class, ONTO, "b");
		assertTreeDrop(tree, child(tree, 1), "within", OrderedTreeDropAction.class, ORDERED, "b", null);
	}

	public void testTreeWithoutTargetOfType() {
		displayComponents();

		TreeData tree = tree("tree");
		TreeData ontoTree = tree("ontoTree");
		TreeData orderedTree = tree("orderedTree");
		DropAction onto = dropOnTree(ontoTree, child(ontoTree, 1), "onto");
		DropAction ordered = dropOnTree(orderedTree, child(orderedTree, 1), "above");

		DropAction action = dropOnTree(tree, child(tree, 1), "above");
		action.setDropView(onto.getDropView());
		assertNoTarget(action, "ORDERED");

		action = dropOnTree(tree, child(tree, 1), "onto");
		action.setDropView(ordered.getDropView());
		assertNoTarget(action, "CHILD");
	}

	/** Displays the tables and trees in the user context of the test. */
	private void displayComponents() {
		display(AbstractFlowChartRecordingTest::empty);
		for (LayoutComponent component : ((LayoutContainer) _component.getParent()).getChildList()) {
			component.validateModel(DefaultDisplayContext.getDisplayContext());
		}
	}

	private void assertTableDrop(TableData table, int row, String position, TableDropTarget.DropType type,
			Object reference) {
		String kind = type == TableDropTarget.DropType.ORDERED ? ORDERED : ONTO;
		DropAction action = dropOnTable(table, row, position);
		assertPerformed(kind, reference);
		assertEquals(type, ((TableDropAction) action).getDropType());
		replayDrop(action);
		assertPerformed(kind, reference);
	}

	private void assertTreeDrop(TreeData tree, TLTreeNode<?> node, String position,
			Class<? extends TreeDropAction> actionType, String kind, Object... arguments) {
		DropAction action = dropOnTree(tree, node, position);
		assertPerformed(kind, arguments);
		assertEquals(actionType, action.descriptor().getConfigurationInterface());
		replayDrop(action);
		assertPerformed(kind, arguments);
	}

	private void assertNoTarget(DropAction action, String type) {
		_drops.clear();
		try {
			replay(action);
		} catch (ApplicationAssertion ex) {
			assertContains("no drop target for a drop of type " + type, ex.getMessage());
			assertEquals(List.of(), _drops);
			return;
		}
		fail("Replay must fail.");
	}

	private static void assertPerformed(String kind, Object... arguments) {
		List<Object> expected = new ArrayList<>();
		expected.add(kind);
		expected.addAll(Arrays.asList(arguments));
		assertEquals(List.of(expected), _drops);
	}

	private void replayDrop(DropAction action) {
		_drops.clear();
		replay(action);
	}

	private DropAction dropOnTable(TableData table, int row, String position) {
		TableControl control = tableControl(table);
		String id = row < 0 ? control.getID() : control.getID() + "." + row;
		return drop(control, TableControl.DND_DROP, id, position);
	}

	private DropAction dropOnTree(TreeData tree, TLTreeNode<?> node, String position) {
		DisplayedTree control = new DisplayedTree(tree, _component.getControlScope());
		try {
			return drop(control, TREE_DROP_COMMAND, control.getNodeId(node), position);
		} finally {
			control.detach();
		}
	}

	/** Drops the first row of the source table on the given control. */
	private DropAction drop(AbstractControlBase target, String command, String id, String position) {
		_drops.clear();
		TableControl source = tableControl(table("sourceTable"));
		FrameScope scope = _component.getEnclosingFrameScope();
		scope.addCommandListener(source);
		try {
			String dataUrl = DnD.DND_DATA_PREFIX + _component.getName().qualifiedName() + "|" + source.getID() + "|"
				+ source.getID() + ".0";
			Map<String, Object> arguments =
				Map.of(DnD.DATA_PARAM, dataUrl, ID_PARAM, id, POSITION_PARAM, position);
			DisplayContext context = DefaultDisplayContext.getDisplayContext();
			assertNotNull("Drag source not found.", DnD.getDndData(context, arguments));
			ApplicationAction action = record(() -> {
				HandlerResult result = target.executeCommand(context, command, arguments);
				assertTrue("Drop failed: " + result.getEncodedErrors(), result.isSuccess());
			});
			assertEquals("Number of performed drops.", 1, _drops.size());
			assertInstanceof(action, DropAction.class);
			return (DropAction) action;
		} finally {
			scope.removeCommandListener(source);
		}
	}

	private TableControl tableControl(TableData table) {
		TableControl control = new TableControl(table, DefaultTableRenderer.newInstance());
		control.fetchID(_component.getEnclosingFrameScope());
		return control;
	}

	private TableData table(String name) {
		return ((TableComponent) component(name)).getTableData();
	}

	private TableData treeTable() {
		return ((TreeTableComponent) component("treeTable")).getTableData();
	}

	private TreeData tree(String name) {
		return ((TreeComponent) component(name)).getTreeData();
	}

	private static TLTreeNode<?> child(TreeData tree, int index) {
		return ((TLTreeNode<?>) tree.getTreeModel().getRoot()).getChildren().get(index);
	}

	private LayoutComponent component(String name) {
		for (LayoutComponent component : ((LayoutContainer) _component.getParent()).getChildList()) {
			if (component.getName().localName().equals(name)) {
				return component;
			}
		}
		throw new AssertionError("No such component: " + name);
	}

	static void log(String kind, Object... arguments) {
		List<Object> drop = new ArrayList<>();
		drop.add(kind);
		drop.addAll(Arrays.asList(arguments));
		_drops.add(drop);
	}

	static String kind(TableDropTarget target) {
		return target.getDropType() == TableDropTarget.DropType.ORDERED ? ORDERED : ONTO;
	}

	/**
	 * {@link TreeControl} that has identifiers for its nodes without being rendered.
	 */
	private static final class DisplayedTree extends TreeControl {

		DisplayedTree(TreeData data, ControlScope scope) {
			super(data);
			fetchID(scope.getFrameScope());
			attach(scope);
		}
	}

	/**
	 * {@link TableDropTarget} that refuses all drops and cannot be replayed.
	 */
	public static class RefusingTableDrop implements TableDropTarget {

		@Override
		public boolean canDrop(TableDropEvent event) {
			return false;
		}

		@Override
		public void handleDrop(TableDropEvent event) {
			throw new AssertionError("Drop refused.");
		}
	}

	/**
	 * Logging drop target of a table.
	 */
	public static class LoggingTableDrop extends TableDropTargetByExpression {

		public LoggingTableDrop(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public boolean canDrop(Collection<?> draggedObjects, Object referenceRow) {
			return true;
		}

		@Override
		public void handleDrop(Collection<?> droppedObjects, Object referenceRow) {
			log(kind(this), referenceRow);
		}
	}

	/**
	 * Logging drop target of a tree table.
	 */
	public static class LoggingTreeTableDrop extends TreeTableDropTargetByExpression {

		public LoggingTreeTableDrop(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public boolean canDrop(Collection<?> draggedObjects, Object referenceRow) {
			return true;
		}

		@Override
		public void handleDrop(Collection<?> droppedObjects, Object referenceRow) {
			log(kind(this), referenceRow);
		}
	}

	/**
	 * Logging drop target for drops onto a tree node.
	 */
	public static class LoggingOntoDrop extends OntoTreeDropByExpression {

		public LoggingOntoDrop(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public boolean canDrop(Collection<?> draggedObjects, Args dropArguments) {
			return true;
		}

		@Override
		public void handleDrop(Collection<?> droppedObjects, Args dropArguments) {
			log(ONTO, TestDragSourceRecording.arguments(dropArguments).toArray());
		}
	}

	/**
	 * Logging drop target for ordered drops into a tree.
	 */
	public static class LoggingOrderedDrop extends OrderedTreeDropByExpression {

		public LoggingOrderedDrop(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public boolean canDrop(Collection<?> draggedObjects, Args dropArguments) {
			return true;
		}

		@Override
		public void handleDrop(Collection<?> droppedObjects, Args dropArguments) {
			log(ORDERED, TestDragSourceRecording.arguments(dropArguments).toArray());
		}
	}

	public static Test suite() {
		return recordingSuite(TestDropTargetSelection.class);
	}

}
