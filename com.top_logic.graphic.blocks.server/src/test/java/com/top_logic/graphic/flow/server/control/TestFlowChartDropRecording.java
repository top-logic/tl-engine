/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.control;

import static com.top_logic.graphic.flow.server.scripting.I18NConstants.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.providers.AbstractDropSecurityTest;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.graphic.flow.callback.DiagramHandler;
import com.top_logic.graphic.flow.data.Box;
import com.top_logic.graphic.flow.data.Diagram;
import com.top_logic.graphic.flow.data.DropRegion;
import com.top_logic.graphic.flow.data.HorizontalLayout;
import com.top_logic.graphic.flow.data.OffsetPosition;
import com.top_logic.graphic.flow.data.Stack;
import com.top_logic.graphic.flow.data.TreeLayout;
import com.top_logic.graphic.flow.server.script.FlowFactory;
import com.top_logic.graphic.flow.server.scripting.DiagramElementNaming;
import com.top_logic.graphic.flow.server.scripting.FlowChartDropActionOp.FlowChartDropAction;
import com.top_logic.graphic.flow.server.ui.FlowChartBuilder;
import com.top_logic.graphic.flow.server.ui.FlowChartComponent;
import com.top_logic.graphic.flow.server.ui.ScriptFlowChartBuilder.Config.HandlerDefinition;
import com.top_logic.graphic.flow.server.ui.handler.ServerDropHandler;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.dnd.DndData;
import com.top_logic.layout.dnd.DragSourceSPI;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.RecordingFailedAction;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder.Event;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.component.TableComponent;
import com.top_logic.layout.table.dnd.DefaultTableDrag;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.layout.tree.component.TreeComponent;
import com.top_logic.layout.tree.dnd.DefaultTreeDrag;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutContainer;
import com.top_logic.mig.html.layout.LayoutUtils;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.search.providers.TableDragSourceByExpression;
import com.top_logic.model.search.providers.TreeDragSourceByExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of recording and replaying drops on elements of a flow chart.
 * 
 * @see DiagramControl#processDrop(int, DndData)
 * @see FlowChartDropAction
 */
@SuppressWarnings("javadoc")
public class TestFlowChartDropRecording extends AbstractDropSecurityTest<FlowChartComponent> {

	private static final String CONFIG_FILE = "TestFlowChartDropRecording.xml";

	private static final String NODE_TYPE = "TestFlowChartDropRecording:Node";

	/** Creates the contents of the displayed diagram. */
	static Supplier<Box> _content;

	private final List<ApplicationAction> _events = new ArrayList<>();

	/** Provides the actions recorded since its creation. */
	private Iterator<Event> _newEvents;

	/** The drops performed so far. */
	static final List<Drop> _drops = new ArrayList<>();

	private record Drop(DiagramHandler handler, DropRegion region, DndData data) {
		// Pure data.
	}

	@Override
	protected void setUp() throws Exception {
		_drops.clear();
		_content = TestFlowChartDropRecording::empty;
		super.setUp();
		_newEvents = ScriptingRecorder.getInstance().getEventPointer();
		_component.getMainLayout().addComponent(_component.getParent());
		((SubsessionHandler) _component.getMainLayout().getLayoutContext()).enableUpdate(true);

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			DynamicModelService.extendModel(new AssertProtocol(), ModelService.getApplicationModel(),
				ModelService.getInstance().getFactory(),
				ClassRelativeBinaryContent.withSuffix(TestFlowChartDropRecording.class, "model.xml"));
			tx.commit();
		}
	}

	private static Box empty() {
		return FlowFactory.empty(0, 0, null, null);
	}

	@Override
	protected TLObject newTarget(String name) {
		return TestPerson.createPerson("flowDrop_" + name);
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
	 * The drag source of a table or tree can be recorded, unless it is a transient object.
	 */
	public void testDragSourcesOfComponents() throws Throwable {
		display(() -> region("first", _allowed));
		TableComponent table = (TableComponent) sibling(1);
		TreeComponent tree = (TreeComponent) sibling(2);
		assertInstanceof(table.getTableData().getDragSource(), TableDragSourceByExpression.class);
		assertInstanceof(tree.getTreeData().getDragSource(), TreeDragSourceByExpression.class);

		for (Object model : new Object[] { null, _allowed, node("n", null) }) {
			table.setModel(model);
			tree.setModel(model);
			tree.validateModel(DefaultDisplayContext.getDisplayContext());
			boolean recordable = !(model instanceof TLObject object && object.tTransient());

			TableData tableData = table.getTableData();
			assertDragSource(recordable, model, tableData.getDragSource().getDragSourceModel(tableData));
			assertDragSource(true, tableData, DefaultTableDrag.INSTANCE.getDragSourceModel(tableData));

			TreeData treeData = tree.getTreeData();
			assertDragSource(recordable, model, treeData.getDragSource().getDragSourceModel(treeData));
			assertDragSource(true, treeData, DefaultTreeDrag.INSTANCE.getDragSourceModel(treeData));
		}
	}

	private LayoutComponent sibling(int index) {
		return ((LayoutContainer) _component.getParent()).getChildList().get(index);
	}

	private void assertDragSource(boolean recordable, Object expected, Object dragSource) {
		assertSame(expected, dragSource);
		// The only object the table displays to the user.
		ApplicationAction action = drop(region(0), dndData(dragSource, _user));
		if (recordable) {
			assertInstanceof(action, FlowChartDropAction.class);
			replay(action);
			assertSame(dragSource, _drops.get(0).data().getSource().getDragSourceModel());
			assertEquals(list(_user), new ArrayList<>(_drops.get(0).data().getDragData()));
		} else {
			assertFailed(action, "drag source");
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
			DropRegion region = _regions.stream().filter(r -> r.getUserObject() == object).findFirst().get();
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

	public void testNotRecording() throws Throwable {
		display(() -> region("first", new Object()));
		int before = events().size();

		ScriptingRecorder.getInstance().setRecordingActive(false);
		control().processDrop(region(0), dndData(new Object(), _vetoed));

		assertEquals(1, _drops.size());
		assertEquals(before, events().size());
	}

	/** The {@link DropRegion}s of the displayed diagram in the order of their creation. */
	private static final List<DropRegion> _regions = new ArrayList<>();

	private DropRegion region(int index) {
		return _regions.get(index);
	}

	private Box region(String handler, Object userObject) {
		return region((ServerDropHandler) builder().handler(handler), userObject);
	}

	private Box region(ServerDropHandler handler, Object userObject) {
		DropRegion result =
			(DropRegion) FlowFactory.dropRegion(empty(), handler, null, userObject);
		_regions.add(result);
		return result;
	}

	private static Box row(Box... boxes) {
		HorizontalLayout result =
			HorizontalLayout.create();
		for (Box box : boxes) {
			result.addContent(box);
		}
		return result;
	}

	private TestBuilder builder() {
		return (TestBuilder) _component.getBuilder();
	}

	private static TLObject node(String name, TLObject target) {
		TLObject result = TransientModelFactory
			.createTransientObject((TLClass) TLModelUtil.resolveQualifiedName(NODE_TYPE));
		result.tUpdateByName("name", name);
		result.tUpdateByName("target", target);
		return result;
	}

	private void display(Supplier<Box> content) {
		MainLayout mainLayout = _component.getMainLayout();
		mainLayout.setVisible(true);
		// The test runs in a user context that does not inherit the layout of the setup.
		TLContextManager.initLayoutContext(TLContextManager.getSubSession(),
			new SubsessionHandler(new ContentHandlersRegistry(), new WindowId("test"), null, null) {
				@Override
				public MainLayout getMainLayout() {
					return mainLayout;
				}
			});
		LayoutUtils.setContextComponent(DefaultDisplayContext.getDisplayContext(), mainLayout);
		_component.getParent().setVisible(true);
		_content = content;
		rebuild();
	}

	/** Displays a new diagram with the same contents. */
	private void rebuild() {
		_regions.clear();
		Diagram before = (Diagram) _component.diagramChannel().get();
		_component.invalidate();
		_component.validateModel(DefaultDisplayContext.getDisplayContext());
		assertNotSame(before, _component.diagramChannel().get());
	}

	private DiagramControl control() {
		return (DiagramControl) _component.getRenderingControl();
	}

	private void processDrop(DropRegion region, DndData data) {
		ScriptingRecorder.getInstance().setRecordingActive(true);
		ScriptingRecorder.enableFollowUpAction();
		try {
			control().processDrop(region, data);
		} finally {
			ScriptingRecorder.getInstance().setRecordingActive(false);
		}
	}

	/** Performs the drop with active recorder and returns the recorded action. */
	private ApplicationAction drop(DropRegion region, DndData data) {
		int before = events().size();
		processDrop(region, data);
		List<ApplicationAction> events = events();
		return events.size() == before ? null : events.get(events.size() - 1);
	}

	private FlowChartDropAction recordDrop(DropRegion region, Object dragged) {
		ApplicationAction action = drop(region, dndData(_allowed, dragged));
		assertInstanceof(action, FlowChartDropAction.class);
		return (FlowChartDropAction) action;
	}

	private void assertRecordingFails(DropRegion region, Object dragged, String reason) {
		assertFailed(drop(region, dndData(_allowed, dragged)), reason);
	}

	private static void assertFailed(ApplicationAction action, String reason) {
		String message = ((RecordingFailedAction) action).getMessage();
		assertTrue(message, message.contains(reason));
	}

	private ApplicationAction lastAction() {
		List<ApplicationAction> events = events();
		return events.get(events.size() - 1);
	}

	/** All actions recorded in the current test. */
	private List<ApplicationAction> events() {
		while (_newEvents.hasNext()) {
			_events.add(_newEvents.next().getAction());
		}
		return _events;
	}

	private void assertDrop(String handlerName, Object userObject) {
		assertEquals(1, _drops.size());
		assertSame(builder().handler(handlerName), _drops.get(0).handler());
		assertEquals(userObject, _drops.get(0).region().getUserObject());
	}

	/** Replays the given action after storing it in a script and loading it again. */
	private void replay(ApplicationAction action) {
		_drops.clear();
		ApplicationAction loaded;
		try {
			loaded = (ApplicationAction) TypedConfiguration.fromString(TypedConfiguration.toString(action));
		} catch (Exception ex) {
			throw fail("Cannot load recorded action.", ex);
		}
		ApplicationActionOp<?> op =
			(ApplicationActionOp<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(loaded);
		ActionContext context =
			new LiveActionContext(null, _component.getMainLayout(), DefaultDisplayContext.getDisplayContext());
		op.process(context, null);
	}

	private void assertNotDisplayed(FlowChartDropAction action) {
		try {
			replay(action);
		} catch (ApplicationAssertion ex) {
			// The assertion is reported in the language of the user.
			String expected = Resources.getInstance()
				.getString(ERROR_ELEMENT_NOT_DISPLAYED__COMPONENT_ELEMENT.fill(_component.getName(), ""));
			assertTrue(ex.getMessage(), ex.getMessage().contains(expected));
			return;
		}
		fail("Replay must fail.");
	}

	private static DndData dndData(Object source, Object dragged) {
		return new DndData(new TestDragSource(source), List.of(dragged),
			context -> ModelResolver.buildModelName(context, List.of(dragged)));
	}

	private record TestDragSource(Object getDragSourceModel) implements DragSourceSPI {

		@Override
		public Collection<?> getDragData(String dataId) {
			return Collections.emptyList();
		}

		@Override
		public Maybe<? extends ModelName> getDragDataName(Object dragSource, String dataId) {
			return Maybe.none();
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

	/**
	 * {@link FlowChartBuilder} displaying {@link TestFlowChartDropRecording#_content}.
	 */
	public static class TestBuilder extends AbstractConfiguredInstance<TestBuilder.Config>
			implements FlowChartBuilder {

		public interface Config extends PolymorphicConfiguration<TestBuilder> {

			@Name("handlers")
			@EntryTag("handler")
			@Key(HandlerDefinition.NAME_ATTRIBUTE)
			Map<String, HandlerDefinition<? extends DiagramHandler>> getHandlers();

		}

		private final Map<String, DiagramHandler> _handlers;

		public TestBuilder(InstantiationContext context, Config config) {
			super(context, config);
			_handlers = TypedConfiguration.getInstanceMap(context, config.getHandlers());
		}

		DiagramHandler handler(String name) {
			return _handlers.get(name);
		}

		@Override
		public boolean supportsModel(Object model, LayoutComponent component) {
			return true;
		}

		@Override
		public Diagram getModel(Object businessModel, LayoutComponent component) {
			return Diagram.create().setRoot(_content.get());
		}
	}

	public static Test suite() {
		return suite(TestFlowChartDropRecording.class, CONFIG_FILE,
			ModelResolver.Module.INSTANCE,
			ScriptingRecorder.Module.INSTANCE,
			TableConfigurationFactory.Module.INSTANCE);
	}

}
