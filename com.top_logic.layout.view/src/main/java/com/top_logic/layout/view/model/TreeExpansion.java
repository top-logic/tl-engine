/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;

/**
 * The subtrees that are open in a tree, to open them again in a tree built anew.
 *
 * <p>
 * The nodes are remembered by their place, the business objects from the root down to the node: an
 * object displayed at two places can be open at one of them and closed at the other one. A node at a
 * place the former tree did not have takes over the state of a place that the tree built anew no
 * longer has and that displayed the same object, with everything open below it: an object that moved
 * to another parent stays open.
 * </p>
 *
 * @see ObservableTreeModel
 */
public class TreeExpansion {

	/** The expansion of a tree nothing is known about: {@link #restore(DefaultTreeUINode)} opens nothing. */
	public static final TreeExpansion NONE = new TreeExpansion(new Place(false, Map.of()));

	/**
	 * A node of the remembered tree.
	 *
	 * @param open
	 *        Whether the node was open.
	 * @param children
	 *        The places below an open node by the business object displayed there, in the order of the
	 *        tree. Empty for a closed node, whose children are not displayed.
	 */
	private record Place(boolean open, Map<Object, Place> children) {
		// Pure data.
	}

	private final Place _root;

	private TreeExpansion(Place root) {
		_root = root;
	}

	/**
	 * The expansion of the given tree.
	 *
	 * @param root
	 *        The node to start at, typically {@link DefaultTreeUINodeModel#getRoot()}.
	 */
	public static TreeExpansion of(DefaultTreeUINode root) {
		return new TreeExpansion(place(root));
	}

	private static Place place(DefaultTreeUINode node) {
		if (!node.isExpanded()) {
			// Only an open node has its children created, so the descent stops where the tree was
			// closed anyway.
			return new Place(false, Map.of());
		}
		Map<Object, Place> children = new LinkedHashMap<>();
		for (DefaultTreeUINode child : node.getChildren()) {
			children.merge(child.getBusinessObject(), place(child), (first, second) -> first.open() ? first : second);
		}
		return new Place(true, children);
	}

	/**
	 * Opens the nodes of the given tree that were open in the remembered one.
	 *
	 * <p>
	 * The children of the given root are visited whether it is open or not: the root stands for the
	 * tree as a whole, whose top level is displayed even where the root node itself is not. Below
	 * that top level the descent follows the nodes that are opened, so a closed subtree is not
	 * computed.
	 * </p>
	 *
	 * @param root
	 *        The node to start at, typically {@link DefaultTreeUINodeModel#getRoot()}. It takes the
	 *        state of the root of the remembered tree.
	 */
	public void restore(DefaultTreeUINode root) {
		new Restore().run(root);
	}

	/**
	 * One {@link TreeExpansion#restore(DefaultTreeUINode)}.
	 */
	private final class Restore {

		/** The places a node of the tree built anew has taken over. */
		private final Set<Place> _taken = Collections.newSetFromMap(new IdentityHashMap<>());

		/** The nodes at places the remembered tree did not have, whose state is not decided yet. */
		private final Queue<DefaultTreeUINode> _unknown = new ArrayDeque<>();

		void run(DefaultTreeUINode root) {
			take(root, _root);
			if (!_root.open()) {
				_unknown.addAll(root.getChildren());
			}
			if (_unknown.isEmpty()) {
				return;
			}

			Map<Object, List<Place>> left = new HashMap<>();
			collectLeft(_root, left);
			while (!left.isEmpty() && !_unknown.isEmpty()) {
				DefaultTreeUINode node = _unknown.remove();
				for (Place place : left.getOrDefault(node.getBusinessObject(), List.of())) {
					if (!_taken.contains(place)) {
						take(node, place);
						break;
					}
				}
			}
		}

		/**
		 * Gives the node the state of the place, and the nodes below it the states of the places below.
		 */
		private void take(DefaultTreeUINode node, Place place) {
			_taken.add(place);
			if (!place.open()) {
				return;
			}
			node.setExpanded(true);

			// Opening a node creates its children, so they can be visited afterwards.
			for (DefaultTreeUINode child : node.getChildren()) {
				Place below = place.children().get(child.getBusinessObject());
				if (below == null || _taken.contains(below)) {
					_unknown.add(child);
				} else {
					take(child, below);
				}
			}
		}

		/**
		 * The open places no node has taken over, by the object displayed there.
		 */
		private void collectLeft(Place parent, Map<Object, List<Place>> left) {
			parent.children().forEach((object, place) -> {
				if (place.open() && !_taken.contains(place)) {
					left.computeIfAbsent(object, x -> new ArrayList<>()).add(place);
				}
				collectLeft(place, left);
			});
		}
	}

}
