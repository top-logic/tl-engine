/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.control;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.graphic.flow.callback.DiagramHandler;
import com.top_logic.graphic.flow.data.Box;
import com.top_logic.graphic.flow.data.DropRegion;
import com.top_logic.graphic.flow.data.OffsetPosition;
import com.top_logic.graphic.flow.data.Stack;
import com.top_logic.graphic.flow.data.TreeLayout;
import com.top_logic.graphic.flow.server.script.FlowFactory;
import com.top_logic.graphic.flow.server.scripting.DiagramElementNaming;
import com.top_logic.graphic.flow.server.scripting.FlowChartDropActionOp.FlowChartDropAction;
import com.top_logic.graphic.flow.server.ui.ScriptFlowChartBuilder.Config.HandlerDefinition;
import com.top_logic.graphic.flow.server.ui.handler.ServerDropHandler;
import com.top_logic.layout.ControlCommandListener;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.FrameScope;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.dnd.DnD;
import com.top_logic.layout.dnd.DndData;
import com.top_logic.layout.dnd.DragSourceSPI;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.RecordingFailedAction;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.component.TableComponent;
import com.top_logic.layout.table.dnd.DefaultTableDrag;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.layout.tree.component.TreeComponent;
import com.top_logic.layout.tree.dnd.DefaultTreeDrag;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutContainer;
import com.top_logic.model.TLObject;
import com.top_logic.model.TransientObject;
import com.top_logic.model.search.providers.TableDragSourceByExpression;
import com.top_logic.model.search.providers.TreeDragSourceByExpression;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of recording and replaying drops on elements of a flow chart.
 * 
 * @see DiagramControl#processDrop(int, DndData)
 * @see FlowChartDropAction
 */
@SuppressWarnings("javadoc")
public class TestFlowChartDropRecording extends AbstractFlowChartRecordingTest {

	/** The drops performed so far. */
	static final List<Drop> _drops = new ArrayList<>();

	private record Drop(DiagramHandler handler, DropRegion region, DndData data) {
		// Pure data.
	}

	@Override
	protected void setUp() throws Exception {
		_drops.clear();
		super.setUp();
	}

	public void testPersistentObject() throws Throwable {
		display(() -> row(region("first", _allowed), region("first", _denied)));

		FlowChartDropAction action = recordDrop(region(1), _vetoed);
		assertDrop("first", _denied);

		rebuild();
		replay(action);
		assertDrop("first", _denied);
		assertSame("The displayed element is passed to the handler.", region(1), _drops.get(0).region());
		assertEquals(list(_vetoed), new ArrayList<>(_drops.get(0).data().getDragData()));
		assertEquals(_allowed, _drops.get(0).data().getSource().getDragSourceModel());
	}

	public void testTransientObject() throws Throwable {
		display(() -> row(region("first", node("n", _allowed)), region("first", node("n", _denied))));

		FlowChartDropAction action = recordDrop(region(1), _vetoed);
		_drops.clear();

		rebuild();
		replay(action);
		assertEquals(1, _drops.size());
		assertSame(region(1), _drops.get(0).region());
	}

	public void testHandlersOfSameObject() throws Throwable {
		display(() -> row(region("first", _allowed), region("second", _allowed)));

		FlowChartDropAction action = recordDrop(region(1), _vetoed);
		assertEquals("second", ((DiagramElementNaming.Name) action.getDropPosition()).getHandler());
		assertDrop("second", _allowed);

		rebuild();
		replay(action);
		assertDrop("second", _allowed);
		assertSame(region(1), _drops.get(0).region());
	}

	public void testElementWithoutObject() throws Throwable {
		display(() -> row(region("first", _allowed), region("first", null), region("first", null)));

		FlowChartDropAction action = recordDrop(region(2), _vetoed);
		assertNull(((DiagramElementNaming.Name) action.getDropPosition()).getUserObject());

		rebuild();
		_drops.clear();
		replay(action);
		assertSame("Exchangeable elements, the first one is used.", region(1), _drops.get(0).region());
	}

	public void testHandlerWithoutName() throws Throwable {
		ServerDropHandler handler = new UnnamedHandler();
		display(() -> row(region(handler, _allowed), region(handler, _allowed)));

		FlowChartDropAction action = recordDrop(region(0), _vetoed);
		assertNull(((DiagramElementNaming.Name) action.getDropPosition()).getHandler());
		String script = TypedConfiguration.toString(action);
		assertFalse(script, script.contains("handler="));
		_drops.clear();
		replay(action);
		assertSame(handler, _drops.get(0).handler());
	}

	public void testDifferentHandlersWithoutName() throws Throwable {
		ServerDropHandler handler = new UnnamedHandler();
		display(() -> row(region(handler, _allowed), region(new UnnamedHandler(), _allowed)));

		assertRecordingFails(region(0), _vetoed, "different handler");
		assertEquals("The drop is performed.", 1, _drops.size());
		assertSame(handler, _drops.get(0).handler());
	}

	public void testAmbiguousObject() throws Throwable {
		display(() -> row(region("first", node("n", _allowed)), region("first", node("n", _allowed))));

		assertRecordingFails(region(0), _vetoed, "same attribute values");
		assertEquals("The drop is performed.", 1, _drops.size());
	}

	public void testObjectWithoutName() throws Throwable {
		display(() -> region("first", new Object()));

		assertRecordingFails(region(0), _vetoed, "neither be referenced nor described");
		assertEquals("The drop is performed.", 1, _drops.size());
	}

	public void testDragSourceWithoutName() throws Throwable {
		display(() -> region("first", _allowed));

		ApplicationAction action = drop(region(0), dndData(new Object(), _vetoed));
		assertFailed(action, "drag source");
		assertEquals("The drop is performed.", 1, _drops.size());
	}

	public void testDragSourceWithoutModel() throws Throwable {
		display(() -> region("first", _allowed));

		FlowChartDropAction action = (FlowChartDropAction) drop(region(0), dndData(null, _vetoed));
		_drops.clear();
		replay(action);
		assertNull(_drops.get(0).data().getSource().getDragSourceModel());
	}

	public void testDraggedObjectWithoutName() throws Throwable {
		display(() -> region("first", _allowed));

		ApplicationAction action = drop(region(0), dndData(_allowed, node("dragged", null)));
		assertInstanceof(action, RecordingFailedAction.class);
		assertEquals("The drop is performed.", 1, _drops.size());
	}

	/**
	 * The drag source of a table or tree can be recorded, also if it is a transient object.
	 */
	public void testDragSourcesOfComponents() throws Throwable {
		display(() -> region("first", _allowed));
		TableComponent table = (TableComponent) sibling(1);
		TreeComponent tree = (TreeComponent) sibling(2);
		assertInstanceof(table.getTableData().getDragSource(), TableDragSourceByExpression.class);
		assertInstanceof(tree.getTreeData().getDragSource(), TreeDragSourceByExpression.class);

		TLObject described = node("n", _denied);
		described.tUpdateByName("targets", list(_vetoed, _allowed));

		for (Object model : new Object[] { null, _allowed, described }) {
			table.setModel(model);
			tree.setModel(model);
			tree.validateModel(DefaultDisplayContext.getDisplayContext());

			// The only object the table displays to the user.
			TableData tableData = table.getTableData();
			assertDragSource(model, tableData.getDragSource().getDragSourceModel(tableData), _user);
			assertDragSource(tableData, DefaultTableDrag.INSTANCE.getDragSourceModel(tableData), _user);

			TreeData treeData = tree.getTreeData();
			assertDragSource(model, treeData.getDragSource().getDragSourceModel(treeData), _user);
			assertDragSource(treeData, DefaultTreeDrag.INSTANCE.getDragSourceModel(treeData), _user);
		}
	}

	private LayoutComponent sibling(int index) {
		return ((LayoutContainer) _component.getParent()).getChildList().get(index);
	}

	private void assertDragSource(Object expected, Object dragSource, Object dragged) {
		assertSame(expected, dragSource);
		ApplicationAction action = drop(region(0), dndData(dragSource, dragged));
		assertInstanceof(action, FlowChartDropAction.class);
		replay(action);

		Object actual = replayedDragSource();
		if (dragSource instanceof TLObject object && object.tTransient()) {
			assertNotSame(dragSource, actual);
			assertSameValues(object, actual);
		} else {
			assertSame(dragSource, actual);
		}
		assertEquals(list(dragged), new ArrayList<>(_drops.get(0).data().getDragData()));
	}

	private static Object replayedDragSource() {
		assertEquals(1, _drops.size());
		return _drops.get(0).data().getSource().getDragSourceModel();
	}

	private static void assertSameValues(TLObject expected, Object actual) {
		TLObject object = (TLObject) actual;
		assertEquals(expected.tType(), object.tType());
		for (String attribute : List.of("name", "target", "targets")) {
			assertEquals(expected.tValueByName(attribute), object.tValueByName(attribute));
		}
	}

	/**
	 * The handler must not receive a drag source that lacks a value.
	 */
	public void testDragSourceWithUndescribableValue() throws Throwable {
		display(() -> region("first", _allowed));

		TLObject incomplete = node("n", new TransientObject() {
			// No type.
		});
		TLObject nested = node("parent", _allowed);
		nested.tUpdateByName("next", incomplete);
		TLObject cycle = node("cycle", _allowed);
		cycle.tUpdateByName("next", incomplete);

		for (TLObject source : list(incomplete, nested)) {
			assertNotDescribable(source);
		}
		incomplete.tUpdateByName("next", cycle);
		assertNotDescribable(cycle);
	}

	private void assertNotDescribable(TLObject source) {
		_drops.clear();
		ApplicationAction action = drop(region(0), dndData(source, _vetoed));
		assertFailed(action, "can neither be referenced nor described");
		assertSame("The drop is performed.", source, replayedDragSource());
	}

	/**
	 * The names of the element's object and of the drag source do not depend on each other.
	 */
	public void testSharedTransientObject() throws Throwable {
		TLObject first = node("first", _allowed);
		TLObject second = node("second", _denied);
		first.tUpdateByName("next", second);
		second.tUpdateByName("next", first);
		display(() -> row(region("first", second), region("first", first)));

		for (TLObject source : list(first, second)) {
			_drops.clear();
			FlowChartDropAction action =
				(FlowChartDropAction) drop(region(1), dndData(source, _vetoed));

			rebuild();
			replay(action);
			assertSame(region(1), _drops.get(0).region());
			TLObject actual = (TLObject) replayedDragSource();
			assertSameValues(source, actual);
			TLObject next = (TLObject) actual.tValueByName("next");
			assertSameValues((TLObject) source.tValueByName("next"), next);
			assertSame(actual, next.tValueByName("next"));
		}
	}

	public void testElementNotDisplayed() throws Throwable {
		display(() -> row(region("first", _allowed), region("first", node("n", _allowed))));
		FlowChartDropAction persistent = recordDrop(region(0), _vetoed);
		FlowChartDropAction described = recordDrop(region(1), _vetoed);
		_drops.clear();

		display(() -> row(region("second", _allowed), region("first", _denied), region("first", node("n", _denied))));
		assertNotDisplayed(persistent);
		assertNotDisplayed(described);
		assertTrue(_drops.isEmpty());
	}

	public void testNoHandler() throws Throwable {
		display(() -> region((ServerDropHandler) null, _allowed));

		assertNull(drop(region(0), dndData(null, _vetoed)));
	}

	public void testNestedElements() throws Throwable {
		display(() -> {
			Box parent = empty();
			Box child = empty();
			Box clipped = FlowFactory.clipbox(region("first", _allowed), null, null);
			Box label = region("first", _denied);
			return Stack.create()
				.addContent(clipped)
				.addContent(TreeLayout.create()
					.addNode(parent)
					.addNode(child)
					.addConnection(FlowFactory.connection(parent, child, 1.0, "black", null,
						List.of(FlowFactory.decoration(label, null, null, 0.5, OffsetPosition.CENTER)), 0)));
		});

		for (TLObject object : list(_allowed, _denied)) {
			DropRegion region = region(region(0).getUserObject() == object ? 0 : 1);
			FlowChartDropAction action = recordDrop(region, _vetoed);
			_drops.clear();
			replay(action);
			assertSame(region, _drops.get(0).region());
		}
	}

	public void testSecurity() throws Throwable {
		display(() -> row(region("secured", _allowed), region("secured", _denied)));

		ApplicationAction[] actions = new ApplicationAction[2];
		assertScriptExecuted(() -> processDrop(region(0), dndData(null, _vetoed)));
		actions[0] = lastAction();
		assertRefused(() -> processDrop(region(1), dndData(null, _vetoed)));
		actions[1] = lastAction();

		assertScriptExecuted(() -> replay(actions[0]));
		try {
			replay(actions[1]);
			fail("Drop must be refused.");
		} catch (ApplicationAssertion ex) {
			TopLogicException refused = (TopLogicException) ex.getCause();
			assertEquals(
				com.top_logic.model.search.providers.I18NConstants.ERROR_DROP_NOT_ALLOWED__REASON.getKey(),
				refused.getErrorKey().getKey());
		}
	}

	/**
	 * The command sent by the client identifies the element and the drag source.
	 */
	public void testClientCommand() throws Throwable {
		display(() -> row(region("first", _allowed), region("first", _denied)));
		int nodeId = renderedId("DropRegion", 1);

		TestDragSource source = new TestDragSource(_allowed, List.of(_vetoed));
		FrameScope scope = _component.getEnclosingFrameScope();
		scope.addCommandListener(source);
		try {
			String dataUrl =
				DnD.DND_DATA_PREFIX + _component.getName().qualifiedName() + "|" + source.getID() + "|data";
			ApplicationAction action = record(() -> control().executeCommand(DefaultDisplayContext.getDisplayContext(),
				"dispatchDrop", Map.of("nodeId", nodeId, DnD.DATA_PARAM, dataUrl)));

			assertSame(region(1), _drops.get(0).region());
			assertDrop("first", _denied);
			assertEquals(list(_vetoed), new ArrayList<>(_drops.get(0).data().getDragData()));

			replay(action);
			assertDrop("first", _denied);
			assertEquals(list(_vetoed), new ArrayList<>(_drops.get(0).data().getDragData()));
		} finally {
			scope.removeCommandListener(source);
		}
	}

	public void testNotRecording() throws Throwable {
		display(() -> region("first", new Object()));
		int before = events().size();

		ScriptingRecorder.getInstance().setRecordingActive(false);
		control().processDrop(region(0), dndData(new Object(), _vetoed));

		assertEquals(1, _drops.size());
		assertEquals(before, events().size());
	}

	private DropRegion region(int index) {
		return (DropRegion) element(index);
	}

	private Box region(String handler, Object userObject) {
		return region((ServerDropHandler) builder().handler(handler), userObject);
	}

	private Box region(ServerDropHandler handler, Object userObject) {
		return register(FlowFactory.dropRegion(empty(), handler, null, userObject));
	}

	private void processDrop(DropRegion region, DndData data) {
		recording(() -> control().processDrop(region, data));
	}

	/** Performs the drop with active recorder and returns the recorded action. */
	private ApplicationAction drop(DropRegion region, DndData data) {
		return record(() -> control().processDrop(region, data));
	}

	private FlowChartDropAction recordDrop(DropRegion region, Object dragged) {
		ApplicationAction action = drop(region, dndData(_allowed, dragged));
		assertInstanceof(action, FlowChartDropAction.class);
		return (FlowChartDropAction) action;
	}

	private void assertRecordingFails(DropRegion region, Object dragged, String reason) {
		assertFailed(drop(region, dndData(_allowed, dragged)), reason);
	}

	private void assertDrop(String handlerName, Object userObject) {
		assertEquals(1, _drops.size());
		assertSame(builder().handler(handlerName), _drops.get(0).handler());
		assertEquals(userObject, _drops.get(0).region().getUserObject());
	}

	@Override
	protected void replay(ApplicationAction action) {
		_drops.clear();
		super.replay(action);
	}

	private static DndData dndData(Object source, Object dragged) {
		return new DndData(new TestDragSource(source, List.of(dragged)), List.of(dragged),
			context -> ModelResolver.buildModelNameIfAvailable(context, List.of(dragged)));
	}

	private record TestDragSource(Object getDragSourceModel, List<?> dragged)
			implements DragSourceSPI, ControlCommandListener {

		@Override
		public Collection<?> getDragData(String dataId) {
			return dragged;
		}

		@Override
		public Maybe<? extends ModelName> getDragDataName(Object dragSource, String dataId) {
			return Maybe.none();
		}

		@Override
		public String getID() {
			return "testDragSource";
		}

		@Override
		public HandlerResult executeCommand(DisplayContext context, String commandName,
				Map<String, Object> arguments) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void notifyAttachedTo(Object newObservedObject) {
			// Ignore.
		}

		@Override
		public void notifyDetachedFrom(Object observedObject) {
			// Ignore.
		}
	}

	private static final class UnnamedHandler implements ServerDropHandler {

		UnnamedHandler() {
			super();
		}

		@Override
		public void onDrop(DropRegion target, DndData data) {
			_drops.add(new Drop(this, target, data));
		}
	}

	/**
	 * {@link ServerDropHandler} not implemented in TL-Script.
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
			_drops.add(new Drop(this, target, data));
		}
	}

	public static Test suite() {
		return recordingSuite(TestFlowChartDropRecording.class);
	}

}
