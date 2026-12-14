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
import java.util.function.Consumer;

import junit.framework.Test;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.graphic.flow.data.DropRegion;
import com.top_logic.graphic.flow.server.script.FlowFactory;
import com.top_logic.graphic.flow.server.ui.ScriptFlowChartBuilder.Config.HandlerDefinition;
import com.top_logic.graphic.flow.server.ui.handler.ServerDropHandler;
import com.top_logic.layout.ControlScope;
import com.top_logic.layout.FrameScope;
import com.top_logic.layout.basic.AbstractControlBase;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.dnd.DnD;
import com.top_logic.layout.dnd.DndData;
import com.top_logic.layout.dnd.DropActionOp.DropAction;
import com.top_logic.layout.dnd.TableDropActionOp.TableDropAction;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.component.TableComponent;
import com.top_logic.layout.table.control.TableControl;
import com.top_logic.layout.table.dnd.BusinessObjectTableDrop;
import com.top_logic.layout.table.dnd.TableDropEvent;
import com.top_logic.layout.table.renderer.DefaultTableRenderer;
import com.top_logic.layout.tree.TreeControl;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.layout.tree.component.TreeComponent;
import com.top_logic.layout.tree.dnd.TreeDropEvent;
import com.top_logic.layout.tree.model.TLTreeNode;
import com.top_logic.mig.html.ListModelBuilder;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutContainer;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.providers.OntoTreeDropByExpression;
import com.top_logic.model.search.providers.OrderedTreeDropByExpression;
import com.top_logic.model.search.providers.TableDragSourceByExpression;
import com.top_logic.model.search.providers.TreeDragSourceByExpression;
import com.top_logic.model.search.providers.TreeDropActionOp.TreeDropAction;

/**
 * Test of recording and replaying drops of objects dragged from the {@link TreeControl} and the
 * {@link TableControl} of a component.
 * 
 * @see TreeDragSourceByExpression
 * @see TableDragSourceByExpression
 * @see DropAction#getDragContext()
 */
@SuppressWarnings("javadoc")
public class TestDragSourceRecording extends AbstractFlowChartRecordingTest {

	/** What the drop handlers received. */
	static final List<Drop> _drops = new ArrayList<>();

	/** The rows of all tables. */
	static List<TLObject> _rows = List.of();

	private record Drop(List<?> dragged, Object source, List<?> position) {
		// Pure data.
	}

	@Override
	protected void setUp() throws Exception {
		_drops.clear();
		super.setUp();
		_rows = List.of(node("first", _allowed), node("second", _denied));
	}

	@Override
	protected void tearDown() throws Exception {
		_rows = List.of();
		super.tearDown();
	}

	public void testTreeNodeOnFlowChart() throws Throwable {
		display(() -> register(
			FlowFactory.dropRegion(empty(), (ServerDropHandler) builder().handler("first"), null, _allowed)));
		forEachModel(model -> {
			DropAction action = dropTreeNode(this::dropOnFlowChart);
			assertNotNull(action.getDragContext());

			assertSame("Tree nodes are passed as they are.", sourceNode(), performed().dragged().get(0));
			assertSource(model, performed().source());
			replayDrop(action);
			assertSame(sourceNode(), performed().dragged().get(0));
			assertSource(model, performed().source());
		});
	}

	public void testTreeNodeOnTable() throws Throwable {
		display(AbstractFlowChartRecordingTest::empty);
		forEachModel(model -> {
			DropAction action = dropTreeNode(this::dropOnTable);
			assertInstanceof(action, TableDropAction.class);
			assertNotNull(action.getDragContext());
			assertReplayed(action, list("b"), list(_rows.get(1)));
		});
	}

	public void testTreeNodeOnTree() throws Throwable {
		display(AbstractFlowChartRecordingTest::empty);
		forEachModel(model -> {
			DropAction onto = dropTreeNode(data -> dropOnTree(ontoTree(), data));
			assertInstanceof(onto, TreeDropAction.class);
			assertNotNull(onto.getDragContext());
			assertReplayed(onto, list("b"), list("b"));

			DropAction ordered = dropTreeNode(data -> dropOnTree(orderedTree(), data));
			assertReplayed(ordered, list("b"), list("root", "b"));
		});
	}

	/**
	 * A row that has no global name is identified in the table it is dragged from.
	 */
	public void testTableRow() throws Throwable {
		display(() -> register(
			FlowFactory.dropRegion(empty(), (ServerDropHandler) builder().handler("first"), null, _allowed)));
		TLObject row = _rows.get(1);
		forEachModel(model -> {
			TableControl control = sourceControl();
			String rowId = control.getID() + ".1";
			for (String dataId : list(rowId, "selection-" + rowId)) {
				sourceTable().getSelectionModel().setSelected(row, true);

				DropAction onChart = drag(control, dataId, this::dropOnFlowChart);
				assertNotNull(onChart.getDragContext());
				assertSource(model, performed().source());
				assertReplayed(onChart, list(row), list(_allowed));
				assertSource(model, performed().source());

				assertReplayed(drag(control, dataId, this::dropOnTable), list(row), list(row));
				assertReplayed(drag(control, dataId, data -> dropOnTree(ontoTree(), data)), list(row), list("b"));
			}
		});
	}

	/**
	 * Without {@link DropAction#getDragContext()}, the dropped objects are resolved in the context of
	 * the {@link DropAction#getDragView()}.
	 */
	public void testDragViewAsContext() throws Throwable {
		display(AbstractFlowChartRecordingTest::empty);
		setModel(null);

		DropAction action = dropTreeNode(this::dropOnTable);
		action.setDragView(action.getDragContext());
		action.setDragContext(null);
		assertReplayed(action, list("b"), list(_rows.get(1)));
	}

	/**
	 * An object with a global name is recorded without context.
	 */
	public void testNoContextRequired() throws Throwable {
		display(AbstractFlowChartRecordingTest::empty);
		_rows = List.of(_allowed, _vetoed);
		forEachModel(model -> {
			TableControl control = sourceControl();
			DropAction action = drag(control, control.getID() + ".1", this::dropOnTable);
			assertNull(action.getDragContext());
			assertReplayed(action, list(_vetoed), list(_vetoed));
		});
	}

	/** Performs the test with different component models of the dragging components. */
	private void forEachModel(Consumer<Object> test) {
		TLObject transientModel = node("model", _denied);
		transientModel.tUpdateByName("targets", list(_vetoed, _allowed));
		for (Object model : Arrays.asList(null, _allowed, transientModel, list(_allowed, _denied))) {
			setModel(model);
			assertEquals(model, sourceTree().getDragSource().getDragSourceModel(sourceTree()));
			assertEquals(model, sourceTable().getDragSource().getDragSourceModel(sourceTable()));
			test.accept(model);
		}
	}

	private void setModel(Object model) {
		for (int n = 1; n <= 5; n++) {
			LayoutComponent component = sibling(n);
			component.setModel(model);
			component.validateModel(DefaultDisplayContext.getDisplayContext());
		}
	}

	private static void assertSource(Object expected, Object actual) {
		if (expected instanceof TLObject object && object.tTransient()) {
			for (String attribute : List.of("name", "target", "targets")) {
				assertEquals(object.tValueByName(attribute), ((TLObject) actual).tValueByName(attribute));
			}
		} else {
			assertEquals(expected, actual);
		}
	}

	private void assertReplayed(DropAction action, List<?> dragged, List<?> position) {
		assertEquals(dragged, performed().dragged());
		assertEquals(position, performed().position());
		replayDrop(action);
		assertEquals(dragged, performed().dragged());
		assertEquals(position, performed().position());
	}

	private void replayDrop(DropAction action) {
		_drops.clear();
		replay(action);
	}

	private static Drop performed() {
		assertEquals(1, _drops.size());
		return _drops.get(0);
	}

	private DropAction dropTreeNode(Consumer<DndData> drop) {
		DisplayedTree control = new DisplayedTree(sourceTree(), _component.getControlScope());
		try {
			return drag(control, control.getNodeId(sourceNode()), drop);
		} finally {
			control.detach();
		}
	}

	private TableControl sourceControl() {
		TableControl control = new TableControl(sourceTable(), DefaultTableRenderer.newInstance());
		control.fetchID(_component.getEnclosingFrameScope());
		return control;
	}

	/** Drags from the given control in the way the client requests it. */
	private DropAction drag(AbstractControlBase source, String dataId, Consumer<DndData> drop) {
		_drops.clear();
		FrameScope scope = _component.getEnclosingFrameScope();
		scope.addCommandListener(source);
		try {
			String dataUrl =
				DnD.DND_DATA_PREFIX + _component.getName().qualifiedName() + "|" + source.getID() + "|" + dataId;
			ApplicationAction action = record(() -> drop
				.accept(DnD.getDndData(DefaultDisplayContext.getDisplayContext(), Map.of(DnD.DATA_PARAM, dataUrl))));
			assertInstanceof(action, DropAction.class);
			return (DropAction) action;
		} finally {
			scope.removeCommandListener(source);
		}
	}

	private void dropOnFlowChart(DndData data) {
		control().processDrop((DropRegion) element(0), data);
	}

	private void dropOnTable(DndData data) {
		TableData table = ((TableComponent) sibling(3)).getTableData();
		TableDropEvent event = new TableDropEvent(data, table, 1, TableDropEvent.Position.ABOVE);
		table.getDropTargets().get(0).handleDrop(event);
	}

	private void dropOnTree(TreeData tree, DndData data) {
		TreeDropEvent.Position position =
			tree == ontoTree() ? TreeDropEvent.Position.ONTO : TreeDropEvent.Position.ABOVE;
		tree.getDropTargets().get(0).handleDrop(new TreeDropEvent(data, tree, secondChild(tree), position));
	}

	private TableData sourceTable() {
		return ((TableComponent) sibling(1)).getTableData();
	}

	private TreeData sourceTree() {
		return ((TreeComponent) sibling(2)).getTreeData();
	}

	private TreeData ontoTree() {
		return ((TreeComponent) sibling(4)).getTreeData();
	}

	private TreeData orderedTree() {
		return ((TreeComponent) sibling(5)).getTreeData();
	}

	private TLTreeNode<?> sourceNode() {
		return secondChild(sourceTree());
	}

	private static TLTreeNode<?> secondChild(TreeData tree) {
		return ((TLTreeNode<?>) tree.getTreeModel().getRoot()).getChildren().get(1);
	}

	private LayoutComponent sibling(int index) {
		return ((LayoutContainer) _component.getParent()).getChildList().get(index);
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
	 * {@link ListModelBuilder} providing {@link TestDragSourceRecording#_rows}.
	 */
	public static class RowBuilder implements ListModelBuilder {

		@Override
		public Collection<?> getModel(Object businessModel, LayoutComponent component) {
			return new ArrayList<>(_rows);
		}

		@Override
		public boolean supportsModel(Object model, LayoutComponent component) {
			return true;
		}

		@Override
		public Object retrieveModelFromListElement(LayoutComponent component, Object element) {
			return component.getModel();
		}
	}

	/**
	 * Drop handler of the flow chart.
	 */
	public static class TestHandler extends AbstractConfiguredInstance<TestHandler.Config>
			implements ServerDropHandler {

		public interface Config extends HandlerDefinition<TestHandler> {
			// Pure sum interface.
		}

		public TestHandler(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public void onDrop(DropRegion target, DndData data) {
			_drops.add(new Drop(new ArrayList<>(data.getDragData()), data.getSource().getDragSourceModel(),
				list(target.getUserObject())));
		}
	}

	/**
	 * Drop handler of the table.
	 */
	public static class TestTableDrop extends BusinessObjectTableDrop {

		@Override
		public void handleDrop(Collection<?> droppedObjects, Object referenceRow) {
			_drops.add(new Drop(new ArrayList<>(droppedObjects), null, list(referenceRow)));
		}

		@Override
		public boolean canDrop(Collection<?> draggedObjects, Object referenceRow) {
			return true;
		}
	}

	/**
	 * Drop handler receiving the node on which the objects are dropped.
	 */
	public static class TestOntoDrop extends OntoTreeDropByExpression {

		public TestOntoDrop(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public boolean canDrop(Collection<?> draggedObjects, Args dropArguments) {
			return true;
		}

		@Override
		public void handleDrop(Collection<?> droppedObjects, Args dropArguments) {
			_drops.add(new Drop(new ArrayList<>(droppedObjects), null, arguments(dropArguments)));
		}
	}

	/**
	 * Drop handler receiving the parent and the node before which the objects are dropped.
	 */
	public static class TestOrderedDrop extends OrderedTreeDropByExpression {

		public TestOrderedDrop(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public boolean canDrop(Collection<?> draggedObjects, Args dropArguments) {
			return true;
		}

		@Override
		public void handleDrop(Collection<?> droppedObjects, Args dropArguments) {
			_drops.add(new Drop(new ArrayList<>(droppedObjects), null, arguments(dropArguments)));
		}
	}

	static List<Object> arguments(Args args) {
		List<Object> result = new ArrayList<>();
		for (Args rest = args; rest.hasValue(); rest = rest.next()) {
			result.add(rest.value());
		}
		return result;
	}

	public static Test suite() {
		return recordingSuite(TestDragSourceRecording.class);
	}

}
