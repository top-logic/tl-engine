/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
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
 * with the application's objects and know nothing about the tree showing them. A tree whose
 * business objects are not the ones the application works with relates them by
 * {@link ChannelObjects}: an object without representation on the channel is left out of what is
 * written, and a value not naming it does not take its node out of the selection. The channel is
 * the shared selection - several displays, a detail panel and a command's executability can all be
 * bound to the same one - so the tree is only one of its writers, and it writes it in exactly three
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
 * {@link DefaultTreeUINodeModel#isRootVisible() displays it}, and a node that cannot be selected is
 * passed over for the next one above it; without such a node, the channel is cleared.</li>
 * <li>The value names an object whose node the tree holds, but does not let
 * {@link TreeSelectionDisplay#selectable() select} - whoever wrote it, or because a selected node
 * became such a node by a change of the data or the inputs. The value is written again without
 * exactly these objects.</li>
 * </ul>
 *
 * <p>
 * A node that cannot be selected is neither displayed as selected nor revealed, and no node above it
 * takes its place: a single one leaves the channel <code>null</code>, one of several the others,
 * including the objects the tree has no node for. The channel is written once the notification
 * telling about the value has completed, so that all its listeners end up with the reduced value. A
 * channel that cannot be written, or refuses the write for unsaved changes, keeps its value; the tree
 * displays it as if it did not name these objects.
 * </p>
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

	private final TreeSelectionDisplay _display;

	private final Supplier<DefaultTreeUINodeModel> _treeModel;

	private final NodeLocator _locator;

	private final ViewChannel _channel;

	private final ChannelObjects _channelObjects;

	private final RefusedObjects _refused;

	private final Registration _channelRegistration;

	private final Registration _selectionRegistration;

	/** Whether a channel value is currently being applied, so the tree's echo is not written back. */
	private boolean _applyingFromChannel;

	/**
	 * A node the tree displayed as selected.
	 *
	 * @param node
	 *        The node, which a tree built anew no longer holds.
	 * @param object
	 *        Its business object.
	 * @param ancestors
	 *        The business objects of the nodes above it when it was displayed, from its parent up to
	 *        the root. They are remembered because a vanished node is already taken out of the tree
	 *        when {@link TreeSelectionBinding#structureChanged()} learns about it, so the node it hung
	 *        in can no longer be asked for.
	 */
	private record Displayed(DefaultTreeUINode node, Object object, List<Object> ancestors) {
		// Pure data.
	}

	/** The nodes the tree last displayed as selected, in display order. */
	private List<Displayed> _displayed = List.of();

	/**
	 * Those of the {@link #_displayed} nodes the display showed when the tree was about to be built
	 * anew, see {@link #beforeRebuild()}.
	 *
	 * <p>
	 * Empty where the tree changed without being built anew: that change kept the nodes and with
	 * them whether they are open.
	 * </p>
	 */
	private Set<DefaultTreeUINode> _revealedBeforeRebuild = Set.of();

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
		_refused = new RefusedObjects(channel, channelObjects, this::refusedObjects);

		_selectionRegistration = display.addSelectionListener(this::handleSelectionChanged);
		display.setContextMenuTargets(this::contextMenuTarget);
		_channelRegistration = channel.addListener((sender, oldValue, newValue) -> applyChannelValue());

		applyChannelValue();
		// A selection the channel value left as it is was not announced to the listener.
		recordDisplayed(display.getSelectedNodes());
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
	 *
	 * <p>
	 * A node still there that cannot be {@link TreeSelectionDisplay#selectable() selected} any more is
	 * no survivor, but no vanished node either: no node above it takes its place.
	 * </p>
	 */
	public void structureChanged() {
		// A value that only announced the deletion of displayed objects is answered here, not
		// applied: applying it would clear the selection this change chooses in their place.
		boolean deletionAnnounced = announcesDeletion(_channel.get());

		Set<DefaultTreeUINode> survivors = new LinkedHashSet<>();
		Set<DefaultTreeUINode> displacedOrHidden = new LinkedHashSet<>();
		List<List<Object>> vanishedAncestors = new ArrayList<>();
		List<Displayed> displaced = new ArrayList<>();
		for (Displayed displayed : _displayed) {
			DefaultTreeUINode node = nodeAtSamePlace(displayed);
			if (node == null) {
				displaced.add(displayed);
			} else if (isSelectable(node)) {
				survivors.add(node);
				if (_revealedBeforeRebuild.contains(displayed.node()) && !_display.isRevealed(node)) {
					displacedOrHidden.add(node);
				}
			}
		}
		for (Displayed displayed : displaced) {
			DefaultTreeUINode node = nodeElsewhere(displayed.object(), survivors);
			if (node == null) {
				vanishedAncestors.add(displayed.ancestors());
			} else if (isSelectable(node) && survivors.add(node)) {
				displacedOrHidden.add(node);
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
			writeSelection(displayedObjects());
		}
	}

	/**
	 * Re-establishes the binding after the answer of {@link TreeSelectionDisplay#selectable()} may
	 * have changed for some nodes, the tree being the same.
	 *
	 * <p>
	 * To be called by the owner of the tree after a change of the data or the inputs the condition
	 * reads. A selected node that cannot be selected any more leaves the selection, and its object the
	 * channel, which keeps all others. An object on the channel whose node can be selected again is
	 * selected.
	 * </p>
	 *
	 * <p>
	 * While a selected node is missing in the tree, nothing happens: the {@link #structureChanged()}
	 * announcing that change checks the other nodes as well.
	 * </p>
	 */
	public void selectabilityChanged() {
		if (_display.selectable() == null) {
			return;
		}
		Set<DefaultTreeUINode> kept = new LinkedHashSet<>();
		boolean dropped = false;
		for (Displayed displayed : _displayed) {
			DefaultTreeUINode node = nodeOf(displayed);
			if (node == null) {
				return;
			}
			if (isSelectable(node)) {
				kept.add(node);
			} else {
				dropped = true;
			}
		}
		if (dropped) {
			showSelection(kept, Set.of());
			recordDisplayed(kept);
		}
		applyChannelValue();
	}

	private boolean isSelectable(DefaultTreeUINode node) {
		Predicate<DefaultTreeUINode> selectable = _display.selectable();
		return selectable == null || selectable.test(node);
	}

	/**
	 * Those of the given objects whose node the tree holds, but does not let select.
	 */
	private Set<Object> refusedObjects(Set<Object> objects) {
		Predicate<DefaultTreeUINode> selectable = _display.selectable();
		if (selectable == null) {
			return Set.of();
		}
		Set<Object> result = new LinkedHashSet<>();
		for (Object object : objects) {
			DefaultTreeUINode node = locate(object);
			if (node != null && !selectable.test(node)) {
				result.add(object);
			}
		}
		return result;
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
		Set<DefaultTreeUINode> revealed = new HashSet<>();
		for (Displayed displayed : _displayed) {
			DefaultTreeUINode node = nodeOf(displayed);
			if (node != null && _display.isRevealed(node)) {
				revealed.add(displayed.node());
			}
		}
		_revealedBeforeRebuild = revealed;
	}

	/**
	 * The node the tree still holds, displays and lets select that is nearest above a vanished node.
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
			for (int n = 0; n < ancestors.size(); n++) {
				Object ancestor = ancestors.get(n);
				DefaultTreeUINode node = nodeAt(ancestor, ancestors.subList(n + 1, ancestors.size()));
				if (node == null) {
					node = locate(ancestor);
				}
				if (node != null && (node != treeModel.getRoot() || treeModel.isRootVisible())
					&& isSelectable(node)) {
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
		_refused.dispose();
		_display.setContextMenuTargets(null);
	}

	/**
	 * What a context menu opened on a node of the given business object acts on, see
	 * {@link ChannelObjects#contextMenuTarget(Object, Set, Object)}.
	 *
	 * @param selected
	 *        Whether that node is selected.
	 */
	private ContextMenuTarget contextMenuTarget(Object object, boolean selected) {
		return _channelObjects.contextMenuTarget(object, selected ? Set.of(object) : Set.of(), _channel.get());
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

		List<Displayed> displayed = new ArrayList<>(nodes.size());
		for (DefaultTreeUINode node : nodes) {
			displayed.add(new Displayed(node, TLTreeModelUtil.getInnerBusinessObject(node), ancestors(node)));
		}
		_displayed = displayed;
	}

	/**
	 * The business objects of the {@link #_displayed} nodes.
	 */
	private Set<Object> displayedObjects() {
		Set<Object> result = new LinkedHashSet<>();
		for (Displayed displayed : _displayed) {
			result.add(displayed.object());
		}
		return result;
	}

	/**
	 * The node the tree has now for the given one: the {@link #nodeAtSamePlace(Displayed) node at the
	 * same place}, otherwise the one {@link #locate(Object) standing} for its object.
	 */
	private DefaultTreeUINode nodeOf(Displayed displayed) {
		DefaultTreeUINode node = nodeAtSamePlace(displayed);
		return node != null ? node : locate(displayed.object());
	}

	/**
	 * The node standing for an object whose node is gone from its place: one the display selects
	 * for it, having followed the object to its new place, otherwise the one {@link #locate(Object)
	 * found} for it.
	 *
	 * @param others
	 *        The nodes that stand for other displayed ones.
	 */
	private DefaultTreeUINode nodeElsewhere(Object object, Set<DefaultTreeUINode> others) {
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		if (treeModel != null && !isDeleted(object)) {
			for (DefaultTreeUINode node : _display.getSelectedNodes()) {
				if (isNodeOf(node, object) && !others.contains(node) && TreeNodes.isBelow(node, treeModel.getRoot())) {
					return node;
				}
			}
		}
		return locate(object);
	}

	/**
	 * The given node, or the one that took its place in a tree built anew; {@code null} where the
	 * tree has no node for the object at that place.
	 */
	private DefaultTreeUINode nodeAtSamePlace(Displayed displayed) {
		if (isDeleted(displayed.object())) {
			return null;
		}
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		if (treeModel != null && TreeNodes.isBelow(displayed.node(), treeModel.getRoot())) {
			return displayed.node();
		}
		return nodeAt(displayed.object(), displayed.ancestors());
	}

	/**
	 * The node of the given object below nodes of the given objects, {@code null} where the tree has
	 * none there.
	 *
	 * <p>
	 * A root the tree does not display is no part of that place: a tree built anew from another
	 * root object holding the same nodes below it displays them at the same place.
	 * </p>
	 *
	 * @param ancestors
	 *        See {@link Displayed#ancestors()}.
	 */
	private DefaultTreeUINode nodeAt(Object object, List<Object> ancestors) {
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		if (treeModel == null || isDeleted(object)) {
			return null;
		}
		DefaultTreeUINode node = treeModel.getRoot();
		if (ancestors.isEmpty()) {
			return isNodeOf(node, object) ? node : null;
		}
		if (treeModel.isRootVisible() && !isNodeOf(node, ancestors.get(ancestors.size() - 1))) {
			return null;
		}
		for (int n = ancestors.size() - 2; n >= 0 && node != null; n--) {
			node = isDeleted(ancestors.get(n)) ? null : child(node, ancestors.get(n));
		}
		return node == null ? null : child(node, object);
	}

	private static DefaultTreeUINode child(DefaultTreeUINode node, Object object) {
		for (DefaultTreeUINode child : node.getChildren()) {
			if (isNodeOf(child, object)) {
				return child;
			}
		}
		return null;
	}

	private static boolean isNodeOf(DefaultTreeUINode node, Object object) {
		return Objects.equals(TLTreeModelUtil.getInnerBusinessObject(node), object);
	}

	private static boolean isDeleted(Object object) {
		return object instanceof TLObject model && !model.tValid();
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
	 * Writes the given business objects to the channel, see
	 * {@link ChannelObjects#toValue(Collection)}.
	 */
	private void writeSelection(Collection<Object> objects) {
		_channel.set(_channelObjects.toValue(objects));
	}

	/**
	 * Whether the given channel value announces the deletion of displayed objects, rather than
	 * asking for a selection: the channel dropped them itself, see {@link ViewChannel#isRequested()}.
	 */
	private boolean announcesDeletion(Object value) {
		return !_channel.isRequested() && _channelObjects.dropsDeletedOnly(displayedObjects(), value);
	}

	/**
	 * Displays the channel's current value as the tree's selection, leaving the selection where it
	 * is where the tree has no node for the value, and takes the objects whose nodes cannot be
	 * selected out of it.
	 */
	private void applyChannelValue() {
		Object value = _channel.get();
		if (announcesDeletion(value)) {
			// The channel announces the deletion of displayed objects. The tree answers with its
			// next selection when its structure change removes their nodes; until then, it keeps
			// the selection and the memory of what it displayed, which that answer is computed from.
			return;
		}
		if (_channelObjects.isDisplayed(_display.getSelectedObjects(), value)) {
			// The tree already shows this selection: it is the tree's own, echoed back through the
			// channel.
			return;
		}
		Object accepted = _refused.accepted(value);
		if (accepted == value) {
			display(value);
		} else {
			if (!_channelObjects.isDisplayed(_display.getSelectedObjects(), accepted)) {
				display(accepted);
			}
			_refused.withdraw();
		}
	}

	/**
	 * Displays the given value as the tree's selection.
	 *
	 * <p>
	 * An object whose node is selected already keeps that node, which need not be the one the
	 * {@link NodeLocator} finds for it. Of several nodes, only those that join the selection are
	 * revealed. One that is selected already stays as the user left it, also below a node the user
	 * closed.
	 * </p>
	 *
	 * @param value
	 *        The value of the channel, without the objects whose nodes cannot be selected.
	 */
	private void display(Object value) {
		if (value == null) {
			showSelection(Set.of(), Set.of());
			return;
		}
		if (value instanceof Collection<?>) {
			if (!_display.canDisplaySeveral()) {
				// A tree selecting one node at a time has no way of showing a selection of several.
				showSelection(Set.of(), Set.of());
				return;
			}
			Collection<DefaultTreeUINode> selectedBefore = _display.getSelectedNodes();
			Set<DefaultTreeUINode> nodes = locateAll(_channelObjects.toKeys(value), selectedBefore);
			if (!nodes.isEmpty()) {
				Set<DefaultTreeUINode> joining = new LinkedHashSet<>(nodes);
				joining.removeAll(new HashSet<>(selectedBefore));
				showSelection(nodes, joining);
			}
			return;
		}
		Set<DefaultTreeUINode> nodes = locateAll(_channelObjects.toKeys(value), _display.getSelectedNodes());
		if (!nodes.isEmpty()) {
			showSelection(nodes, nodes);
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
	 * The nodes standing for the given objects, leaving out the objects the tree has no node for.
	 *
	 * @param preferred
	 *        The nodes that are taken for their objects, wherever they are.
	 */
	private Set<DefaultTreeUINode> locateAll(Collection<?> objects, Collection<DefaultTreeUINode> preferred) {
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		if (treeModel == null) {
			return Set.of();
		}
		Map<Object, List<DefaultTreeUINode>> known = new HashMap<>();
		for (DefaultTreeUINode node : preferred) {
			Object object = TLTreeModelUtil.getInnerBusinessObject(node);
			if (!isDeleted(object) && TreeNodes.isBelow(node, treeModel.getRoot())) {
				known.computeIfAbsent(object, x -> new ArrayList<>()).add(node);
			}
		}

		Set<DefaultTreeUINode> nodes = new LinkedHashSet<>();
		for (Object businessObject : objects) {
			List<DefaultTreeUINode> knownNodes = known.get(businessObject);
			if (knownNodes != null) {
				nodes.addAll(knownNodes);
				continue;
			}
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
		if (businessObject == null || isDeleted(businessObject)) {
			return null;
		}
		DefaultTreeUINodeModel treeModel = _treeModel.get();
		return treeModel == null ? null : _locator.locate(treeModel.getRoot(), businessObject);
	}

}
