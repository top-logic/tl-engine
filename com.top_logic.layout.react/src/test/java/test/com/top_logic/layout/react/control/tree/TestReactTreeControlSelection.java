/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.tree;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.tree.ActivateNodeArguments;
import com.top_logic.layout.react.control.tree.ExpandNodeArguments;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.tree.SelectNodeArguments;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.mig.html.AbstractRestrainedSelectionModel;
import com.top_logic.mig.html.DefaultMultiSelectionModel;
import com.top_logic.mig.html.DefaultSingleSelectionModel;
import com.top_logic.mig.html.SelectionModel;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.table.SelectionMode;

/**
 * Tests that a selection gesture on a {@link ReactTreeControl} reaches the selection model as a
 * single event.
 *
 * <p>
 * Every display, command and channel following the selection runs once per event, so a gesture
 * that replaced the selection in more than one step would show an intermediate selection nobody
 * made - an empty one between the former and the new node for a click, a growing one for a range.
 * </p>
 *
 * <p>
 * The gestures are sent the way the client sends them, through
 * {@link ReactTreeControl#executeCommand(String, Map)}. The tree the test builds is flat: below its
 * hidden root the objects {@link #A}, {@link #B}, {@link #C} and {@link #D}.
 * </p>
 */
public class TestReactTreeControlSelection extends TestCase {

	/** The business object at the hidden root of the test tree. */
	private static final String ROOT = "root";

	/** The business object of the first node below the root. */
	private static final String A = "a";

	/** The business object of the second node below the root. */
	private static final String B = "b";

	/** The business object of the third node below the root. */
	private static final String C = "c";

	/** The business object of the fourth node below the root. */
	private static final String D = "d";

	/** The children of each object, as the tree computes them. */
	private final Map<Object, List<Object>> _children = new HashMap<>();

	private DefaultTreeUINodeModel _tree;

	private SelectionModel<Object> _selectionModel;

	private ReactTreeControl _treeControl;

	/** The selections the model reported, one entry per selection event, in notification order. */
	private List<Set<?>> _selections;

	/** The controls created to display the nodes. */
	private final List<ReactTextControl> _contents = new ArrayList<>();

	/** Those of the {@link #_contents} that were disposed. */
	private final List<ReactTextControl> _disposed = new ArrayList<>();

	/** The id the tree gave each node, keyed by the node's business object. */
	private Map<Object, String> _nodeIds;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_children.put(ROOT, new ArrayList<>(List.of(A, B, C, D)));
		_selections = new ArrayList<>();
	}

	/**
	 * Tests that a click on a node of a tree selecting a single node reports the new selection in
	 * one event, without the empty selection in between that giving the former one up would show.
	 */
	public void testClickReplacesTheSelectionInOneEvent() {
		build(false);

		click(A);
		assertEquals("The click reports the selection once.", 1, _selections.size());
		assertEquals(Set.of(node(A)), _selections.get(0));

		click(B);
		assertEquals("The click reports the selection once.", 2, _selections.size());
		assertEquals(List.of(Set.of(node(A)), Set.of(node(B))), _selections);
	}

	/**
	 * Tests that a click on the node that is already the selection changes nothing and therefore
	 * reports nothing.
	 */
	public void testClickOnTheSelectedNodeReportsNothing() {
		build(false);
		click(B);
		_selections.clear();

		click(B);

		assertEquals("Nothing changed, so nothing is reported.", List.of(), _selections);
		assertEquals(Set.of(node(B)), _selectionModel.getSelection());
	}

	/**
	 * Tests that a plain click in a tree selecting any number of nodes replaces the selection in
	 * one event.
	 */
	public void testPlainClickInAMultiSelectionTreeIsOneEvent() {
		build(true);
		click(A);
		click(B);
		_selections.clear();

		click(C);

		assertEquals(List.of(Set.of(node(C))), _selections);
	}

	/**
	 * Tests that a {@code Shift} click adds the whole range between the anchor and the clicked node
	 * in one event, instead of one event per node of the range.
	 */
	public void testShiftRangeIsOneEvent() {
		build(true);
		click(A);
		_selections.clear();

		shiftClick(C);

		assertEquals("The range reaches the listeners as one selection.", 1, _selections.size());
		assertEquals(Set.of(node(A), node(B), node(C)), _selections.get(0));
		assertEquals(Set.of(node(A), node(B), node(C)), _selectionModel.getSelection());
	}

	/**
	 * Tests that a {@code Shift} click following a {@code Ctrl} click that gave a node up takes the
	 * whole range out of the selection in one event.
	 */
	public void testShiftRangeTakingNodesOutIsOneEvent() {
		build(true);
		click(A);
		ctrlClick(B);
		ctrlClick(C);
		ctrlClick(A);
		assertEquals(Set.of(node(B), node(C)), _selectionModel.getSelection());
		_selections.clear();

		shiftClick(C);

		assertEquals("The range reaches the listeners as one selection.", 1, _selections.size());
		assertEquals(Set.of(), _selections.get(0));
		assertEquals(Set.of(), _selectionModel.getSelection());
	}

	/**
	 * Tests that a {@code Ctrl} click adds a node to the selection in one event.
	 */
	public void testCtrlClickIsOneEvent() {
		build(true);
		click(A);
		_selections.clear();

		ctrlClick(C);

		assertEquals(List.of(Set.of(node(A), node(C))), _selections);
	}

	/**
	 * Tests that opening a node by a double-click or {@code Enter} makes it the selection in one
	 * event.
	 */
	public void testActivateIsOneEvent() {
		build(false);
		click(A);
		_selections.clear();

		activate(B);

		assertEquals(List.of(Set.of(node(B))), _selections);
	}

	/**
	 * Tests that no gesture selects a locked node, and that a click on it leaves the selection.
	 */
	public void testLockedNodeIsNotSelected() {
		for (boolean multi : new boolean[] { false, true }) {
			build(multi);
			lock(B);
			click(A);
			_selections.clear();

			click(B);
			ctrlClick(B);
			shiftClick(B);
			activate(B);

			assertEquals(List.of(), _selections);
			assertEquals(Set.of(node(A)), _selectionModel.getSelection());
		}
	}

	/**
	 * Tests that a range skips a locked node within it.
	 */
	public void testRangeSkipsLockedNode() {
		build(true);
		lock(B);
		click(A);

		shiftClick(D);

		assertEquals(Set.of(node(A), node(C), node(D)), _selectionModel.getSelection());
	}

	/**
	 * Tests that an arrow key moving the cursor onto a locked node leaves nothing selected in a tree
	 * selecting a single node, and the next one selects the node behind it.
	 */
	public void testCursorMoveOntoLockedNode() {
		build(false);
		lock(B);
		click(A);
		_selections.clear();

		moveCursor(B, false);
		assertEquals(Set.of(), _selectionModel.getSelection());
		moveCursor(C, false);
		assertEquals(List.of(Set.of(), Set.of(node(C))), _selections);
	}

	/**
	 * Tests that an arrow key with {@code Shift} grows the range across a locked node, which stays
	 * out of it - also where the range starts there.
	 */
	public void testRangeByCursorAcrossLockedNode() {
		build(true);
		lock(B);
		click(A);
		moveCursor(B, true);
		assertEquals(Set.of(node(A)), _selectionModel.getSelection());
		moveCursor(C, true);
		assertEquals(Set.of(node(A), node(C)), _selectionModel.getSelection());

		build(true);
		lock(B);
		moveCursor(B, true);
		assertEquals(Set.of(), _selectionModel.getSelection());
		moveCursor(C, true);
		assertEquals(Set.of(node(C)), _selectionModel.getSelection());
	}

	/**
	 * Tests that the range follows the cursor moved with {@code Shift} in both directions: a node the
	 * cursor leaves on its way back to the start of the range is no longer selected, and beyond the
	 * start the range grows to the other side. Each step is one event.
	 */
	public void testRangeByCursorShrinks() {
		build(true);
		click(B);
		_selections.clear();

		moveCursor(C, true);
		moveCursor(D, true);
		moveCursor(C, true);
		moveCursor(B, true);
		moveCursor(A, true);

		assertEquals(List.of(
			Set.of(node(B), node(C)),
			Set.of(node(B), node(C), node(D)),
			Set.of(node(B), node(C)),
			Set.of(node(B)),
			Set.of(node(A), node(B))), _selections);
	}

	/**
	 * Tests that the range by the cursor is the whole selection, whatever was selected before, also
	 * when it starts at a node a {@code Ctrl} click took out, while a {@code Shift} click adds its
	 * range.
	 */
	public void testRangeByCursorReplacesSelection() {
		build(true);
		click(A);
		ctrlClick(C);
		moveCursor(D, true);
		assertEquals(Set.of(node(C), node(D)), _selectionModel.getSelection());

		click(A);
		ctrlClick(C);
		shiftClick(D);
		assertEquals(Set.of(node(A), node(C), node(D)), _selectionModel.getSelection());

		ctrlClick(C);
		moveCursor(D, true);
		assertEquals(Set.of(node(C), node(D)), _selectionModel.getSelection());
		shiftClick(B);
		assertEquals(Set.of(node(B), node(C), node(D)), _selectionModel.getSelection());
	}

	/**
	 * Tests that the state names the locked nodes only, for the client and for an agent.
	 */
	public void testLockedState() {
		build(false);
		assertEquals(Arrays.asList(null, null, null, null), locked((List<?>) state().get(ReactTreeControl.NODES)));
		lock(B);
		_treeControl.updateVisibleState();
		List<Object> expected = Arrays.asList(null, Boolean.TRUE, null, null);
		assertEquals(expected, locked((List<?>) state().get(ReactTreeControl.NODES)));
		assertEquals(expected, locked(
			(List<?>) _treeControl.scriptingScalarState(ProjectionMode.AGENT).get(ReactTreeControl.NODES)));
	}

	private static List<Object> locked(List<?> nodeStates) {
		List<Object> result = new ArrayList<>();
		for (Object nodeState : nodeStates) {
			result.add(((Map<?, ?>) nodeState).get(ReactTreeControl.NODE_LOCKED));
		}
		return result;
	}

	/**
	 * Tests that {@link ReactTreeControl#dropLockedNodes()} takes out the nodes locked meanwhile in
	 * one event, and reports nothing where there is none.
	 */
	public void testDropLockedNodes() {
		Set<Object> lockedObjects = new HashSet<>();
		build(true);
		((AbstractRestrainedSelectionModel<Object>) _selectionModel).setSelectionFilter(
			node -> !lockedObjects.contains(((DefaultTreeUINode) node).getBusinessObject()));
		click(A);
		shiftClick(C);
		_selections.clear();

		lockedObjects.add(D);
		_treeControl.dropLockedNodes();
		assertEquals(List.of(), _selections);

		lockedObjects.addAll(List.of(A, B));
		_treeControl.dropLockedNodes();
		assertEquals(List.of(Set.of(node(C))), _selections);
	}

	/**
	 * Tests that a selected node keeps its id while its parent is collapsed, so that the client
	 * recognizes it when it is displayed again, and that no command reaches it meanwhile.
	 */
	public void testSelectedNodeKeepsItsIdWhileHidden() {
		buildNested();
		String a1 = displayedIds().get(1);
		String a2 = displayedIds().get(2);
		select(a1);
		Object selected = _selectionModel.getSelection().iterator().next();

		expand(false);
		assertNull("The node is not displayed.", _treeControl.objectIdentities().objectOf(a1));
		select(a1);
		assertEquals(Set.of(selected), _selectionModel.getSelection());

		expand(true);
		assertEquals(a1, displayedIds().get(1));
		assertFalse("Only the selected node keeps its id.", a2.equals(displayedIds().get(2)));
	}

	/**
	 * Tests that a node given up as the selection while it is hidden has another id when it is
	 * displayed again.
	 */
	public void testNodeDeselectedWhileHiddenLosesItsId() {
		buildNested();
		String a1 = displayedIds().get(1);
		select(a1);
		Object selected = _selectionModel.getSelection().iterator().next();

		expand(false);
		select(displayedIds().get(1));
		_selectionModel.setSelection(Set.of(selected));
		expand(true);

		assertFalse(a1.equals(displayedIds().get(1)));
	}

	/**
	 * Tests that a node selected by the server takes the keyboard cursor, each time anew, and is where
	 * a range starts from. Only then the revision changes.
	 */
	public void testNodeSelectedByServerTakesCursor() {
		build(true);
		click(A);
		assertCursor(A);
		Object none = revision();

		serverSelects(C);
		Map<?, ?> first = cursor();
		assertFalse("The client takes the cursor from the server.", none.equals(revision()));
		assertEquals(nodeId(C), first.get(ReactTreeControl.CURSOR_NODE));
		assertFalse(_treeControl.scriptingScalarState(ProjectionMode.KEY).containsKey(ReactTreeControl.CURSOR));

		_treeControl.updateVisibleState();
		assertEquals("The selection is the same.", first, cursor());

		shiftClick(D);
		assertEquals(Set.of(node(C), node(D)), _selectionModel.getSelection());
		click(B);
		assertCursor(B);
		assertEquals(first.get(ReactTreeControl.CURSOR_REVISION), revision());

		serverSelects(C);
		assertCursor(C);
		assertFalse(first.equals(cursor()));
	}

	/**
	 * Tests that the server follows the cursor of a gesture without giving it back to the client, which
	 * has moved it already, also when something following the selection displays the tree anew meanwhile.
	 */
	public void testGestureKeepsCursor() {
		build(true);
		_selectionModel.addSelectionListener((model, event) -> _treeControl.updateVisibleState());
		click(A);
		ctrlClick(C);
		shiftClick(D);
		assertCursor(D);
		moveCursor(B, true);
		assertCursor(B);
		activate(A);
		assertCursor(A);
		_treeControl.executeCommand(ReactTreeControl.MOVE_CURSOR_COMMAND,
			Map.of(ReactTreeControl.CURSOR_NODE, nodeId(C)));
		assertCursor(C);
		assertEquals("The selection stays.", Set.of(node(A)), _selectionModel.getSelection());
		assertEquals(0, ((Number) revision()).intValue());

		lock(D);
		click(D);
		assertCursor(D);
	}

	/**
	 * Tests that the cursor stays at the gap a hidden or deleted node leaves, moves with the nodes
	 * around it, and is on the node again when that is displayed again.
	 */
	public void testCursorAtGap() {
		buildNested();
		String a1 = displayedIds().get(1);
		_treeControl.executeCommand(ReactTreeControl.MOVE_CURSOR_COMMAND, Map.of(ReactTreeControl.CURSOR_NODE, a1));
		assertNull(cursor().get(ReactTreeControl.CURSOR_GAP));

		expand(false);
		assertEquals(a1, cursor().get(ReactTreeControl.CURSOR_NODE));
		assertEquals("Behind the parent.", 1, ((Number) cursor().get(ReactTreeControl.CURSOR_GAP)).intValue());

		expand(true);
		assertEquals(a1, displayedIds().get(1));
		assertEquals(a1, cursor().get(ReactTreeControl.CURSOR_NODE));
		assertNull(cursor().get(ReactTreeControl.CURSOR_GAP));
		assertEquals(0, ((Number) revision()).intValue());
	}

	private void assertCursor(Object businessObject) {
		assertEquals(nodeId(businessObject), cursor().get(ReactTreeControl.CURSOR_NODE));
		assertNull(cursor().get(ReactTreeControl.CURSOR_GAP));
	}

	private Object revision() {
		return cursor().get(ReactTreeControl.CURSOR_REVISION);
	}

	/**
	 * Tests that the cursor stays on its object when the tree is built anew for a search: the node of
	 * the object keeps its id, a selection expressed on the nodes built anew does not take the cursor,
	 * and an object that is no hit has the cursor again when the search is cleared.
	 */
	public void testCursorInTreeBuiltAnew() {
		build(true);
		click(A);
		cursorTo(C);
		String cursorId = nodeId(C);
		Object revision = revision();

		rebuild(A, C);
		_selectionModel.setSelection(Set.of(node(A)));
		_treeControl.updateVisibleState();
		assertEquals(cursorId, nodeId(C));
		assertCursor(C);
		assertEquals("The client keeps the cursor.", revision, revision());

		rebuild(A, D);
		assertEquals(cursorId, cursor().get(ReactTreeControl.CURSOR_NODE));
		assertEquals("Behind the node displayed before it.", 1,
			((Number) cursor().get(ReactTreeControl.CURSOR_GAP)).intValue());

		rebuild(A, B, C, D);
		assertEquals(cursorId, nodeId(C));
		assertCursor(C);
	}

	/**
	 * Tests that a range begins at the node it was started at, also in a tree built anew that
	 * displays other nodes before it, and at the clicked node if that node is gone.
	 */
	public void testRangeInTreeBuiltAnew() {
		build(true);
		click(C);

		rebuild(B, C, D);
		_selectionModel.setSelection(Set.of());
		shiftClick(D);
		assertEquals(Set.of(node(C), node(D)), _selectionModel.getSelection());

		rebuild(A, B, D);
		_selectionModel.setSelection(Set.of());
		shiftClick(B);
		assertEquals(Set.of(node(B)), _selectionModel.getSelection());
	}

	/**
	 * Tests that the controls displaying the nodes are disposed when the tree is built anew.
	 */
	public void testNodeControlsDisposedInTreeBuiltAnew() {
		build(false);
		int created = _contents.size();

		rebuild(A, B);

		assertEquals(created + 2, _contents.size());
		assertEquals("Disposed are the controls of the former nodes.", created, _disposed.size());
	}

	/** Builds the tree anew with the given objects at its root, as another input value does. */
	private void rebuild(Object... objects) {
		_children.put(ROOT, new ArrayList<>(List.of(objects)));
		_tree = new DefaultTreeUINodeModel(builder(), ROOT);
		_tree.setRootVisible(false);
		_treeControl.setTreeModel(_tree);
		_nodeIds = readNodeIds();
	}

	/** Sends the arrow key moving the cursor alone in a tree selecting any number of nodes. */
	private void cursorTo(Object businessObject) {
		_treeControl.executeCommand(ReactTreeControl.MOVE_CURSOR_COMMAND,
			Map.of(ReactTreeControl.CURSOR_NODE, nodeId(businessObject)));
	}

	/**
	 * Tests that a selected node displayed again does not take the cursor, nor one the user finds
	 * selected when expanding its parent.
	 */
	public void testNodeDisplayedAgainDoesNotTakeCursor() {
		buildNested();
		select(displayedIds().get(1));
		Object cursor = cursor();
		expand(false);
		expand(true);
		assertEquals(cursor, cursor());

		buildNested();
		Object hidden = node(A).getChildren().get(0);
		expand(false);
		_selectionModel.setSelection(Set.of(hidden));
		_treeControl.updateVisibleState();
		expand(true);
		assertNull(cursor());
	}

	/** Selects the node of the given business object like a command writing to the selection. */
	private void serverSelects(Object businessObject) {
		_selectionModel.setSelection(Set.of(node(businessObject)));
		_treeControl.updateVisibleState();
	}

	private Map<?, ?> cursor() {
		return (Map<?, ?>) state().get(ReactTreeControl.CURSOR);
	}

	/** Builds a tree whose first node is expanded and has two children. */
	private void buildNested() {
		_children.put(A, List.of("a1", "a2"));
		build(false);
		expand(true);
	}

	/** Expands or collapses the first node. */
	private void expand(boolean expanded) {
		_treeControl.executeCommand(
			expanded ? ReactTreeControl.EXPAND_COMMAND : ReactTreeControl.COLLAPSE_COMMAND,
			Map.of(ExpandNodeArguments.NODE_ID, displayedIds().get(0)));
	}

	private void select(String id) {
		_treeControl.executeCommand(ReactTreeControl.SELECT_COMMAND, Map.of(SelectNodeArguments.NODE_ID, id));
	}

	/** The ids of the displayed nodes, in display order. */
	private List<String> displayedIds() {
		List<String> result = new ArrayList<>();
		for (Object node : (List<?>) state().get(ReactTreeControl.NODES)) {
			result.add((String) ((Map<?, ?>) node).get(ReactTreeControl.NODE_ID));
		}
		return result;
	}

	/**
	 * Locks the node of the given business object.
	 */
	private void lock(Object businessObject) {
		Object locked = node(businessObject);
		((AbstractRestrainedSelectionModel<Object>) _selectionModel).setSelectionFilter(node -> node != locked);
	}

	/**
	 * Sends the arrow key moving the cursor onto the node of the given business object.
	 */
	private void moveCursor(Object businessObject, boolean shiftKey) {
		_treeControl.executeCommand(ReactTreeControl.SELECT_COMMAND, Map.of(
			SelectNodeArguments.NODE_ID, nodeId(businessObject),
			SelectNodeArguments.SHIFT_KEY, Boolean.valueOf(shiftKey),
			SelectNodeArguments.CURSOR_MOVE, Boolean.TRUE));
	}

	/**
	 * Sends the click on the node of the given business object.
	 */
	private void click(Object businessObject) {
		select(businessObject, false, false);
	}

	/**
	 * Sends the {@code Ctrl} click on the node of the given business object.
	 */
	private void ctrlClick(Object businessObject) {
		select(businessObject, true, false);
	}

	/**
	 * Sends the {@code Shift} click on the node of the given business object.
	 */
	private void shiftClick(Object businessObject) {
		select(businessObject, false, true);
	}

	private void select(Object businessObject, boolean ctrlKey, boolean shiftKey) {
		Map<String, Object> arguments = new LinkedHashMap<>();
		arguments.put(SelectNodeArguments.NODE_ID, nodeId(businessObject));
		arguments.put(SelectNodeArguments.CTRL_KEY, Boolean.valueOf(ctrlKey));
		arguments.put(SelectNodeArguments.SHIFT_KEY, Boolean.valueOf(shiftKey));
		_treeControl.executeCommand(ReactTreeControl.SELECT_COMMAND, arguments);
	}

	/**
	 * Sends the opening of the node of the given business object.
	 */
	private void activate(Object businessObject) {
		_treeControl.executeCommand(ReactTreeControl.ACTIVATE_COMMAND,
			Map.of(ActivateNodeArguments.NODE_ID, nodeId(businessObject)));
	}

	/**
	 * Builds the tree, its display and the recording of the selection events.
	 *
	 * @param multi
	 *        Whether the tree selects any number of nodes instead of a single one.
	 */
	private void build(boolean multi) {
		ReactContext reactContext =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_tree = new DefaultTreeUINodeModel(builder(), ROOT);
		_tree.setRootVisible(false);
		_selectionModel = multi
			? new DefaultMultiSelectionModel<>(SelectionModelOwner.NO_OWNER)
			: new DefaultSingleSelectionModel<>(SelectionModelOwner.NO_OWNER);
		_selectionModel.addSelectionListener(
			(model, event) -> _selections.add(new LinkedHashSet<>(event.getNewSelection())));
		_treeControl = new ReactTreeControl(reactContext, _tree, _selectionModel,
			(context, model) -> {
				ReactTextControl content = new ReactTextControl(context, String.valueOf(model));
				_contents.add(content);
				content.addCleanupAction(() -> _disposed.add(content));
				return content;
			});
		if (multi) {
			_treeControl.setSelectionMode(SelectionMode.MULTI);
		}
		_nodeIds = readNodeIds();
	}

	/**
	 * The id the tree gave each of its nodes, read from the state it sends to the client.
	 */
	private Map<Object, String> readNodeIds() {
		List<?> nodeStates = (List<?>) state().get(ReactTreeControl.NODES);
		List<DefaultTreeUINode> nodes = _tree.getRoot().getChildren();
		assertEquals("The tree displays a node per object below its hidden root.",
			nodes.size(), nodeStates.size());
		Map<Object, String> result = new LinkedHashMap<>();
		for (int n = 0, cnt = nodes.size(); n < cnt; n++) {
			Map<?, ?> nodeState = (Map<?, ?>) nodeStates.get(n);
			result.put(nodes.get(n).getBusinessObject(),
				(String) nodeState.get(ReactTreeControl.NODE_ID));
		}
		return result;
	}

	/**
	 * The state the tree sends to the client.
	 */
	private Map<?, ?> state() {
		try {
			return (Map<?, ?>) JSON.fromString(_treeControl.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * The id of the node standing for the given business object, as the client knows it.
	 */
	private String nodeId(Object businessObject) {
		String result = _nodeIds.get(businessObject);
		if (result == null) {
			throw new IllegalArgumentException("The tree displays no node for '" + businessObject + "'.");
		}
		return result;
	}

	/**
	 * The node of the test tree standing for the given business object.
	 */
	private DefaultTreeUINode node(Object businessObject) {
		for (DefaultTreeUINode child : _tree.getRoot().getChildren()) {
			if (businessObject.equals(child.getBusinessObject())) {
				return child;
			}
		}
		throw new IllegalArgumentException("No node for '" + businessObject + "'.");
	}

	/**
	 * The builder computing the children of a node from the structure the test holds.
	 */
	private TreeBuilder<DefaultTreeUINode> builder() {
		return new TreeBuilder<>() {
			@Override
			public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> model,
					DefaultTreeUINode parent, Object userObject) {
				return new DefaultTreeUINode(model, parent, userObject);
			}

			@Override
			public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
				List<DefaultTreeUINode> children = new ArrayList<>();
				for (Object child : _children.getOrDefault(node.getBusinessObject(), List.of())) {
					children.add(createNode(node.getModel(), node, child));
				}
				return children;
			}

			@Override
			public boolean isFinite() {
				return true;
			}
		};
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactTreeControlSelection.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
