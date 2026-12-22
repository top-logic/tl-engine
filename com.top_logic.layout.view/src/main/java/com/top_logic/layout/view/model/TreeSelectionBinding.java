/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TLTreeModelUtil;
import com.top_logic.layout.tree.model.TLTreeNode;
import com.top_logic.layout.tree.model.TreeNodeComparator;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;

/**
 * Two-way binding between the selection of a tree and a {@link ViewChannel}.
 *
 * <p>
 * The tree is shown by a {@link TreeSelectionDisplay} - a tree control, or a table displaying the
 * tree as its rows -, which the binding tells the selection to show and which reports the selection
 * the user makes.
 * </p>
 *
 * <p>
 * What lands on the channel are the {@link TLTreeNode#getBusinessObject() business objects} of the
 * selected nodes, not the nodes themselves: the channel is read by displays and commands that work
 * with the application's objects and know nothing about the tree showing them - or the objects
 * standing for them while they are edited, see {@link ChannelObjects}. The channel is the
 * shared selection - several displays, a detail panel and a command's executability can all be
 * bound to the same one - so the tree is only one of its writers, and it writes it in exactly two
 * situations:
 * </p>
 *
 * <ul>
 * <li>The selection changed in the tree itself (the user clicked a node): one selected node is
 * written as its object, several as the {@link Set} of their objects, none as <code>null</code> -
 * so a display bound to the channel works with a tree selecting a single node as well as with one
 * selecting any number, and only one that is to show several objects at once has to expect a
 * set.</li>
 * <li>A node this tree displayed as selected is gone after a change of the tree - its object was
 * deleted, or taken out of the child list it hung in. The value names something nobody can see any
 * more, so the surviving selection is written in its place. Where nothing of the selection is left,
 * the node the vanished node hung in becomes the selection and its object is written - the nearest
 * node above it the tree still holds, where its parent is gone too, and of several vanished nodes
 * the first in display order that still has one. The root counts only where the tree
 * {@link DefaultTreeUINodeModel#isRootVisible() displays it}; without such a node, the channel is
 * cleared.</li>
 * </ul>
 *
 * <p>
 * A tree {@link #beforeRebuild() built anew} for other values of its inputs - a search narrowing it
 * to the matching nodes, say - is another view of the objects, not a change of them: a selected
 * node it holds no more has left the view, not the objects, and the selection stands. The channel
 * keeps its value, which the tree shows as selected again as soon as it holds the node again.
 * </p>
 *
 * <p>
 * A value another writer puts on the channel is displayed as the tree's selection: the node of the
 * object is looked for by the {@link NodeLocator}, the subtrees above it are opened so that it is
 * visible, and it becomes the selection. That is what a command creating an object and writing it
 * to the channel needs - and since the tree may hold no node for it yet, the value is applied again
 * after every change of the tree, so the object is selected as soon as its node exists.
 * </p>
 *
 * <p>
 * A selected node that survives a change of the tree is revealed where the user would otherwise
 * lose sight of it: where it hangs below other nodes than before - the tree was built anew with
 * another structure, or its object was moved -, and where the tree was built anew with a node
 * above it closed that was open before. A node that stayed where the user saw it is left as it is,
 * so a node above it the user closed stays closed, see {@link #structureChanged()}.
 * </p>
 *
 * <p>
 * A value the tree has no node for means no more than "no node selected here": the tree leaves the
 * channel alone, and leaves its own selection where it is. Clearing the channel would destroy what
 * another writer put there - the object a second display over other objects selected, or the object
 * a create command wrote before this tree caught up with it.
 * </p>
 *
 * <p>
 * A channel drops an object it holds once that object is deleted (see
 * {@link com.top_logic.layout.view.channel.DefaultViewChannel}): the value then is the displayed
 * selection without the deleted objects - <code>null</code> where nothing else was selected. That
 * value announces the deletion, it asks for no selection: the tree leaves its selection and its
 * memory of it alone (see {@link DeletedObjects#dropsDeletedOnly(Collection, Object)}), and answers
 * with its next selection once its own structure change removes the nodes - the survivors, or the
 * node the deleted one hung in. A deleted object the channel still holds - one nobody attached -
 * has no node, like any foreign value, and is replaced the same way. The same value written by
 * another writer - a command deleting the selected object and clearing the channel - asks for it
 * (see {@link ViewChannel#isRequested()}): the tree selects nothing, and the change removing the
 * nodes selects nothing in their place.
 * </p>
 *
 * <p>
 * A value that is a {@link Collection} is the selection of several nodes. A tree selecting any
 * number of nodes displays the nodes it has for those objects and ignores the rest. A tree
 * selecting a single node cannot display such a value at all: it shows no selection, and leaves the
 * channel alone for the same reason.
 * </p>
 *
 * <p>
 * The tree's own echo of an applied channel value (its selection listener fires from every
 * selection change, including a programmatic one) never writes the channel back, and a value the
 * tree already displays as its selection is not applied again - re-applying it would open subtrees
 * the user closed since.
 * </p>
 */
public class TreeSelectionBinding {

	/**
	 * How the objects of the nodes are represented on the channel of a {@link TreeSelectionBinding}.
	 *
	 * <p>
	 * By default the channel holds the {@link TLTreeNode#getBusinessObject() business objects} of
	 * the nodes themselves. A tree whose nodes are edited through other objects - the buffers of a
	 * form editing them - publishes those instead, so that a display bound to the channel works
	 * with what is edited.
	 * </p>
	 */
	public interface ChannelObjects {

		/**
		 * Business objects stand for themselves on the channel.
		 */
		ChannelObjects IDENTITY = new ChannelObjects() {
			@Override
			public Object toChannel(Object businessObject) {
				return businessObject;
			}

			@Override
			public Object fromChannel(Object channelObject) {
				return channelObject;
			}
		};

		/**
		 * The object written to the channel for the node of the given business object.
		 */
		Object toChannel(Object businessObject);

		/**
		 * The business object the given object read from the channel stands for: an object
		 * {@link #toChannel(Object) written} for a node, or a business object another writer put
		 * there.
		 */
		Object fromChannel(Object channelObject);
	}

	private final TreeSelectionDisplay _display;

	private final Supplier<DefaultTreeUINodeModel> _treeModel;

	private final NodeLocator _locator;

	private final ViewChannel _channel;

	private final ChannelObjects _channelObjects;

	private final Registration _channelRegistration;

	private final Registration _selectionRegistration;

	/** Whether a channel value is currently being applied, so the tree's echo is not written back. */
	private boolean _applyingFromChannel;

	/**
	 * The business objects of the nodes the tree last displayed as selected, in display order, each
	 * with the business objects of the nodes above its node at that time, from its parent up to the
	 * root.
	 *
	 * <p>
	 * The nodes above are remembered because a vanished node is already taken out of the tree when
	 * {@link #structureChanged()} learns about it, so the node it hung in can no longer be asked
	 * for.
	 * </p>
	 */
	private Map<Object, List<Object>> _displayed = Map.of();

	/**
	 * The business objects among the {@link #_displayed} ones whose nodes the display showed when
	 * the tree was about to be built anew, see {@link #beforeRebuild()}.
	 *
	 * <p>
	 * Empty where the tree changed without being built anew: that change kept the nodes and with
	 * them whether they are open.
	 * </p>
	 */
	private Set<Object> _revealedBeforeRebuild = Set.of();

	/**
	 * Whether the tree is being built anew, from {@link #beforeRebuild()} to the
	 * {@link #structureChanged()} announcing the tree built anew.
	 */
	private boolean _rebuilding;

	/**
	 * Creates a {@link TreeSelectionBinding} and applies the channel's current value to the tree.
	 *
	 * @param display
	 *        The display of the tree, showing its selection.
	 * @param treeModel
	 *        The tree displayed now, which is another one after the tree was built anew.
	 * @param locator
	 *        Finds the node standing for an object of the channel.
	 * @param channel
	 *        The channel holding the selection.
	 */
	public TreeSelectionBinding(TreeSelectionDisplay display, Supplier<DefaultTreeUINodeModel> treeModel,
			NodeLocator locator, ViewChannel channel) {
		this(display, treeModel, locator, channel, ChannelObjects.IDENTITY);
	}

	/**
	 * Creates a {@link TreeSelectionBinding} representing the business objects on the channel by
	 * other objects, and applies the channel's current value to the tree.
	 *
	 * @param display
	 *        The display of the tree, showing its selection.
	 * @param treeModel
	 *        The tree displayed now, which is another one after the tree was built anew.
	 * @param locator
	 *        Finds the node standing for an object of the channel.
	 * @param channel
	 *        The channel holding the selection.
	 * @param channelObjects
	 *        How the business objects of the nodes are represented on the channel.
	 */
	public TreeSelectionBinding(TreeSelectionDisplay display, Supplier<DefaultTreeUINodeModel> treeModel,
			NodeLocator locator, ViewChannel channel, ChannelObjects channelObjects) {
		_display = display;
		_treeModel = treeModel;
		_locator = locator;
		_channel = channel;
		_channelObjects = channelObjects;

		_selectionRegistration = display.addSelectionListener(this::handleSelectionChanged);
		_channelRegistration = channel.addListener((sender, oldValue, newValue) -> applyChannelValue());

		applyChannelValue();
	}

	/**
	 * Re-establishes the binding after the tree changed.
	 *
	 * <p>
	 * To be called by the owner of the tree whenever its structure changed, which is what
	 * {@link ObservableTreeModel#addStructureListener(Runnable)} announces: the selection is
	 * expressed on the nodes the tree has now, the channel value is applied again - so an object
	 * that gets a node only now is selected and revealed - and when a node this tree displayed as
	 * selected is gone, the surviving selection is written to the channel. Where nothing of the
	 * selection survives, the node the first vanished node hung in is selected, revealed and written
	 * instead - or the nearest node above it the tree still holds and displays -, and
	 * <code>null</code> where there is no such node.
	 * </p>
	 *
	 * <p>
	 * A surviving selected node is revealed where it hangs somewhere else than before - below other
	 * nodes than it was displayed below, after a rebuild for another input as after its object was
	 * moved. One that stayed where it was is not: a subtree above it the user closed stays closed.
	 * Only where the tree was built anew and the display showed the node {@link #beforeRebuild()
	 * before}, but the tree built anew left a node above it closed, it is revealed again: the user
	 * did not close that node.
	 * </p>
	 */
	public void structureChanged() {
		// A value that only announced the deletion of displayed objects is answered here, not
		// applied: applying it would clear the selection this change chooses in their place.
		boolean deletionAnnounced = announcesDeletion(channelValue());

		Set<DefaultTreeUINode> survivors = new LinkedHashSet<>();
		Set<DefaultTreeUINode> displacedOrHidden = new LinkedHashSet<>();
		List<List<Object>> vanishedAncestors = new ArrayList<>();
		for (Map.Entry<Object, List<Object>> entry : _displayed.entrySet()) {
			DefaultTreeUINode node = locate(entry.getKey());
			if (node != null) {
				survivors.add(node);
				if (!samePlace(ancestors(node), entry.getValue())
					|| (_revealedBeforeRebuild.contains(entry.getKey()) && !_display.isRevealed(node))) {
					displacedOrHidden.add(node);
				}
			} else {
				vanishedAncestors.add(entry.getValue());
			}
		}
		_revealedBeforeRebuild = Set.of();
		boolean rebuilt = _rebuilding;
		_rebuilding = false;
		// A node a tree built anew does not hold has left the view of the objects, not the objects:
		// the selection stands, see the class comment.
		boolean displayedNodeGone = !vanishedAncestors.isEmpty() && !rebuilt;

		Set<DefaultTreeUINode> selection;
		Set<DefaultTreeUINode> revealed;
		if (survivors.isEmpty() && displayedNodeGone) {
			// The user's place in the tree is the node the selection hung in, not its root.
			selection = nearestDisplayedAncestor(vanishedAncestors);
			revealed = selection;
		} else {
			selection = survivors;
			// A node that stayed where it was is left as the user left it: the nodes above it the
			// user closed stay closed, and the display is not scrolled back to it. One that moved
			// went where the user has not looked, possibly below a closed node or one that had no
			// children before, so it is made visible there - as one the user saw before the tree was
			// built anew with nodes above it closed, which the user did not close.
			revealed = displacedOrHidden;
		}

		// A tree built anew has other nodes, so what survived is selected on the nodes of the tree
		// displayed now - the selection holding nodes of a tree nobody displays any more would be
		// shown nowhere.
		showSelection(selection, revealed);
		recordDisplayed(selection);

		if (!deletionAnnounced) {
			applyChannelValue();
		}

		if (displayedNodeGone) {
			// The value names nodes nobody can see any more, so it is replaced by what the tree
			// selects now - which is no selection at all when no node is left to select.
			writeSelection(_displayed.keySet());
		}
	}

	/**
	 * Remembers which nodes of the selection the display shows, before the tree is built anew.
	 *
	 * <p>
	 * To be called by the owner of the tree before it builds the tree anew, which is what
	 * {@link ObservableTreeModel#addRebuildListener(Runnable)} announces. A tree built anew opens
	 * the nodes the tree before opened only where it is built from the same root object, so a
	 * selected node the user saw may end up below a closed node without anybody closing it;
	 * {@link #structureChanged()} reveals it again.
	 * </p>
	 */
	public void beforeRebuild() {
		_rebuilding = true;
		Set<Object> revealed = new HashSet<>();
		for (Object object : _displayed.keySet()) {
			DefaultTreeUINode node = locate(object);
			if (node != null && _display.isRevealed(node)) {
				revealed.add(object);
			}
		}
		_revealedBeforeRebuild = revealed;
	}

	/**
	 * The node the tree still holds and displays that is nearest above a vanished node.
	 *
	 * @param vanishedAncestors
	 *        For each vanished node in display order, the business objects of the nodes above it,
	 *        from its parent up to the root.
	 * @return The node above the first vanished node that has one, empty where none has.
	 */
	private Set<DefaultTreeUINode> nearestDisplayedAncestor(List<List<Object>> vanishedAncestors) {
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		if (treeModel == null) {
			return Set.of();
		}
		for (List<Object> ancestors : vanishedAncestors) {
			for (Object ancestor : ancestors) {
				DefaultTreeUINode node = locate(ancestor);
				if (node != null && (node != treeModel.getRoot() || treeModel.isRootVisible())) {
					return Set.of(node);
				}
			}
		}
		return Set.of();
	}

	/**
	 * Detaches from the tree's selection and from the channel.
	 *
	 * <p>
	 * To be called by the owner when the tree goes away. The selection and the channel outlive the
	 * control displaying them, so a binding that kept listening would express a selection on a tree
	 * nobody shows.
	 * </p>
	 */
	public void dispose() {
		_channelRegistration.dispose();
		_selectionRegistration.dispose();
	}

	/**
	 * Writes a selection made in the tree to the channel.
	 */
	private void handleSelectionChanged(Collection<DefaultTreeUINode> newSelection) {
		if (!_applyingFromChannel) {
			writeSelection(TreeSelectionDisplay.businessObjects(newSelection));
		}
		recordDisplayed(newSelection);
	}

	/**
	 * Remembers the given selected nodes as {@link #_displayed}.
	 */
	private void recordDisplayed(Collection<DefaultTreeUINode> selectedNodes) {
		List<DefaultTreeUINode> nodes = new ArrayList<>(selectedNodes);
		if (nodes.size() > 1) {
			nodes.sort(displayOrder(nodes.get(0)));
		}

		Map<Object, List<Object>> displayed = new LinkedHashMap<>();
		for (DefaultTreeUINode node : nodes) {
			displayed.put(TLTreeModelUtil.getInnerBusinessObject(node), ancestors(node));
		}
		_displayed = displayed;
	}

	/**
	 * Whether two lists of {@link #ancestors(DefaultTreeUINode) ancestors} put a node at the same
	 * place of the displayed tree.
	 *
	 * <p>
	 * A root the tree does not display is no part of that place: a tree built anew from another
	 * root object holding the same nodes below it displays them at the same place.
	 * </p>
	 */
	private boolean samePlace(List<Object> ancestors, List<Object> otherAncestors) {
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		if (treeModel == null || treeModel.isRootVisible() || ancestors.isEmpty() || otherAncestors.isEmpty()) {
			return ancestors.equals(otherAncestors);
		}
		return ancestors.subList(0, ancestors.size() - 1)
			.equals(otherAncestors.subList(0, otherAncestors.size() - 1));
	}

	/**
	 * The business objects of the nodes above the given one, from its parent up to the root: where
	 * in the tree the node is.
	 */
	private static List<Object> ancestors(DefaultTreeUINode node) {
		List<Object> path = TLTreeModelUtil.createPathToRootUserObject(node);
		return new ArrayList<>(path.subList(1, path.size()));
	}

	/**
	 * The order in which the tree of the given node displays its nodes.
	 */
	@SuppressWarnings("unchecked")
	private static Comparator<DefaultTreeUINode> displayOrder(DefaultTreeUINode node) {
		Comparator<DefaultTreeUINode> siblingOrder = Comparator.comparingInt(n -> n.getParent().getIndex(n));
		return new TreeNodeComparator(node.getModel(), siblingOrder);
	}

	/**
	 * Writes the given business objects to the channel: one as that object, several as their
	 * {@link Set}, none as <code>null</code>.
	 */
	private void writeSelection(Collection<Object> objects) {
		if (objects.size() == 1) {
			_channel.set(_channelObjects.toChannel(objects.iterator().next()));
		} else if (objects.isEmpty()) {
			_channel.set(null);
		} else {
			Set<Object> value = new LinkedHashSet<>();
			for (Object object : objects) {
				value.add(_channelObjects.toChannel(object));
			}
			_channel.set(value);
		}
	}

	/**
	 * The current value of the channel, expressed in the business objects of the nodes, see
	 * {@link ChannelObjects#fromChannel(Object)}.
	 */
	/**
	 * Whether the given channel value announces the deletion of displayed objects, rather than
	 * asking for a selection: the channel dropped them itself, see {@link ViewChannel#isRequested()}.
	 */
	private boolean announcesDeletion(Object value) {
		return !_channel.isRequested() && DeletedObjects.dropsDeletedOnly(_displayed.keySet(), value);
	}

	private Object channelValue() {
		Object value = _channel.get();
		if (_channelObjects == ChannelObjects.IDENTITY || value == null) {
			return value;
		}
		if (value instanceof Collection<?> objects) {
			Set<Object> result = new LinkedHashSet<>();
			for (Object object : objects) {
				result.add(_channelObjects.fromChannel(object));
			}
			return result;
		}
		return _channelObjects.fromChannel(value);
	}

	/**
	 * Displays the channel's current value as the tree's selection, leaving the selection where it
	 * is where the tree has no node for the value.
	 */
	private void applyChannelValue() {
		Object value = channelValue();
		if (announcesDeletion(value)) {
			// The channel announces the deletion of displayed objects. The tree answers with its
			// next selection when its structure change removes their nodes; until then, it keeps
			// the selection and the memory of what it displayed, which that answer is computed from.
			return;
		}
		if (isDisplayed(value)) {
			// The tree already shows this selection: it is the tree's own, echoed back through the
			// channel.
			return;
		}
		if (value == null) {
			showSelection(Set.of(), Set.of());
			return;
		}
		if (value instanceof Collection<?> objects) {
			if (!_display.canDisplaySeveral()) {
				// A tree selecting one node at a time has no way of showing a selection of several.
				showSelection(Set.of(), Set.of());
				return;
			}
			Set<DefaultTreeUINode> nodes = locateAll(objects);
			if (!nodes.isEmpty()) {
				showSelection(nodes, nodes);
			}
			return;
		}
		DefaultTreeUINode node = locate(value);
		if (node != null) {
			showSelection(Set.of(node), Set.of(node));
		}
	}

	/**
	 * Makes the given nodes the tree's selection, see
	 * {@link TreeSelectionDisplay#showSelection(Set, Set)}.
	 *
	 * @param nodes
	 *        The nodes to select, empty to select nothing.
	 * @param revealed
	 *        The nodes among the given ones to make visible.
	 */
	private void showSelection(Set<DefaultTreeUINode> nodes, Set<DefaultTreeUINode> revealed) {
		_applyingFromChannel = true;
		try {
			_display.showSelection(nodes, revealed);
		} finally {
			_applyingFromChannel = false;
		}
	}

	/**
	 * Whether the tree's current selection is exactly the given channel value.
	 */
	private boolean isDisplayed(Object value) {
		Set<Object> selected = _display.getSelectedObjects();
		if (value == null) {
			return selected.isEmpty();
		}
		if (value instanceof Collection<?> objects) {
			return selected.equals(new LinkedHashSet<>(objects));
		}
		return selected.size() == 1 && selected.contains(value);
	}

	/**
	 * The nodes standing for the given objects, leaving out the objects the tree has no node for.
	 */
	private Set<DefaultTreeUINode> locateAll(Collection<?> objects) {
		Set<DefaultTreeUINode> nodes = new LinkedHashSet<>();
		for (Object businessObject : objects) {
			DefaultTreeUINode node = locate(businessObject);
			if (node != null) {
				nodes.add(node);
			}
		}
		return nodes;
	}

	/**
	 * The node standing for the given object, {@code null} where the tree holds none.
	 *
	 * <p>
	 * A deleted object is nowhere in the tree, and it is not handed to the {@link NodeLocator}:
	 * nothing can be computed over an object that is gone, so a locator walking up from it - asking
	 * what holds it - fails on the spot. It is therefore no survivor of a change, and the selection
	 * that is left, or the node above it, takes its place on the channel.
	 * </p>
	 */
	private DefaultTreeUINode locate(Object businessObject) {
		if (businessObject == null) {
			return null;
		}
		if (businessObject instanceof TLObject model && !model.tValid()) {
			return null;
		}
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		return treeModel == null ? null : _locator.locate(treeModel.getRoot(), businessObject);
	}

}
