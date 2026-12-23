/*
 * SPDX-FileCopyrightText: 2006 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mig.html;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.col.Filter;
import com.top_logic.basic.col.filter.FilterFactory;
import com.top_logic.layout.component.model.SelectionEvent;
import com.top_logic.layout.tree.TreeModelOwner;
import com.top_logic.layout.tree.model.TreeUIModel;

/**
 * A selection model that supports multiple selection in tree-like structures.
 * 
 * <p>
 * The selection model does not only provide information, whether a node is selected or not but also
 * records whether there is a descendant node (below a potentially collapsed node) that is selected.
 * </p>
 * 
 * <p>
 * There are six selection states per node, see {@link TreeSelectionModel.NodeSelectionState}.
 * </p>
 * 
 * <p>
 * A {@link #setSelectedSubtree(Object, boolean) subtree selection} can be restricted with a
 * {@link #setSubtreeSelectionFilter(Filter) filter} and {@link #setSubtreeSelectionStop(Filter) stop
 * nodes}. The subtree of a node in the sense of the selection consists of the node itself and all
 * descendants that are reachable without passing a stop node and that are accepted by the filter.
 * Only these descendants count for the {@link TreeSelectionModel.DescendantState} of a node.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class DefaultTreeMultiSelectionModel<T> extends AbstractRestrainedSelectionModel<T>
		implements TreeSelectionModel<T> {
	
	private static final Object NO_UPDATE = null;

	private static final Object BULK_UPDATE = new NamedConstant("bulkUpdate");

	private final TreeModelOwner _treeModelOwner;

	/**
	 * Optimized selection state for nodes.
	 * 
	 * <p>
	 * A node is considered selected, if there is an entry for that node in the state map and the
	 * entrie's {@link TreeSelectionModel.NodeSelectionState} is
	 * {@link TreeSelectionModel.NodeSelectionState#isSelected()}, or its nearest ancestor node with
	 * an entry in the map has a {@link TreeSelectionModel.DescendantState} of
	 * {@link TreeSelectionModel.DescendantState#ALL}, the node is part of the subtree of that
	 * ancestor, and the node is accepted by the subtree filter.
	 * </p>
	 * 
	 * <p>
	 * A node without entry inherits the selection from such an ancestor only if no stop node lies
	 * between them, the ancestor itself included. A node rejected by the subtree filter does not
	 * inherit the selection itself, but its children do.
	 * </p>
	 */
	private final Map<T, NodeSelectionState> _state = new HashMap<>();

	private SelectionEventBuilder<T> _eventBuilder;

	private Filter<? super T> _subtreeFilter;

	private Filter<? super T> _subtreeStop;


	/**
	 * Creates a {@link DefaultMultiSelectionModel}, which allows to select all objects
	 */
	public DefaultTreeMultiSelectionModel(SelectionModelOwner owner, TreeModelOwner treeModelOwner) {
		this(null, owner, treeModelOwner);
	}
	
	/**
	 * Creates a {@link DefaultMultiSelectionModel}, with a selection filter.
	 * 
	 * @param selectionFilter
	 *        The {@link Filter filter}, which defines, whether an object is selectable, or not.
	 */
	public DefaultTreeMultiSelectionModel(Filter<? super T> selectionFilter, SelectionModelOwner owner,
			TreeModelOwner treeModelOwner) {
		super(owner);
		_treeModelOwner = treeModelOwner;
		setSelectionFilter(selectionFilter);
		setDeselectionFilter(FilterFactory.trueFilter());
	}
	
	/**
	 * Restricts the subtree selection to nodes accepted by the given filter.
	 *
	 * <p>
	 * A node rejected by the filter is skipped by {@link #setSelectedSubtree(Object, boolean)
	 * selecting a subtree} (its selection is left unchanged), but its descendants are still
	 * considered. A rejected node does not count when computing the
	 * {@link TreeSelectionModel.DescendantState} of its ancestors. It can still be selected
	 * individually using {@link #setSelected(Object, boolean)}.
	 * </p>
	 *
	 * <p>
	 * Must be set before any selection is made.
	 * </p>
	 *
	 * @param filter
	 *        The filter, or <code>null</code> to select all nodes of a subtree.
	 */
	public void setSubtreeSelectionFilter(Filter<? super T> filter) {
		_subtreeFilter = filter;
	}

	/**
	 * Stops the subtree selection at nodes accepted by the given filter.
	 *
	 * <p>
	 * A stop node itself is handled by a {@link #setSelectedSubtree(Object, boolean) subtree
	 * selection} as any other node, but the selection does not descend into its children. The
	 * descendants of a stop node do not count when computing the
	 * {@link TreeSelectionModel.DescendantState} of the stop node and of its ancestors. A subtree
	 * selection at a stop node therefore selects only the stop node itself. A subtree below a stop
	 * node can be selected as anywhere else.
	 * </p>
	 *
	 * <p>
	 * Must be set before any selection is made.
	 * </p>
	 *
	 * @param stop
	 *        The filter accepting stop nodes, or <code>null</code> to select whole subtrees.
	 */
	public void setSubtreeSelectionStop(Filter<? super T> stop) {
		_subtreeStop = stop;
	}

	@Override
	public NodeSelectionState getNodeSelectionState(T obj) {
		NodeSelectionState state = _state.get(obj);
		if (state != null) {
			return state;
		}
		if (obj == null) {
			return NodeSelectionState.NONE;
		}
		return implicitState(obj);
	}

	/**
	 * The state of a node without an entry in {@link #_state}, derived from the state of its
	 * nearest ancestor with an entry.
	 */
	private NodeSelectionState implicitState(T node) {
		for (T ancestor = parent(node); ancestor != null; ancestor = parent(ancestor)) {
			if (stops(ancestor)) {
				// The node is not part of the subtree of the ancestor or any node above.
				return NodeSelectionState.NONE;
			}

			NodeSelectionState ancestorState = _state.get(ancestor);
			if (ancestorState != null) {
				return ancestorState.allDescendants() ? reachedState(node) : NodeSelectionState.NONE;
			}
		}
		// No node on the path to the root has information about its descendants.
		return NodeSelectionState.NONE;
	}

	/**
	 * The state of a node without own entry in {@link #_state} that is part of a completely
	 * selected subtree.
	 */
	private NodeSelectionState reachedState(T node) {
		if (counts(node)) {
			return NodeSelectionState.FULL;
		}
		return hasCountingDescendants(node) ? NodeSelectionState.ALL_DESCENDANTS : NodeSelectionState.NONE;
	}

	@Override
	public Set<? extends T> getSelection() {
		HashSet<T> result = new HashSet<>();
		for (Entry<T, NodeSelectionState> entry : _state.entrySet()) {
			NodeSelectionState state = entry.getValue();
			if (state.isSelected()) {
				result.add(entry.getKey());
			}

			if (state.allDescendants()) {
				addImplicitDescendants(result, entry.getKey());
			}
		}
		return result;
	}

	/**
	 * Adds the selected descendants of a node with {@link TreeSelectionModel.DescendantState#ALL}
	 * that have no own entry in {@link #_state}.
	 */
	private void addImplicitDescendants(Set<T> result, T node) {
		if (stops(node)) {
			return;
		}
		Iterator<? extends T> it = getTreeModel().getChildIterator(node);
		while (it.hasNext()) {
			T child = it.next();
			if (_state.containsKey(child)) {
				// Described by its own entry.
				continue;
			}
			if (counts(child)) {
				result.add(child);
			}
			addImplicitDescendants(result, child);
		}
	}

	@Override
	public void setSelected(T obj, boolean select) {
		if (obj == null) {
			throw new IllegalArgumentException("Selected object may not be null.");
		}

		if (select) {
			if (!isSelectable(obj)) {
				return;
			}

			internalSetSelected(obj, select);
		} else {
			if (!isDeselectable(obj)) {
				return;
			}

			internalSetSelected(obj, select);
		}
	}

	@Override
	public void setSelectedSubtree(T obj, boolean select) {
		NodeSelectionState oldState = getNodeSelectionState(obj);
		if (select) {
			if (oldState.allDescendants() && (oldState.isSelected() || !counts(obj))) {
				// No change.
				return;
			}
		} else {
			if (oldState == NodeSelectionState.NONE && !isRestricted()) {
				// No change, there are no selected nodes outside the counted subtree.
				return;
			}
		}

		boolean shouldFire = installEventBuilder();
		try {
			if (select) {
				selectSubtree(obj);
			} else {
				deselectSubtree(obj, oldState);
			}
		} catch (Throwable ex) {
			shouldFire = cancelEvent();
			throw ex;
		} finally {
			if (shouldFire) {
				fireEvent();
			}
		}
	}

	/**
	 * Selects all nodes reachable from the given node that are accepted by the subtree filter.
	 */
	private void selectSubtree(T obj) {
		List<T> nodes = reachableNodes(obj, _subtreeStop);

		// Compute the new states bottom-up, children are listed after their parents.
		int cnt = nodes.size();
		@SuppressWarnings("unchecked")
		StateChange<T>[] changes = new StateChange[cnt];
		Set<T> counting = new HashSet<>();
		for (int n = cnt - 1; n >= 0; n--) {
			T node = nodes.get(n);
			boolean hasCountingDescendants = !stops(node) && hasChildIn(node, counting);
			boolean counts = counts(node);
			NodeSelectionState before = getNodeSelectionState(node);
			boolean selected = before.isSelected() || counts;
			NodeSelectionState after = NodeSelectionState.valueOf(selected,
				hasCountingDescendants ? DescendantState.ALL : withoutCountingDescendants(selected));
			changes[n] = new StateChange<>(node, before, after);

			if (counts || hasCountingDescendants) {
				counting.add(node);
			}
		}

		for (StateChange<T> change : changes) {
			if (change.before() != change.after()) {
				_eventBuilder.recordUpdate(change.node());
			}
			_state.put(change.node(), change.after());
		}

		// Clean up redundant state.
		for (int n = 1; n < cnt; n++) {
			normalize(changes[n].node());
		}

		StateChange<T> top = changes[0];
		updateAncestors(obj, top.before(), top.after());
	}

	private boolean hasChildIn(T node, Set<T> nodes) {
		Iterator<? extends T> it = getTreeModel().getChildIterator(node);
		while (it.hasNext()) {
			if (nodes.contains(it.next())) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void setSelectedSubtree(T obj, boolean select, Filter<? super T> filter, Filter<? super T> stop) {
		Object update = startBulkUpdate();
		try {
			for (T node : reachableNodes(obj, stop)) {
				if (filter.accept(node)) {
					setSelected(node, select);
				}
			}
		} finally {
			completeBulkUpdate(update);
		}
	}

	/**
	 * The given node and all its descendants that are reachable without descending into the
	 * children of a stop node.
	 * 
	 * @param stop
	 *        Filter accepting the stop nodes, <code>null</code> for no stop nodes.
	 * @return The reachable nodes, parents before their children.
	 */
	private List<T> reachableNodes(T obj, Filter<? super T> stop) {
		List<T> result = new ArrayList<>();
		addReachableNodes(result, obj, stop);
		return result;
	}

	private void addReachableNodes(List<T> result, T node, Filter<? super T> stop) {
		result.add(node);
		if (stop != null && stop.accept(node)) {
			return;
		}
		Iterator<? extends T> it = getTreeModel().getChildIterator(node);
		while (it.hasNext()) {
			addReachableNodes(result, it.next(), stop);
		}
	}

	@Override
	public Filter<? super T> getSubtreeSelectionFilter() {
		return _subtreeFilter == null ? FilterFactory.trueFilter() : _subtreeFilter;
	}

	@Override
	public Filter<? super T> getSubtreeSelectionStop() {
		return _subtreeStop == null ? FilterFactory.falseFilter() : _subtreeStop;
	}

	/**
	 * Deselects the given node and all of its descendants, regardless of the subtree filter and stop
	 * nodes.
	 */
	private void deselectSubtree(T obj, NodeSelectionState oldState) {
		List<T> explicitDescendants = new ArrayList<>();
		for (T node : _state.keySet()) {
			if (isStrictDescendant(node, obj)) {
				explicitDescendants.add(node);
			}
		}

		if (oldState.allDescendants()) {
			recordImplicitDescendants(obj);
		}
		for (T node : explicitDescendants) {
			NodeSelectionState state = _state.get(node);
			if (state != NodeSelectionState.NONE) {
				_eventBuilder.recordUpdate(node);
				if (state.allDescendants()) {
					recordImplicitDescendants(node);
				}
			}
		}
		for (T node : explicitDescendants) {
			_state.remove(node);
		}

		if (oldState != NodeSelectionState.NONE) {
			_eventBuilder.recordUpdate(obj);
		}
		// Note: The entry is required to make all descendants implicitly unselected.
		_state.put(obj, NodeSelectionState.NONE);
		updateAncestors(obj, oldState, NodeSelectionState.NONE);
	}

	/**
	 * Records updates for all descendants of a node with
	 * {@link TreeSelectionModel.DescendantState#ALL} that are not described by own entries in
	 * {@link #_state} and are not {@link NodeSelectionState#NONE}.
	 */
	private void recordImplicitDescendants(T node) {
		if (stops(node)) {
			return;
		}
		Iterator<? extends T> it = getTreeModel().getChildIterator(node);
		while (it.hasNext()) {
			T child = it.next();
			if (_state.containsKey(child)) {
				continue;
			}
			if (reachedState(child) == NodeSelectionState.NONE) {
				// Neither the child nor any node reachable from it counts.
				continue;
			}
			_eventBuilder.recordUpdate(child);
			recordImplicitDescendants(child);
		}
	}

	private boolean isStrictDescendant(T node, T ancestor) {
		for (T current = parent(node); current != null; current = parent(current)) {
			if (current.equals(ancestor)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void clear() {
		Object update = startBulkUpdate();
		try {
			super.clear();

			// If some selection state is left, this can happen, if the underlying tree has changed
			// in the meantime.
			for (T x : _state.keySet()) {
				_eventBuilder.recordUpdate(x);
			}
			_state.clear();
		} finally {
			completeBulkUpdate(update);
		}
	}

	private void internalSetSelected(T obj, boolean select) {
		NodeSelectionState oldState = getNodeSelectionState(obj);
		if (select == oldState.isSelected()) {
			// No change.
			return;
		}

		DescendantState newDescendantState;
		if (!hasCountingDescendants(obj)) {
			// A completely selected subtree must be marked as FULL, a subtree without any
			// selections with NONE. Therefore, a node without counting descendants cannot use the
			// states SELECTED_NO_DESCENDANTS and ALL_DESCENDANTS.
			newDescendantState = withoutCountingDescendants(select);
		} else {
			newDescendantState = oldState.descendants();
		}

		NodeSelectionState newState = NodeSelectionState.valueOf(select, newDescendantState);

		boolean shouldFire = installEventBuilder();
		try {
			putState(obj, oldState, newState);
			updateAncestors(obj, oldState, newState);
		} catch (Throwable ex) {
			shouldFire = cancelEvent();
			throw ex;
		} finally {
			if (shouldFire) {
				fireEvent();
			}
		}
	}

	/**
	 * Stores a new state for the given node without changing the (implicit) states of its
	 * descendants.
	 */
	private void putState(T node, NodeSelectionState oldState, NodeSelectionState newState) {
		boolean derivationChanges = oldState.allDescendants() != newState.allDescendants();
		if (derivationChanges) {
			// Make the current states of the children explicit before the state they are derived
			// from changes.
			Iterator<? extends T> it = getTreeModel().getChildIterator(node);
			while (it.hasNext()) {
				T child = it.next();
				if (!_state.containsKey(child)) {
					_state.put(child, implicitState(child));
				}
			}
		}

		_state.put(node, newState);
		_eventBuilder.recordUpdate(node);

		if (derivationChanges) {
			// Clean up redundant state.
			Iterator<? extends T> it = getTreeModel().getChildIterator(node);
			while (it.hasNext()) {
				normalize(it.next());
			}
		}
	}

	/**
	 * Removes the entry of the given node from {@link #_state}, if it can be derived from the
	 * entries of its ancestors.
	 *
	 * <p>
	 * Removing such an entry does not change the derived states of the node's descendants.
	 * </p>
	 */
	private void normalize(T node) {
		NodeSelectionState state = _state.get(node);
		if (state != null && state == implicitState(node)) {
			_state.remove(node);
		}
	}

	/**
	 * Updates the {@link TreeSelectionModel.DescendantState}s of the ancestors of a node whose state
	 * has changed.
	 */
	private void updateAncestors(T node, NodeSelectionState oldState, NodeSelectionState newState) {
		while (true) {
			T parent = parent(node);
			if (parent == null || stops(parent)) {
				// The node does not count for any ancestor.
				break;
			}

			DescendantState contributionBefore = contribution(node, oldState);
			DescendantState contribution = contribution(node, newState);
			if (contribution == contributionBefore) {
				// The ancestors are not affected.
				break;
			}

			NodeSelectionState oldParentState = getNodeSelectionState(parent);
			DescendantState oldParentDescendants = oldParentState.descendants();

			DescendantState newParentDescendants;
			if (contribution == DescendantState.SOME) {
				newParentDescendants = DescendantState.SOME;
			} else if (oldParentDescendants.isHomogeneous()) {
				newParentDescendants = contribution == oldParentDescendants || isOnlyCounting(parent, node)
					? contribution
					: DescendantState.SOME;
			} else {
				newParentDescendants = computeDescendantState(parent, oldParentState.isSelected());
			}

			NodeSelectionState newParentState =
				NodeSelectionState.valueOf(oldParentState.isSelected(), newParentDescendants);
			if (newParentState == oldParentState) {
				break;
			}

			putState(parent, oldParentState, newParentState);
			normalize(node);

			node = parent;
			oldState = oldParentState;
			newState = newParentState;
		}

		// Clean up redundant state.
		normalize(node);
	}

	/**
	 * The contribution of a node in the given state to the
	 * {@link TreeSelectionModel.DescendantState} of its parent.
	 *
	 * @return The selection state of all nodes of the node's subtree that count for its parent,
	 *         <code>null</code> if there are none.
	 */
	private DescendantState contribution(T node, NodeSelectionState state) {
		DescendantState own = counts(node) ? withoutCountingDescendants(state.isSelected()) : null;
		if (stops(node)) {
			return own;
		}
		if (own == null && !hasCountingDescendants(node)) {
			return null;
		}
		return combine(own, state.descendants());
	}

	/**
	 * Whether the given node's subtree contains a node that counts for its parent.
	 */
	private boolean isCounting(T node) {
		return counts(node) || hasCountingDescendants(node);
	}

	/**
	 * Whether the given child is the only child of the given parent that has a counting node in its
	 * subtree.
	 */
	private boolean isOnlyCounting(T parent, T child) {
		Iterator<? extends T> it = getTreeModel().getChildIterator(parent);
		while (it.hasNext()) {
			T other = it.next();
			if (!other.equals(child) && isCounting(other)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether the given node has descendants that count for its own
	 * {@link TreeSelectionModel.DescendantState}.
	 */
	private boolean hasCountingDescendants(T node) {
		if (stops(node)) {
			return false;
		}
		if (_subtreeFilter == null) {
			return getTreeModel().hasChildren(node);
		}
		Iterator<? extends T> it = getTreeModel().getChildIterator(node);
		while (it.hasNext()) {
			if (isCounting(it.next())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The states of the descendants of the given parent have change in some complicated way, the
	 * new description of the overall descendants state has to be computed from scratch.
	 */
	private DescendantState computeDescendantState(T parent, boolean parentSelected) {
		DescendantState result = null;
		Iterator<? extends T> it = getTreeModel().getChildIterator(parent);
		while (it.hasNext()) {
			T child = it.next();
			DescendantState childResult = contribution(child, getNodeSelectionState(child));
			if (childResult == null) {
				continue;
			}
			if (childResult == DescendantState.SOME) {
				// No further inspection required.
				return DescendantState.SOME;
			}
			if (result == null) {
				result = childResult;
			} else if (result != childResult) {
				return DescendantState.SOME;
			}
		}

		if (result == null) {
			// No counting descendants.
			return withoutCountingDescendants(parentSelected);
		}
		return result;
	}

	private static DescendantState combine(DescendantState s1, DescendantState s2) {
		if (s1 == null) {
			return s2;
		}
		if (s2 == null || s1 == s2) {
			return s1;
		}
		return DescendantState.SOME;
	}

	/**
	 * The {@link TreeSelectionModel.DescendantState} of a node without counting descendants.
	 *
	 * <p>
	 * Such a node is homogeneous: it is {@link NodeSelectionState#FULL} as soon as it is selected
	 * itself.
	 * </p>
	 */
	private static DescendantState withoutCountingDescendants(boolean selected) {
		return selected ? DescendantState.ALL : DescendantState.NONE;
	}

	/**
	 * Whether the given node counts as part of a subtree selection.
	 */
	private boolean counts(T node) {
		return _subtreeFilter == null || _subtreeFilter.accept(node);
	}

	/**
	 * Whether a subtree selection does not descend into the children of the given node.
	 */
	private boolean stops(T node) {
		return _subtreeStop != null && _subtreeStop.accept(node);
	}

	/**
	 * Whether a subtree selection may leave out nodes.
	 */
	private boolean isRestricted() {
		return _subtreeFilter != null || _subtreeStop != null;
	}

	private T parent(T node) {
		return getTreeModel().getParent(node);
	}

	@Override
	public Object startBulkUpdate() {
		if (_eventBuilder != null) {
			return NO_UPDATE;
		}
		installEventBuilder();
		return BULK_UPDATE;
	}

	@Override
	public void completeBulkUpdate(Object update) {
		if (update != BULK_UPDATE) {
			return;
		}
		fireEvent();
	}

	private boolean installEventBuilder() {
		boolean shouldFire = _eventBuilder == null;
		if (shouldFire) {
			_eventBuilder = hasListeners() ? SelectionEventBuilder.create(this) : SelectionEventBuilder.none();
		}
		return shouldFire;
	}

	private void fireEvent() {
		SelectionEvent<T> event = _eventBuilder.build();
		_eventBuilder = null;

		if (event != null) {
			notifyListeners(event);
		}
	}

	private boolean cancelEvent() {
		_eventBuilder = null;
		return false;
	}

	@Override
	@SuppressWarnings("unchecked")
	public TreeUIModel<T> getTreeModel() {
		return _treeModelOwner.getTree();
	}

	/**
	 * The change of the selection state of a single node.
	 */
	private record StateChange<N>(N node, NodeSelectionState before, NodeSelectionState after) {
		// Pure data.
	}

}
