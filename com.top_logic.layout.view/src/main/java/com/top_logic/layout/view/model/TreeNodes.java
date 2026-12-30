/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeUIModel;

/**
 * Operations on the nodes of a {@link DefaultTreeUINodeModel} that address a node by the business
 * object it stands for.
 *
 * <p>
 * A tree built anew has other nodes than the one the display was working with, so everything such a
 * rebuild carries over - which node to select, for example - is expressed by the business objects
 * behind the nodes, which are the same objects in both trees. The subtrees that were open are a
 * {@link TreeExpansion}.
 * </p>
 *
 * @see ObservableTreeModel
 */
public class TreeNodes {

	/** The depth opening a tree completely, see {@link #openToDepth(DefaultTreeUINode, int, Set)}. */
	public static final int ALL_LEVELS = Integer.MAX_VALUE;

	/**
	 * Not instantiated: a namespace for operations over the nodes of a tree.
	 */
	private TreeNodes() {
		// No instances.
	}

	/**
	 * The business objects of the nodes of the given tree whose children were computed, and of
	 * their children.
	 *
	 * <p>
	 * These are the objects whose nodes the tree decided to open or to leave closed: a node of
	 * such an object found in a tree built anew is not opened by
	 * {@link #openToDepth(DefaultTreeUINode, int, Set)}.
	 * </p>
	 *
	 * @param root
	 *        The node to start at, typically {@link DefaultTreeUINodeModel#getRoot()}.
	 */
	public static Set<Object> collectComputedObjects(DefaultTreeUINode root) {
		Set<Object> objects = new HashSet<>();
		collectComputedObjects(root, objects);
		return objects;
	}

	private static void collectComputedObjects(DefaultTreeUINode node, Set<Object> objects) {
		if (!node.isInitialized()) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			objects.add(child.getBusinessObject());
			collectComputedObjects(child, objects);
		}
	}

	/**
	 * The business objects of the nodes of the given tree that have children and are closed, as far
	 * as the children were computed.
	 *
	 * <p>
	 * In a tree {@link #ALL_LEVELS opened completely}, these are the nodes the user closed since.
	 * </p>
	 *
	 * @param root
	 *        The node to start at, typically {@link DefaultTreeUINodeModel#getRoot()}.
	 */
	public static Set<Object> collectClosedObjects(DefaultTreeUINode root) {
		Set<Object> objects = new HashSet<>();
		collectClosedObjects(root, objects);
		return objects;
	}

	private static void collectClosedObjects(DefaultTreeUINode node, Set<Object> objects) {
		if (!node.isInitialized()) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			if (!child.isExpanded() && child.isInitialized() && child.getChildCount() > 0) {
				objects.add(child.getBusinessObject());
			}
			collectClosedObjects(child, objects);
		}
	}

	/**
	 * Opens the nodes of the top levels of the given tree, down to the given depth.
	 *
	 * <p>
	 * The children of the given root are the first level, whether the root is open or not: the
	 * root stands for the tree as a whole. A node of a level up to the given depth is opened when it
	 * has children and stands for none of the given known objects. The walk descends into the nodes
	 * that are open - opened here or before -, so the children of a closed node are not computed.
	 * </p>
	 *
	 * @param root
	 *        The node to start at, typically {@link DefaultTreeUINodeModel#getRoot()}.
	 * @param depth
	 *        The number of levels to open: {@code 0} opens nothing, {@code 1} the children of the
	 *        root, {@link #ALL_LEVELS} the whole tree.
	 * @param known
	 *        The business objects whose nodes keep their state, see
	 *        {@link #collectComputedObjects(DefaultTreeUINode)}; empty for a tree built for the
	 *        first time.
	 * @return The nodes opened, each before the nodes below it.
	 */
	public static List<DefaultTreeUINode> openToDepth(DefaultTreeUINode root, int depth, Set<Object> known) {
		List<DefaultTreeUINode> opened = new ArrayList<>();
		if (depth > 0) {
			for (DefaultTreeUINode child : root.getChildren()) {
				openToDepth(child, depth - 1, known, opened);
			}
		}
		return opened;
	}

	private static void openToDepth(DefaultTreeUINode node, int remaining, Set<Object> known,
			List<DefaultTreeUINode> opened) {
		if (!node.isExpanded()) {
			if (known.contains(node.getBusinessObject()) || node.getChildren().isEmpty()) {
				return;
			}
			node.setExpanded(true);
			opened.add(node);
		}
		if (remaining == 0) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			openToDepth(child, remaining - 1, known, opened);
		}
	}

	/**
	 * The node of the given subtree standing for the given business object.
	 *
	 * <p>
	 * The search computes the child list of every node it passes, as
	 * {@link DefaultTreeUINode#getChildren()} does regardless of whether the node is open, so an
	 * object below a closed subtree is found as well - at the price of building that subtree. Where
	 * only the part of the tree that was computed already is of interest, use
	 * {@link #findComputedNode(DefaultTreeUINode, Object)}.
	 * </p>
	 *
	 * @param root
	 *        The node to start at, typically {@link DefaultTreeUINodeModel#getRoot()}.
	 * @param businessObject
	 *        The object whose node is looked for.
	 * @return The node standing for the given object, {@code null} where the tree holds none.
	 */
	public static DefaultTreeUINode findNode(DefaultTreeUINode root, Object businessObject) {
		if (Objects.equals(root.getBusinessObject(), businessObject)) {
			return root;
		}
		for (DefaultTreeUINode child : root.getChildren()) {
			DefaultTreeUINode found = findNode(child, businessObject);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * The node of the given subtree standing for the given business object, looked for among the
	 * nodes whose children were computed already.
	 *
	 * <p>
	 * A node whose children nobody asked for keeps them uncomputed, so an object that would appear
	 * only there is not found. That is what an object change needs: a part of the tree nobody
	 * opened is computed when somebody does, and building it to answer a change nobody sees is
	 * wasted work.
	 * </p>
	 *
	 * @param root
	 *        The node to start at, typically {@link DefaultTreeUINodeModel#getRoot()}.
	 * @param businessObject
	 *        The object whose node is looked for.
	 * @return The node standing for the given object, {@code null} where the computed part of the
	 *         tree holds none.
	 */
	public static DefaultTreeUINode findComputedNode(DefaultTreeUINode root, Object businessObject) {
		if (Objects.equals(root.getBusinessObject(), businessObject)) {
			return root;
		}
		if (!root.isInitialized()) {
			return null;
		}
		for (DefaultTreeUINode child : root.getChildren()) {
			DefaultTreeUINode found = findComputedNode(child, businessObject);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * All nodes of the given subtree standing for the given business object, looked for like
	 * {@link #findComputedNode(DefaultTreeUINode, Object)} does, in the order of the tree.
	 */
	public static List<DefaultTreeUINode> findComputedNodes(DefaultTreeUINode root, Object businessObject) {
		List<DefaultTreeUINode> result = new ArrayList<>();
		collectComputedNodes(root, businessObject, result);
		return result;
	}

	private static void collectComputedNodes(DefaultTreeUINode node, Object businessObject,
			List<DefaultTreeUINode> result) {
		if (Objects.equals(node.getBusinessObject(), businessObject)) {
			result.add(node);
		}
		if (!node.isInitialized()) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			collectComputedNodes(child, businessObject, result);
		}
	}

	/**
	 * Whether the given node is the given root or a node below it: a node taken out of the tree is
	 * not, nor is one of a tree that was replaced.
	 */
	public static boolean isBelow(DefaultTreeUINode node, DefaultTreeUINode root) {
		for (DefaultTreeUINode current = node; current != null; current = current.getParent()) {
			if (current == root) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Opens the ancestors of the given node, so that it is displayed, leaving the node itself as it
	 * is.
	 *
	 * @param node
	 *        The node to make visible.
	 */
	public static void revealNode(DefaultTreeUINode node) {
		for (DefaultTreeUINode parent = node.getParent(); parent != null; parent = parent.getParent()) {
			parent.setExpanded(true);
		}
	}

	/**
	 * Whether the given node is displayed: the nodes above it are open.
	 *
	 * <p>
	 * A root the tree does not display is no part of it: its children form the top level, which is
	 * displayed whether the root is open or not.
	 * </p>
	 *
	 * @param node
	 *        The node to check.
	 * @see #revealNode(DefaultTreeUINode)
	 */
	public static boolean isRevealed(DefaultTreeUINode node) {
		for (DefaultTreeUINode parent = node.getParent(); parent != null; parent = parent.getParent()) {
			boolean hiddenRoot = parent.getParent() == null && !((TreeUIModel<?>) parent.getModel()).isRootVisible();
			if (!hiddenRoot && !parent.isExpanded()) {
				return false;
			}
		}
		return true;
	}

}
