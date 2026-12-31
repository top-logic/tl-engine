/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.top_logic.basic.listener.Registration;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.layout.IndexPosition;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.layout.tree.model.TreeModelEvent;
import com.top_logic.layout.tree.model.TreeModelListener;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.listen.SeenRevision;

/**
 * Keeps the {@link DefaultTreeUINodeModel} a {@link Display} - a {@link ReactTreeControl}, a table
 * whose rows form a tree - displays in sync with the model behind it: changes of the displayed objects arrive through a {@link ModelScope}, changes of
 * the input the tree is built from through the {@link ViewChannel}s it reads.
 *
 * <p>
 * An object change reconciles the tree in place. The child list of every node whose children were
 * computed already is computed again: a node whose object is still in that list is kept, with the
 * subtrees the user opened below it and everything the display holds on it, and moved where the
 * list now has it; an object that appeared gets a node at its place; a node whose object is gone is
 * removed. A node nobody opened is left alone - its children are computed when somebody opens it,
 * and computing them to answer a change nobody sees is wasted work.
 * </p>
 *
 * <p>
 * Which nodes are reconciled follows the change. A deleted object loses its node, and the node it
 * hung in is reconciled. An updated object reconciles the children of its own node and the child
 * list of the node it hangs in: an object taken out of a composition is not deleted, it is only no
 * longer a child, and nothing but the child list of the node it hung in says so - and that node is
 * reported as changed by nobody, since the change was made on the object. Where the tree says what
 * holds an object, the node of what holds it now is reconciled as well, so an object that moved
 * appears where it went.
 * </p>
 *
 * <p>
 * An object the tree has no node for is followed only where its type is observed. Such an object
 * that is created or changed is placed through the function saying what holds an object: the child
 * lists of the nodes of everything that holds it now are reconciled, and the object appears at each
 * of these places. Where nothing holds it, or the node of a holder has no computed children, nothing
 * is done - that child list is computed when somebody opens the node. A deleted object the tree has
 * no node for was in no displayed child list and needs nothing. The tree is never reconciled as a
 * whole in answer to a change, since that computes every open child list of a tree that may be
 * large.
 * </p>
 *
 * <p>
 * An input change is a different tree: the root object is computed from the new input and the model
 * is built anew. A tree built from another root object starts afresh: its nodes are open down to
 * the {@link #withInitialExpansionDepth(int) initial expansion depth}, the others closed. A tree
 * built anew from the same root object keeps what was open and closed: the subtrees that were open
 * are opened again wherever the new tree holds their objects, and only the nodes of objects the tree
 * had no node for are opened down to the initial expansion depth. A change of a {@link #withRowIndependentInputs(Collection) row-independent input} - a
 * channel the tree's functions receive but whose value cannot change the tree, such as the selection
 * of the very table displaying it - builds nothing; the display is only told that the inputs changed,
 * see {@link Display#inputsChanged()}. A change of a {@link #withCellInputs(Collection) cell input}
 * - a channel the tree's functions do not receive, but what the display builds from the nodes
 * reads - builds nothing either; the display is told that its nodes changed, see
 * {@link Display#nodesChanged()}.
 * </p>
 *
 * <p>
 * A channel may announce its change before a deletion that caused it is reported. The nodes of the
 * objects that are deleted are therefore taken out before the display is told about an input change
 * that builds nothing, as they are when the deletion is reported. Below a deleted root object,
 * the nodes of deleted objects are taken out as well; the other ones stay, and the children function
 * is not asked about the deleted object. The display is then told about the nodes taken out only:
 * the tree is built anew as soon as its input names another root.
 * </p>
 *
 * <p>
 * An input that {@link #withFilter(ViewChannel) narrows the tree} to the hits of a search opens the
 * tree completely while it holds a value, so that every hit is displayed, also below a node the user
 * had closed. A node the user closes meanwhile stays closed until the value changes. Once the filter
 * is cleared, the tree is open as it was before the search. An unbounded tree
 * ({@link TreeBuilder#isFinite()}) is opened as without a filter.
 * </p>
 *
 * <p>
 * A change of a persistent object held by a channel - the channel keeps its value, but an attribute
 * of the object it points to is edited (see {@link ChannelObjectObserver}) - is answered as a change
 * of that channel's value would be, except for an ordinary input: where the root object the input
 * yields stays the same, the tree is reconciled in place, keeping its nodes, and every displayed node
 * is {@link Display#invalidateNode(DefaultTreeUINode) invalidated}; only a changed root object
 * builds the tree anew. An input object the tree displays as a node - the root of a tree built from
 * its input, above all - is followed as every displayed object is.
 * </p>
 *
 * <p>
 * Every change the tree goes through is announced to the
 * {@link #addStructureListener(Runnable) structure listeners}, which is what a display holding on
 * to the nodes - a selection, above all - needs to express itself on the tree as it is now.
 * </p>
 *
 * <p>
 * Observation begins with {@link #attach(ModelScope)} and is stopped by {@link #detach()}, which
 * the control calls while it is displayed and when it stops being displayed. Nothing is observed in
 * between, so an observation that begins again reconciles the tree: what the objects in it went
 * through while nobody followed them is unknown, and so is the input, which may name another root
 * by now.
 * </p>
 */
public class ObservableTreeModel implements ModelListener, ViewChannel.ChannelListener, TreeModelListener {

	/**
	 * What displays the tree an {@link ObservableTreeModel} keeps in sync, and is told about its
	 * changes.
	 */
	public interface Display {

		/**
		 * The object of the given node changed, so what the display shows of it is stale.
		 *
		 * <p>
		 * Every change reported this way is followed by {@link #nodesChanged()}.
		 * </p>
		 *
		 * @param node
		 *        A node of the displayed tree.
		 */
		void invalidateNode(DefaultTreeUINode node);

		/**
		 * The nodes of the tree changed: nodes were taken out, put in or moved, or the display of
		 * a node was {@link #invalidateNode(DefaultTreeUINode) invalidated}.
		 */
		void nodesChanged();

		/**
		 * The tree was built anew; the given model replaces the one displayed so far.
		 *
		 * @param treeModel
		 *        The model displayed from now on.
		 * @param opened
		 *        The nodes of the given model opened down to the
		 *        {@link ObservableTreeModel#withInitialExpansionDepth(int) initial expansion depth},
		 *        or to show the hits of its {@link ObservableTreeModel#withFilter(ViewChannel) filter}.
		 * @param rootChanged
		 *        Whether the tree was built from another root object. Such a tree starts afresh: the
		 *        given nodes are the only open ones. A tree built from the same root object keeps
		 *        the nodes that were open open, and the given nodes - nodes of objects the tree
		 *        displayed so far had no node for - are opened in addition. A display keeping the
		 *        expansion of its own follows suit.
		 */
		void treeReplaced(DefaultTreeUINodeModel treeModel, List<DefaultTreeUINode> opened, boolean rootChanged);

		/**
		 * A {@link ObservableTreeModel#withRowIndependentInputs(Collection) row-independent input}
		 * changed: the tree is the same, but what the display computes from the inputs apart from
		 * the tree may be stale.
		 *
		 * <p>
		 * Does nothing by default.
		 * </p>
		 */
		default void inputsChanged() {
			// The tree is unchanged.
		}

		/**
		 * The {@link Display} of the given tree control.
		 */
		static Display of(ReactTreeControl tree) {
			return new Display() {
				@Override
				public void invalidateNode(DefaultTreeUINode node) {
					tree.invalidateNodeControl(node);
				}

				@Override
				public void nodesChanged() {
					tree.updateVisibleState();
				}

				@Override
				public void treeReplaced(DefaultTreeUINodeModel treeModel, List<DefaultTreeUINode> opened,
						boolean rootChanged) {
					tree.setTreeModel(treeModel);
				}
			};
		}

	}

	private final Display _display;

	private final Function<Object[], Object> _rootFunction;

	private final TreeBuilder<DefaultTreeUINode> _builder;

	/** What holds an object in the tree, {@code null} where the tree does not say. */
	private final Function<Object, Object> _parentFunction;

	private final Set<TLStructuredType> _observedTypes;

	private final List<ViewChannel> _inputChannels;

	/** @see #withRowIndependentInputs(Collection) */
	private Set<ViewChannel> _rowIndependentInputs = Set.of();

	/** @see #withCellInputs(Collection) */
	private List<ViewChannel> _cellInputs = List.of();

	/** @see #withInitialExpansionDepth(int) */
	private int _initialExpansionDepth;

	/**
	 * The values the display was computed with, {@code null} once the observation began.
	 *
	 * @see #withDisplayedInputs(DisplayedInputs)
	 */
	private DisplayedInputs _displayedInputs;

	/** The input narrowing the tree, {@code null} without one, see {@link #withFilter(ViewChannel)}. */
	private ViewChannel _filter;

	/** The value of {@link #_filter} the tree was built for. */
	private Object _appliedFilter;

	/**
	 * What was open before the tree was narrowed by {@link #_filter}, {@code null} while it is not
	 * narrowed and for a tree that has been narrowed since it was built from its root object.
	 */
	private Opened _openedBeforeFilter;

	/**
	 * The state of a tree a tree built anew takes over.
	 *
	 * @param expansion
	 *        What is open.
	 * @param known
	 *        The objects whose nodes are not opened to the
	 *        {@link ObservableTreeModel#withInitialExpansionDepth(int) initial expansion depth}, see
	 *        {@link TreeNodes#collectComputedObjects(DefaultTreeUINode)}.
	 */
	private record Opened(TreeExpansion expansion, Set<Object> known) {

		/** The state of a tree that starts afresh. */
		static final Opened NONE = new Opened(TreeExpansion.NONE, Set.of());

		static Opened of(DefaultTreeUINode root) {
			return new Opened(TreeExpansion.of(root), TreeNodes.collectComputedObjects(root));
		}
	}

	private DefaultTreeUINodeModel _treeModel;

	/** What to run when the tree changed, see {@link #addStructureListener(Runnable)}. */
	private final List<Runnable> _structureListeners = new ArrayList<>();

	/** What to run before the tree is built anew, see {@link #addRebuildListener(Runnable)}. */
	private final List<Runnable> _rebuildListeners = new ArrayList<>();

	/** The registrations of this listener for the displayed objects, by their identity. */
	private final Map<ObjectKey, Registration> _observed = new HashMap<>();

	/**
	 * Observers of the objects held by the input channels the tree depends on, by the
	 * {@link #withRowIndependentInputs(Collection) row-independent inputs} and by the
	 * {@link #withCellInputs(Collection) cell inputs}; created when the observation begins for the
	 * first time, when the roles of the channels are known.
	 */
	private List<ChannelObjectObserver> _channelObjectObservers;

	/** The registrations on the observed types and the input channels, while attached. */
	private final List<Registration> _registrations = new ArrayList<>();

	private ModelScope _modelScope;

	private boolean _attached;

	/** Whether the observation was stopped and has not begun again. */
	private boolean _suspended;

	/** The state of the objects the display was built from. */
	private final SeenRevision _builtFrom = new SeenRevision();

	/**
	 * Whether the tree is currently being brought up to date, so that the events of its own changes
	 * report nothing this class does not know already.
	 */
	private boolean _updating;

	/**
	 * Creates a new {@link ObservableTreeModel}.
	 *
	 * @param display
	 *        What displays the given model.
	 * @param treeModel
	 *        The tree model the control was built with.
	 * @param rootFunction
	 *        Computes the root business object from the input channel values.
	 * @param builder
	 *        Computes the children of a node, without deleted objects, and creates the nodes of the
	 *        tree.
	 * @param parentFunction
	 *        What holds a business object in the tree - a single object or a {@link Collection} of all
	 *        holders -, {@code null} where the tree does not say. It is what tells where an object
	 *        that moved went, see {@link NodeLocator#byParents(Function)},
	 *        and where an object of an observed type the tree has no node for belongs.
	 * @param observedTypes
	 *        Types whose created or changed objects are placed through the given parent function
	 *        even while the tree has no node for them, empty for a tree that follows only the
	 *        objects it displays.
	 * @param inputChannels
	 *        The channels whose values the root function is called with.
	 */
	public ObservableTreeModel(Display display, DefaultTreeUINodeModel treeModel,
			Function<Object[], Object> rootFunction,
			TreeBuilder<DefaultTreeUINode> builder,
			Function<Object, Object> parentFunction,
			Set<TLStructuredType> observedTypes,
			List<ViewChannel> inputChannels) {
		_display = display;
		_treeModel = treeModel;
		_rootFunction = rootFunction;
		_observedTypes = observedTypes;
		_builder = builder;
		_parentFunction = parentFunction;
		_inputChannels = inputChannels;
	}

	/**
	 * Declares input channels whose changes cannot change the tree.
	 *
	 * <p>
	 * A change of such a channel does not build the tree anew; the {@link Display} is told by
	 * {@link Display#inputsChanged()} instead. The functions of the tree still receive the channel's
	 * value at its declared position. A channel that is not among the input channels is ignored.
	 * </p>
	 *
	 * @param channels
	 *        Input channels the tree does not depend on, e.g. the selection channel of the table
	 *        displaying the tree.
	 * @return This instance, for call chaining.
	 */
	public ObservableTreeModel withRowIndependentInputs(Collection<? extends ViewChannel> channels) {
		_rowIndependentInputs = new HashSet<>(channels);
		return this;
	}

	/**
	 * Declares channels the functions of the tree do not receive, but what the display builds
	 * from the nodes reads, e.g. the channels only the columns of a tree table read.
	 *
	 * <p>
	 * A change of such a channel does not build the tree anew; the {@link Display} is told by
	 * {@link Display#nodesChanged()} instead, so that it builds anew what it builds from the
	 * nodes. A channel that is among the input channels is followed as an input channel and
	 * ignored here.
	 * </p>
	 *
	 * @param channels
	 *        The channels whose changes make the display build its nodes anew.
	 * @return This instance, for call chaining.
	 */
	public ObservableTreeModel withCellInputs(Collection<? extends ViewChannel> channels) {
		List<ViewChannel> cellInputs = new ArrayList<>();
		for (ViewChannel channel : channels) {
			if (!_inputChannels.contains(channel) && !cellInputs.contains(channel)) {
				cellInputs.add(channel);
			}
		}
		_cellInputs = cellInputs;
		return this;
	}

	/**
	 * Sets how many levels of a tree built anew are opened: all nodes down to that depth in a tree
	 * built from another root object, the nodes of objects the tree displayed before had no node
	 * for in a tree built from the same root object.
	 *
	 * <p>
	 * Unset, a tree built from another root object shows its top-level nodes closed, and a tree
	 * built from the same root object opens only the subtrees that were open before.
	 * </p>
	 *
	 * @param depth
	 *        The number of levels, see {@link TreeNodes#openToDepth(DefaultTreeUINode, int, Set)}.
	 * @return This instance, for call chaining.
	 */
	public ObservableTreeModel withInitialExpansionDepth(int depth) {
		_initialExpansionDepth = depth;
		return this;
	}

	/**
	 * Declares that the display computes something from the inputs apart from the root object of the
	 * tree, e.g. the children of the nodes.
	 *
	 * <p>
	 * When the observation begins for the first time, an input that changed since the given values
	 * were read is answered as its change is answered while the observation runs, though the root
	 * object stays the same. Without this declaration, such an input is taken up only through the
	 * root object of the tree.
	 * </p>
	 *
	 * @param displayedInputs
	 *        The values the display was computed with, of all channels this instance follows.
	 * @return This instance, for call chaining.
	 */
	public ObservableTreeModel withDisplayedInputs(DisplayedInputs displayedInputs) {
		_displayedInputs = displayedInputs;
		return this;
	}

	/**
	 * Declares the input channel that narrows the tree to the hits of a search.
	 *
	 * <p>
	 * To be called for a tree {@link #openInitially(DefaultTreeUINode, int, Object) opened} for the
	 * value the channel holds now.
	 * </p>
	 *
	 * @param filter
	 *        One of the input channels, {@code null} for a tree without a filter. The tree is
	 *        narrowed while the channel holds a {@link #isFiltering(Object) filter value}.
	 * @return This instance, for call chaining.
	 */
	public ObservableTreeModel withFilter(ViewChannel filter) {
		_filter = filter;
		_appliedFilter = filterValue();
		return this;
	}

	/**
	 * Whether the given value of a {@link #withFilter(ViewChannel) filter} narrows a tree:
	 * {@code null}, a blank text, an empty collection and {@code false} do not.
	 */
	public static boolean isFiltering(Object filterValue) {
		if (filterValue instanceof CharSequence text) {
			return !text.toString().isBlank();
		}
		if (filterValue instanceof Collection<?> values) {
			return !values.isEmpty();
		}
		return filterValue != null && !Boolean.FALSE.equals(filterValue);
	}

	/**
	 * Opens a tree built for the first time: completely where the given value of its
	 * {@link #withFilter(ViewChannel) filter} narrows it, down to the given depth otherwise.
	 *
	 * @param root
	 *        The root of the tree.
	 * @param initialExpansionDepth
	 *        See {@link #withInitialExpansionDepth(int)}.
	 * @param filterValue
	 *        The value of the filter, {@code null} for a tree without a filter.
	 */
	public static void openInitially(DefaultTreeUINode root, int initialExpansionDepth, Object filterValue) {
		boolean showHits = showsHits(root.getModel().getBuilder(), filterValue);
		TreeNodes.openToDepth(root, showHits ? TreeNodes.ALL_LEVELS : initialExpansionDepth, Set.of());
	}

	private static boolean showsHits(TreeBuilder<?> builder, Object filterValue) {
		return builder.isFinite() && isFiltering(filterValue);
	}

	private Object filterValue() {
		return _filter == null ? null : _filter.get();
	}

	/** Whether the tree displayed now is opened to show the hits of its filter. */
	private boolean showsHits() {
		return showsHits(_builder, _appliedFilter);
	}

	/**
	 * The tree model displayed now, which an input change replaces with another one.
	 */
	public DefaultTreeUINodeModel getTreeModel() {
		return _treeModel;
	}

	/**
	 * Registers what to run whenever the tree changed: a reconcile that took nodes out or put nodes
	 * in, and a rebuild, which replaces the tree with another one.
	 *
	 * <p>
	 * The listener runs after the display was told about the change, so the tree it sees is the one
	 * that is shown.
	 * </p>
	 *
	 * @param listener
	 *        What to run, see {@link #removeStructureListener(Runnable)}.
	 */
	public void addStructureListener(Runnable listener) {
		_structureListeners.add(listener);
	}

	/**
	 * Drops a listener registered by {@link #addStructureListener(Runnable)}.
	 *
	 * @param listener
	 *        The listener to drop.
	 */
	public void removeStructureListener(Runnable listener) {
		_structureListeners.remove(listener);
	}

	/**
	 * Announces a change of the tree to the {@link #addStructureListener(Runnable) listeners}.
	 */
	private void notifyStructureChanged() {
		// A listener may register or drop another one, so what is notified is the set of listeners
		// the change was announced to.
		for (Runnable listener : new ArrayList<>(_structureListeners)) {
			listener.run();
		}
	}

	/**
	 * Registers what to run before the tree is built anew, while the display still shows the tree
	 * built so far.
	 *
	 * <p>
	 * A tree built anew has nodes of its own, which open what the tree built so far opened only
	 * where it is built from the same root object. A listener learns here what the display shows
	 * before that is lost; the {@link #addStructureListener(Runnable) structure listeners} are told
	 * about the tree built anew afterwards.
	 * </p>
	 *
	 * @param listener
	 *        What to run, see {@link #removeRebuildListener(Runnable)}.
	 */
	public void addRebuildListener(Runnable listener) {
		_rebuildListeners.add(listener);
	}

	/**
	 * Drops a listener registered by {@link #addRebuildListener(Runnable)}.
	 *
	 * @param listener
	 *        The listener to drop.
	 */
	public void removeRebuildListener(Runnable listener) {
		_rebuildListeners.remove(listener);
	}

	/**
	 * Observes the objects of the nodes whose children were computed since the tree last changed.
	 *
	 * <p>
	 * A display computing the children of a node without {@link TreeModelEvent#AFTER_EXPAND
	 * expanding} it in the model - a table whose rows form the tree keeps the expansion of its own -
	 * calls this after it did, so that the objects it shows from then on are followed like every
	 * other displayed object.
	 * </p>
	 */
	public void nodesComputed() {
		syncObjectListeners();
	}

	/**
	 * Begins observing on the given {@link ModelScope}, and takes up what happened before.
	 *
	 * <p>
	 * Called while the tree is displayed and undone by {@link #detach()} when it stops being
	 * displayed. Idempotent, so an attach/detach cycle registers the listeners exactly once each
	 * time.
	 * </p>
	 *
	 * @param scope
	 *        The scope the model listeners are registered on.
	 */
	public void attach(ModelScope scope) {
		if (_attached) {
			return;
		}
		_attached = true;
		_modelScope = scope;

		_treeModel.addTreeModelListener(this);
		syncObjectListeners();
		registerTypeListeners();
		registerChannelListeners();
		for (ChannelObjectObserver observer : channelObjectObservers()) {
			observer.attach(scope);
		}
		catchUp();
	}

	/**
	 * Begins or resumes the observation as {@link #attach(ModelScope)} does, for a display that has
	 * just been built from the tree as it is now.
	 *
	 * <p>
	 * Such a display shows every object as it is, so it is not told about changes it may have missed
	 * while the observation was suspended. A display answering such a report by being built anew
	 * would otherwise be told again each time it is built. Only a tree whose input names another root
	 * object meanwhile is built anew.
	 * </p>
	 */
	public void attachRebuilt(ModelScope scope) {
		_suspended = false;
		_builtFrom.update();
		_displayedInputs = null;
		attach(scope);
	}

	/**
	 * The observers of the objects held by the channels, one for each role a channel plays.
	 */
	private List<ChannelObjectObserver> channelObjectObservers() {
		if (_channelObjectObservers == null) {
			List<ViewChannel> treeInputs = new ArrayList<>(_inputChannels);
			treeInputs.removeAll(_rowIndependentInputs);
			List<ViewChannel> rowIndependentInputs = new ArrayList<>(_inputChannels);
			rowIndependentInputs.retainAll(_rowIndependentInputs);
			List<ViewChannel> cellInputs = _cellInputs;

			_channelObjectObservers = List.of(
				new ChannelObjectObserver(treeInputs, Set.of(),
					event -> onHeldObjectChange(event, treeInputs, true, this::inputObjectChanged)),
				new ChannelObjectObserver(rowIndependentInputs, Set.of(),
					event -> onHeldObjectChange(event, rowIndependentInputs, false, this::rowIndependentInputsChanged)),
				new ChannelObjectObserver(cellInputs, Set.of(),
					event -> onHeldObjectChange(event, cellInputs, false, this::cellInputsChanged)));
		}
		return _channelObjectObservers;
	}

	/**
	 * Removes all listeners and releases references.
	 */
	public void detach() {
		if (!_attached) {
			return;
		}
		_attached = false;
		_suspended = true;

		_treeModel.removeTreeModelListener(this);
		deregisterObjectListeners();
		for (ChannelObjectObserver observer : _channelObjectObservers) {
			observer.detach();
		}
		for (Registration registration : _registrations) {
			registration.dispose();
		}
		_registrations.clear();

		_modelScope = null;
	}

	/**
	 * Takes up what happened while nobody was observing.
	 *
	 * <p>
	 * The input is read in any case: a channel written between the construction of this observation
	 * and its beginning - a channel bound to the URL taking up the value a deep link carries, for
	 * instance - reached no listener, so the root the tree was built from may already be the wrong
	 * one.
	 * </p>
	 *
	 * <p>
	 * So is a {@link #withDisplayedInputs(DisplayedInputs) declared} input that changed meanwhile and
	 * names the same root object: the children of the nodes may read it.
	 * </p>
	 *
	 * <p>
	 * An observation that resumes - one that was stopped by {@link #detach()} - brings the whole
	 * display up to date on top of that, because every change of the displayed objects passed
	 * unnoticed while the display was suspended: it reconciles the child lists of the tree,
	 * {@link Display#invalidateNode(DefaultTreeUINode) invalidates} every displayed node, since an
	 * attribute shown for it may have changed without changing the tree, and tells the display and
	 * the {@link #addStructureListener(Runnable) structure listeners} about it, whether the tree
	 * changed or not. So does an observation beginning after objects were
	 * {@link SeenRevision#isOutdated() stored} since the display was built. An observation beginning
	 * right after the display was built needs none of it.
	 * </p>
	 */
	private void catchUp() {
		boolean unfollowed = _suspended || _builtFrom.isOutdated();
		_suspended = false;

		Set<ViewChannel> changedInputs = inputsChangedBefore();
		boolean nodesOutdated = changedInputs.removeIf(_cellInputs::contains);
		boolean inputsOutdated = changedInputs.removeIf(_rowIndependentInputs::contains);
		if (!changedInputs.isEmpty() || !rootUpToDate() || !Objects.equals(filterValue(), _appliedFilter)) {
			reEvaluateTree();
		} else if (unfollowed) {
			reconcileDisplayed(true);
		} else if (nodesOutdated) {
			cellInputsChanged();
		} else if (inputsOutdated) {
			rowIndependentInputsChanged();
		}
	}

	/**
	 * The channels that changed since the display was computed, empty where the display did not
	 * {@link #withDisplayedInputs(DisplayedInputs) declare} the values it was computed with, and for
	 * an observation that began before.
	 */
	private Set<ViewChannel> inputsChangedBefore() {
		DisplayedInputs displayedInputs = _displayedInputs;
		_displayedInputs = null;
		return displayedInputs == null ? new HashSet<>() : displayedInputs.changed();
	}

	/**
	 * Brings the tree built from the current root object up to date with the objects it displays,
	 * whatever they went through: reconciles the child lists of the tree,
	 * {@link Display#invalidateNode(DefaultTreeUINode) invalidates} every displayed node, and tells
	 * the display about it.
	 *
	 * @param announceUnchanged
	 *        Whether the {@link #addStructureListener(Runnable) structure listeners} are told even
	 *        where the tree did not change.
	 */
	private void reconcileDisplayed(boolean announceUnchanged) {
		boolean changed;
		Set<Object> closed = closedHits();
		boolean before = beginUpdate();
		try {
			changed = reconcileSubtree(_treeModel.getRoot());
			openHits(closed);
		} finally {
			endUpdate(before);
		}
		if (changed) {
			syncObjectListeners();
		}
		invalidateSubtree(_treeModel.getRoot());
		_display.nodesChanged();
		if (changed || announceUnchanged) {
			notifyStructureChanged();
		}
	}

	/**
	 * {@link Display#invalidateNode(DefaultTreeUINode) Invalidates} the given node and every node
	 * below it whose children were computed already.
	 */
	private void invalidateSubtree(DefaultTreeUINode node) {
		_display.invalidateNode(node);
		if (!node.isInitialized()) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			invalidateSubtree(child);
		}
	}

	/**
	 * Whether the tree is built from the root object the input yields now.
	 */
	private boolean rootUpToDate() {
		Object root = _rootFunction.apply(readChannelValues());
		return Objects.equals(root, _treeModel.getRoot().getBusinessObject());
	}

	// --- TreeModelListener ---

	@Override
	public void handleTreeUIModelEvent(TreeModelEvent evt) {
		if (_modelScope == null || _updating) {
			return;
		}
		switch (evt.getType()) {
			case TreeModelEvent.AFTER_EXPAND: {
				if (evt.getNode() instanceof DefaultTreeUINode node) {
					// Opening a node computes its children, which are observed like every other
					// displayed object.
					node.getChildren();
				}
				syncObjectListeners();
				break;
			}
			case TreeModelEvent.AFTER_NODE_ADD:
			case TreeModelEvent.AFTER_NODE_REMOVE:
			case TreeModelEvent.AFTER_STRUCTURE_CHANGE: {
				syncObjectListeners();
				break;
			}
			default:
				break;
		}
	}

	// --- ModelListener ---

	@Override
	public void notifyChange(ModelChangeEvent event) {
		boolean changed = updateTree(toReconcile -> {
			boolean result = removeDeleted(event, toReconcile);
			result |= invalidateUpdated(event, toReconcile);
			collectUndisplayed(event, toReconcile);
			return result;
		});
		if (changed) {
			_display.nodesChanged();
			notifyStructureChanged();
		}
	}

	/**
	 * Changes the tree in place, reconciles the nodes affected, and follows the objects displayed
	 * afterwards. The display is not told.
	 *
	 * @param change
	 *        Changes the tree, adds the nodes to reconcile to the given set, and answers whether the
	 *        display of any node changed.
	 * @return Whether the display of any node changed.
	 */
	private boolean updateTree(Predicate<Set<DefaultTreeUINode>> change) {
		Set<DefaultTreeUINode> toReconcile = new LinkedHashSet<>();
		boolean changed;

		Set<Object> closed = closedHits();
		boolean before = beginUpdate();
		try {
			changed = change.test(toReconcile);
			for (DefaultTreeUINode node : toReconcile) {
				changed |= reconcileChildren(node);
			}
			if (changed) {
				openHits(closed);
			}
		} finally {
			endUpdate(before);
		}

		if (changed) {
			syncObjectListeners();
		}
		return changed;
	}

	/**
	 * Drops the nodes of the displayed objects that are deleted, whether their deletion was reported
	 * or not.
	 *
	 * @return Whether the tree changed.
	 */
	private boolean removeDeletedNodes() {
		List<DefaultTreeUINode> deleted = new ArrayList<>();
		collectDeletedBelow(_treeModel.getRoot(), deleted);
		return !deleted.isEmpty() && updateTree(toReconcile -> removeNodes(deleted, toReconcile));
	}

	/**
	 * Collects the topmost nodes standing for deleted objects below the given node, as far as they
	 * are computed already.
	 */
	private static void collectDeletedBelow(DefaultTreeUINode node, List<DefaultTreeUINode> deleted) {
		if (!node.isInitialized()) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			if (DeletedObjects.isDeleted(child.getBusinessObject())) {
				deleted.add(child);
			} else {
				collectDeletedBelow(child, deleted);
			}
		}
	}

	/**
	 * Whether the object the tree is built from is deleted.
	 */
	private boolean isRootDeleted() {
		return DeletedObjects.isDeleted(_treeModel.getRoot().getBusinessObject());
	}

	/**
	 * Drops the nodes of the objects the given event reports as deleted, and collects the nodes
	 * they hung in.
	 *
	 * @return Whether the tree changed.
	 */
	private boolean removeDeleted(ModelChangeEvent event, Set<DefaultTreeUINode> toReconcile) {
		boolean changed = false;
		for (TLObject deleted : observedObjects(event.getDeleted())) {
			changed |= removeNodes(TreeNodes.findComputedNodes(_treeModel.getRoot(), deleted), toReconcile);
		}
		return changed;
	}

	/**
	 * Drops the given nodes of deleted objects, and collects the nodes they hung in.
	 *
	 * @return Whether the tree changed.
	 */
	private boolean removeNodes(List<DefaultTreeUINode> nodes, Set<DefaultTreeUINode> toReconcile) {
		boolean changed = false;
		for (DefaultTreeUINode node : nodes) {
			DefaultTreeUINode parent = node.getParent();
			if (parent == null || !TreeNodes.isBelow(parent, _treeModel.getRoot())) {
				// The root itself is gone, the tree is rebuilt when the input names another root;
				// or the node hung below another one that was just removed.
				continue;
			}
			int index = parent.getChildren().indexOf(node);
			if (index >= 0) {
				parent.removeChild(index);
				changed = true;
			}
			toReconcile.add(parent);
		}
		return changed;
	}

	/**
	 * Drops what the nodes of the objects the given event reports as updated display, and collects
	 * those nodes, the nodes they hang in, and the nodes holding them now.
	 *
	 * <p>
	 * An object that had a node before its creation was delivered may have changed since, so it is
	 * treated as an updated one.
	 * </p>
	 *
	 * @return Whether the display of any node changed.
	 */
	private boolean invalidateUpdated(ModelChangeEvent event, Set<DefaultTreeUINode> toReconcile) {
		boolean changed = false;
		for (TLObject updated : observedObjects(Stream.concat(event.getCreated(), event.getUpdated()))) {
			if (!updated.tValid()) {
				// What happened to an object that is gone is told by the report of its deletion,
				// and nothing can be computed over it any more.
				continue;
			}
			List<DefaultTreeUINode> nodes = TreeNodes.findComputedNodes(_treeModel.getRoot(), updated);
			if (nodes.isEmpty()) {
				continue;
			}
			for (DefaultTreeUINode node : nodes) {
				_display.invalidateNode(node);
				toReconcile.add(node);

				DefaultTreeUINode parent = node.getParent();
				if (parent != null) {
					// The change may have taken the object out of the list it hung in, or moved it
					// inside that list - the list of the node it hangs in is the only thing that says
					// so, and nobody reports that node as changed.
					toReconcile.add(parent);
				}
			}
			collectHolder(updated, toReconcile);
			changed = true;
		}
		return changed;
	}

	/**
	 * Collects the nodes of what holds the created and changed objects of the observed types the
	 * tree has no node for, so that such an object appears where it belongs now.
	 */
	private void collectUndisplayed(ModelChangeEvent event, Set<DefaultTreeUINode> toReconcile) {
		for (TLStructuredType type : _observedTypes) {
			Stream.concat(event.getCreated(type), event.getUpdated(type)).forEach(object -> {
				if (!object.tValid() || isDisplayed(object)) {
					// An object that is gone is in no child list; a displayed one is handled by its
					// node.
					return;
				}
				collectHolder(object, toReconcile);
			});
		}
	}

	/**
	 * Collects the nodes of everything that holds the given object now, so that an object that moved
	 * or appeared is displayed at each place it belongs to.
	 */
	private void collectHolder(TLObject object, Set<DefaultTreeUINode> toReconcile) {
		if (_parentFunction == null) {
			// Without a function saying what holds an object, where it went is unknown; the node it
			// came from loses it, and the place it went to is computed when somebody opens it.
			return;
		}
		for (Object holder : HolderLocator.holders(_parentFunction, object)) {
			toReconcile.addAll(TreeNodes.findComputedNodes(_treeModel.getRoot(), holder));
		}
	}

	/**
	 * The objects of the given report that are displayed, and therefore observed.
	 */
	private List<TLObject> observedObjects(Stream<? extends TLObject> objects) {
		List<TLObject> result = new ArrayList<>();
		objects.forEach(object -> {
			if (isDisplayed(object)) {
				result.add(object);
			}
		});
		return result;
	}

	/**
	 * Whether the tree has a node for the given object, and therefore observes it.
	 */
	private boolean isDisplayed(TLObject object) {
		ObjectKey key = key(object);
		return key != null && _observed.containsKey(key);
	}

	// --- ChannelListener ---

	@Override
	public void handleNewValue(ViewChannel sender, Object oldValue, Object newValue) {
		if (_cellInputs.contains(sender)) {
			cellInputsChanged();
			return;
		}
		if (_rowIndependentInputs.contains(sender)) {
			rowIndependentInputsChanged();
			return;
		}
		reEvaluateTree();
	}

	/**
	 * Tells the display that its nodes changed, after a change of a
	 * {@link #withCellInputs(Collection) cell input}, without the nodes of deleted objects. Below a
	 * deleted root object, it is told only where there were such nodes.
	 */
	private void cellInputsChanged() {
		if (isRootDeleted()) {
			dropDeletedNodes();
			return;
		}
		boolean removed = removeDeletedNodes();
		_display.nodesChanged();
		if (removed) {
			notifyStructureChanged();
		}
	}

	/**
	 * Tells the display that its inputs changed, after a change of a
	 * {@link #withRowIndependentInputs(Collection) row-independent input}, and before that its nodes
	 * where some of them stood for deleted objects. Below a deleted root object, only the latter.
	 */
	private void rowIndependentInputsChanged() {
		dropDeletedNodes();
		if (!isRootDeleted()) {
			_display.inputsChanged();
		}
	}

	/**
	 * Drops the nodes of deleted objects, and tells the display that its nodes changed if there were
	 * any.
	 *
	 * <p>
	 * To be called before the display draws the nodes again for a reason this observation does not
	 * know, while the deletion may not have been reported yet. The nodes below a
	 * deleted root object whose own objects live stay until the input names another root.
	 * </p>
	 */
	public void dropDeletedNodes() {
		if (removeDeletedNodes()) {
			_display.nodesChanged();
			notifyStructureChanged();
		}
	}

	/**
	 * Runs the given reaction where the given event concerns an object one of the given channels
	 * holds, and the tree is observed.
	 *
	 * <p>
	 * The event is inspected, since the tree acts on the changes it is told about and not on every
	 * notification: a scope may report more than the objects a listener was registered for.
	 * </p>
	 *
	 * @param skipDisplayed
	 *        Whether a held object the tree has a node for is left to the tree's own observation of
	 *        its nodes (see {@link #notifyChange(ModelChangeEvent)}), which brings the tree up to
	 *        date with that change already.
	 */
	private void onHeldObjectChange(ModelChangeEvent event, List<ViewChannel> channels, boolean skipDisplayed,
			Runnable reaction) {
		if (!_attached || !concernsHeldObject(event, channels, skipDisplayed)) {
			return;
		}
		reaction.run();
	}

	/**
	 * Whether the given event reports a change of an object one of the given channels holds.
	 *
	 * @param skipDisplayed
	 *        Whether objects the tree has a node for are left out.
	 */
	private boolean concernsHeldObject(ModelChangeEvent event, List<ViewChannel> channels, boolean skipDisplayed) {
		for (ViewChannel channel : channels) {
			for (TLObject object : ChannelObjectObserver.objects(channel.get())) {
				if (skipDisplayed && isDisplayed(object)) {
					continue;
				}
				if (event.getChange(object) != ModelChangeEvent.ChangeType.NONE) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * An object held by an input the tree depends on changed: a tree whose root object stays is
	 * reconciled in place, otherwise it is built anew.
	 */
	private void inputObjectChanged() {
		if (rootUpToDate()) {
			reconcileDisplayed(false);
		} else {
			reEvaluateTree();
		}
	}

	/**
	 * The objects whose nodes the user closed in a tree {@link #showsHits() showing the hits} of its
	 * filter, to be left closed by {@link #openHits(Set)}.
	 */
	private Set<Object> closedHits() {
		return showsHits() ? TreeNodes.collectClosedObjects(_treeModel.getRoot()) : Set.of();
	}

	/**
	 * Opens the nodes that appeared in a tree {@link #showsHits() showing the hits} of its filter.
	 *
	 * @param closed
	 *        The {@link #closedHits()} before the nodes appeared.
	 */
	private void openHits(Set<Object> closed) {
		if (showsHits()) {
			TreeNodes.openToDepth(_treeModel.getRoot(), TreeNodes.ALL_LEVELS, closed);
		}
	}

	// --- Reconciliation ---

	/**
	 * Starts an update of the tree, whose own events report nothing that is not known here.
	 *
	 * @return The state to hand to {@link #endUpdate(boolean)} when the update is done.
	 */
	private boolean beginUpdate() {
		boolean before = _updating;
		_updating = true;
		return before;
	}

	/**
	 * Ends an update started by {@link #beginUpdate()}.
	 *
	 * @param before
	 *        What {@link #beginUpdate()} returned.
	 */
	private void endUpdate(boolean before) {
		_updating = before;
	}

	/**
	 * Reconciles the given node and every node below it whose children were computed already.
	 *
	 * @return Whether the tree changed.
	 */
	private boolean reconcileSubtree(DefaultTreeUINode node) {
		return reconcileSubtree(node, _builder);
	}

	/**
	 * Reconciles the given node and every node below it whose children were computed already, with
	 * the child lists the given builder computes.
	 *
	 * @return Whether the tree changed.
	 * @see #reconcileChildren(DefaultTreeUINode, TreeBuilder)
	 */
	public static boolean reconcileSubtree(DefaultTreeUINode node, TreeBuilder<DefaultTreeUINode> builder) {
		if (!node.isInitialized()) {
			return false;
		}
		boolean changed = reconcileChildren(node, builder);
		for (DefaultTreeUINode child : new ArrayList<>(node.getChildren())) {
			changed |= reconcileSubtree(child, builder);
		}
		return changed;
	}

	/**
	 * Brings the children of the given node in line with the child list computed for it now, keeping
	 * the nodes of the objects that are still in that list. The children of a deleted object, which
	 * only the root can stand for, stay: nothing can be computed over it.
	 *
	 * @return Whether the children changed.
	 */
	private boolean reconcileChildren(DefaultTreeUINode node) {
		if (DeletedObjects.isDeleted(node.getBusinessObject())) {
			return false;
		}
		return reconcileChildren(node, _builder);
	}

	/**
	 * Brings the children of the given node in line with the child list the given builder computes
	 * for it now, keeping the nodes of the objects that are still in that list - and with them
	 * everything below them and everything a display holds on them.
	 *
	 * <p>
	 * A node whose children were not computed yet, or that is no longer part of its tree, is left as
	 * it is.
	 * </p>
	 *
	 * @return Whether the children changed.
	 */
	public static boolean reconcileChildren(DefaultTreeUINode node, TreeBuilder<DefaultTreeUINode> builder) {
		if (!node.isAlive() || !node.isInitialized()) {
			return false;
		}
		List<Object> expected = childObjects(node, builder);
		Set<Object> expectedObjects = new HashSet<>(expected);
		boolean changed = false;

		// The nodes of the objects that are gone.
		for (int n = node.getChildCount() - 1; n >= 0; n--) {
			if (!expectedObjects.contains(node.getChildAt(n).getBusinessObject())) {
				node.removeChild(n);
				changed = true;
			}
		}

		// The nodes that stay, where the child list has them now, and the objects that appeared.
		for (int n = 0, cnt = expected.size(); n < cnt; n++) {
			Object businessObject = expected.get(n);
			int current = indexOfChild(node, businessObject, n);
			if (current < 0) {
				node.createChild(IndexPosition.before(n), businessObject);
				changed = true;
			} else if (current != n) {
				node.getChildAt(current).moveTo(node, n);
				changed = true;
			}
		}

		// A child list holding an object once cannot leave two nodes for it behind.
		while (node.getChildCount() > expected.size()) {
			node.removeChild(expected.size());
			changed = true;
		}
		return changed;
	}

	/**
	 * The index of the child of the given node standing for the given business object, searched
	 * from the given index on.
	 *
	 * @return The index of that child, {@code -1} where there is none.
	 */
	private static int indexOfChild(DefaultTreeUINode node, Object businessObject, int fromIndex) {
		List<DefaultTreeUINode> children = node.getChildren();
		for (int n = fromIndex, cnt = children.size(); n < cnt; n++) {
			if (Objects.equals(children.get(n).getBusinessObject(), businessObject)) {
				return n;
			}
		}
		return -1;
	}

	/**
	 * The business objects the child list computed for the given node holds.
	 *
	 * @implNote The nodes the {@link TreeBuilder} creates here carry those objects but are not part
	 *           of the tree: a node that stays is the one the tree has, keeping everything the
	 *           display holds on it.
	 */
	private static List<Object> childObjects(DefaultTreeUINode node, TreeBuilder<DefaultTreeUINode> builder) {
		List<DefaultTreeUINode> children = builder.createChildList(node);
		List<Object> result = new ArrayList<>(children.size());
		for (DefaultTreeUINode child : children) {
			result.add(child.getBusinessObject());
		}
		return result;
	}

	/**
	 * Builds the tree anew from the root object the input names now.
	 *
	 * <p>
	 * A tree built from another root object opens its nodes down to the
	 * {@link #withInitialExpansionDepth(int) initial expansion depth}. A tree built from the same
	 * root object opens the subtrees that were open again, each at its place, see
	 * {@link TreeExpansion}, and the nodes of the objects the tree had no node for down to the initial
	 * expansion depth.
	 * </p>
	 *
	 * <p>
	 * A tree narrowed by another value of its {@link #withFilter(ViewChannel) filter} is opened
	 * completely, a tree no longer narrowed as it was before.
	 * </p>
	 */
	private void reEvaluateTree() {
		for (Runnable listener : new ArrayList<>(_rebuildListeners)) {
			listener.run();
		}

		DefaultTreeUINode oldRoot = _treeModel.getRoot();
		Object newRoot = _rootFunction.apply(readChannelValues());
		boolean rootChanged = !Objects.equals(newRoot, oldRoot.getBusinessObject());
		Object oldFilter = _appliedFilter;
		boolean hitsShown = showsHits();
		Set<Object> closedHits = closedHits();
		_appliedFilter = filterValue();
		boolean showHits = showsHits();

		if (rootChanged) {
			_openedBeforeFilter = null;
		} else if (showHits && !hitsShown) {
			_openedBeforeFilter = Opened.of(oldRoot);
		}

		Opened takenOver;
		int depth;
		if (showHits) {
			// Another filter has other hits, all of which are displayed.
			boolean sameHits = !rootChanged && Objects.equals(oldFilter, _appliedFilter);
			takenOver = new Opened(TreeExpansion.NONE, sameHits ? closedHits : Set.of());
			depth = TreeNodes.ALL_LEVELS;
		} else {
			if (rootChanged) {
				takenOver = Opened.NONE;
			} else if (hitsShown) {
				takenOver = _openedBeforeFilter == null ? Opened.NONE : _openedBeforeFilter;
			} else {
				takenOver = Opened.of(oldRoot);
			}
			_openedBeforeFilter = null;
			depth = _initialExpansionDepth;
		}

		_treeModel.removeTreeModelListener(this);
		deregisterObjectListeners();

		_treeModel = new DefaultTreeUINodeModel(_builder, newRoot);
		_treeModel.addTreeModelListener(this);
		List<DefaultTreeUINode> opened;
		boolean before = beginUpdate();
		try {
			takenOver.expansion().restore(_treeModel.getRoot());
			opened = TreeNodes.openToDepth(_treeModel.getRoot(), depth, takenOver.known());
		} finally {
			endUpdate(before);
		}

		_display.treeReplaced(_treeModel, opened, rootChanged);
		syncObjectListeners();
		notifyStructureChanged();
	}

	// --- Listener registration ---

	/**
	 * Registers a listener for every object the tree displays now, and drops the ones registered for
	 * objects it does not display any more.
	 */
	private void syncObjectListeners() {
		if (_modelScope == null) {
			return;
		}
		Map<ObjectKey, TLObject> displayed = new HashMap<>();
		collectObjects(_treeModel.getRoot(), displayed);

		for (Iterator<Map.Entry<ObjectKey, Registration>> it = _observed.entrySet().iterator(); it.hasNext();) {
			Map.Entry<ObjectKey, Registration> entry = it.next();
			if (!displayed.containsKey(entry.getKey())) {
				entry.getValue().dispose();
				it.remove();
			}
		}
		for (Map.Entry<ObjectKey, TLObject> entry : displayed.entrySet()) {
			if (!_observed.containsKey(entry.getKey())) {
				_observed.put(entry.getKey(), _modelScope.addModelListener(entry.getValue(), this));
			}
		}
	}

	/**
	 * Collects the objects of the given node and of every node below it whose children were computed
	 * already.
	 */
	private static void collectObjects(DefaultTreeUINode node, Map<ObjectKey, TLObject> objects) {
		ObjectKey key = key(node.getBusinessObject());
		if (key != null) {
			objects.put(key, (TLObject) node.getBusinessObject());
		}
		if (!node.isInitialized()) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			collectObjects(child, objects);
		}
	}

	private void deregisterObjectListeners() {
		for (Registration registration : _observed.values()) {
			registration.dispose();
		}
		_observed.clear();
	}

	private void registerTypeListeners() {
		for (TLStructuredType type : _observedTypes) {
			_registrations.add(_modelScope.addModelListener(type, this));
		}
	}

	private void registerChannelListeners() {
		for (ViewChannel channel : _inputChannels) {
			_registrations.add(channel.addListener(this));
		}
		for (ViewChannel channel : _cellInputs) {
			_registrations.add(channel.addListener(this));
		}
	}

	// --- Utility ---

	private Object[] readChannelValues() {
		Object[] values = new Object[_inputChannels.size()];
		for (int n = 0; n < _inputChannels.size(); n++) {
			values[n] = _inputChannels.get(n).get();
		}
		return values;
	}

	/**
	 * The identity of the given object, {@code null} where it has none: it is no
	 * {@link TLObject}, or one that lives only in the display holding it and whose changes nobody
	 * is notified of.
	 */
	private static ObjectKey key(Object object) {
		return object instanceof TLObject model ? model.tId() : null;
	}

}
