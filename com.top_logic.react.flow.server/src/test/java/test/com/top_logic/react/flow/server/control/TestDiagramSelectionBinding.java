/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.react.flow.server.control;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import junit.framework.TestCase;

import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.overlay.ContextMenuSupport;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.GraphEdge;
import com.top_logic.react.flow.data.GraphLayout;
import com.top_logic.react.flow.data.SelectableBox;
import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.data.VerticalLayout;
import com.top_logic.react.flow.data.Widget;
import com.top_logic.react.flow.operations.SelectionUtil;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.react.flow.server.control.DiagramSelectionBinding;
import com.top_logic.react.flow.server.control.FlowDiagramControl;
import com.top_logic.tool.execution.ExecutableState;

import de.haumacher.msgbuf.graph.DefaultScope;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Tests for {@link DiagramSelectionBinding}.
 *
 * <p>
 * The diagram is one selector among several on a shared selection channel: it marks the nodes
 * carrying the value as user object, it writes what the user picks in it, and it leaves a value it
 * has no node for to whoever can display it.
 * </p>
 */
public class TestDiagramSelectionBinding extends TestCase {

	/** A node of the diagram under test. */
	private static final String NODE_A = "a";

	/** Another node of the diagram under test. */
	private static final String NODE_B = "b";

	/** A third node of the diagram under test. */
	private static final String NODE_C = "c";

	/** An object no node of the diagram carries. */
	private static final String ELSEWHERE = "elsewhere";

	/** The object the empty area of a diagram stands for. */
	private static final String DISPLAYED = "displayed";

	/** The object of an edge the user cannot select. */
	private static final String FIXED_EDGE = "fixedEdge";

	/** The object of an edge the user can select. */
	private static final String SELECTABLE_EDGE = "selectableEdge";

	private ReactContext _context;

	private ViewChannel _channel;

	/** The values the channel was notified about, in order. */
	private List<Object> _notifiedValues;

	/** What the diagram told the context menu around it, in order. */
	private List<ContextMenuTarget> _menuTargets;

	private DiagramControl _control;

	private DiagramSelectionBinding _binding;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_menuTargets = new ArrayList<>();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withScope(ContextMenuTargetSink.class, _menuTargets::add);
		_channel = new DefaultViewChannel("selection");
		_notifiedValues = new ArrayList<>();
		_channel.addListener((sender, oldValue, newValue) -> _notifiedValues.add(newValue));

		bind(diagram(false, NODE_A, NODE_B));
	}

	/**
	 * Tests that a value written to the channel from outside marks the node carrying it, and that
	 * the diagram does not write the value back.
	 */
	public void testChannelValueMarksTheNodeCarryingIt() {
		_channel.set(NODE_A);

		assertEquals(Set.of(NODE_A), selectedUserObjects());
		assertTrue("The node itself carries the marking the client draws.", isMarked(NODE_A));
		assertFalse(isMarked(NODE_B));
		assertEquals("The value is the selection, and the diagram only displays it.",
			NODE_A, _channel.get());
		assertEquals("Displaying a value is not a selection made in the diagram.",
			List.of(NODE_A), _notifiedValues);
	}

	/**
	 * Tests that a value no node carries marks nothing and stays on the channel - it is the
	 * selection of whoever wrote it.
	 */
	public void testForeignValueMarksNothingAndIsKept() {
		_channel.set(ELSEWHERE);

		assertEquals(Set.of(), selectedUserObjects());
		assertFalse(isMarked(NODE_A));
		assertFalse(isMarked(NODE_B));
		assertEquals(ELSEWHERE, _channel.get());
		assertEquals(List.of(ELSEWHERE), _notifiedValues);
	}

	/**
	 * Tests that an edge the user cannot select is not marked for the user object it carries: the
	 * value is shown as no selection and stays on the channel, as one no element carries.
	 */
	public void testValueOfAnEdgeThatCannotBeSelectedMarksNothing() {
		GraphEdge fixedEdge = edge(FIXED_EDGE, false);
		GraphEdge selectableEdge = edge(SELECTABLE_EDGE, true);
		bind(graph(fixedEdge, selectableEdge));

		_channel.set(FIXED_EDGE);

		assertEquals(Set.of(), selectedUserObjects());
		assertFalse(SelectionUtil.isSelected(fixedEdge));
		assertFalse(_control.hasElementFor(FIXED_EDGE));
		assertEquals(FIXED_EDGE, _channel.get());

		_channel.set(SELECTABLE_EDGE);

		assertEquals(Set.of(SELECTABLE_EDGE), selectedUserObjects());
		assertTrue(SelectionUtil.isSelected(selectableEdge));
	}

	/**
	 * Tests that a diagram showing one selected node at a time cannot display a set - not even one
	 * naming its own nodes - and does not take it from whoever can.
	 */
	public void testSingleSelectDiagramIgnoresASet() {
		Set<String> value = Set.of(NODE_A, NODE_B);
		_channel.set(value);

		assertEquals(Set.of(), selectedUserObjects());
		assertFalse(isMarked(NODE_A));
		assertFalse(isMarked(NODE_B));
		assertEquals("The value belongs to whoever wrote it.", value, _channel.get());
		assertEquals(List.of(value), _notifiedValues);
	}

	/**
	 * Tests that a diagram showing several selected nodes marks every node of a set.
	 */
	public void testMultiSelectDiagramMarksEveryNodeOfASet() {
		bind(diagram(true, NODE_A, NODE_B));

		Set<String> value = Set.of(NODE_A, NODE_B);
		_channel.set(value);

		assertEquals(Set.of(NODE_A, NODE_B), selectedUserObjects());
		assertTrue(isMarked(NODE_A));
		assertTrue(isMarked(NODE_B));
		assertEquals(value, _channel.get());
	}

	/**
	 * Tests that a set naming a node the diagram does not have marks the node it has, and leaves
	 * the value alone - the missing one is somebody else's to display.
	 */
	public void testSetWithForeignKeyMarksTheNodePresent() {
		bind(diagram(true, NODE_A, NODE_B));

		Set<String> value = Set.of(NODE_A, ELSEWHERE);
		_channel.set(value);

		assertEquals(Set.of(NODE_A), selectedUserObjects());
		assertEquals("A key no diagram has a node for is nobody's to drop.", value, _channel.get());
	}

	/**
	 * Tests that a selection the user makes in the diagram becomes the channel value: the client
	 * sends what it selected as a patch of the shared diagram, and the user object of the node it
	 * marked is written.
	 */
	public void testSelectionMadeInTheDiagramIsWritten() throws IOException {
		clientSelects(NODE_B);

		assertEquals(NODE_B, _channel.get());
		assertEquals(Set.of(NODE_B), selectedUserObjects());
		assertEquals(List.of(NODE_B), _notifiedValues);
	}

	/**
	 * Tests that the selection the user gives up in the diagram clears the channel.
	 */
	public void testDeselectionInTheDiagramClearsTheValue() throws IOException {
		_channel.set(NODE_A);

		clientSelects(null);

		assertNull(_channel.get());
		assertEquals(Set.of(), selectedUserObjects());
	}

	/**
	 * Tests that a diagram built anew keeps the selection on the node still carrying it, and leaves
	 * the value alone.
	 */
	public void testReplacedDiagramKeepsTheNodeItStillHas() {
		_channel.set(NODE_A);

		_control.setModel(diagram(false, NODE_A, ELSEWHERE));

		assertEquals(Set.of(NODE_A), selectedUserObjects());
		assertTrue("The node of the diagram now displayed carries the marking.", isMarked(NODE_A));
		assertEquals(NODE_A, _channel.get());
		assertEquals("The carried-over selection is not a selection made in the diagram.",
			List.of(NODE_A), _notifiedValues);
	}

	/**
	 * Tests that the value is given up when the diagram built anew has no node for it any more:
	 * nobody displays it, and no click could correct it.
	 */
	public void testReplacedDiagramWithoutTheNodeClearsTheValue() {
		_channel.set(NODE_A);

		_control.setModel(diagram(false, NODE_B));

		assertEquals(Set.of(), selectedUserObjects());
		assertNull("The node displaying the value is gone.", _channel.get());
		assertEquals("The value was written once for the node and once for its loss.",
			Arrays.asList(NODE_A, null), _notifiedValues);
	}

	/**
	 * Tests that a node appearing only with the diagram built anew is marked as soon as it does -
	 * the object a create command wrote to the channel before the diagram caught up with it.
	 */
	public void testReplacedDiagramMarksTheNodeAppearingForTheValue() {
		_channel.set(ELSEWHERE);
		assertEquals("No node carries it yet.", Set.of(), selectedUserObjects());

		_control.setModel(diagram(false, NODE_A, ELSEWHERE));

		assertEquals(Set.of(ELSEWHERE), selectedUserObjects());
		assertTrue(isMarked(ELSEWHERE));
		assertEquals(ELSEWHERE, _channel.get());
		assertEquals("The value was there all along.", List.of(ELSEWHERE), _notifiedValues);
	}

	/**
	 * Tests that the marking a replaced diagram carries over is part of the diagram the client
	 * mounts on, rather than a patch racing that mount.
	 */
	public void testCarriedOverMarkingIsPartOfTheServedDiagram() {
		_channel.set(NODE_A);

		_control.setModel(diagram(false, NODE_A, NODE_B));

		Diagram served = readAsClient(_control.render());
		assertEquals("The client draws the marking from the diagram it mounts on.",
			Set.of(NODE_A), markedCssClasses(served));
	}

	/**
	 * Tests that a disposed binding leaves the diagram alone.
	 */
	public void testDisposedBindingDoesNotMarkAnything() {
		_binding.dispose();

		_channel.set(NODE_A);

		assertEquals(Set.of(), selectedUserObjects());
		assertFalse(isMarked(NODE_A));
		assertEquals("Nothing of the diagram writes the channel any more.", NODE_A, _channel.get());
	}

	/**
	 * Tests that a selection the user makes in a disposed diagram is not written either.
	 */
	public void testDisposedBindingDoesNotWriteTheValue() throws IOException {
		String diagramJson = _control.render();
		_binding.dispose();

		_control.executeClientCommand(FlowDiagramControl.CMD_UPDATE,
			Map.of(FlowDiagramControl.ARG_PATCH, clientSelectionPatch(diagramJson, NODE_B)));

		assertEquals("The diagram displays what the client marked.", Set.of(NODE_B), selectedUserObjects());
		assertNull("Nothing of the diagram writes the channel any more.", _channel.get());
	}

	/**
	 * Tests that a diagram built anew without a displayed node keeps the selected object it never
	 * displayed - the object a second selector over a larger set of elements selected.
	 */
	public void testReplacedDiagramKeepsTheUndisplayedObject() {
		bind(diagram(true, NODE_A, NODE_B));
		_channel.set(Set.of(NODE_A, ELSEWHERE));

		_control.setModel(diagram(true, NODE_B));

		assertEquals(Set.of(), selectedUserObjects());
		assertEquals("Only the vanished node is given up.", ELSEWHERE, _channel.get());
	}

	/**
	 * Tests that an update of the client not touching the selection (a zoom, a pan) leaves a
	 * selected object alone the diagram does not display.
	 */
	public void testUpdateWithoutSelectionChangeKeepsTheUndisplayedObject() throws IOException {
		bind(diagram(true, NODE_A, NODE_B));
		Set<String> value = Set.of(NODE_A, ELSEWHERE);
		_channel.set(value);

		clientPatch(diagram -> diagram.setViewBoxWidth(500));

		assertEquals(Set.of(NODE_A), selectedUserObjects());
		assertEquals(value, _channel.get());
	}

	/**
	 * Tests that a click with a modifier key adds the clicked node to the selection and keeps the
	 * selected object the diagram does not display.
	 */
	public void testModifierClickKeepsTheUndisplayedObject() throws IOException {
		bind(diagram(true, NODE_A, NODE_B));
		_channel.set(ELSEWHERE);

		clientPatch(diagram -> {
			diagram.setIncrementalSelection(true);
			select(diagram, NODE_A);
		});

		assertEquals(Set.of(NODE_A), selectedUserObjects());
		assertEquals(Set.of(ELSEWHERE, NODE_A), _channel.get());
	}

	/**
	 * Tests that a plain click replaces the whole selection, also the object the diagram does not
	 * display.
	 */
	public void testPlainClickDropsTheUndisplayedObject() throws IOException {
		bind(diagram(true, NODE_A, NODE_B));
		_channel.set(Set.of(NODE_B, ELSEWHERE));

		clientPatch(diagram -> {
			diagram.setIncrementalSelection(false);
			deselectAll(diagram);
			select(diagram, NODE_A);
		});

		assertEquals(Set.of(NODE_A), selectedUserObjects());
		assertEquals(NODE_A, _channel.get());
	}

	/**
	 * Tests that a plain click on the diagram background drops the selected object the diagram
	 * does not display, even if no node of the diagram was selected.
	 */
	public void testBackgroundClickDropsTheUndisplayedObject() throws IOException {
		bind(diagram(true, NODE_A, NODE_B));
		_channel.set(ELSEWHERE);

		clientPatch(diagram -> {
			diagram.setIncrementalSelection(false);
			deselectAll(diagram);
		});

		assertNull(_channel.get());
	}

	/**
	 * Tests that in a diagram showing one selected node at a time, the node clicked replaces the
	 * selected object the diagram does not display, also with a modifier key.
	 */
	public void testSingleSelectClickReplacesTheUndisplayedObject() throws IOException {
		_channel.set(ELSEWHERE);

		clientPatch(diagram -> {
			diagram.setIncrementalSelection(true);
			select(diagram, NODE_A);
		});

		assertEquals(NODE_A, _channel.get());
	}

	/**
	 * Tests that a context menu opened on an element outside the selection acts on that element
	 * alone, and that the selection stays, also the selected objects the diagram does not display.
	 */
	public void testContextMenuOnUnselectedElement() throws IOException {
		bind(diagram(true, NODE_A, NODE_B, NODE_C));
		Set<String> value = Set.of(NODE_A, NODE_B, ELSEWHERE);
		_channel.set(value);
		_notifiedValues.clear();

		contextMenuOn(NODE_C);

		assertEquals(List.of(ContextMenuTarget.only(NODE_C)), _menuTargets);
		assertSelectionUntouched(value);
	}

	/**
	 * Tests that a context menu opened on an element of a selection of several elements acts on the
	 * whole selection, also on the selected objects the diagram does not display.
	 */
	public void testContextMenuOnSelectedElement() throws IOException {
		bind(diagram(true, NODE_A, NODE_B, NODE_C));
		Set<String> value = Set.of(NODE_A, NODE_B, ELSEWHERE);
		_channel.set(value);
		_notifiedValues.clear();

		contextMenuOn(NODE_B);

		assertEquals(List.of(new ContextMenuTarget(NODE_B, value)), _menuTargets);
		assertSelectionUntouched(value);
	}

	/**
	 * Tests that a context menu opened on the selected element of a single-select diagram acts on
	 * its object as itself, and one opened on the other element leaves the selected one selected.
	 */
	public void testContextMenuOfSingleSelect() throws IOException {
		_channel.set(NODE_A);
		_notifiedValues.clear();

		contextMenuOn(NODE_A);
		contextMenuOn(NODE_B);

		assertEquals(List.of(ContextMenuTarget.only(NODE_A), ContextMenuTarget.only(NODE_B)), _menuTargets);
		assertEquals(Set.of(NODE_A), selectedUserObjects());
		assertEquals(NODE_A, _channel.get());
		assertEquals(List.of(), _notifiedValues);
	}

	/**
	 * Tests that a context menu opened on the empty area of a diagram whose empty area stands for no
	 * object acts on nothing, and that the selection stays.
	 */
	public void testContextMenuOnEmptyArea() throws IOException {
		bind(diagram(true, NODE_A, NODE_B, NODE_C));
		Set<String> value = Set.of(NODE_A, NODE_B, ELSEWHERE);
		_channel.set(value);
		_notifiedValues.clear();

		contextMenuOn(null);

		assertEquals(List.of(ContextMenuTarget.only(null)), _menuTargets);
		assertSelectionUntouched(value);
	}

	/**
	 * Tests that a context menu opened on the empty area acts on the object that area stands for,
	 * although no element was clicked, and that the selection stays.
	 */
	public void testContextMenuOnEmptyAreaStandingForAnObject() throws IOException {
		bind(diagram(true, NODE_A, NODE_B, NODE_C), () -> DISPLAYED);
		Set<String> value = Set.of(NODE_A, NODE_B, ELSEWHERE);
		_channel.set(value);
		_notifiedValues.clear();

		contextMenuOn(null);

		assertEquals(List.of(new ContextMenuTarget(null, DISPLAYED)), _menuTargets);
		assertSelectionUntouched(value);
	}

	/**
	 * Tests that an element of a diagram displayed no more, named by a late client, is no target.
	 */
	public void testContextMenuOnReplacedDiagram() throws IOException {
		Map<String, Object> onA = contextMenuArguments(NODE_A);
		_control.setModel(diagram(false, NODE_A, NODE_B));
		_control.render();

		_control.executeClientCommand(FlowDiagramControl.CMD_CONTEXT_MENU, onA);

		assertEquals(List.of(), _menuTargets);
	}

	/**
	 * Tests that a disposed binding computes no target any more: the menu acts on the element alone.
	 */
	public void testContextMenuAfterDispose() throws IOException {
		bind(diagram(true, NODE_A, NODE_B));
		_channel.set(Set.of(NODE_A, NODE_B));
		_binding.dispose();

		contextMenuOn(NODE_A);

		assertEquals(List.of(ContextMenuTarget.only(NODE_A)), _menuTargets);
	}

	/**
	 * Tests that a diagram outside every context menu tells the client so and offers no command for
	 * one.
	 */
	public void testNoContextMenu() {
		assertEquals(ExecutableState.EXECUTABLE,
			_control.scriptingCommandState(FlowDiagramControl.CMD_CONTEXT_MENU));
		assertEquals(Boolean.TRUE, _control.reportsContextMenu());

		DiagramControl alone = new DiagramControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")),
			diagram(false, NODE_A));

		assertEquals(ExecutableState.NOT_EXEC_HIDDEN,
			alone.scriptingCommandState(FlowDiagramControl.CMD_CONTEXT_MENU));
		assertEquals(Boolean.FALSE, alone.reportsContextMenu());
	}

	/**
	 * Asserts that the nodes {@link #NODE_A} and {@link #NODE_B} are still the selected ones on the
	 * server and in the client, and that nothing was written to the channel holding the given value.
	 */
	private void assertSelectionUntouched(Object value) {
		assertEquals(Set.of(NODE_A, NODE_B), selectedUserObjects());
		assertTrue(isMarked(NODE_A));
		assertTrue(isMarked(NODE_B));
		assertFalse(isMarked(NODE_C));
		assertEquals(Set.of(NODE_A, NODE_B), markedCssClasses(readAsClient(_control.render())));
		assertEquals(value, _channel.get());
		assertEquals("Nothing is written.", List.of(), _notifiedValues);
	}

	@Override
	protected void tearDown() throws Exception {
		_binding.dispose();

		super.tearDown();
	}

	/**
	 * Creates the control for the given diagram and binds it to the channel, replacing what was
	 * bound before.
	 */
	private void bind(Diagram diagram) {
		bind(diagram, () -> null);
	}

	/**
	 * Like {@link #bind(Diagram)}, for a diagram whose empty area stands for the given object.
	 */
	private void bind(Diagram diagram, Supplier<?> emptyAreaSelection) {
		if (_binding != null) {
			_binding.dispose();
		}
		_control = new DiagramControl(_context, diagram);
		_binding = new DiagramSelectionBinding(_control, _channel, emptyAreaSelection);
	}

	/** The user objects of the nodes the diagram displays as selected. */
	private Set<Object> selectedUserObjects() {
		return _control.getSelectedUserObjects();
	}

	/** Whether the node carrying the given user object is marked as selected. */
	private boolean isMarked(String userObject) {
		Widget node = node(_control.getModel(), widget -> userObject.equals(widget.getUserObject()));
		assertNotNull("No node for '" + userObject + "'.", node);
		return SelectionUtil.isSelected(node)
			&& _control.getModel().getSelection().contains(node);
	}

	/**
	 * Selects the node carrying the given user object the way the client does: on its own copy of
	 * the shared diagram, sending the change back as a msgbuf patch.
	 *
	 * @param userObject
	 *        The user object of the node to select, or <code>null</code> to give the selection up.
	 */
	private void clientSelects(String userObject) throws IOException {
		_control.executeClientCommand(FlowDiagramControl.CMD_UPDATE,
			Map.of(FlowDiagramControl.ARG_PATCH, clientSelectionPatch(_control.render(), userObject)));
	}

	/**
	 * Opens the context menu on the node carrying the given user object the way the client does:
	 * naming the node by the ID the client knows it by.
	 *
	 * @param userObject
	 *        The user object of the node, or <code>null</code> for the empty area of the diagram.
	 */
	private void contextMenuOn(String userObject) throws IOException {
		_control.executeClientCommand(FlowDiagramControl.CMD_CONTEXT_MENU, contextMenuArguments(userObject));
	}

	private Map<String, Object> contextMenuArguments(String userObject) throws IOException {
		if (userObject == null) {
			return Map.of();
		}
		DefaultScope clientScope = new DefaultScope(2, 1);
		Diagram clientDiagram = Diagram.readDiagram(clientScope, new JsonReader(new StringR(_control.render())));
		Widget node = node(clientDiagram, widget -> userObject.equals(widget.getCssClass()));
		assertNotNull("No node for '" + userObject + "' in the served diagram.", node);
		return Map.of(FlowDiagramControl.ARG_NODE_ID, Integer.valueOf(clientScope.id(node)));
	}

	/**
	 * The patch the client sends after selecting the node with the given user object in the given
	 * serialized diagram.
	 */
	private static String clientSelectionPatch(String diagramJson, String userObject) throws IOException {
		DefaultScope clientScope = new DefaultScope(2, 1);
		Diagram clientDiagram = Diagram.readDiagram(clientScope, new JsonReader(new StringR(diagramJson)));

		// The user object never reaches the client (it is a transient property), so the client
		// knows the node by what it draws: its CSS class.
		Widget node = userObject == null ? null : node(clientDiagram, widget -> userObject.equals(widget.getCssClass()));
		assertTrue("No node for '" + userObject + "' in the served diagram.", userObject == null || node != null);

		// As SelectableBoxOperations.onClick makes a selection unique.
		for (Widget selected : clientDiagram.getSelection()) {
			SelectionUtil.setSelected(selected, false);
		}
		if (node == null) {
			clientDiagram.setSelection(Collections.emptyList());
		} else {
			clientDiagram.setSelection(Collections.singletonList(node));
			SelectionUtil.setSelected(node, true);
		}

		StringW patch = new StringW();
		clientScope.createPatch(new JsonWriter(patch));
		return patch.toString();
	}

	/**
	 * Applies the given change to the client's copy of the shared diagram and sends it back as a
	 * msgbuf patch, the way the client does.
	 */
	private void clientPatch(Consumer<Diagram> change) throws IOException {
		DefaultScope clientScope = new DefaultScope(2, 1);
		Diagram clientDiagram = Diagram.readDiagram(clientScope, new JsonReader(new StringR(_control.render())));

		change.accept(clientDiagram);

		StringW patch = new StringW();
		clientScope.createPatch(new JsonWriter(patch));
		_control.executeClientCommand(FlowDiagramControl.CMD_UPDATE,
			Map.of(FlowDiagramControl.ARG_PATCH, patch.toString()));
	}

	/** Adds the node drawn with the given CSS class to the selection of the client's diagram. */
	private static void select(Diagram clientDiagram, String cssClass) {
		Widget node = node(clientDiagram, widget -> cssClass.equals(widget.getCssClass()));
		assertNotNull("No node for '" + cssClass + "' in the served diagram.", node);
		clientDiagram.getSelection().add(node);
		SelectionUtil.setSelected(node, true);
	}

	/** Deselects every node of the client's diagram. */
	private static void deselectAll(Diagram clientDiagram) {
		for (Widget selected : clientDiagram.getSelection()) {
			SelectionUtil.setSelected(selected, false);
		}
		clientDiagram.setSelection(Collections.emptyList());
	}

	/** Reads a serialized diagram the way the client mounts on it. */
	private static Diagram readAsClient(String diagramJson) {
		try {
			return Diagram.readDiagram(new DefaultScope(2, 1), new JsonReader(new StringR(diagramJson)));
		} catch (IOException ex) {
			throw new AssertionError("Cannot read the served diagram.", ex);
		}
	}

	/** The CSS classes of the nodes the given diagram displays as selected. */
	private static Set<String> markedCssClasses(Diagram diagram) {
		Set<String> result = new LinkedHashSet<>();
		WidgetTraversal.visitAll(diagram, widget -> {
			if (SelectionUtil.isSelected(widget)) {
				result.add(widget.getCssClass());
			}
		});
		return result;
	}

	/** The first widget of the given diagram matching the given criterion, or <code>null</code>. */
	private static Widget node(Diagram diagram, Predicate<Widget> criterion) {
		List<Widget> found = new ArrayList<>();
		WidgetTraversal.visitAll(diagram, widget -> {
			if (found.isEmpty() && criterion.test(widget)) {
				found.add(widget);
			}
		});
		return found.isEmpty() ? null : found.get(0);
	}

	/**
	 * A diagram of one selectable node per given user object, each node also carrying it as its CSS
	 * class, so that the client can tell the nodes apart.
	 */
	private static Diagram diagram(boolean multiSelect, String... userObjects) {
		VerticalLayout root = VerticalLayout.create();
		for (String userObject : userObjects) {
			root.addContent(SelectableBox.create()
				.setContent(Text.create().setValue(userObject))
				.setCssClass(userObject)
				.setUserObject(userObject));
		}
		return Diagram.create().setRoot(root).setMultiSelect(multiSelect);
	}

	/**
	 * A multi-select diagram of a graph connecting the nodes {@link #NODE_A} and {@link #NODE_B} by
	 * the given edges.
	 */
	private static Diagram graph(GraphEdge... edges) {
		SelectableBox a = SelectableBox.create().setContent(Text.create().setValue(NODE_A)).setUserObject(NODE_A);
		SelectableBox b = SelectableBox.create().setContent(Text.create().setValue(NODE_B)).setUserObject(NODE_B);
		GraphLayout graph = GraphLayout.create();
		graph.addNode(a);
		graph.addNode(b);
		for (GraphEdge edge : edges) {
			graph.addEdge(edge.setSource(a).setTarget(b));
		}
		return Diagram.create().setRoot(graph).setMultiSelect(true);
	}

	/** An edge carrying the given user object. */
	private static GraphEdge edge(String userObject, boolean selectable) {
		GraphEdge edge = GraphEdge.create().setSelectable(selectable);
		edge.setUserObject(userObject);
		return edge;
	}

	/**
	 * A {@link FlowDiagramControl} whose serialization the test reads, as the client receives it.
	 */
	private static class DiagramControl extends FlowDiagramControl {

		/** State key the serialized diagram is written to. */
		private static final String DIAGRAM_STATE = "diagram";

		/**
		 * Creates a {@link DiagramControl}.
		 */
		DiagramControl(ReactContext context, Diagram diagram) {
			super(context, diagram);
		}

		/**
		 * Serializes the diagram the way rendering does and answers what the client is served.
		 */
		String render() {
			onBeforeWrite();
			return (String) getState(DIAGRAM_STATE);
		}

		/** Whether the client is asked to report the element a context menu is opened on. */
		Object reportsContextMenu() {
			return getState(ContextMenuSupport.REPORTS_CONTEXT_MENU);
		}
	}

}
