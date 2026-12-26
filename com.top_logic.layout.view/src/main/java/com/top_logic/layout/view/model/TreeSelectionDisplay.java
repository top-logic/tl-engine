/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.col.filter.FilterFactory;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.component.model.SelectionListener;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TLTreeModelUtil;
import com.top_logic.mig.html.AbstractRestrainedSelectionModel;
import com.top_logic.mig.html.SelectionModel;
import com.top_logic.table.Row;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.TableView;

/**
 * The display of a tree whose selection a {@link TreeSelectionBinding} binds to a channel: it
 * shows the selection the binding chooses, and reports the selection the user makes.
 *
 * <p>
 * The selection is expressed on the nodes of a {@link DefaultTreeUINodeModel}, whatever the display
 * draws them as - the nodes of a {@link #of(ReactTreeControl, SelectionModel) tree} or the rows of a
 * {@link #of(TableViewControl, Supplier) table displaying a tree}.
 * </p>
 */
public interface TreeSelectionDisplay {

	/**
	 * Notified when the selection of a {@link TreeSelectionDisplay} changed.
	 */
	@FunctionalInterface
	interface Listener {

		/**
		 * Called after the selection changed.
		 *
		 * @param selection
		 *        The nodes selected now.
		 */
		void selectionChanged(Collection<DefaultTreeUINode> selection);
	}

	/**
	 * The {@link TLTreeModelUtil#getInnerBusinessObject(Object) business objects} of the nodes
	 * displayed as selected.
	 */
	Set<Object> getSelectedObjects();

	/**
	 * Whether the display shows several selected nodes at once.
	 */
	boolean canDisplaySeveral();

	/**
	 * Makes the given nodes the selection, and pushes it to the client.
	 *
	 * <p>
	 * The {@link #addSelectionListener(Listener) listeners} are told about the change like about
	 * one the user made.
	 * </p>
	 *
	 * @param nodes
	 *        The nodes to select, empty to select nothing.
	 * @param revealed
	 *        The nodes among the given ones to make visible: the nodes above them are opened, and a
	 *        display scrolling its nodes scrolls to the selection. Empty leaves every node closed
	 *        that is closed, and a display scrolling its nodes where it is.
	 */
	void showSelection(Set<DefaultTreeUINode> nodes, Set<DefaultTreeUINode> revealed);

	/**
	 * Whether the display shows the given node: the nodes above it are open.
	 *
	 * @param node
	 *        A node of the tree displayed now.
	 */
	boolean isRevealed(DefaultTreeUINode node);

	/**
	 * The nodes that can be selected, {@code null} where every node can.
	 *
	 * <p>
	 * The display shows a node refused here as part of no selection. When the answer of the
	 * condition for a node changes, the {@link TreeSelectionBinding} is told by
	 * {@link TreeSelectionBinding#selectabilityChanged()}.
	 * </p>
	 */
	default Predicate<DefaultTreeUINode> selectable() {
		return null;
	}

	/**
	 * Registers a listener for every change of the selection.
	 *
	 * @return The registration that drops the listener again.
	 */
	Registration addSelectionListener(Listener listener);

	/**
	 * Sets what a context menu opened on a node acts on.
	 *
	 * @param targets
	 *        Computes the {@link ContextMenuTarget} from the
	 *        {@link TLTreeModelUtil#getInnerBusinessObject(Object) business object} of the node,
	 *        {@code null} for a menu acting on that object alone.
	 */
	void setContextMenuTargets(Function<Object, ContextMenuTarget> targets);

	/**
	 * The {@link TreeSelectionDisplay} of a tree control.
	 *
	 * @param tree
	 *        The control displaying the tree, told to push a selection made here to the client.
	 * @param selectionModel
	 *        The selection of that tree, holding its nodes. The nodes that can be selected are the
	 *        ones it {@link SelectionModel#isSelectable(Object) accepts}.
	 */
	static TreeSelectionDisplay of(ReactTreeControl tree, SelectionModel<Object> selectionModel) {
		return new TreeSelectionDisplay() {
			@Override
			public Set<Object> getSelectedObjects() {
				return businessObjects(selectionModel.getSelection());
			}

			@Override
			public boolean canDisplaySeveral() {
				return selectionModel.isMultiSelectionSupported();
			}

			@Override
			public void showSelection(Set<DefaultTreeUINode> nodes, Set<DefaultTreeUINode> revealed) {
				for (DefaultTreeUINode node : revealed) {
					TreeNodes.revealNode(node);
				}
				selectionModel.setSelection(nodes);

				// Unlike a selection or an expansion the user made, which flows through the
				// control's own command handlers, this change is made on the models directly, so
				// the control's visible node state has to be rebuilt explicitly.
				tree.updateVisibleState();
			}

			@Override
			public boolean isRevealed(DefaultTreeUINode node) {
				return TreeNodes.isRevealed(node);
			}

			@Override
			public Predicate<DefaultTreeUINode> selectable() {
				boolean unrestricted = selectionModel instanceof AbstractRestrainedSelectionModel<?> restrained
					&& FilterFactory.isTrue(restrained.getSelectionFilter());
				return unrestricted ? null : selectionModel::isSelectable;
			}

			@Override
			public Registration addSelectionListener(Listener listener) {
				SelectionListener<Object> selectionListener =
					(model, event) -> listener.selectionChanged(nodes(event.getNewSelection()));
				selectionModel.addSelectionListener(selectionListener);
				return Registration.onDispose(() -> selectionModel.removeSelectionListener(selectionListener));
			}

			@Override
			public void setContextMenuTargets(Function<Object, ContextMenuTarget> targets) {
				tree.setContextMenuTargets(
					targets == null ? null : node -> targets.apply(TLTreeModelUtil.getInnerBusinessObject(node)));
			}
		};
	}

	/**
	 * The {@link TreeSelectionDisplay} of a table displaying a tree as its rows.
	 *
	 * <p>
	 * The {@link Row#key() key} of a row is the business object of its node. Revealing a node opens
	 * the rows above it, and selecting a row scrolls it into view.
	 * </p>
	 *
	 * @param table
	 *        The table displaying the tree.
	 * @param treeModel
	 *        The tree the table displays now, which is another one after the tree was built anew.
	 */
	static TreeSelectionDisplay of(TableViewControl<?> table, Supplier<DefaultTreeUINodeModel> treeModel) {
		return ofUntyped(table, treeModel);
	}

	@SuppressWarnings("unchecked")
	private static TreeSelectionDisplay ofUntyped(TableViewControl<?> table,
			Supplier<DefaultTreeUINodeModel> treeModel) {
		// The row objects are the business objects.
		return of((TableViewControl<Object>) table, treeModel, Function.identity());
	}

	/**
	 * The {@link TreeSelectionDisplay} of a table displaying a tree as its rows, whose row objects
	 * are computed from the business objects of the nodes.
	 *
	 * @param table
	 *        The table displaying the tree. The nodes that can be selected are the ones whose row
	 *        the table lets the user {@link TableViewControl#setSelectable(Predicate) select}.
	 * @param treeModel
	 *        The tree the table displays now, which is another one after the tree was built anew.
	 * @param rowObject
	 *        Computes the {@link Row#data() row object} of a node from its business object.
	 *
	 * @see #of(TableViewControl, Supplier)
	 */
	static <R> TreeSelectionDisplay of(TableViewControl<R> table, Supplier<DefaultTreeUINodeModel> treeModel,
			Function<Object, ? extends R> rowObject) {
		return new TreeSelectionDisplay() {
			@Override
			public Set<Object> getSelectedObjects() {
				return new LinkedHashSet<>(table.getSelectedKeys());
			}

			@Override
			public boolean canDisplaySeveral() {
				return table.getSelectionMode() == SelectionMode.MULTI;
			}

			@Override
			public void showSelection(Set<DefaultTreeUINode> nodes, Set<DefaultTreeUINode> revealed) {
				Set<Object> keys = businessObjects(nodes);
				if (!revealed.isEmpty()) {
					table.expandRows(ancestorKeys(revealed));
				} else if (keys.equals(table.getSelectedKeys())) {
					// Selecting the rows again would scroll the table back to them.
					return;
				}
				table.selectRows(keys);
			}

			@Override
			public boolean isRevealed(DefaultTreeUINode node) {
				Object key = TLTreeModelUtil.getInnerBusinessObject(node);
				TableView<?> view = table.getView();
				for (Row<?> row : view.rows(0, view.rowCount())) {
					if (key.equals(row.key())) {
						return true;
					}
				}
				return false;
			}

			@Override
			public Registration addSelectionListener(Listener listener) {
				TableViewControl.SelectionListener selectionListener =
					keys -> listener.selectionChanged(nodesOf(keys));
				table.addSelectionListener(selectionListener);
				return Registration.onDispose(() -> table.removeSelectionListener(selectionListener));
			}

			@Override
			public Predicate<DefaultTreeUINode> selectable() {
				Predicate<? super R> condition = table.getSelectable();
				if (condition == null) {
					return null;
				}
				return node -> condition.test(rowObject.apply(TLTreeModelUtil.getInnerBusinessObject(node)));
			}

			@Override
			public void setContextMenuTargets(Function<Object, ContextMenuTarget> targets) {
				table.setContextMenuTargets(targets);
			}

			/**
			 * The nodes of the rows with the given keys, leaving out the keys the tree has no node
			 * for.
			 */
			private List<DefaultTreeUINode> nodesOf(Set<Object> keys) {
				DefaultTreeUINodeModel model = treeModel.get();
				List<DefaultTreeUINode> result = new ArrayList<>(keys.size());
				if (model == null) {
					return result;
				}
				for (Object key : keys) {
					// A row is displayed, so the child list holding its node is computed.
					DefaultTreeUINode node = TreeNodes.findComputedNode(model.getRoot(), key);
					if (node != null) {
						result.add(node);
					}
				}
				return result;
			}

			/**
			 * The row keys of the nodes above the given ones, the root - which has no row - left
			 * out.
			 */
			private Set<Object> ancestorKeys(Set<DefaultTreeUINode> nodes) {
				Set<Object> result = new LinkedHashSet<>();
				for (DefaultTreeUINode node : nodes) {
					List<Object> ancestors = new ArrayList<>();
					for (DefaultTreeUINode parent = node.getParent(); parent != null
						&& parent.getParent() != null; parent = parent.getParent()) {
						ancestors.add(parent.getBusinessObject());
					}
					// Top-down, so every row is opened below an open one.
					for (int n = ancestors.size() - 1; n >= 0; n--) {
						result.add(ancestors.get(n));
					}
				}
				return result;
			}
		};
	}

	/**
	 * The given display, handing a selection of certain nodes to a handler instead of to its
	 * listeners.
	 *
	 * <p>
	 * When the selection made in the display holds a node the handler takes over, the handler is
	 * called with that node, and the selection does not reach the
	 * {@link #addSelectionListener(Listener) listeners}. The handler typically answers by displaying
	 * other content and selecting a node of it, which the listeners then learn about. This is what a
	 * tree needs whose node leads somewhere else - a link to other content - instead of being an
	 * object to work on.
	 * </p>
	 *
	 * @param display
	 *        The display to decorate.
	 * @param handler
	 *        Called with a selected node, answers whether it took over the selection.
	 */
	static TreeSelectionDisplay intercepting(TreeSelectionDisplay display, Predicate<DefaultTreeUINode> handler) {
		List<Listener> listeners = new ArrayList<>();
		Listener dispatch = selection -> {
			for (DefaultTreeUINode node : selection) {
				if (handler.test(node)) {
					return;
				}
			}
			for (Listener listener : new ArrayList<>(listeners)) {
				listener.selectionChanged(selection);
			}
		};
		// A single listener on the decorated display, so that the handler sees each selection once,
		// however many listeners are registered here.
		Registration[] inner = { null };
		return new TreeSelectionDisplay() {
			@Override
			public Set<Object> getSelectedObjects() {
				return display.getSelectedObjects();
			}

			@Override
			public boolean canDisplaySeveral() {
				return display.canDisplaySeveral();
			}

			@Override
			public void showSelection(Set<DefaultTreeUINode> nodes, Set<DefaultTreeUINode> revealed) {
				display.showSelection(nodes, revealed);
			}

			@Override
			public boolean isRevealed(DefaultTreeUINode node) {
				return display.isRevealed(node);
			}

			@Override
			public Predicate<DefaultTreeUINode> selectable() {
				return display.selectable();
			}

			@Override
			public void setContextMenuTargets(Function<Object, ContextMenuTarget> targets) {
				display.setContextMenuTargets(targets);
			}

			@Override
			public Registration addSelectionListener(Listener listener) {
				listeners.add(listener);
				if (inner[0] == null) {
					inner[0] = display.addSelectionListener(dispatch);
				}
				return Registration.onDispose(() -> {
					listeners.remove(listener);
					if (listeners.isEmpty() && inner[0] != null) {
						inner[0].dispose();
						inner[0] = null;
					}
				});
			}
		};
	}

	/**
	 * The given selected nodes as tree nodes.
	 */
	private static List<DefaultTreeUINode> nodes(Collection<?> selection) {
		List<DefaultTreeUINode> result = new ArrayList<>(selection.size());
		for (Object node : selection) {
			result.add((DefaultTreeUINode) node);
		}
		return result;
	}

	/**
	 * The business objects the given nodes stand for.
	 */
	static Set<Object> businessObjects(Collection<?> nodes) {
		Set<Object> objects = new LinkedHashSet<>();
		for (Object node : nodes) {
			objects.add(TLTreeModelUtil.getInnerBusinessObject(node));
		}
		return objects;
	}

}
