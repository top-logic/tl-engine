/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.layout.tree.model.DefaultMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultMutableTLTreeNode;
import com.top_logic.layout.tree.model.TreeUIModelUpgrade;
import com.top_logic.mig.html.DefaultTreeMultiSelectionModel;

/**
 * Test case for the click to the header checkbox of a tree table, {@link TreeHeaderSelectionControl}.
 */
@SuppressWarnings("javadoc")
public class TestTreeHeaderSelectionControl extends TestCase {

	private DefaultMutableTLTreeModel _tree;

	private DefaultMutableTLTreeNode _root;

	private DefaultMutableTLTreeNode _a;

	private DefaultMutableTLTreeNode _a1;

	private DefaultMutableTLTreeNode _b;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_tree = new DefaultMutableTLTreeModel("root");
		_root = _tree.getRoot();
		_a = _root.createChild("a");
		_a1 = _a.createChild("a1");
		_b = _root.createChild("b");
	}

	public void testHiddenRoot() {
		DefaultTreeMultiSelectionModel<DefaultMutableTLTreeNode> selection = selection(false);
		TreeHeaderSelectionControl header = new TreeHeaderSelectionControl(selection);

		header.updateSelection(true);
		assertEquals(Set.of(_a, _a1, _b), selection.getSelection());

		header.updateSelection(true);
		assertEquals(Set.of(), selection.getSelection());

		// Partial selection is cleared.
		selection.setSelected(_a1, true);
		header.updateSelection(true);
		assertEquals(Set.of(), selection.getSelection());
	}

	public void testVisibleRoot() {
		DefaultTreeMultiSelectionModel<DefaultMutableTLTreeNode> selection = selection(true);
		TreeHeaderSelectionControl header = new TreeHeaderSelectionControl(selection);

		header.updateSelection(true);
		assertEquals(Set.of(_root, _a, _a1, _b), selection.getSelection());

		header.updateSelection(true);
		assertEquals(Set.of(), selection.getSelection());

		// Partial selection is cleared.
		selection.setSelected(_a1, true);
		header.updateSelection(true);
		assertEquals(Set.of(), selection.getSelection());
	}

	private DefaultTreeMultiSelectionModel<DefaultMutableTLTreeNode> selection(boolean rootVisible) {
		TreeUIModelUpgrade<DefaultMutableTLTreeNode> uiTree = new TreeUIModelUpgrade<>(_tree) {
			@Override
			public boolean isRootVisible() {
				return rootVisible;
			}
		};
		return new DefaultTreeMultiSelectionModel<>(null, () -> uiTree);
	}

}
