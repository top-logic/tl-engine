/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.tree;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import jakarta.servlet.http.Part;

import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.component.model.SelectionEvent;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingItem;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.dnd.DragSourceControl;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlace;
import com.top_logic.layout.react.control.dnd.DropProbeArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropTreeNavigation;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.dnd.TreeDropPlace;
import com.top_logic.layout.react.control.identity.ObjectIdIndex;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.PathIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.control.overlay.ContextMenuSupport;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.tree.model.TreeUIModel;
import com.top_logic.mig.html.SelectionModel;
import com.top_logic.table.SelectionMode;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.data.DataObject;

/**
 * Server-side React control that renders a tree with lazy-loaded children.
 *
 * <p>
 * The tree is flattened into a list of visible nodes, each annotated with its depth. Node content
 * is delegated to child {@link ReactControl}s created by a {@link ReactControlProvider}, which
 * receives the business object a node stands for
 * ({@link TreeUIModel#getBusinessObject(Object)}), not the node itself. A node therefore displays
 * its object exactly as any other place displaying the same object does, down to being a link to
 * where the application shows it. Expansion, collapse, selection and activation are handled
 * server-side via commands.
 * </p>
 *
 * <p>
 * Nodes are dragged and dropped through the seam of {@link com.top_logic.layout.react.control.dnd}:
 * {@link #setDragSource(String, Predicate)} makes the nodes draggable as drags of a kind - a
 * selected node drags the whole selection -, {@link #setDropTarget(DropTarget)} accepts a drop of
 * the kinds its target accepts and applies it. The objects of a drag and the reference objects of a
 * drop are the business objects of the nodes.
 * </p>
 *
 * <p>
 * The tree resolves a node and a {@link DropZone zone} into the {@link DropLocation} of each
 * {@link DropMode} by the rules of a {@link TreeDropPlace}, which it shares with every control
 * displaying a tree.
 * </p>
 */
public class ReactTreeControl extends ReactControl implements DragSourceControl, UploadHandler {

	// -- Command names --

	/** Id of the command expanding a node, see {@link #handleExpand(ExpandNodeArguments)}. */
	public static final String EXPAND_COMMAND = "expand";

	/** Id of the command collapsing a node, see {@link #handleCollapse(CollapseNodeArguments)}. */
	public static final String COLLAPSE_COMMAND = "collapse";

	/** Id of the command a click on a node sends, see {@link #handleSelect(SelectNodeArguments)}. */
	public static final String SELECT_COMMAND = "select";

	/**
	 * Id of the command opening a node sends, see {@link #handleActivate(ActivateNodeArguments)}.
	 */
	public static final String ACTIVATE_COMMAND = "activate";

	/**
	 * Command the client sends when the user has moved the keyboard cursor to a node without
	 * selecting it, with the argument {@link #CURSOR_NODE}.
	 */
	public static final String MOVE_CURSOR_COMMAND = "moveCursor";

	/** @see #handleContextMenu(ContextMenuArguments) */
	public static final String CONTEXT_MENU_COMMAND = "contextMenu";

	/** @see #handleDrop(DropArguments) */
	private static final String CMD_DROP = DropSupport.CMD_DROP;

	/** @see #handleDropProbe(DropProbeArguments) */
	private static final String CMD_DROP_PROBE = DropSupport.CMD_DROP_PROBE;

	/** @see #handleFileDropProbe(FileDropProbeArguments) */
	private static final String CMD_FILE_DROP_PROBE = DropSupport.CMD_FILE_DROP_PROBE;

	// -- State keys --

	/** State key of the list of the displayed nodes, in display order. */
	public static final String NODES = "nodes";

	/**
	 * Role of the node of a tree node in the headless projection, which holds the operable controls
	 * of the node's content, see {@link #scriptingItems()}.
	 */
	public static final String ITEM_NODE = "node";

	/** State key telling that the tree is narrowed to the hits of a search, see {@link #setFiltered(boolean)}. */
	public static final String FILTERED = "filtered";

	/** @see #setSelectionMode(SelectionMode) */
	private static final String SELECTION_MODE = "selectionMode";

	/** @see ContextMenuSupport#REPORTS_CONTEXT_MENU */
	private static final String REPORTS_CONTEXT_MENU = ContextMenuSupport.REPORTS_CONTEXT_MENU;

	/**
	 * State key telling the client whether the tree opens a context menu of its own on a node, see
	 * {@link #setContextMenuProvider(ContextMenuProvider)}. The gesture then ends at the tree instead
	 * of reaching an enclosing menu.
	 */
	private static final String OWN_CONTEXT_MENU = "ownContextMenu";

	/** @see DropSupport#DRAG_ENABLED */
	private static final String DRAG_ENABLED = DropSupport.DRAG_ENABLED;

	/** @see DropSupport#DRAG_KIND */
	private static final String DRAG_KIND = DropSupport.DRAG_KIND;

	/** @see DropSupport#DROP_VERDICTS */
	private static final String DROP_VERDICTS = DropSupport.DROP_VERDICTS;

	/** @see DropSupport#FILE_DROP_VERDICTS */
	private static final String FILE_DROP_VERDICTS = DropSupport.FILE_DROP_VERDICTS;

	// -- Node state keys (used in {@link #addNodeState}) --

	/** Node state key of the id the client sends back with a gesture on that node. */
	public static final String NODE_ID = "id";

	/**
	 * Key of the business identity of a node in the headless projection of the {@link #NODES}, see
	 * {@link #scriptingScalarState(ProjectionMode)}.
	 */
	public static final String NODE_KEY = ScriptingModelKey.KEY;

	/** Nesting depth (0 for top-level visible nodes). */
	private static final String NODE_DEPTH = "depth";

	/** Whether the node has children and can be expanded. */
	private static final String NODE_EXPANDABLE = "expandable";

	/** Whether the node is currently expanded. */
	private static final String NODE_EXPANDED = "expanded";

	/** Whether the node is a leaf (no children). */
	private static final String NODE_LEAF = "leaf";

	/** Whether the node is currently loading children. */
	private static final String NODE_LOADING = "loading";

	/** Whether the node is selected. */
	public static final String NODE_SELECTED = "selected";

	/** The child {@link ReactControl} rendering the node content. */
	private static final String NODE_CONTENT = "content";

	/**
	 * Whether the node may be dragged, present while the nodes are
	 * {@link #setDragSource(String, Predicate) draggable} at all.
	 */
	private static final String NODE_DRAGGABLE = "draggable";

	/**
	 * Present with the value {@code true} on a node the selection model does not
	 * {@link SelectionModel#isSelectable(Object) let be selected}.
	 */
	public static final String NODE_LOCKED = "locked";

	// -- Nested interfaces --

	/**
	 * Provider for opening context menus on tree nodes.
	 */
	@FunctionalInterface
	public interface ContextMenuProvider {
		/**
		 * Opens a context menu for the given node at the specified coordinates.
		 *
		 * @param tree
		 *        The tree control.
		 * @param node
		 *        The node that was right-clicked.
		 * @param x
		 *        The client X coordinate.
		 * @param y
		 *        The client Y coordinate.
		 */
		void openContextMenu(ReactTreeControl tree, Object node, int x, int y);
	}

	/**
	 * Notified when a node is activated: opened by a double-click, or by {@code Enter} while it
	 * carries the keyboard focus.
	 */
	@FunctionalInterface
	public interface ActivationHandler {

		/**
		 * Called after the activated node became the tree's selection.
		 *
		 * @param node
		 *        The activated node, as the tree model holds it.
		 * @throws TopLogicException
		 *         If the reaction fails in a way the user can act on; reported to the client (and
		 *         to a scripted replay).
		 */
		void nodeActivated(Object node);
	}

	// -- Fields --

	private TreeUIModel<Object> _treeModel;

	@SuppressWarnings("rawtypes")
	private SelectionModel _selectionModel;

	private final ReactControlProvider _contentProvider;

	private SelectionMode _selectionMode = SelectionMode.SINGLE;

	/** Whether nodes may be dragged at all. */
	private boolean _dragEnabled;

	/** The kind of a drag of nodes, {@code null} for a drag without a kind. */
	private String _dragKind;

	/**
	 * Which business objects may be dragged while {@link #_dragEnabled} is set, {@code null} when
	 * every node may be.
	 */
	private Predicate<Object> _draggable;

	/** The drop protocol shared with every control accepting drops. */
	private final DropSupport _dropSupport = new DropSupport(this);

	/** The nodes as the drop rules see them. */
	private final DropTreeNavigation<Object> _navigation = new Navigation();

	private ContextMenuProvider _contextMenuProvider;

	/** Tells an enclosing context menu the node it is opened on. */
	private final ContextMenuSupport _contextMenuSupport;

	/** What a node activation runs, {@code null} for a tree whose nodes cannot be opened. */
	private ActivationHandler _activationHandler;

	/** Index into the flat visible node list of the last anchor-setting click, or -1. */
	private int _selectionAnchor = -1;

	/**
	 * State: the node carrying the keyboard cursor, a map with {@link #CURSOR_NODE},
	 * {@link #CURSOR_REVISION} and {@link #CURSOR_GAP}. Absent until a node has the cursor.
	 *
	 * <p>
	 * The client moves the cursor of a gesture itself, ahead of the answer of the server. It takes the
	 * cursor from this state when it begins to display the tree, also at another place of the page,
	 * and whenever the revision changes.
	 * </p>
	 */
	public static final String CURSOR = "cursor";

	/** Key in {@link #CURSOR}: the {@link #NODE_ID} of the node. */
	public static final String CURSOR_NODE = "node";

	/**
	 * Key in {@link #CURSOR}: a number that differs each time the server selects a node, and stays
	 * when the user moves the cursor.
	 */
	public static final String CURSOR_REVISION = "revision";

	/**
	 * Key in {@link #CURSOR}: while the node is not displayed, the index of the displayed node behind
	 * the gap it has left, where the keyboard navigation continues; the number of displayed nodes for
	 * a gap at the end. Absent while the node is displayed.
	 */
	public static final String CURSOR_GAP = "gap";

	/** Whether the last anchor-setting action was an add or remove. */
	private boolean _anchorAdded = true;

	/**
	 * Ids of the displayed nodes, the {@link #NODE_ID} the client sends back with a gesture on a
	 * node; a node keeps its id while it is displayed or among the {@link #_hiddenSelection}.
	 */
	private final ObjectIdIndex _nodeIds = new ObjectIdIndex(() -> getReactContext().allocateId());

	/**
	 * The nodes that were displayed as selected, are still selected, and are not displayed now. They
	 * keep their ids, by which the client recognizes a node displayed again.
	 */
	private Set<Object> _hiddenSelection = new LinkedHashSet<>();

	/**
	 * The selected nodes the client knows as such, or selects by itself: those displayed last, the
	 * {@link #_hiddenSelection} and the ones of the running gesture. A displayed selected node beyond
	 * them was selected by the server and takes the {@link #CURSOR}.
	 */
	private Set<Object> _knownSelection = new HashSet<>();

	/** The value of {@link #CURSOR_REVISION} sent last. */
	private int _cursorRevision;

	/** The node carrying the keyboard cursor, or having it when it was hidden; {@code null} for none. */
	private Object _cursor;

	/** The value of {@link #CURSOR_GAP}, {@code -1} while the {@link #_cursor} is displayed. */
	private int _cursorGap = -1;

	/** The nodes displayed last, in their order. */
	private List<Object> _displayedNodes = List.of();

	/** @see #objectIdentities() */
	private final NodeIdentities _identities = new NodeIdentities();

	/** Cache of content controls for visible nodes. Keyed by node object. */
	private final Map<Object, ReactControl> _nodeControlCache = new LinkedHashMap<>();

	/**
	 * Creates a new {@link ReactTreeControl}.
	 *
	 * @param treeModel
	 *        The tree model providing structure and expansion state.
	 * @param selectionModel
	 *        The selection model.
	 * @param contentProvider
	 *        Provider for creating node content controls. It is called with the business object a
	 *        node stands for, see {@link TreeUIModel#getBusinessObject(Object)}.
	 */
	@SuppressWarnings("unchecked")
	public ReactTreeControl(ReactContext context, TreeUIModel<?> treeModel, SelectionModel<?> selectionModel,
			ReactControlProvider contentProvider) {
		super(context, null, "TLTreeView");
		_treeModel = (TreeUIModel<Object>) treeModel;
		_selectionModel = selectionModel;
		_contentProvider = contentProvider;
		_contextMenuSupport = new ContextMenuSupport(context);

		putState(REPORTS_CONTEXT_MENU, Boolean.valueOf(_contextMenuSupport.isEnclosed()));
		setSelectionMode(_selectionMode);
		putState(DRAG_ENABLED, Boolean.FALSE);
		refreshDropTarget();
		buildFullState();
	}

	/**
	 * Sets whether the user may select one node at a time, or any number of them.
	 *
	 * @param mode
	 *        The selection mode, {@link SelectionMode#SINGLE} by default.
	 */
	public void setSelectionMode(SelectionMode mode) {
		_selectionMode = mode;
		putState(SELECTION_MODE, mode.getExternalName());
	}

	/**
	 * Sets whether the displayed tree is narrowed to the hits of a search.
	 *
	 * <p>
	 * A tree without nodes then says that nothing matches, instead of that there are no entries.
	 * </p>
	 *
	 * @param filtered
	 *        Whether the tree is narrowed, {@code false} by default.
	 */
	public void setFiltered(boolean filtered) {
		putState(FILTERED, Boolean.valueOf(filtered));
	}

	/**
	 * Whether more than one node may be selected at a time.
	 */
	private boolean multiSelection() {
		return _selectionMode == SelectionMode.MULTI;
	}

	/**
	 * Replaces the tree model and rebuilds the control state.
	 *
	 * <p>
	 * A node that stands for the same object at the same place as a node of the former model takes
	 * over its id and the {@link #CURSOR}.
	 * </p>
	 *
	 * @param treeModel
	 *        The new tree model.
	 */
	@SuppressWarnings("unchecked")
	public void setTreeModel(TreeUIModel<?> treeModel) {
		TreeUIModel<Object> formerModel = _treeModel;
		_treeModel = (TreeUIModel<Object>) treeModel;
		cleanupNodeControls();
		Map<Object, Object> replacements = replacements(formerModel);
		takePlaces(replacements);
		buildFullState();
		// The owner of the selection expresses it on the nodes of the new model afterwards, which is no
		// selection of other nodes.
		for (Object selected : _selectionModel.getSelection()) {
			Object replacement = replacements.get(selected);
			if (replacement != null) {
				_knownSelection.add(replacement);
			}
		}
	}

	/**
	 * The displayed nodes that stand for the same objects at the same places as nodes of the given
	 * former model known to the client, by those nodes.
	 */
	private Map<Object, Object> replacements(TreeUIModel<Object> formerModel) {
		Map<List<Object>, Object> nodes = new HashMap<>();
		for (Object node : collectVisibleNodes()) {
			nodes.putIfAbsent(place(_treeModel, node), node);
		}

		Set<Object> formerNodes = new LinkedHashSet<>(_displayedNodes);
		formerNodes.addAll(_hiddenSelection);
		if (_cursor != null) {
			formerNodes.add(_cursor);
		}
		Map<Object, Object> result = new HashMap<>();
		for (Object formerNode : formerNodes) {
			Object node = nodes.remove(place(formerModel, formerNode));
			if (node != null && !node.equals(formerNode)) {
				result.put(formerNode, node);
			}
		}
		return result;
	}

	/** The business objects of the given node and the nodes above it, up to the root. */
	private static List<Object> place(TreeUIModel<Object> model, Object node) {
		List<Object> result = new ArrayList<>();
		for (Object current = node; current != null; current = model.getParent(current)) {
			result.add(model.getBusinessObject(current));
		}
		return result;
	}

	/** Lets the replacing nodes take the places of the replaced ones in what is known of the display. */
	private void takePlaces(Map<Object, Object> replacements) {
		_nodeIds.replace(replacements);
		_displayedNodes = new ArrayList<>(_displayedNodes);
		_displayedNodes.replaceAll(node -> replacements.getOrDefault(node, node));
		if (_cursor != null) {
			_cursor = replacements.getOrDefault(_cursor, _cursor);
		}
	}

	/**
	 * Replaces the selection model and rebuilds the control state.
	 *
	 * @param selectionModel
	 *        The new selection model.
	 */
	public void setSelectionModel(SelectionModel<?> selectionModel) {
		_selectionModel = selectionModel;
		buildFullState();
	}

	/**
	 * Makes the nodes draggable as drags of the given kind.
	 *
	 * <p>
	 * Dragging a selected node drags the whole selection, an unselected node drags itself. What a
	 * receiving {@link DropTarget} gets are the business objects of the nodes; the kind is what it
	 * accepts the drop by.
	 * </p>
	 *
	 * <p>
	 * A node whose business object the given predicate refuses offers no drag, and a drag of a
	 * selection including such a node is refused as a whole (see
	 * {@link DragSourceControl#isDraggable(Object)}).
	 * </p>
	 *
	 * @param dragKind
	 *        The {@link #dragKind() kind} of a drag, {@code null} for a drag without a kind.
	 * @param draggable
	 *        Which business objects may be dragged, {@code null} for all of them. Asked whenever
	 *        nodes are rendered; when its answer changes for other reasons, call
	 *        {@link #refreshDragSource()}.
	 *
	 * @see #setDragEnabled(boolean)
	 */
	public void setDragSource(String dragKind, Predicate<Object> draggable) {
		Object update = beginUpdate();
		try {
			_dragKind = dragKind;
			_draggable = draggable;
			putState(DRAG_KIND, dragKind);
			setDragEnabled(true);
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * Switches dragging of nodes on or off, keeping the kind and the predicate given to
	 * {@link #setDragSource(String, Predicate)}.
	 */
	public void setDragEnabled(boolean enabled) {
		Object update = beginUpdate();
		try {
			_dragEnabled = enabled;
			putState(DRAG_ENABLED, Boolean.valueOf(enabled));
			buildFullState();
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * Asks the {@link #setDragSource(String, Predicate) draggable predicate} again for the displayed
	 * nodes, after its answer may have changed.
	 */
	public void refreshDragSource() {
		buildFullState();
	}

	/**
	 * Makes the tree accept a drop of the objects the given target accepts, and applies such a drop
	 * through it.
	 *
	 * @param dropTarget
	 *        What dropped objects are done with, or {@code null} to accept no drop again.
	 */
	public void setDropTarget(DropTarget dropTarget) {
		_dropSupport.setTarget(dropTarget);
		refreshDropTarget();
	}

	/**
	 * Announces the {@link DropTarget#acceptedKinds() accepted kinds}, the
	 * {@link DropTarget#dropModes() modes} of the drop operations and the
	 * {@link DropTarget#fileDrops() file drops} to the client again, after the
	 * {@link #setDropTarget(DropTarget) drop target's} answers changed.
	 */
	public void refreshDropTarget() {
		Object update = beginUpdate();
		try {
			_dropSupport.targetState().forEach(this::putState);
		} finally {
			commitUpdate(update);
		}
	}

	/**
	 * Sets the provider opening a context menu of the tree's own on a node.
	 *
	 * <p>
	 * Such a menu takes the place of an enclosing one on the nodes of the tree.
	 * </p>
	 *
	 * @param provider
	 *        The provider to call, {@code null} for a tree without a menu of its own.
	 */
	public void setContextMenuProvider(ContextMenuProvider provider) {
		_contextMenuProvider = provider;
		putState(OWN_CONTEXT_MENU, Boolean.valueOf(provider != null));
	}

	/**
	 * Sets what an enclosing context menu opened on a node acts on.
	 *
	 * @param targets
	 *        Computes the {@link ContextMenuTarget} from a node of the tree model, {@code null} for a
	 *        menu acting on the business object of the node alone.
	 *
	 * @see ContextMenuSupport#setTargets(Function)
	 */
	public void setContextMenuTargets(Function<Object, ContextMenuTarget> targets) {
		_contextMenuSupport.setTargets(targets);
	}

	/**
	 * Sets what a node activation runs, replacing any handler set before.
	 *
	 * <p>
	 * The handler is called with the activated node, after that node became the tree's selection.
	 * Without one, a double-click and {@code Enter} select the node and do nothing further.
	 * </p>
	 *
	 * @param handler
	 *        The handler to call, {@code null} to make the nodes unopenable again.
	 */
	public void setActivationHandler(ActivationHandler handler) {
		_activationHandler = handler;
	}

	/**
	 * Removes the cached content control for the given node.
	 *
	 * <p>
	 * The next {@link #updateVisibleState()} call will recreate the control with current data.
	 * All other cached controls remain untouched.
	 * </p>
	 *
	 * @param node
	 *        The tree node whose content control should be invalidated.
	 */
	public void invalidateNodeControl(Object node) {
		ReactControl control = _nodeControlCache.remove(node);
		if (control != null) {
			control.cleanupTree();
		}
	}

	/**
	 * Rebuilds the visible node state from the current tree model.
	 *
	 * <p>
	 * Reuses cached content controls where available. Controls for nodes that are no longer
	 * visible (e.g. deleted or collapsed) are automatically removed from the cache. Controls
	 * that were previously invalidated via {@link #invalidateNodeControl(Object)} are recreated.
	 * </p>
	 */
	public void updateVisibleState() {
		buildFullState();
	}

	/**
	 * Takes the nodes out of the selection that the selection model does not
	 * {@link SelectionModel#isSelectable(Object) let be selected} any more.
	 *
	 * <p>
	 * To be called when the answer of the selection model for a node may have changed, by the owner of
	 * a tree whose selection nothing else keeps up to date.
	 * </p>
	 */
	@SuppressWarnings("unchecked")
	public void dropLockedNodes() {
		Set<Object> kept = new LinkedHashSet<>(_selectionModel.getSelection());
		if (kept.removeIf(node -> !_selectionModel.isSelectable(node))) {
			_selectionModel.setSelection(kept);
			buildFullState();
		}
	}

	// -- Rendering --

	@Override
	protected void onBeforeWrite() {
		super.onBeforeWrite();
		if (_nodeControlCache.isEmpty()) {
			// After a detach/reattach cycle, _nodeControlCache was cleared by cleanupNodeControls()
			// but _reactState still has stale node references. Rebuild the cache and state from the
			// tree model. State written while rendering is part of the rendered output, so
			// putState() stores locally without sending a PatchEvent.
			buildFullState();
		}
	}

	// -- State building --

	/**
	 * Builds the state of the visible nodes and disposes the controls of the others. The state is
	 * complete even if one of them fails to be disposed.
	 */
	private void buildFullState() {
		TeardownScope.run(this::replaceFullState);
	}

	private void replaceFullState() {
		// Collect the new set of visible nodes and build their state.
		List<Map<String, Object>> nodeStates = new ArrayList<>();
		Set<Object> newVisibleNodes = new LinkedHashSet<>();
		Object root = _treeModel.getRoot();
		if (_treeModel.isRootVisible()) {
			newVisibleNodes.add(root);
			addNodeState(nodeStates, root, 0);
		}
		if (!_treeModel.isRootVisible() || _treeModel.isExpanded(root)) {
			addChildStates(nodeStates, root, _treeModel.isRootVisible() ? 1 : 0, newVisibleNodes);
		}

		// Remove controls for nodes that are no longer visible.
		List<Object> toRemove = new ArrayList<>();
		for (Object cachedNode : _nodeControlCache.keySet()) {
			if (!newVisibleNodes.contains(cachedNode)) {
				toRemove.add(cachedNode);
			}
		}
		for (Object node : toRemove) {
			ReactControl control = _nodeControlCache.remove(node);
			if (control != null) {
				control.cleanupTree();
			}
		}
		_hiddenSelection = hiddenSelection(newVisibleNodes);
		// Other nodes no longer displayed lose their ids.
		List<Object> identified = new ArrayList<>(newVisibleNodes);
		identified.addAll(_hiddenSelection);
		if (_cursor != null && !newVisibleNodes.contains(_cursor) && !_hiddenSelection.contains(_cursor)) {
			// Displayed again, it has the cursor again.
			identified.add(_cursor);
		}
		_nodeIds.setObjects(identified);

		Object token = beginUpdate();
		putState(NODES, nodeStates);
		updateCursor(newVisibleNodes);
		commitUpdate(token);
	}

	/**
	 * Gives the keyboard cursor to the first of the given displayed nodes that is selected if the
	 * server has selected a node since they were displayed last. A range starts there, too. Otherwise
	 * the cursor stays at its node, or at the gap the node has left.
	 */
	@SuppressWarnings("unchecked")
	private void updateCursor(Set<Object> visibleNodes) {
		List<Object> nodes = new ArrayList<>(visibleNodes);
		_cursorGap = _cursor == null || visibleNodes.contains(_cursor) ? -1 : cursorGap(nodes);
		if (_selectionAnchor >= 0) {
			// The range starts at the same node, also when other nodes are displayed before it.
			_selectionAnchor =
				_selectionAnchor < _displayedNodes.size() ? nodes.indexOf(_displayedNodes.get(_selectionAnchor)) : -1;
		}
		_displayedNodes = nodes;

		List<Object> selected = visibleNodes.stream().filter(_selectionModel::isSelected).toList();
		if (!_knownSelection.containsAll(selected)) {
			Object node = selected.get(0);
			_cursorRevision++;
			setCursor(node);
			_selectionAnchor = nodes.indexOf(node);
			_anchorAdded = true;
		}
		putCursor();
		_knownSelection = new HashSet<>(selected);
		_knownSelection.addAll(_hiddenSelection);
	}

	/**
	 * The index among the given nodes of the first one that was displayed behind the
	 * {@link #_cursor}, which is not among them. Without one, the index behind the last node that was
	 * displayed before it.
	 */
	private int cursorGap(List<Object> nodes) {
		int former = _cursorGap >= 0 ? _cursorGap : _displayedNodes.indexOf(_cursor);
		Map<Object, Integer> indexes = new HashMap<>();
		for (Object node : nodes) {
			indexes.put(node, Integer.valueOf(indexes.size()));
		}
		for (int n = Math.max(former, 0); n < _displayedNodes.size(); n++) {
			Integer behind = indexes.get(_displayedNodes.get(n));
			if (behind != null) {
				return behind.intValue();
			}
		}
		for (int n = former - 1; n >= 0; n--) {
			Integer before = indexes.get(_displayedNodes.get(n));
			if (before != null) {
				return before.intValue() + 1;
			}
		}
		return 0;
	}

	/** Notes that the user has moved the keyboard cursor to the given displayed node. */
	private void setCursor(Object node) {
		_cursor = node;
		_cursorGap = -1;
	}

	private void putCursor() {
		if (_cursor == null) {
			return;
		}
		Map<String, Object> cursor = new HashMap<>();
		cursor.put(CURSOR_NODE, nodeId(_cursor));
		cursor.put(CURSOR_REVISION, Integer.valueOf(_cursorRevision));
		if (_cursorGap >= 0) {
			cursor.put(CURSOR_GAP, Integer.valueOf(_cursorGap));
		}
		putStateIfChanged(CURSOR, cursor);
	}

	/** The new value of {@link #_hiddenSelection} when the given nodes are displayed. */
	private Set<Object> hiddenSelection(Set<Object> visibleNodes) {
		Set<Object> result = new LinkedHashSet<>();
		for (Object node : _selectionModel.getSelection()) {
			if (_nodeIds.contains(node) && !visibleNodes.contains(node)) {
				result.add(node);
			}
		}
		return result;
	}

	private void addChildStates(List<Map<String, Object>> nodeStates, Object parent, int depth,
			Set<Object> visibleNodes) {
		for (Object child : _treeModel.getChildren(parent)) {
			visibleNodes.add(child);
			addNodeState(nodeStates, child, depth);
			if (_treeModel.isExpanded(child)) {
				addChildStates(nodeStates, child, depth + 1, visibleNodes);
			}
		}
	}

	@SuppressWarnings("unchecked")
	private void addNodeState(List<Map<String, Object>> nodeStates, Object node, int depth) {
		boolean hasChildren = !_treeModel.isLeaf(node);
		boolean expanded = hasChildren && _treeModel.isExpanded(node);

		ReactControl contentControl = getOrCreateNodeControl(node);

		Map<String, Object> nodeState = new LinkedHashMap<>();
		nodeState.put(NODE_ID, nodeId(node));
		nodeState.put(NODE_DEPTH, Integer.valueOf(depth));
		nodeState.put(NODE_EXPANDABLE, Boolean.valueOf(hasChildren));
		nodeState.put(NODE_EXPANDED, Boolean.valueOf(expanded));
		nodeState.put(NODE_LEAF, Boolean.valueOf(_treeModel.isLeaf(node)));
		nodeState.put(NODE_LOADING, Boolean.FALSE);
		nodeState.put(NODE_SELECTED, Boolean.valueOf(_selectionModel.isSelected(node)));
		nodeState.put(NODE_CONTENT, contentControl);
		if (_dragEnabled) {
			nodeState.put(NODE_DRAGGABLE, Boolean.valueOf(isDraggable(_treeModel.getBusinessObject(node))));
		}
		addLocked(nodeState, node);

		nodeStates.add(nodeState);
	}

	@SuppressWarnings("unchecked")
	private void addLocked(Map<String, Object> nodeState, Object node) {
		if (!_selectionModel.isSelectable(node)) {
			nodeState.put(NODE_LOCKED, Boolean.TRUE);
		}
	}

	private ReactControl getOrCreateNodeControl(Object node) {
		ReactControl control = _nodeControlCache.get(node);
		if (control == null) {
			control = _contentProvider.createControl(getReactContext(), _treeModel.getBusinessObject(node));
			_nodeControlCache.put(node, control);
		}
		return control;
	}

	/**
	 * The children of the tree without the content controls of its nodes, which are the controls
	 * of its {@link #scriptingItems() items}.
	 */
	@Override
	public List<ReactControl> scriptingChildren() {
		List<ReactControl> children = super.scriptingChildren();
		if (_nodeControlCache.isEmpty()) {
			return children;
		}
		Set<ReactControl> contents = Collections.newSetFromMap(new IdentityHashMap<>());
		contents.addAll(_nodeControlCache.values());
		List<ReactControl> result = new ArrayList<>(children.size());
		for (ReactControl child : children) {
			if (!contents.contains(child)) {
				result.add(child);
			}
		}
		return result;
	}

	/**
	 * The displayed nodes with their content controls, as items of the role {@link #ITEM_NODE}.
	 *
	 * <p>
	 * The projected {@link #NODES} identify each node with the label of its object, so the
	 * projection shows the content of a node only where the user can operate it - a link, a button
	 * -, addressed under the node by its {@link #NODE_ID}, e.g. {@code treeView/node[v12]/...}.
	 * </p>
	 */
	@Override
	public List<ScriptingItem> scriptingItems() {
		if (_nodeControlCache.isEmpty()) {
			return List.of();
		}
		List<ScriptingItem> result = new ArrayList<>();
		for (Object node : collectVisibleNodes()) {
			ReactControl content = _nodeControlCache.get(node);
			if (content != null) {
				result.add(new ScriptingItem(ITEM_NODE, nodeId(node), _treeModel.getBusinessObject(node),
					List.of(content)));
			}
		}
		return result;
	}

	/**
	 * Adds an agent-facing {@link #NODES} projection to the headless state.
	 *
	 * <p>
	 * The regular {@link #NODES} state holds the content <em>controls</em> of the nodes, so it is
	 * left out of the projection, which omits control-bearing state; the content controls are
	 * projected as {@link #scriptingItems() items} where the user can operate them. Here each displayed node is projected in display order with
	 * its {@link #NODE_DEPTH}, {@link #NODE_EXPANDABLE}, {@link #NODE_EXPANDED},
	 * {@link #NODE_SELECTED}, {@link #NODE_LOCKED} and its identity: in {@link ProjectionMode#AGENT} the {@link #NODE_ID}
	 * the commands take the node by, with the label of its object; in {@link ProjectionMode#KEY} the
	 * {@link #NODE_KEY business identity} of its object, or its {@link #NODE_ID} if the object has
	 * none. See
	 * {@link ScriptingModelKey#putIdentity(Map, ProjectionMode, ObjectIdentities, Object, Object, String, Object)}.
	 * </p>
	 */
	@Override
	public Map<String, Object> scriptingScalarState(ProjectionMode mode) {
		Map<String, Object> result = super.scriptingScalarState(mode);
		List<Map<String, Object>> nodes = new ArrayList<>();
		Map<Object, Integer> depths = new HashMap<>();
		for (Object node : collectVisibleNodes()) {
			Object parent = _treeModel.getParent(node);
			Integer parentDepth = parent == null ? null : depths.get(parent);
			int depth = parentDepth == null ? 0 : parentDepth.intValue() + 1;
			depths.put(node, Integer.valueOf(depth));

			Map<String, Object> nodeState = new LinkedHashMap<>();
			ScriptingModelKey.putIdentity(nodeState, mode, objectIdentities(), null,
				_treeModel.getBusinessObject(node), NODE_ID, nodeId(node));
			boolean hasChildren = !_treeModel.isLeaf(node);
			nodeState.put(NODE_DEPTH, Integer.valueOf(depth));
			nodeState.put(NODE_EXPANDABLE, Boolean.valueOf(hasChildren));
			nodeState.put(NODE_EXPANDED, Boolean.valueOf(hasChildren && _treeModel.isExpanded(node)));
			nodeState.put(NODE_SELECTED, Boolean.valueOf(_selectionModel.isSelected(node)));
			addLocked(nodeState, node);
			nodes.add(nodeState);
		}
		result.put(NODES, nodes);
		return result;
	}

	/**
	 * The id of the given displayed node, allocated when the node is first displayed.
	 */
	private String nodeId(Object node) {
		return _nodeIds.add(node);
	}

	/**
	 * The displayed node with the given id, {@code null} if no displayed node has it.
	 */
	private Object findNodeById(String nodeId) {
		Object node = nodeId == null ? null : _nodeIds.objectOf(nodeId);
		return _hiddenSelection.contains(node) ? null : node;
	}

	/**
	 * The identities of the displayed nodes: the {@link #NODE_ID} the commands take a node by, and
	 * the global business key of the node's object.
	 *
	 * <p>
	 * An id names a node, not its object: an object the tree displays at two places has two ids.
	 * A key naming the object resolves to the first displayed node of that object in display
	 * order - the topmost one; any other node of the object is named by the list of the objects on
	 * its path, see {@link PathIdentities}. A key resolves only to a displayed node, one whose ancestors are all
	 * expanded; resolving it expands nothing.
	 * </p>
	 *
	 * @see com.top_logic.layout.react.control.identity.DisplayedObjectId
	 */
	@Override
	public ObjectIdentities objectIdentities() {
		return _identities;
	}

	/**
	 * {@link ObjectIdentities} of the displayed nodes over {@link ReactTreeControl#_nodeIds}, see
	 * {@link ReactTreeControl#objectIdentities()}.
	 */
	private final class NodeIdentities extends PathIdentities {

		/**
		 * The business object of the displayed node with the given id.
		 */
		@Override
		public Object objectOf(String id) {
			Object node = findNodeById(id);
			return node == null ? null : _treeModel.getBusinessObject(node);
		}

		/**
		 * The id of the first displayed node, in display order, that stands for the given business
		 * object.
		 */
		@Override
		public String idOf(Object object) {
			if (object == null) {
				return null;
			}
			for (Object node : collectVisibleNodes()) {
				if (object.equals(_treeModel.getBusinessObject(node))) {
					return nodeId(node);
				}
			}
			return null;
		}

		@Override
		protected List<?> pathOf(String id) {
			return path(findNodeById(id));
		}

		@Override
		protected String idOfPath(List<?> path) {
			for (Object node : collectVisibleNodes()) {
				if (path.equals(path(node))) {
					return nodeId(node);
				}
			}
			return null;
		}

	}

	/**
	 * Collects the flat list of visible nodes in order.
	 */
	private List<Object> collectVisibleNodes() {
		List<Object> result = new ArrayList<>();
		Object root = _treeModel.getRoot();
		if (_treeModel.isRootVisible()) {
			result.add(root);
		}
		if (!_treeModel.isRootVisible() || _treeModel.isExpanded(root)) {
			collectVisibleNodesRecursive(root, result);
		}
		return result;
	}

	private void collectVisibleNodesRecursive(Object parent, List<Object> result) {
		for (Object child : _treeModel.getChildren(parent)) {
			result.add(child);
			if (_treeModel.isExpanded(child)) {
				collectVisibleNodesRecursive(child, result);
			}
		}
	}

	private void cleanupNodeControls() {
		for (ReactControl control : _nodeControlCache.values()) {
			control.cleanupTree();
		}
		_nodeControlCache.clear();
	}

	/**
	 * Also disposes the controls of nodes that are currently collapsed or scrolled out: only the
	 * rendered nodes are part of the state, the others are only reachable through the cache.
	 */
	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		cleanupNodeControls();
	}

	// -- Commands --

	/**
	 * Expands a tree node, loading children and prefetching grandchildren.
	 */
	@ReactCommandHandler(EXPAND_COMMAND)
	void handleExpand(ExpandNodeArguments args) {
		expand(findNodeById(args.getNodeId()));
	}

	private void expand(Object node) {
		if (node != null && !_treeModel.isLeaf(node) && !_treeModel.isExpanded(node)) {
			// A selected node that comes into view leaves the cursor where the user has it.
			_knownSelection.addAll(_selectionModel.getSelection());
			_treeModel.setExpanded(node, true);

			// Prefetch grandchildren: trigger getChildren on each child.
			for (Object child : _treeModel.getChildren(node)) {
				if (!_treeModel.isLeaf(child)) {
					// Access children to trigger lazy loading.
					_treeModel.getChildren(child);
				}
			}

			buildFullState();
		}
	}

	/**
	 * Collapses a tree node, removing its children from the visible list.
	 */
	@ReactCommandHandler(COLLAPSE_COMMAND)
	void handleCollapse(CollapseNodeArguments args) {
		collapse(findNodeById(args.getNodeId()));
	}

	private void collapse(Object node) {
		if (node != null && _treeModel.isExpanded(node)) {
			_treeModel.setExpanded(node, false);
			buildFullState();
		}
	}

	/**
	 * Selects a tree node. Supports single, toggle (Ctrl), and range (Shift) selection.
	 *
	 * <p>
	 * A click on a node that is not {@link SelectionModel#isSelectable(Object) selectable} leaves the
	 * selection as it is. The selection following the keyboard cursor onto such a node, see
	 * {@link SelectNodeArguments#isCursorMove()}, does not contain the node.
	 * </p>
	 */
	@ReactCommandHandler(SELECT_COMMAND)
	void handleSelect(SelectNodeArguments args) {
		select(findNodeById(args.getNodeId()), args.isCtrlKey(), args.isShiftKey(), args.isCursorMove());
	}

	private void select(Object node, boolean ctrlKey, boolean shiftKey, boolean cursorMove) {
		if (node == null) {
			return;
		}
		setCursor(node);
		boolean selectable = _selectionModel.isSelectable(node);
		if (!selectable && !cursorMove) {
			putCursor();
			return;
		}

		Set<Object> selection = clickSelection(node, ctrlKey, shiftKey, cursorMove);
		changeSelection(selection, node, retried -> select(retried, ctrlKey, shiftKey, cursorMove));

		if (multiSelection() && !(shiftKey && _selectionAnchor >= 0)) {
			// A click without a range sets the anchor - a toggle to the side it toggled the node to.
			_anchorAdded = !selectable || selection.contains(node);
			_selectionAnchor = collectVisibleNodes().indexOf(node);
		} else if (multiSelection() && cursorMove) {
			// The range by the cursor selects its nodes, whatever the click setting the anchor did.
			_anchorAdded = true;
		} else if (!multiSelection()) {
			_anchorAdded = true;
			_selectionAnchor = collectVisibleNodes().indexOf(node);
		}

		buildFullState();
	}

	/**
	 * The nodes a click on the given node selects, without changing the selection.
	 *
	 * <p>
	 * In {@link SelectionMode#MULTI}, a click with {@code Shift} adds the selectable nodes from the
	 * range anchor up to the clicked one to the selection - or takes them out of it, when the click
	 * setting the anchor took its node out -, a click with {@code Ctrl} toggles the clicked node,
	 * and a plain click selects the clicked node only. In {@link SelectionMode#SINGLE}, a click
	 * selects the clicked node only. A node that cannot be selected is never part of the result.
	 * </p>
	 *
	 * <p>
	 * The range following the keyboard cursor moved with {@code Shift} is the whole selection: it
	 * grows and shrinks with the cursor.
	 * </p>
	 *
	 * @param cursorMove
	 *        Whether the keyboard cursor moved to the node, see
	 *        {@link SelectNodeArguments#isCursorMove()}.
	 */
	@SuppressWarnings("unchecked")
	private Set<Object> clickSelection(Object node, boolean ctrlKey, boolean shiftKey, boolean cursorMove) {
		Set<Object> nodeOnly = _selectionModel.isSelectable(node) ? Set.of(node) : Set.of();
		if (!multiSelection()) {
			return nodeOnly;
		}
		if (shiftKey && _selectionAnchor >= 0) {
			Set<Object> result = cursorMove ? new LinkedHashSet<>() : new LinkedHashSet<>(_selectionModel.getSelection());
			List<Object> visibleNodes = collectVisibleNodes();
			int clickedIndex = visibleNodes.indexOf(node);
			if (clickedIndex >= 0) {
				int from = Math.min(_selectionAnchor, clickedIndex);
				int to = Math.min(Math.max(_selectionAnchor, clickedIndex), visibleNodes.size() - 1);
				for (int i = from; i <= to; i++) {
					Object rangeNode = visibleNodes.get(i);
					if (_selectionModel.isSelectable(rangeNode)) {
						if (cursorMove || _anchorAdded) {
							result.add(rangeNode);
						} else {
							result.remove(rangeNode);
						}
					}
				}
			}
			return result;
		}
		if (ctrlKey) {
			Set<Object> result = new LinkedHashSet<>(_selectionModel.getSelection());
			if (!result.remove(node)) {
				result.add(node);
			}
			return result;
		}
		return nodeOnly;
	}

	/**
	 * Notes the node the user has moved the keyboard cursor to without selecting it.
	 */
	@ReactCommandHandler(value = MOVE_CURSOR_COMMAND, technical = true, params = {
		@ReactParam(name = CURSOR_NODE, required = true, description = "The ID of the node carrying the cursor.") })
	void handleMoveCursor(Map<String, Object> arguments) {
		Object node = findNodeById((String) arguments.get(CURSOR_NODE));
		if (node != null) {
			setCursor(node);
			putCursor();
		}
	}

	/**
	 * Activates a tree node: the node becomes the selection, and what
	 * {@link #setActivationHandler(ActivationHandler)} registered runs with it.
	 *
	 * <p>
	 * This is what a double-click on the node and {@code Enter} on the focused node send. An id
	 * naming no displayed node activates nothing.
	 * </p>
	 */
	@ReactCommandHandler(ACTIVATE_COMMAND)
	void handleActivate(ActivateNodeArguments args) {
		activate(findNodeById(args.getNodeId()));
	}

	/**
	 * Makes the given node the selection and runs the activation handler with it.
	 *
	 * <p>
	 * Where the selection asks about unsaved changes, the node is activated as a whole once they are
	 * saved or discarded.
	 * </p>
	 */
	private void activate(Object node) {
		if (node == null || !_selectionModel.isSelectable(node)) {
			return;
		}
		setCursor(node);
		// The node becomes the sole selection and the range anchor.
		changeSelection(Set.of(node), node, this::activate);
		_anchorAdded = true;
		_selectionAnchor = collectVisibleNodes().indexOf(node);
		buildFullState();

		ActivationHandler handler = _activationHandler;
		if (handler == null) {
			return;
		}
		handler.nodeActivated(node);
	}

	/**
	 * Applies the selection a gesture on the given node results in.
	 *
	 * <p>
	 * {@link SelectionModel#setSelection(Set)} replaces the selection in one step, so that a single
	 * {@link SelectionEvent} carries the new selection. Everything following the selection - a
	 * display, a command's executability, a channel the selection is written to - therefore moves
	 * straight from the former selection to the new one.
	 * </p>
	 *
	 * <p>
	 * What follows the selection may refuse it to ask about unsaved changes. Once they are saved or
	 * discarded, the gesture is repeated as a whole. The tree may have built its nodes anew then, so
	 * the node is found again by the objects on its path.
	 * </p>
	 *
	 * @param gesture
	 *        Repeats the gesture on the given node, {@code null} if it is no longer displayed.
	 */
	@SuppressWarnings("unchecked")
	private void changeSelection(Set<Object> selection, Object node, Consumer<Object> gesture) {
		List<Object> path = path(node);
		_knownSelection.addAll(selection);
		try {
			_selectionModel.setSelection(selection);
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(() -> gesture.accept(findNodeById(_identities.idOfPath(path))));
		}
	}


	/**
	 * Handles a request for a context menu on a tree node: opens the tree's
	 * {@link #setContextMenuProvider(ContextMenuProvider) own menu} at the given coordinates, or tells
	 * the enclosing menu, which is opened by a request of its own, the node.
	 */
	@ReactCommandHandler(CONTEXT_MENU_COMMAND)
	void handleContextMenu(ContextMenuArguments args) {
		openContextMenu(findNodeById(args.getNodeId()), args.getX(), args.getY());
	}

	private void openContextMenu(Object node, int x, int y) {
		if (node == null) {
			return;
		}
		if (_contextMenuProvider != null) {
			_contextMenuProvider.openContextMenu(this, node, x, y);
		} else {
			_contextMenuSupport.report(node, _treeModel.getBusinessObject(node));
		}
	}

	/**
	 * A context menu is requested on a node only where the tree or an element around it offers one.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (UploadArguments.COMMAND_NAME.equals(command)) {
			return _dropSupport.uploadState();
		}
		if (CONTEXT_MENU_COMMAND.equals(command) && _contextMenuProvider == null && !_contextMenuSupport.isEnclosed()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return super.scriptingCommandState(command);
	}

	// -- Drag and drop --

	@Override
	public boolean isDragEnabled() {
		return _dragEnabled;
	}

	@Override
	public String dragKind() {
		return _dragKind;
	}

	@Override
	public boolean isDraggable(Object object) {
		return _dragEnabled && (_draggable == null || _draggable.test(object));
	}

	@Override
	public List<DraggedObject> dragObjects(List<String> keys) {
		if (keys == null) {
			return List.of();
		}
		List<DraggedObject> result = new ArrayList<>(keys.size());
		for (String key : keys) {
			Object node = findNodeById(key);
			if (node != null) {
				result.add(new DraggedObject(path(node)));
			}
		}
		return result;
	}

	/**
	 * The selected nodes: the displayed ones in display order, followed by those that are currently
	 * hidden in a collapsed subtree.
	 */
	@Override
	public List<DraggedObject> dragSelection() {
		Set<?> selection = _selectionModel.getSelection();
		Set<Object> nodes = new LinkedHashSet<>();
		for (Object node : collectVisibleNodes()) {
			if (selection.contains(node)) {
				nodes.add(node);
			}
		}
		nodes.addAll(selection);
		List<DraggedObject> result = new ArrayList<>(nodes.size());
		for (Object node : nodes) {
			result.add(new DraggedObject(path(node)));
		}
		return result;
	}

	/**
	 * The business objects from the top-level node holding the given one down to the node itself. A
	 * hidden root is no top-level node and not part of the path.
	 */
	private List<Object> path(Object node) {
		LinkedList<Object> result = new LinkedList<>();
		for (Object current = node; current != null; current = _navigation.parent(current)) {
			result.addFirst(_treeModel.getBusinessObject(current));
		}
		return result;
	}

	/**
	 * Applies a drop the client made on this tree.
	 *
	 * <p>
	 * The node the drop names is resolved into the place the drop was made at (see
	 * {@link #dropPlace(String, DropZone)}), everything else is
	 * {@link DropSupport#drop(DropArguments, DropPlace.Resolver) shared} with every control accepting
	 * drops.
	 * </p>
	 */
	@ReactCommandHandler(CMD_DROP)
	void handleDrop(DropArguments args) {
		_dropSupport.drop(args, this::dropPlace);
	}

	/**
	 * Answers whether a drop right where a drag hovers would be accepted, without applying it.
	 *
	 * <p>
	 * The verdict is added to {@link #DROP_VERDICTS} under the {@link DropProbeArguments#getProbe()
	 * probe's identifier}, see {@link DropSupport#probe(DropProbeArguments, DropPlace.Resolver)}. The
	 * probe is technical: it is neither recorded nor offered as an action, and it never fails, since
	 * a refusal is its answer.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_DROP_PROBE, technical = true)
	void handleDropProbe(DropProbeArguments args) {
		putState(DROP_VERDICTS, _dropSupport.probe(args, this::dropPlace));
	}

	/**
	 * Answers whether files hovering this tree from outside the browser would be accepted, see
	 * {@link DropSupport#probeFiles(FileDropProbeArguments, DropPlace.Resolver)}.
	 */
	@ReactCommandHandler(value = CMD_FILE_DROP_PROBE, technical = true)
	void handleFileDropProbe(FileDropProbeArguments args) {
		putState(FILE_DROP_VERDICTS, _dropSupport.probeFiles(args, this::dropPlace));
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The upload is a drop of files on this tree, see
	 * {@link DropSupport#upload(Collection, DropPlace.Resolver)}.
	 * </p>
	 */
	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		_dropSupport.upload(parts, this::dropPlace);
		return null;
	}

	@Override
	public Class<? extends UploadArguments> uploadArgumentsType() {
		return DropUploadArguments.class;
	}

	/**
	 * The place of a drop made in the given zone of the node with the given client-side id, or
	 * beside the nodes.
	 *
	 * @return The place, {@code null} if the id names a node this tree no longer displays.
	 *
	 * @see DropPlace.Resolver#place(String, DropZone)
	 */
	private DropPlace dropPlace(String nodeId, DropZone zone) {
		if (nodeId == null) {
			return TreeDropPlace.beside(_navigation);
		}
		Object node = findNodeById(nodeId);
		if (node == null) {
			return null;
		}
		return new TreeDropPlace<>(_navigation, node, nodeId, zone);
	}

	/**
	 * The nodes of this tree as the {@link TreeDropPlace drop rules} see them: the top-level nodes
	 * are the root, where it is displayed, and its children otherwise.
	 */
	private final class Navigation implements DropTreeNavigation<Object> {

		@Override
		public List<?> topLevel() {
			Object root = _treeModel.getRoot();
			return _treeModel.isRootVisible() ? List.of(root) : children(root);
		}

		@Override
		public Object topLevelParent() {
			return _treeModel.isRootVisible() ? null : _treeModel.getBusinessObject(_treeModel.getRoot());
		}

		@Override
		public Object parent(Object node) {
			Object parent = _treeModel.getParent(node);
			if (parent == _treeModel.getRoot() && !_treeModel.isRootVisible()) {
				return null;
			}
			return parent;
		}

		@Override
		public List<?> children(Object node) {
			return _treeModel.isLeaf(node) ? List.of() : _treeModel.getChildren(node);
		}

		@Override
		public boolean isExpanded(Object node) {
			return _treeModel.isExpanded(node);
		}

		@Override
		public Object businessObject(Object node) {
			return _treeModel.getBusinessObject(node);
		}

	}

	/**
	 * The answer to a drop probe names a node by its client-side id and is only of use to the client
	 * rendering the drag, and who answers a request for a context menu only directs the gesture on
	 * the client, so both are left out of the headless projection. The {@link #CURSOR} is a position of
	 * the keyboard, not what the tree shows.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DROP_VERDICTS, FILE_DROP_VERDICTS,
			REPORTS_CONTEXT_MENU,
			OWN_CONTEXT_MENU, CURSOR);
	}

}
