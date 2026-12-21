/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.tree;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.basic.func.IFunction2;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeNode;
import com.top_logic.layout.tree.model.TreeUIModelUpgrade;
import com.top_logic.mig.html.DefaultTreeMultiSelectionModel;
import com.top_logic.mig.html.TreeSelectionModel;

/**
 * Test case for the subtree update of {@link SelectSubtree} over a tree with a subtree selection
 * filter and stop nodes.
 */
@SuppressWarnings("javadoc")
public class TestSelectSubtree extends TestCase {

	private static final Object MODEL = "model";

	private DefaultMutableTLTreeModel _tree;

	private DefaultMutableTLTreeNode _root;

	private DefaultMutableTLTreeNode _x;

	private DefaultMutableTLTreeNode _x1;

	private DefaultMutableTLTreeNode _x2;

	private DefaultMutableTLTreeNode _p;

	private DefaultMutableTLTreeNode _p1;

	private DefaultMutableTLTreeNode _p1a;

	private DefaultMutableTLTreeNode _p2;

	private DefaultMutableTLTreeNode _q;

	private DefaultMutableTLTreeNode _y;

	private DefaultMutableTLTreeNode _y1;

	/**
	 * Creates the tree. The selection model of the table rejects <code>x</code>, <code>y</code>,
	 * and <code>y1</code>, and stops at <code>p</code>.
	 *
	 * <pre>
	 * root
	 *   x
	 *     x1
	 *     x2
	 *   p
	 *     p1
	 *       p1a
	 *     p2
	 *   q
	 *   y
	 *     y1
	 * </pre>
	 */
	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_tree = new DefaultMutableTLTreeModel("root");
		_root = _tree.getRoot();
		_x = _root.createChild("x");
		_x1 = _x.createChild("x1");
		_x2 = _x.createChild("x2");
		_p = _root.createChild("p");
		_p1 = _p.createChild("p1");
		_p1a = _p1.createChild("p1a");
		_p2 = _p.createChild("p2");
		_q = _root.createChild("q");
		_y = _root.createChild("y");
		_y1 = _y.createChild("y1");
	}

	private TreeSelectionModel<Object> newSelection() {
		TreeUIModelUpgrade<DefaultMutableTLTreeNode> uiTree = new TreeUIModelUpgrade<>(_tree);
		DefaultTreeMultiSelectionModel<Object> result = new DefaultTreeMultiSelectionModel<>(null, () -> uiTree);
		Set<String> rejected = Set.of("x", "y", "y1");
		result.setSubtreeSelectionFilter(node -> !rejected.contains(name(node)));
		result.setSubtreeSelectionStop(node -> "p".equals(name(node)));
		return result;
	}

	private static Object name(Object node) {
		return ((DefaultMutableTLTreeNode) node).getBusinessObject();
	}

	/**
	 * Without own options, the command selects the same nodes as the header checkbox.
	 */
	public void testWithoutOwnOptions() {
		TreeSelectionModel<Object> header = newSelection();
		header.setSelectedSubtree(_root, true);

		TreeSelectionModel<Object> command = newSelection();
		SelectSubtree.updateSubtree(command, _root, true, 0, null, null, null, MODEL);

		assertEquals(set(_root, _x1, _x2, _p, _q), command.getSelection());
		assertEquals(header.getSelection(), command.getSelection());
		for (DefaultMutableTLTreeNode node : allNodes()) {
			assertEquals(node.toString(), header.getNodeSelectionState(node), command.getNodeSelectionState(node));
		}
	}

	/**
	 * An own filter takes the place of the filter of the table, the stop nodes of the table still
	 * apply.
	 */
	public void testOwnFilter() {
		TreeSelectionModel<Object> selection = newSelection();
		SelectSubtree.updateSubtree(selection, _root, true, 0, (node, model) -> {
			assertEquals(MODEL, model);
			return !"q".equals(node);
		}, null, null, MODEL);

		assertEquals(set(_root, _x, _x1, _x2, _p, _y, _y1), selection.getSelection());
	}

	/**
	 * An own subtree filter takes the place of the stop nodes of the table and prevents the descent.
	 */
	public void testOwnSubtreeFilter() {
		TreeSelectionModel<Object> selection = newSelection();
		SelectSubtree.updateSubtree(selection, _root, true, 0, null, (node, model) -> !"x".equals(node), null,
			MODEL);

		assertEquals(set(_root, _p, _p1, _p1a, _p2, _q), selection.getSelection());
	}

	/**
	 * A level limit stops the descent relative to the start node.
	 */
	public void testLevels() {
		TreeSelectionModel<Object> selection = newSelection();
		SelectSubtree.updateSubtree(selection, _root, true, 1, null, null, null, MODEL);
		assertEquals(set(_root, _p, _q), selection.getSelection());

		selection = newSelection();
		SelectSubtree.updateSubtree(selection, _x, true, 1, (node, model) -> true, null, null, MODEL);
		assertEquals(set(_x, _x1, _x2), selection.getSelection());
	}

	/**
	 * Nodes not counted as level do not reduce the number of levels.
	 */
	public void testLevelFilter() {
		IFunction2<Boolean, Object, Object> countLevel = (node, model) -> !"p".equals(node);

		TreeSelectionModel<Object> selection = newSelection();
		SelectSubtree.updateSubtree(selection, _root, true, 1, null, (node, model) -> true, countLevel, MODEL);
		assertEquals(set(_root, _p, _p1, _p2, _q), selection.getSelection());
	}

	/**
	 * Deselecting with own options only changes the nodes accepted by the effective filter.
	 */
	public void testDeselectWithOwnOptions() {
		TreeSelectionModel<Object> selection = newSelection();
		selection.setSelectedSubtree(_root, true);
		selection.setSelected(_x, true);
		selection.setSelectedSubtree(_p1, true);

		SelectSubtree.updateSubtree(selection, _root, false, 0, null, (node, model) -> !"p".equals(node), null,
			MODEL);

		assertEquals(set(_x, _p1, _p1a), selection.getSelection());
	}

	private List<DefaultMutableTLTreeNode> allNodes() {
		return List.of(_root, _x, _x1, _x2, _p, _p1, _p1a, _p2, _q, _y, _y1);
	}

	private static Set<Object> set(Object... elements) {
		return new HashSet<>(Arrays.asList(elements));
	}

}
