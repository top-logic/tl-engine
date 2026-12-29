/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.mig.html;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.layout.component.model.SelectionEvent;
import com.top_logic.layout.component.model.SelectionListener;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeNode;
import com.top_logic.layout.tree.model.TreeUIModelUpgrade;
import com.top_logic.mig.html.DefaultTreeMultiSelectionModel;
import com.top_logic.mig.html.SelectionModel;
import com.top_logic.mig.html.TreeSelectionModel.DescendantState;
import com.top_logic.mig.html.TreeSelectionModel.NodeSelectionState;

/**
 * Test case for {@link DefaultTreeMultiSelectionModel}.
 */
@SuppressWarnings("javadoc")
public class TestDefaultTreeMultiSelectionModel extends TestCase {

	private DefaultTreeMultiSelectionModel<DefaultMutableTLTreeNode> _selection;

	private DefaultMutableTLTreeModel _tree;

	private DefaultMutableTLTreeNode _a;

	private DefaultMutableTLTreeNode _b;

	private DefaultMutableTLTreeNode _c;

	private DefaultMutableTLTreeNode _a1;

	private DefaultMutableTLTreeNode _a2;

	private DefaultMutableTLTreeNode _a3;

	private DefaultMutableTLTreeNode _b1;

	private DefaultMutableTLTreeNode _root;

	private DefaultMutableTLTreeNode _x;

	private DefaultMutableTLTreeNode _x1;

	private DefaultMutableTLTreeNode _x2;

	private DefaultMutableTLTreeNode _p;

	private DefaultMutableTLTreeNode _p1;

	private DefaultMutableTLTreeNode _p1a;

	private DefaultMutableTLTreeNode _p1b;

	private DefaultMutableTLTreeNode _p2;

	private DefaultMutableTLTreeNode _q;

	private DefaultMutableTLTreeNode _y;

	private DefaultMutableTLTreeNode _y1;

	private SelectionListener _listener;

	protected SelectionEvent _selectedEvent;

	protected int _events;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_tree = new DefaultMutableTLTreeModel("root");

		_root = _tree.getRoot();

		_a = _root.createChild("a");
		_b = _root.createChild("b");

		// Node without children
		_c = _root.createChild("c");

		// Multiple children
		_a1 = _a.createChild("a1");
		_a2 = _a.createChild("a2");
		_a3 = _a.createChild("a3");

		// Single child
		_b1 = _b.createChild("b1");

		assertTrue(!_c.getModel().hasChildren(_c));

		TreeUIModelUpgrade<DefaultMutableTLTreeNode> uiTree = new TreeUIModelUpgrade<>(_tree);

		_selection = new DefaultTreeMultiSelectionModel<>(null, () -> uiTree);

		_listener = new SelectionListener() {
			@Override
			public void notifySelectionChanged(SelectionModel model, SelectionEvent event) {
				_events++;
				_selectedEvent = event;
			}
		};
	}

	private void listen() {
		_events = 0;
		_selectedEvent = null;
		_selection.addSelectionListener(_listener);
	}

	public void testSelect() {
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_root));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_b));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_b1));

		_selection.setSelected(_b1, true);

		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_b1));
		assertEquals(NodeSelectionState.ALL_DESCENDANTS, _selection.getNodeSelectionState(_b));
		assertEquals(NodeSelectionState.SOME_DESCENDANTS, _selection.getNodeSelectionState(_root));

		_selection.setSelected(_a, true);
		assertEquals(NodeSelectionState.SELECTED_NO_DESCENDANTS, _selection.getNodeSelectionState(_a));
		_selection.setSelected(_a1, true);
		assertEquals(NodeSelectionState.SELECTED_SOME_DESCENDANTS, _selection.getNodeSelectionState(_a));
		_selection.setSelected(_a2, true);
		_selection.setSelected(_a3, true);
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a1));
		assertEquals(NodeSelectionState.SOME_DESCENDANTS, _selection.getNodeSelectionState(_root));

		_selection.setSelected(_a3, false);
		assertEquals(NodeSelectionState.SELECTED_SOME_DESCENDANTS, _selection.getNodeSelectionState(_a));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a1));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_a3));
		assertEquals(NodeSelectionState.SOME_DESCENDANTS, _selection.getNodeSelectionState(_root));
	}

	public void testSelectSingleChildParent() {
		DefaultMutableTLTreeNode b11 = _b1.createChild("b1.1");
		_selection.setSelected(_b1, true);

		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(b11));
		assertEquals(NodeSelectionState.SELECTED_NO_DESCENDANTS, _selection.getNodeSelectionState(_b1));
		assertEquals(NodeSelectionState.SOME_DESCENDANTS, _selection.getNodeSelectionState(_root));
	}

	public void testSelectSubtree() {
		_selection.setSelectedSubtree(_root, true);

		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_root));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a1));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a2));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a3));

		_selection.setSelected(_a3, false);

		assertEquals(NodeSelectionState.SELECTED_SOME_DESCENDANTS, _selection.getNodeSelectionState(_root));
		assertEquals(NodeSelectionState.SELECTED_SOME_DESCENDANTS, _selection.getNodeSelectionState(_a));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a1));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_a2));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_a3));

		_selection.setSelected(_a2, false);
		_selection.setSelected(_a1, false);

		assertEquals(NodeSelectionState.SELECTED_SOME_DESCENDANTS, _selection.getNodeSelectionState(_root));
		assertEquals(NodeSelectionState.SELECTED_NO_DESCENDANTS, _selection.getNodeSelectionState(_a));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_a1));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_a2));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_a3));

		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_b));

		_selection.setSelectedSubtree(_root, false);

		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_root));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_a));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_a1));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_b));
	}

	public void testRedundantSelection() {
		listen();
		_selection.setSelected(_a, false);
		assertEquals(0, _events);
		
		_selection.setSelected(_a, true);
		
		listen();
		_selection.setSelected(_a, true);
		assertEquals(0, _events);
	}

	public void testFilteredSelection() {
		_selection.setSelected(_a, true);
		_selection.setSelected(_b, true);

		_selection.setSelectionFilter(n -> n != _c);
		_selection.setDeselectionFilter(n -> n != _b);

		listen();
		_selection.setSelected(_c, true);
		assertFalse(_selection.isSelected(_c));
		assertEquals(0, _events);

		listen();
		_selection.setSelected(_b, false);
		assertTrue(_selection.isSelected(_b));
		assertEquals(0, _events);

		listen();
		assertTrue(_selection.isSelected(_a));
		_selection.setSelected(_a, false);
		assertFalse(_selection.isSelected(_a));
		assertEquals(1, _events);
	}

	public void testBulkUpdate() {
		listen();
		Object update = _selection.startBulkUpdate();

		_selection.setSelectedSubtree(_a, true);
		_selection.setSelectedSubtree(_b, true);
		_selection.setSelectedSubtree(_c, true);

		assertEquals(0, _events);

		_selection.completeBulkUpdate(update);
		assertEquals(1, _events);

		assertEquals(_selection, _selectedEvent.getSender());
		assertEquals(new HashSet<>(), _selectedEvent.getOldSelection());
		assertEquals(new HashSet<>(Arrays.asList(_a, _a1, _a2, _a3, _b, _b1, _c)), _selectedEvent.getNewSelection());
		BasicTestCase.assertEquals(new HashSet<>(Arrays.asList(_root, _a, _a1, _a2, _a3, _b, _b1, _c)),
			_selectedEvent.getUpdatedObjects());
	}

	public void testMaximalSubtreeEvent() {
		listen();
		_selection.setSelectedSubtree(_root, true);
		assertEquals(1, _events);
		BasicTestCase.assertEquals(new HashSet<>(Arrays.asList(_root, _a, _a1, _a2, _a3, _b, _b1, _c)),
			_selectedEvent.getUpdatedObjects());

		listen();
		_selection.setSelectedSubtree(_root, false);
		assertEquals(1, _events);
		BasicTestCase.assertEquals(new HashSet<>(Arrays.asList(_root, _a, _a1, _a2, _a3, _b, _b1, _c)),
			_selectedEvent.getUpdatedObjects());
	}

	public void testMinimalSubtreeEvent() {
		_selection.setSelectedSubtree(_a, true);

		listen();
		_selection.setSelectedSubtree(_root, true);
		assertEquals(1, _events);
		BasicTestCase.assertEquals(new HashSet<>(Arrays.asList(_root, _b, _b1, _c)),
			_selectedEvent.getUpdatedObjects());

		_selection.setSelectedSubtree(_a, false);
		assertFalse(_selection.isSelected(_a));
		assertFalse(_selection.isSelected(_a1));

		listen();
		_selection.setSelectedSubtree(_root, false);
		assertEquals(1, _events);
		BasicTestCase.assertEquals(new HashSet<>(Arrays.asList(_root, _b, _b1, _c)),
			_selectedEvent.getUpdatedObjects());
	}


	/**
	 * Creates a selection model over a tree with nodes rejected by the subtree filter and stop
	 * nodes.
	 * 
	 * <pre>
	 * root
	 *   x (rejected)
	 *     x1
	 *     x2
	 *   p (stop)
	 *     p1
	 *       p1a
	 *       p1b
	 *     p2
	 *   q
	 *   y (rejected)
	 *     y1 (rejected)
	 * </pre>
	 */
	private void setUpRestricted() {
		_tree = new DefaultMutableTLTreeModel("root");
		_root = _tree.getRoot();
		_x = _root.createChild("x");
		_x1 = _x.createChild("x1");
		_x2 = _x.createChild("x2");
		_p = _root.createChild("p");
		_p1 = _p.createChild("p1");
		_p1a = _p1.createChild("p1a");
		_p1b = _p1.createChild("p1b");
		_p2 = _p.createChild("p2");
		_q = _root.createChild("q");
		_y = _root.createChild("y");
		_y1 = _y.createChild("y1");

		_selection = restrictedSelection(_tree, Set.of("x", "y", "y1"), Set.of("p"));
	}

	private static DefaultTreeMultiSelectionModel<DefaultMutableTLTreeNode> restrictedSelection(
			DefaultMutableTLTreeModel tree, Set<String> rejected, Set<String> stops) {
		TreeUIModelUpgrade<DefaultMutableTLTreeNode> uiTree = new TreeUIModelUpgrade<>(tree);
		DefaultTreeMultiSelectionModel<DefaultMutableTLTreeNode> result =
			new DefaultTreeMultiSelectionModel<>(null, () -> uiTree);
		result.setSubtreeSelectionFilter(node -> !rejected.contains(node.getBusinessObject()));
		result.setSubtreeSelectionStop(node -> stops.contains(node.getBusinessObject()));
		return result;
	}

	/**
	 * Cases (a) and (b): A subtree selection skips rejected nodes and does not descend into stop
	 * nodes, the root counts as completely selected.
	 */
	public void testRestrictedSubtreeSelection() {
		setUpRestricted();

		_selection.setSelectedSubtree(_root, true);

		assertEquals(set(_root, _x1, _x2, _p, _q), _selection.getSelection());

		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_root));
		assertEquals(NodeSelectionState.ALL_DESCENDANTS, _selection.getNodeSelectionState(_x));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_x1));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_p));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_p1));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_p1a));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_p2));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_q));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_y));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_y1));
	}

	/**
	 * Case (c): Nodes outside the subtree can be selected individually without changing the state
	 * of their ancestors.
	 */
	public void testIndividualSelectionOutsideSubtree() {
		setUpRestricted();
		_selection.setSelectedSubtree(_root, true);

		_selection.setSelected(_x, true);
		_selection.setSelected(_p1, true);
		_selection.setSelected(_y1, true);

		assertTrue(_selection.isSelected(_x));
		assertTrue(_selection.isSelected(_p1));
		assertTrue(_selection.isSelected(_y1));
		assertEquals(set(_root, _x, _x1, _x2, _p, _p1, _q, _y1), _selection.getSelection());

		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_root));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_x));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_p));
		assertEquals(NodeSelectionState.SELECTED_NO_DESCENDANTS, _selection.getNodeSelectionState(_p1));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_y));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_y1));

		_selection.setSelected(_x, false);
		assertEquals(NodeSelectionState.ALL_DESCENDANTS, _selection.getNodeSelectionState(_x));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_x1));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_root));
	}

	/**
	 * Case (d): A subtree below a stop node can be selected.
	 */
	public void testSubtreeSelectionBelowStop() {
		setUpRestricted();

		_selection.setSelectedSubtree(_p1, true);

		assertEquals(set(_p1, _p1a, _p1b), _selection.getSelection());
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_p1));
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_p1a));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_p));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_root));

		_selection.setSelected(_p1a, false);
		assertEquals(NodeSelectionState.SELECTED_SOME_DESCENDANTS, _selection.getNodeSelectionState(_p1));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_p));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_root));
	}

	/**
	 * Case (e): The subtree selection at a stop node selects only the stop node.
	 */
	public void testSubtreeSelectionAtStop() {
		setUpRestricted();

		_selection.setSelectedSubtree(_p, true);

		assertEquals(set(_p), _selection.getSelection());
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(_p));
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_p1));
		assertEquals(NodeSelectionState.SOME_DESCENDANTS, _selection.getNodeSelectionState(_root));
	}

	/**
	 * Case (f): Deselecting a subtree deselects all nodes below, also nodes outside the subtree.
	 */
	public void testDeselectRestrictedSubtree() {
		setUpRestricted();
		_selection.setSelectedSubtree(_root, true);
		_selection.setSelected(_x, true);
		_selection.setSelected(_y1, true);
		_selection.setSelectedSubtree(_p1, true);
		_selection.setSelected(_p2, true);

		listen();
		_selection.setSelectedSubtree(_root, false);
		assertEquals(1, _events);
		BasicTestCase.assertEquals(set(_root, _x, _x1, _x2, _p, _p1, _p1a, _p1b, _p2, _q, _y1),
			_selectedEvent.getUpdatedObjects());

		assertEquals(set(), _selection.getSelection());
		for (DefaultMutableTLTreeNode node : allNodes()) {
			assertEquals(node.toString(), NodeSelectionState.NONE, _selection.getNodeSelectionState(node));
		}
	}

	/**
	 * Case (f): Deselecting a subtree whose counted nodes are not selected still deselects the nodes
	 * outside the counted subtree.
	 */
	public void testDeselectSubtreeWithSelectionBelowStopOnly() {
		setUpRestricted();
		_selection.setSelectedSubtree(_p1, true);
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_root));

		_selection.setSelectedSubtree(_root, false);

		assertEquals(set(), _selection.getSelection());
		assertEquals(NodeSelectionState.NONE, _selection.getNodeSelectionState(_p1));
	}

	/**
	 * Case (g): The click cycle of the row checkbox.
	 */
	public void testClickCycle() {
		setUpRestricted();

		assertEquals(List.of(
			NodeSelectionState.SELECTED_NO_DESCENDANTS,
			NodeSelectionState.FULL,
			NodeSelectionState.ALL_DESCENDANTS,
			NodeSelectionState.NONE), clickCycle(_root));
		assertEquals(set(), _selection.getSelection());

		assertEquals(List.of(
			NodeSelectionState.FULL,
			NodeSelectionState.NONE,
			NodeSelectionState.FULL,
			NodeSelectionState.NONE), clickCycle(_p));
		assertEquals(set(), _selection.getSelection());

		assertEquals(List.of(
			NodeSelectionState.FULL,
			NodeSelectionState.NONE,
			NodeSelectionState.FULL,
			NodeSelectionState.NONE), clickCycle(_y));
		assertEquals(set(), _selection.getSelection());

		// The rejected node with counting children.
		assertEquals(List.of(
			NodeSelectionState.SELECTED_NO_DESCENDANTS,
			NodeSelectionState.FULL,
			NodeSelectionState.ALL_DESCENDANTS,
			NodeSelectionState.NONE), clickCycle(_x));
		assertEquals(set(), _selection.getSelection());
	}

	/**
	 * Case (g): The click cycle at the root with nodes below a stop node selected.
	 */
	public void testClickCycleWithSelectionBelowStop() {
		setUpRestricted();
		_selection.setSelected(_p1, true);

		assertEquals(List.of(
			NodeSelectionState.SELECTED_NO_DESCENDANTS,
			NodeSelectionState.FULL,
			NodeSelectionState.ALL_DESCENDANTS,
			NodeSelectionState.NONE), clickCycle(_root));
		assertEquals(set(), _selection.getSelection());
	}

	/**
	 * Four clicks to the row checkbox of the given node.
	 * 
	 * @see com.top_logic.layout.form.control.TreeSelectionPartControl
	 */
	private List<NodeSelectionState> clickCycle(DefaultMutableTLTreeNode node) {
		return List.of(click(node), click(node), click(node), click(node));
	}

	/**
	 * Performs the update of the row checkbox control.
	 * 
	 * @see com.top_logic.layout.form.control.TreeSelectionPartControl
	 */
	private NodeSelectionState click(DefaultMutableTLTreeNode node) {
		NodeSelectionState state = _selection.getNodeSelectionState(node);
		if (state.descendants().isHomogeneous()) {
			if (state == NodeSelectionState.ALL_DESCENDANTS) {
				_selection.setSelectedSubtree(node, false);
			} else if (state == NodeSelectionState.NONE) {
				_selection.setSelected(node, true);
			} else if (state == NodeSelectionState.FULL) {
				_selection.setSelected(node, false);
			} else {
				_selection.setSelectedSubtree(node, true);
			}
		} else {
			_selection.setSelected(node, !state.isSelected());
		}
		return _selection.getNodeSelectionState(node);
	}

	/**
	 * Case (i): A large tree is selected in a single bulk update.
	 */
	public void testLargeRestrictedBulkSelection() {
		DefaultMutableTLTreeModel tree = new DefaultMutableTLTreeModel("root");
		DefaultMutableTLTreeNode root = tree.getRoot();
		Set<String> rejected = new HashSet<>();
		Set<String> stops = new HashSet<>();
		int expected = 1;
		for (int n = 0; n < 50; n++) {
			String name = "n" + n;
			DefaultMutableTLTreeNode node = root.createChild(name);
			boolean stop = n % 10 == 0;
			if (stop) {
				stops.add(name);
			}
			if (n % 7 == 0) {
				rejected.add(name);
			} else {
				expected++;
			}
			for (int m = 0; m < 99; m++) {
				String childName = name + "." + m;
				node.createChild(childName);
				if (m % 5 == 0) {
					rejected.add(childName);
				} else if (!stop) {
					expected++;
				}
			}
		}

		_selection = restrictedSelection(tree, rejected, stops);

		listen();
		Object update = _selection.startBulkUpdate();
		_selection.setSelectedSubtree(root, true);
		_selection.completeBulkUpdate(update);

		assertEquals(1, _events);
		assertEquals(expected, _selection.getSelection().size());
		assertEquals(expected, _selectedEvent.getNewSelection().size());
		assertEquals(NodeSelectionState.FULL, _selection.getNodeSelectionState(root));

		listen();
		update = _selection.startBulkUpdate();
		_selection.setSelectedSubtree(root, false);
		_selection.completeBulkUpdate(update);

		assertEquals(1, _events);
		assertEquals(0, _selection.getSelection().size());
		assertEquals(DescendantState.NONE, _selection.getNodeSelectionState(root).descendants());
	}

	private List<DefaultMutableTLTreeNode> allNodes() {
		return List.of(_root, _x, _x1, _x2, _p, _p1, _p1a, _p1b, _p2, _q, _y, _y1);
	}

	@SafeVarargs
	private static <T> Set<T> set(T... elements) {
		return new HashSet<>(Arrays.asList(elements));
	}

}
