/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mig.html;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.col.Filter;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.func.IFunction2;
import com.top_logic.layout.ScriptFunction2;
import com.top_logic.layout.tree.model.TLTreeNode;
import com.top_logic.mig.html.layout.LayoutComponent;

/**
 * {@link DefaultSelectionModelFactory} that unwraps {@link TLTreeNode}s before passing the nodes to
 * the configured filter.
 *
 * <p>
 * The subtree selection of a created {@link DefaultTreeMultiSelectionModel} can be restricted, see
 * {@link SubtreeSelectionOptions}.
 * </p>
 */
public class TreeSelectionModelFactory extends DefaultSelectionModelFactory {

	/**
	 * Options restricting the subtree selection of a tree.
	 *
	 * <p>
	 * The subtree of a node in the sense of the selection consists of the node itself and all
	 * descendants that are reachable without passing a node accepted by
	 * {@link #getSubtreeSelectionStop()} and that are accepted by
	 * {@link #getSubtreeSelectionFilter()}. Selecting the subtree of a node (with the header
	 * checkbox, the second click of a row checkbox, or a command) selects exactly these nodes. A node
	 * whose subtree is completely selected is displayed as fully selected.
	 * </p>
	 */
	@CalledByReflection
	public interface SubtreeSelectionOptions extends ConfigurationItem {

		/** Name of the {@link #getSubtreeSelectionFilter()} property. */
		String SUBTREE_SELECTION_FILTER = "subtreeSelectionFilter";

		/** Name of the {@link #getSubtreeSelectionStop()} property. */
		String SUBTREE_SELECTION_STOP = "subtreeSelectionStop";

		/**
		 * Optional function deciding whether a node is selected when selecting a subtree.
		 *
		 * <p>
		 * A node for which the function does not return <code>true</code> is skipped when
		 * selecting a subtree (its selection is not changed), but its descendants are still
		 * considered. Such a node can still be selected individually.
		 * </p>
		 *
		 * <p>
		 * The function receives the business object of the node as first argument and the
		 * component's model as second argument:
		 * </p>
		 *
		 * <pre>
		 * <code>node -> model -> true</code>
		 * </pre>
		 */
		@Name(SUBTREE_SELECTION_FILTER)
		ScriptFunction2<Boolean, Object, Object> getSubtreeSelectionFilter();

		/**
		 * Optional function deciding whether the subtree selection stops at a node.
		 *
		 * <p>
		 * If the function returns <code>true</code>, the node itself is handled when selecting a
		 * subtree according to {@link #getSubtreeSelectionFilter()}, but the selection does not
		 * descend into its children. Selecting the subtree of such a node selects only the node
		 * itself. A subtree below such a node can be selected as anywhere else.
		 * </p>
		 *
		 * <p>
		 * The function receives the business object of the node as first argument and the
		 * component's model as second argument:
		 * </p>
		 *
		 * <pre>
		 * <code>node -> model -> false</code>
		 * </pre>
		 */
		@Name(SUBTREE_SELECTION_STOP)
		ScriptFunction2<Boolean, Object, Object> getSubtreeSelectionStop();

	}

	/**
	 * Configuration options for {@link TreeSelectionModelFactory}.
	 */
	public interface Config extends DefaultSelectionModelFactory.Config, SubtreeSelectionOptions {
		// Pure sum interface.
	}

	private final IFunction2<Boolean, Object, Object> _subtreeSelectionFilter;

	private final IFunction2<Boolean, Object, Object> _subtreeSelectionStop;

	/**
	 * Creates a {@link TreeSelectionModelFactory}.
	 */
	public TreeSelectionModelFactory(InstantiationContext context, Config config) throws ConfigurationException {
		super(context, config);

		_subtreeSelectionFilter = context.getInstance(config.getSubtreeSelectionFilter());
		_subtreeSelectionStop = context.getInstance(config.getSubtreeSelectionStop());
	}

	@Override
	public SelectionModel<?> newSelectionModel(SelectionModelOwner owner) {
		SelectionModel<?> result = super.newSelectionModel(owner);
		if (result instanceof DefaultTreeMultiSelectionModel<?> treeSelection) {
			@SuppressWarnings("unchecked")
			DefaultTreeMultiSelectionModel<Object> objectSelection =
				(DefaultTreeMultiSelectionModel<Object>) treeSelection;
			objectSelection.setSubtreeSelectionFilter(nodeFilter(_subtreeSelectionFilter, owner));
			objectSelection.setSubtreeSelectionStop(nodeFilter(_subtreeSelectionStop, owner));
		}
		return result;
	}

	/**
	 * Adapts a configured node function to a {@link Filter} of tree nodes.
	 */
	private Filter<Object> nodeFilter(IFunction2<Boolean, Object, Object> function, SelectionModelOwner owner) {
		if (function == null) {
			return null;
		}
		return node -> Boolean.TRUE.equals(function.apply(unwrap(node), componentModel(owner)));
	}

	private static Object componentModel(SelectionModelOwner owner) {
		return owner instanceof LayoutComponent component ? component.getModel() : null;
	}

	@Override
	protected Filter<Object> getSelectionFilter() {
		Filter<Object> result = super.getSelectionFilter();
		if (result == null) {
			return null;
		}

		return value -> result.accept(unwrap(value));
	}

	/**
	 * Unwraps a raw selection value before passing it to the configured filter.
	 */
	protected Object unwrap(Object value) {
		return value instanceof TLTreeNode<?> node ? node.getBusinessObject() : value;
	}

}
