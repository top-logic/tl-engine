/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ContextMenuArguments;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.control.tree.SelectNodeArguments;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.model.NodeLocator;
import com.top_logic.layout.view.model.ObservableTreeModel;
import com.top_logic.layout.view.model.TreeNodes;
import com.top_logic.layout.view.model.TreePlaces;
import com.top_logic.layout.view.model.TreeSelectionBinding;
import com.top_logic.layout.view.model.TreeSelectionDisplay;
import com.top_logic.mig.html.DefaultMultiSelectionModel;
import com.top_logic.mig.html.DefaultSingleSelectionModel;
import com.top_logic.mig.html.SelectionModel;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.table.Column;
import com.top_logic.table.Row;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.TreeStructure;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.TreeRowSource;

/**
 * Tests that the selection of a tree and a {@link ViewChannel} follow each other.
 *
 * <p>
 * What a display bound to the selection channel sees is the business object of the selected node,
 * the set of those objects while several nodes are selected, and nothing while none is - never the
 * tree nodes themselves. The other way round, an object another writer puts on the channel is
 * revealed and selected in the tree.
 * </p>
 *
 * <p>
 * The tree the test builds is a structure of strings: below the root the objects {@link #A},
 * {@link #B} and {@link #C}, and below {@link #A} the objects {@link #A1} and {@link #A2}.
 * </p>
 */
public class TestTreeSelectionBinding extends TestCase {

	/** The business object at the root of the test tree. */
	private static final String ROOT = "root";

	/** The business object of a node below the root. */
	private static final String A = "a";

	/** The business object of a node below the root. */
	private static final String B = "b";

	/** The business object of a node below the root. */
	private static final String C = "c";

	/** The business object of a node below {@link #A}. */
	private static final String A1 = "a1";

	/** The business object of a node below {@link #A}. */
	private static final String A2 = "a2";

	/** The business object of a node below {@link #B}. */
	private static final String B1 = "b1";

	/** An object the tree holds no node for. */
	private static final String FOREIGN = "foreign";

	/** The business object at the root of the tree another input builds. */
	private static final String OTHER_ROOT = "otherRoot";

	/** The business object of a node below {@link #OTHER_ROOT}. */
	private static final String D = "d";

	/** The children of each object, as the tree computes them. */
	private final Map<Object, List<Object>> _children = new HashMap<>();

	/** How often a child list was computed, to see which parts of the tree were touched. */
	private int _childListCalls;

	/** The objects whose rows cannot be selected in the table displaying the tree. */
	private final Set<Object> _locked = new HashSet<>();

	private DroppingViewChannel _channel;

	private DefaultTreeUINodeModel _tree;

	private ReactTreeControl _treeControl;

	private SelectionModel<Object> _selectionModel;

	private TreeSelectionBinding _binding;

	/** What the tree control reported to the context menu around it. */
	private ContextMenuTarget _menuTarget;

	/** The display the binding drives, the tree control or the table. */
	private TreeSelectionDisplay _selectionDisplay;

	/** The input the tree is built from, see {@link #observe(ObservableTreeModel.Display)}. */
	private ViewChannel _input;

	/** What displays the tree, told about its changes as the element owning the tree tells it. */
	private ObservableTreeModel.Display _treeDisplay;

	/** The table displaying the tree as its rows, {@code null} where a tree control displays it. */
	private DefaultTableView<Object> _tableView;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_channel = new DroppingViewChannel("selection");
		_input = new DefaultViewChannel("input");
		_children.put(ROOT, new ArrayList<>(List.of(A, B, C)));
		_children.put(A, new ArrayList<>(List.of(A1, A2)));
		_children.put(B, new ArrayList<>(List.of(B1)));
		_children.put(B1, new ArrayList<>(List.of("b1a")));
	}

	/**
	 * Tests that a context menu acts on the business objects of the selected nodes when it is opened
	 * on one of them, and on the object of the node alone otherwise, without changing the selection.
	 */
	public void testContextMenuTarget() {
		bind(true, NodeLocator.SEARCHING);
		Map<Object, String> ids = nodeIds();
		_channel.set(Set.of(A, B));

		requestMenu(ids.get(A));
		assertEquals(new ContextMenuTarget(A, Set.of(A, B)), _menuTarget);

		requestMenu(ids.get(C));
		assertEquals(ContextMenuTarget.only(C), _menuTarget);
		assertEquals(Set.of(A, B), _channel.get());

		_binding.dispose();
		requestMenu(ids.get(A));
		assertEquals("Without a selection channel, the node is the target.", ContextMenuTarget.only(A), _menuTarget);
	}

	/**
	 * Tests that a menu of the tree's own takes the place of the one around the tree.
	 */
	public void testOwnContextMenu() {
		bind(false, NodeLocator.SEARCHING);
		Map<Object, String> ids = nodeIds();
		List<Object> opened = new ArrayList<>();
		_treeControl.setContextMenuProvider(
			(tree, node, x, y) -> opened.add(((DefaultTreeUINode) node).getBusinessObject()));

		requestMenu(ids.get(B));

		assertEquals(List.of(B), opened);
		assertNull("The menu around the tree does not open.", _menuTarget);
	}

	/** Asks for a context menu on the node with the given id, as the client does. */
	private void requestMenu(String nodeId) {
		_treeControl.executeClientCommand(ReactTreeControl.CONTEXT_MENU_COMMAND, Map.of(
			ContextMenuArguments.NODE_ID, nodeId, ContextMenuArguments.X, 1, ContextMenuArguments.Y, 2));
	}

	/**
	 * Tests that the node a tree selecting a single node holds is written to the channel as its
	 * business object, and that giving the selection up clears the channel.
	 */
	public void testSingleSelection() {
		bind(false, NodeLocator.SEARCHING);

		_selectionModel.setSelected(node(A), true);
		assertEquals("The business object of the selected node is the selection.", A, _channel.get());

		_selectionModel.setSelected(node(B), true);
		assertEquals("Selecting another node replaces the value.", B, _channel.get());

		_selectionModel.clear();
		assertNull("Nothing is selected any more.", _channel.get());
	}

	/**
	 * Tests that a tree selecting any number of nodes writes one selected node as its business
	 * object, several as the set of their business objects, and none as nothing.
	 */
	public void testMultiSelection() {
		bind(true, NodeLocator.SEARCHING);

		_selectionModel.setSelected(node(A), true);
		assertEquals("A single selected node is its business object, as in a tree selecting one.",
			A, _channel.get());

		_selectionModel.setSelected(node(C), true);
		assertEquals("Several selected nodes are the set of their business objects.",
			Set.of(A, C), _channel.get());

		_selectionModel.setSelected(node(B), true);
		assertEquals(Set.of(A, B, C), _channel.get());

		_selectionModel.setSelected(node(A), false);
		assertEquals(Set.of(B, C), _channel.get());

		_selectionModel.setSelected(node(B), false);
		assertEquals("One node left of the selection is that object again.", C, _channel.get());

		_selectionModel.clear();
		assertNull("Nothing is selected any more.", _channel.get());
	}

	/**
	 * Tests that an object written to the channel is selected in the tree, and that the subtrees
	 * above its node are opened so that it is displayed.
	 */
	public void testChannelValueIsSelectedAndRevealed() {
		bind(false, NodeLocator.SEARCHING);
		assertFalse("The subtree the object hangs in is closed.", node(A).isExpanded());

		_channel.set(A1);

		assertEquals("The node of the object on the channel is the selection.",
			Set.of(node(A1)), _selectionModel.getSelection());
		assertTrue("The subtree the selected node hangs in is opened.", node(A).isExpanded());
		assertEquals("Applying the value does not write the channel back.", A1, _channel.get());
	}

	/**
	 * Tests that the node of an object written to the channel takes the keyboard cursor, also when
	 * another node was clicked before. Only then the client is told to move the cursor, which it moves
	 * itself for a click.
	 */
	public void testChannelValueTakesCursor() throws Exception {
		bind(false, NodeLocator.SEARCHING);
		click(nodeIds(), A, false);
		assertEquals(nodeIds().get(A), cursorNode());
		Object ofClick = cursor(ReactTreeControl.CURSOR_REVISION);

		_channel.set(C);
		assertEquals(nodeIds().get(C), cursorNode());
		assertFalse(ofClick.equals(cursor(ReactTreeControl.CURSOR_REVISION)));

		Object former = cursorNode();
		_channel.set(A1);
		assertFalse("The revealed node has the cursor.", former.equals(cursorNode()));
	}

	private Object cursorNode() throws Exception {
		return cursor(ReactTreeControl.CURSOR_NODE);
	}

	private Object cursor(String key) throws Exception {
		Map<?, ?> state = (Map<?, ?>) JSON.fromString(_treeControl.stateAsJSON());
		Map<?, ?> cursor = (Map<?, ?>) state.get(ReactTreeControl.CURSOR);
		return cursor == null ? null : cursor.get(key);
	}

	/**
	 * Tests that a set on the channel of a tree selecting any number of nodes selects the nodes of
	 * its objects.
	 */
	public void testSetSelectsSeveralNodes() {
		bind(true, NodeLocator.SEARCHING);

		_channel.set(Set.of(A1, C));

		assertEquals("Every object of the set is selected.",
			Set.of(node(A1), node(C)), _selectionModel.getSelection());
		assertTrue("The subtree a selected node hangs in is opened.", node(A).isExpanded());
	}

	/**
	 * Tests that a tree selecting a single node shows no selection for a set, which it cannot
	 * display, and leaves the value alone.
	 */
	public void testSetSelectsNothingInASingleSelectionTree() {
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(A), true);

		_channel.set(Set.of(A1, C));

		assertTrue("A tree selecting one node at a time cannot display a selection of several.",
			_selectionModel.getSelection().isEmpty());
		assertEquals("The value another writer put on the channel is left alone.",
			Set.of(A1, C), _channel.get());
	}

	/**
	 * Tests that an object the tree holds no node for leaves the channel and the selection alone:
	 * it names nothing this tree shows, and the object may well get a node later.
	 */
	public void testForeignValueLeavesChannelAndSelectionAlone() {
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(A), true);

		_channel.set(FOREIGN);

		assertEquals("The tree keeps showing what it has.", Set.of(node(A)), _selectionModel.getSelection());
		assertEquals("The value another writer put on the channel is left alone.", FOREIGN, _channel.get());
	}

	/**
	 * Tests that the tree's own selection coming back through the channel is not applied again: a
	 * subtree the user closed since stays closed.
	 */
	public void testEchoOfTheOwnSelectionIsNotApplied() {
		bind(false, NodeLocator.SEARCHING);
		DefaultTreeUINode nodeA = node(A);
		nodeA.setExpanded(false);

		_selectionModel.setSelected(node(A1), true);

		assertEquals("The selection made in the tree is written to the channel.", A1, _channel.get());
		assertFalse("The tree's own selection coming back through the channel is not applied again.",
			nodeA.isExpanded());
	}

	/**
	 * Tests that a value the tree had no node for is applied as soon as the node exists - the
	 * object a create command wrote to the channel before the tree caught up with it.
	 */
	public void testStructureChangeAppliesThePendingValue() {
		bind(false, NodeLocator.SEARCHING);
		_channel.set(FOREIGN);
		assertTrue("The tree has no node for the object yet.", _selectionModel.getSelection().isEmpty());

		node(A).createChild(FOREIGN);
		_binding.structureChanged();

		assertEquals("The object is selected as soon as the tree holds a node for it.",
			Set.of(node(FOREIGN)), _selectionModel.getSelection());
		assertEquals(FOREIGN, _channel.get());
	}

	/**
	 * Tests that the surviving selection is written to the channel when a node the tree displayed
	 * as selected is gone.
	 */
	public void testVanishedNodeWritesTheSurvivorsBack() {
		bind(true, NodeLocator.SEARCHING);
		_selectionModel.setSelection(Set.of(node(A), node(C)));
		assertEquals(Set.of(A, C), _channel.get());

		removeChild(root(), C);
		_binding.structureChanged();

		assertEquals("What is left of the selection replaces the value naming a node nobody sees.",
			A, _channel.get());
		assertEquals(Set.of(node(A)), _selectionModel.getSelection());
	}

	/**
	 * Tests that a selection of which nothing is left, and whose node hung in the root the tree
	 * does not display, clears the channel.
	 */
	public void testVanishedSelectionBelowAHiddenRootClearsTheChannel() {
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(A), true);
		assertEquals(A, _channel.get());

		removeChild(root(), A);
		_binding.structureChanged();

		assertNull("Nothing of the selection is left, and the root is not displayed.", _channel.get());
		assertTrue(_selectionModel.getSelection().isEmpty());
	}

	/**
	 * Tests that the node a vanished selected node hung in becomes the selection, and its object
	 * the value of the channel.
	 */
	public void testVanishedNodeSelectsItsParent() {
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(A1), true);
		assertEquals(A1, _channel.get());

		removeChild(node(A), A1);
		_binding.structureChanged();

		assertEquals("The node the vanished node hung in is the selection.", Set.of(node(A)),
			_selectionModel.getSelection());
		assertEquals("The object of that node replaces the value naming a node nobody sees.", A, _channel.get());
	}

	/**
	 * Tests that the nearest node above a vanished node the tree still holds becomes the selection
	 * where the node it hung in is gone too.
	 */
	public void testVanishedParentSelectsTheNearestAncestor() {
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node("b1a"), true);

		removeChild(node(B), B1);
		_binding.structureChanged();

		assertEquals("The nearest node left above the vanished one is the selection.", Set.of(node(B)),
			_selectionModel.getSelection());
		assertEquals(B, _channel.get());
	}

	/**
	 * Tests that a root the tree does not display is not selected in place of a vanished node and
	 * the node it hung in.
	 */
	public void testVanishedParentDoesNotSelectAHiddenRoot() {
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(A1), true);

		removeChild(root(), A);
		_binding.structureChanged();

		assertTrue("A root nobody sees is no selection.", _selectionModel.getSelection().isEmpty());
		assertNull(_channel.get());
	}

	/**
	 * Tests that a root the tree displays is selected in place of a vanished node and the node it
	 * hung in.
	 */
	public void testVanishedParentSelectsAVisibleRoot() {
		bind(false, NodeLocator.SEARCHING);
		_tree.setRootVisible(true);
		_selectionModel.setSelected(node(A1), true);

		removeChild(root(), A);
		_binding.structureChanged();

		assertEquals("The displayed root is the nearest node left above the vanished one.", Set.of(root()),
			_selectionModel.getSelection());
		assertEquals(ROOT, _channel.get());
	}

	/**
	 * Tests that of several vanished selected nodes, the node above the first one in display order
	 * becomes the selection.
	 */
	public void testVanishedMultiSelectionSelectsTheParentOfTheFirst() {
		bind(true, NodeLocator.SEARCHING);
		_selectionModel.setSelection(Set.of(node(B1), node(A1)));
		assertEquals(Set.of(A1, B1), _channel.get());

		removeChild(node(B), B1);
		removeChild(node(A), A1);
		_binding.structureChanged();

		assertEquals("The node the first displayed of the vanished nodes hung in is the selection.",
			Set.of(node(A)), _selectionModel.getSelection());
		assertEquals(A, _channel.get());
	}

	/**
	 * Tests that a tree saying what holds an object computes the child lists on the way from its
	 * root to that object, and nothing else.
	 */
	public void testParentsLocatorComputesTheWayOnly() {
		DefaultTreeUINodeModel tree = new DefaultTreeUINodeModel(builder(), ROOT);
		int callsBefore = _childListCalls;

		DefaultTreeUINode node = NodeLocator.byParents(this::parentOf).locate(tree.getRoot(), A2);

		assertNotNull("The object has a node in this tree.", node);
		assertEquals(A2, node.getBusinessObject());
		assertEquals("Only the child lists of the root and of the node holding the object were computed.",
			callsBefore + 2, _childListCalls);
	}

	/**
	 * Tests that the subtrees beside the way from the root to the object of the channel are left
	 * uncomputed, which a search through the tree would build.
	 */
	public void testParentsLocatorLeavesTheOtherSubtreesAlone() {
		bind(false, NodeLocator.byParents(this::parentOf));

		_channel.set(A2);

		boolean besideTheWayComputed = findChild(findChild(root(), B), B1).isInitialized();
		DefaultTreeUINode nodeA2 = findChild(findChild(root(), A), A2);

		assertEquals("The node of the object is the selection.",
			Set.of(nodeA2), _selectionModel.getSelection());
		assertFalse("A subtree beside the way to the object keeps its children uncomputed.",
			besideTheWayComputed);
	}

	/**
	 * Tests that an object whose chain of holders does not reach the root of the tree has no node
	 * there.
	 */
	public void testParentsLocatorRejectsAForeignObject() {
		bind(false, NodeLocator.byParents(this::parentOf));
		_selectionModel.setSelected(node(A), true);

		_channel.set(FOREIGN);

		assertEquals("The tree keeps showing what it has.", Set.of(node(A)), _selectionModel.getSelection());
		assertEquals("The value another writer put on the channel is left alone.", FOREIGN, _channel.get());
	}

	/**
	 * Tests that a disposed binding neither writes the channel nor follows it any more.
	 */
	public void testDisposedBindingFollowsNothing() {
		bind(false, NodeLocator.SEARCHING);
		_binding.dispose();

		_selectionModel.setSelected(node(A), true);
		assertNull("A tree nobody displays does not write the selection.", _channel.get());

		_channel.set(A1);
		assertEquals("A tree nobody displays does not follow the channel.",
			Set.of(node(A)), _selectionModel.getSelection());
	}

	/**
	 * Tests that a deleted object of the selection is not handed to the locator - nothing can be
	 * computed over an object that is gone - and that what is left of the selection takes its place
	 * on the channel.
	 */
	public void testDeletedObjectIsNotLookedFor() {
		DeletableItem survivor = new DeletableItem("survivor");
		DeletableItem deleted = new DeletableItem("deleted");
		_children.put(ROOT, new ArrayList<>(List.of(survivor, deleted)));
		List<Object> lookedFor = new ArrayList<>();
		bind(true, recordingLocator(lookedFor));
		_selectionModel.setSelection(Set.of(node(survivor), node(deleted)));
		assertEquals(Set.of(survivor, deleted), _channel.get());

		deleted.markDeleted();
		removeChild(root(), deleted);
		lookedFor.clear();
		_binding.structureChanged();

		assertFalse("A deleted object is nowhere in the tree and is not computed over.",
			lookedFor.contains(deleted));
		assertEquals("What is left of the selection replaces the value naming the deleted object.",
			survivor, _channel.get());
		assertEquals(Set.of(node(survivor)), _selectionModel.getSelection());
	}

	/**
	 * Tests that a selection of which nothing but a deleted object is left selects the node the
	 * object hung in, instead of leaving the deleted object on the channel, and that the deleted
	 * object is not handed to the locator.
	 */
	public void testDeletedSelectionSelectsItsParent() {
		DeletableItem item = new DeletableItem("item");
		_children.put(A, new ArrayList<>(List.of(item)));
		List<Object> lookedFor = new ArrayList<>();
		bind(false, recordingLocator(lookedFor));
		_selectionModel.setSelected(node(item), true);
		assertEquals(item, _channel.get());
		// Displayed, but not told of the deletion yet.
		_channel.attach(null);

		item.markDeleted();
		removeChild(node(A), item);
		lookedFor.clear();
		_binding.structureChanged();

		assertFalse("A deleted object is nowhere in the tree and is not computed over.",
			lookedFor.contains(item));
		assertEquals("The node the deleted object hung in is the selection.", Set.of(node(A)),
			_selectionModel.getSelection());
		assertEquals(A, _channel.get());
	}

	/**
	 * Tests that the channel announcing the deletion of the selected object - dropping it to
	 * <code>null</code>, as an attached channel does - leaves the tree's selection and its memory
	 * of it alone, so that the structure change removing the node selects the node it hung in.
	 */
	public void testAnnouncedDeletionIsAnsweredByTheStructureChange() {
		DeletableItem item = new DeletableItem("item");
		_children.put(A, new ArrayList<>(List.of(item)));
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(item), true);
		DefaultTreeUINode itemNode = node(item);

		item.markDeleted();
		_channel.drop(null);

		assertEquals("The announced deletion asks for no selection.", Set.of(itemNode),
			_selectionModel.getSelection());

		removeChild(node(A), item);
		_binding.structureChanged();

		assertEquals("The node the deleted object hung in is the selection.", Set.of(node(A)),
			_selectionModel.getSelection());
		assertEquals("The tree answers the deletion with its next selection.", A, _channel.get());
	}

	/**
	 * Tests that a command deleting the selected object and clearing the channel afterwards - before
	 * the tree hears of the deletion - leaves nothing selected: the written <code>null</code> asks
	 * for no selection, unlike the drop announcing the deletion, so the structure change removing the
	 * node selects nothing in its place.
	 */
	public void testClearedAfterDeletionSelectsNothing() {
		DeletableItem item = new DeletableItem("item");
		_children.put(A, new ArrayList<>(List.of(item)));
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(item), true);

		item.markDeleted();
		_channel.set(null);

		assertEquals("The cleared channel is displayed.", Set.of(), _selectionModel.getSelection());

		removeChild(node(A), item);
		_binding.structureChanged();

		assertEquals("Nothing is selected in place of the deleted node.", Set.of(),
			_selectionModel.getSelection());
		assertNull(_channel.get());
	}

	/**
	 * Tests that the channel announcing the deletion of a member of a multi-selection - dropping it
	 * from the set - leaves the tree's selection alone until the structure change, which writes the
	 * survivors.
	 */
	public void testAnnouncedDeletionOfAMemberKeepsTheSurvivors() {
		DeletableItem survivor = new DeletableItem("survivor");
		DeletableItem deleted = new DeletableItem("deleted");
		_children.put(ROOT, new ArrayList<>(List.of(survivor, deleted)));
		bind(true, NodeLocator.SEARCHING);
		_selectionModel.setSelection(Set.of(node(survivor), node(deleted)));
		Set<Object> selectedNodes = Set.copyOf(_selectionModel.getSelection());

		deleted.markDeleted();
		_channel.drop(Set.of(survivor));

		assertEquals("The announced deletion asks for no selection.", selectedNodes,
			Set.copyOf(_selectionModel.getSelection()));

		removeChild(root(), deleted);
		_binding.structureChanged();

		assertEquals(Set.of(node(survivor)), _selectionModel.getSelection());
		assertEquals("What is left of the selection is the value.", survivor, _channel.get());
	}

	/**
	 * Tests that another writer clearing the channel while the selected object is still valid
	 * clears the tree's selection.
	 */
	public void testClearedChannelClearsTheSelection() {
		bind(false, NodeLocator.SEARCHING);
		_selectionModel.setSelected(node(A), true);

		_channel.set(null);

		assertTrue("A value naming nothing is no selection.", _selectionModel.getSelection().isEmpty());
		assertNull(_channel.get());
	}

	/**
	 * Tests that a click on a node writes the object of that node to the channel and nothing else:
	 * a display bound to the channel goes straight from one clicked node to the next, without the
	 * empty selection in between that giving the former one up would show.
	 */
	public void testClickWritesTheSelectedObjectOnly() {
		bind(false, NodeLocator.SEARCHING);
		Map<Object, String> nodeIds = nodeIds();
		List<Object> written = new ArrayList<>();
		_channel.addListener((sender, oldValue, newValue) -> written.add(newValue));

		click(nodeIds, A, false);
		click(nodeIds, B, false);

		assertEquals("Each click writes the object of the node it hit, once.", List.of(A, B), written);
	}

	/**
	 * Tests that a click the channel refuses leaves the tree selecting what the channel holds, that
	 * the same click asks again, and that the click is performed once nothing refuses it.
	 */
	public void testRefusedClickKeepsTheSelection() {
		bind(false, NodeLocator.SEARCHING);
		Map<Object, String> nodeIds = nodeIds();
		click(nodeIds, A, false);
		List<Object> asked = new ArrayList<>();
		boolean[] refusing = { true };
		_channel.addVetoListener((sender, oldValue, newValue) -> {
			asked.add(newValue);
			if (refusing[0]) {
				throw new IllegalStateException("Refused.");
			}
			return List.of();
		});

		for (int n = 1; n <= 2; n++) {
			try {
				click(nodeIds, B, false);
				fail("The refusal is passed on.");
			} catch (IllegalStateException ex) {
				// Expected.
			}
			assertEquals("The restored selection is not written.", Collections.nCopies(n, B), asked);
			assertEquals(Set.of(node(A)), _selectionModel.getSelection());
			assertEquals(Set.of(A), selectedInClient(nodeIds));
			assertEquals(A, _channel.get());
		}

		refusing[0] = false;
		click(nodeIds, B, false);
		assertEquals(Set.of(node(B)), _selectionModel.getSelection());
		assertEquals(B, _channel.get());
	}

	/**
	 * Tests that a refused click leaves an object on the channel that the tree has no node for.
	 */
	public void testRefusedClickKeepsAnObjectWithoutNode() {
		bind(false, NodeLocator.SEARCHING);
		Map<Object, String> nodeIds = nodeIds();
		_channel.set("elsewhere");
		_channel.addVetoListener((sender, oldValue, newValue) -> {
			throw new IllegalStateException("Refused.");
		});

		try {
			click(nodeIds, B, false);
			fail("The refusal is passed on.");
		} catch (IllegalStateException ex) {
			assertEquals("Refused.", ex.getMessage());
			assertEquals(0, ex.getSuppressed().length);
		}
		assertEquals(Set.of(), _selectionModel.getSelection());
		assertEquals("elsewhere", _channel.get());
	}

	/**
	 * The objects of the nodes the client is told to show as selected.
	 */
	private Set<Object> selectedInClient(Map<Object, String> nodeIds) {
		Set<Object> result = new LinkedHashSet<>();
		for (Map<?, ?> nodeState : nodeStates()) {
			if (Boolean.TRUE.equals(nodeState.get(ReactTreeControl.NODE_SELECTED))) {
				nodeIds.forEach((object, id) -> {
					if (id.equals(nodeState.get(ReactTreeControl.NODE_ID))) {
						result.add(object);
					}
				});
			}
		}
		return result;
	}

	private List<Map<?, ?>> nodeStates() {
		try {
			List<Map<?, ?>> result = new ArrayList<>();
			for (Object node : (List<?>) ((Map<?, ?>) JSON.fromString(_treeControl.stateAsJSON()))
				.get(ReactTreeControl.NODES)) {
				result.add((Map<?, ?>) node);
			}
			return result;
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * Tests that a {@code Shift} click on a tree selecting any number of nodes writes the whole
	 * range to the channel as one value.
	 */
	public void testShiftClickWritesTheRangeOnce() {
		bind(true, NodeLocator.SEARCHING);
		Map<Object, String> nodeIds = nodeIds();
		click(nodeIds, A, false);
		List<Object> written = new ArrayList<>();
		_channel.addListener((sender, oldValue, newValue) -> written.add(newValue));

		click(nodeIds, C, true);

		assertEquals("The range reaches the channel as one value.", List.of(Set.of(A, B, C)), written);
	}

	/**
	 * Tests that a tree built anew for another input - a search narrowing it - that holds no node for
	 * the selected object leaves the channel alone, and selects the node again as soon as the tree
	 * built anew holds it again.
	 */
	public void testRebuildHidingTheSelectionKeepsTheChannel() {
		bindTree();
		_channel.set(A1);
		List<Object> written = new ArrayList<>();
		_channel.addListener((sender, oldValue, newValue) -> written.add(newValue));

		// The search hides the selected node.
		_children.get(A).remove(A1);
		_input.set("search");

		assertEquals("A filter is a view of the objects, not a change of the selection.", A1, _channel.get());
		assertEquals(List.of(), written);
		assertTrue("The tree shows no node it does not hold as selected.",
			_selectionDisplay.getSelectedObjects().isEmpty());

		// The search is cleared.
		_children.get(A).add(A1);
		_input.set(null);

		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertEquals(A1, _channel.get());
		assertEquals(List.of(), written);
	}

	/**
	 * Tests that a tree control built anew for another input reveals the selected node, which hangs
	 * below another, closed node there.
	 */
	public void testRebuildRevealsMovedSelectionInTree() {
		bindTree();
		doTestRebuildRevealsMovedSelection();
	}

	/**
	 * Tests that a table built anew for another input reveals the selected row, which hangs below
	 * another, closed row there.
	 */
	public void testRebuildRevealsMovedSelectionInTable() {
		bindTable();
		doTestRebuildRevealsMovedSelection();
	}

	private void doTestRebuildRevealsMovedSelection() {
		_children.put(OTHER_ROOT, new ArrayList<>(List.of(B, D)));
		_children.put(D, new ArrayList<>(List.of(A1)));
		_channel.set(A1);
		assertTrue(isVisible(A1));

		_input.set(OTHER_ROOT);

		assertEquals("The tree is the one of the other input.", OTHER_ROOT, root().getBusinessObject());
		assertEquals("The selected object has a node in the tree built anew.", Set.of(A1),
			_selectionDisplay.getSelectedObjects());
		assertTrue("The node the selected node hangs in now is opened.", isOpen(D));
		assertTrue("The selected node is displayed.", isVisible(A1));
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that a tree built anew from another root object, which it does not display, holding the
	 * selected node at the same displayed place, leaves the node above it the user closed closed.
	 */
	public void testOtherHiddenRootAtTheSamePlaceDoesNotReveal() {
		bindTree();
		_children.put(OTHER_ROOT, new ArrayList<>(List.of(A, B, C)));
		_channel.set(A1);
		collapse(A);

		_input.set(OTHER_ROOT);

		assertEquals(OTHER_ROOT, root().getBusinessObject());
		assertFalse("The node above the selection the user closed stays closed.", isOpen(A));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that a tree control built anew from another root object, which it does not display,
	 * holding the selected node at the same displayed place, reveals the node again: the tree
	 * starts afresh with the node above it closed, which the user did not close.
	 */
	public void testOtherHiddenRootClosingTheSelectionRevealsItInTree() {
		bindTree();
		doTestOtherHiddenRootClosingTheSelectionRevealsIt();
	}

	/**
	 * Tests that a table built anew from another root object, which it does not display, holding
	 * the selected row at the same displayed place, reveals the row again: the table starts afresh
	 * with the row above it collapsed, which the user did not collapse.
	 */
	public void testOtherHiddenRootClosingTheSelectionRevealsItInTable() {
		bindTable();
		doTestOtherHiddenRootClosingTheSelectionRevealsIt();
	}

	private void doTestOtherHiddenRootClosingTheSelectionRevealsIt() {
		_children.put(OTHER_ROOT, new ArrayList<>(List.of(A, B, C)));
		_channel.set(A1);
		assertTrue(isVisible(A1));

		_input.set(OTHER_ROOT);

		assertEquals(OTHER_ROOT, root().getBusinessObject());
		assertTrue("The node above the selection is opened again.", isOpen(A));
		assertTrue("The selected node is displayed.", isVisible(A1));
		assertFalse("A node the selection does not need stays closed.", isOpen(B));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that a table built anew from another root object, which it does not display, holding
	 * the selected row at the same displayed place, leaves the row above it the user collapsed
	 * collapsed.
	 */
	public void testOtherHiddenRootAtTheSamePlaceDoesNotRevealInTable() {
		bindTable();
		_children.put(OTHER_ROOT, new ArrayList<>(List.of(A, B, C)));
		_channel.set(A1);
		collapse(A);

		_input.set(OTHER_ROOT);

		assertEquals(OTHER_ROOT, root().getBusinessObject());
		assertFalse("The row above the selection the user collapsed stays collapsed.", isOpen(A));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that a tree control built anew with the same structure keeps the subtrees the user
	 * opened and closed: an open one above the selected node stays open, a closed one stays closed.
	 */
	public void testSameStructureRebuildKeepsExpansionInTree() {
		bindTree();
		doTestSameStructureRebuildKeepsExpansion();
	}

	/**
	 * Tests that a table built anew with the same structure keeps the rows the user opened and
	 * closed: an open one above the selected row stays open, a closed one stays closed.
	 */
	public void testSameStructureRebuildKeepsExpansionInTable() {
		bindTable();
		doTestSameStructureRebuildKeepsExpansion();
	}

	private void doTestSameStructureRebuildKeepsExpansion() {
		_channel.set(A1);
		assertTrue(isOpen(A));
		DefaultTreeUINodeModel treeBefore = _tree;

		_input.set("same root");

		assertNotSame("The tree is built anew.", treeBefore, _tree);
		assertTrue("The opened node above the selection is open in the tree built anew.", isOpen(A));
		assertTrue("The selection is displayed in the tree built anew.", isVisible(A1));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());

		collapse(A);
		_input.set("same root again");

		assertFalse("The node above the selection the user closed stays closed.", isOpen(A));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that the selected node moved below a closed node of the tree control is revealed there.
	 */
	public void testMovedSelectionIsRevealedInTree() {
		bindTree();
		doTestMovedSelectionIsRevealed();
	}

	/**
	 * Tests that the selected row moved below a closed row of the table is revealed there.
	 */
	public void testMovedSelectionIsRevealedInTable() {
		bindTable();
		doTestMovedSelectionIsRevealed();
	}

	private void doTestMovedSelectionIsRevealed() {
		_channel.set(A1);
		assertFalse(isOpen(B));

		move(A1, A, B);

		assertTrue("The node the selected node was moved into is opened.", isOpen(B));
		assertTrue("The selected node is displayed where it went.", isVisible(A1));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that the selected node moved into a node of the tree control that had no children
	 * opens that node.
	 */
	public void testSelectionMovedIntoALeafOpensItInTree() {
		bindTree();
		doTestSelectionMovedIntoALeafOpensIt();
	}

	/**
	 * Tests that the selected row moved into a row of the table that had no children opens that
	 * row.
	 */
	public void testSelectionMovedIntoALeafOpensItInTable() {
		bindTable();
		doTestSelectionMovedIntoALeafOpensIt();
	}

	private void doTestSelectionMovedIntoALeafOpensIt() {
		_channel.set(A1);
		assertFalse("The target has no children.", isOpen(C));

		move(A1, A, C);

		assertTrue("The former leaf the selected node was moved into is opened.", isOpen(C));
		assertTrue("The selected node is displayed where it went.", isVisible(A1));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
	}

	/**
	 * Tests that a change of the tree control that leaves the selected node where it was does not
	 * open the node above it the user closed.
	 */
	public void testUnrelatedChangeKeepsCollapsedParentInTree() {
		bindTree();
		doTestUnrelatedChangeKeepsCollapsedParent();
	}

	/**
	 * Tests that a change of the table that leaves the selected row where it was does not open the
	 * row above it the user closed.
	 */
	public void testUnrelatedChangeKeepsCollapsedParentInTable() {
		bindTable();
		doTestUnrelatedChangeKeepsCollapsedParent();
	}

	private void doTestUnrelatedChangeKeepsCollapsedParent() {
		_channel.set(A1);
		collapse(A);

		move(B1, B, C);

		assertFalse("The node above the selection the user closed stays closed.", isOpen(A));
		assertFalse(isVisible(A1));
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that an object whose node cannot be selected is taken off the channel, without its node
	 * being revealed, while objects the tree has no node for stay.
	 */
	public void testLockedNodeIsTakenOffTheChannel() {
		bindTable(SelectionMode.MULTI);
		_locked.add(A1);

		_channel.set(A1);
		assertNull(_channel.get());
		assertFalse("A locked node is not revealed.", isVisible(A1));

		_channel.set(Set.of(A1, B, FOREIGN));
		assertEquals(Set.of(B, FOREIGN), _channel.get());
		assertEquals(Set.of(B), _selectionDisplay.getSelectedObjects());
		assertFalse(isVisible(A1));

		_channel.set(A2);
		assertEquals(A2, _channel.get());
		assertTrue("A node that can be selected is revealed.", isVisible(A2));
	}

	/**
	 * Tests that a selected node becoming locked leaves the selection and the channel without the
	 * node above it taking its place, and that the other objects of the value stay.
	 */
	public void testNodeBecomingLocked() {
		bindTable(SelectionMode.MULTI);
		_channel.set(Set.of(A1, B, FOREIGN));
		collapse(A);

		// By a change of an input, leaving the tree as it is.
		_locked.add(B);
		_binding.selectabilityChanged();
		assertEquals(Set.of(A1, FOREIGN), _channel.get());
		assertEquals(Set.of(A1), _selectionDisplay.getSelectedObjects());
		assertFalse("The remaining node is not revealed again.", isVisible(A1));

		// By a change of the data coming along with one of the structure.
		_locked.add(A1);
		removeChild(root(), C);
		_treeDisplay.nodesChanged();
		_binding.structureChanged();
		assertEquals(FOREIGN, _channel.get());
		assertEquals(Set.of(), _selectionDisplay.getSelectedObjects());
	}

	/**
	 * Tests that a vanished selected node hands the selection to the nearest node above it that can
	 * be selected, and that nothing is selected where there is none.
	 */
	public void testVanishedNodeSkipsLockedAncestor() {
		String leaf = "b1a";
		for (boolean parentLocked : new boolean[] { true, false }) {
			for (boolean outerLocked : new boolean[] { true, false }) {
				_children.put(B, new ArrayList<>(List.of(B1)));
				_children.put(B1, new ArrayList<>(List.of(leaf)));
				_locked.clear();
				_channel.set(null);
				bindTable(SelectionMode.SINGLE);
				_channel.set(leaf);
				assertEquals(Set.of(leaf), _selectionDisplay.getSelectedObjects());

				if (parentLocked) {
					_locked.add(B1);
				}
				if (outerLocked) {
					_locked.add(B);
				}
				removeChild(node(B1), leaf);
				_treeDisplay.nodesChanged();
				_binding.structureChanged();

				Object expected = !parentLocked ? B1 : !outerLocked ? B : null;
				assertEquals(expected, _channel.get());
				assertEquals(expected == null ? Set.of() : Set.of(expected),
					_selectionDisplay.getSelectedObjects());
				_binding.dispose();
			}
		}
	}

	/**
	 * Tests that a node locked and one vanished with the same change are told apart: the surviving
	 * selection is written.
	 */
	public void testLockedAndVanishedNode() {
		bindTable(SelectionMode.MULTI);
		_channel.set(Set.of(A1, A2, B));

		_locked.add(A1);
		removeChild(node(A), A2);
		_treeDisplay.nodesChanged();
		_binding.selectabilityChanged();
		_binding.structureChanged();
		assertEquals(B, _channel.get());
		assertEquals(Set.of(B), _selectionDisplay.getSelectedObjects());
	}

	/**
	 * Tests that a tree built anew keeps the objects it holds no more on the channel, but takes out
	 * the locked one it holds.
	 */
	public void testRebuiltTreeKeepsForeignValueOnly() {
		bindTable(SelectionMode.MULTI);
		_children.put(OTHER_ROOT, new ArrayList<>(List.of(D, B)));
		_channel.set(Set.of(A1, B));

		_locked.add(B);
		_input.set(OTHER_ROOT);
		assertEquals(A1, _channel.get());
		assertEquals(Set.of(), _selectionDisplay.getSelectedObjects());
	}

	/**
	 * Tests that the selected one of two nodes of an object stays the selected one when the tree
	 * changes elsewhere and when it is built anew, in a tree and in a table displaying one.
	 */
	public void testSecondNodeOfAnObjectStaysSelected() {
		_children.get(B).add(A1);
		for (boolean table : new boolean[] { false, true }) {
			if (table) {
				bindTable();
			} else {
				bindTree();
			}
			_channel.set(null);
			selectNode(findChild(node(B), A1));
			assertEquals(A1, _channel.get());

			_treeDisplay.nodesChanged();
			_binding.structureChanged();
			assertEquals(List.of(findChild(node(B), A1)), List.copyOf(_selectionDisplay.getSelectedNodes()));

			_input.set("built anew " + table);
			assertEquals(List.of(findChild(node(B), A1)), List.copyOf(_selectionDisplay.getSelectedNodes()));
			assertEquals(A1, _channel.get());

			_binding.dispose();
		}
	}

	/**
	 * Tests that both nodes of an object can be selected, that the channel holds the object once, and
	 * that the other one stays selected when one of them is gone.
	 */
	public void testBothNodesOfAnObjectSelected() {
		_children.get(B).add(A1);
		bindTable(SelectionMode.MULTI);
		DefaultTreeUINode first = findChild(node(A), A1);
		DefaultTreeUINode second = findChild(node(B), A1);

		_selectionDisplay.showSelection(new LinkedHashSet<>(List.of(first, second)), Set.of(first, second));
		assertEquals(A1, _channel.get());
		_binding.structureChanged();
		assertEquals(Set.of(first, second), Set.copyOf(_selectionDisplay.getSelectedNodes()));

		_children.get(A).remove(A1);
		removeChild(node(A), A1);
		_treeDisplay.nodesChanged();
		_binding.structureChanged();
		assertEquals(List.of(second), List.copyOf(_selectionDisplay.getSelectedNodes()));
		assertEquals(A1, _channel.get());
	}

	/**
	 * Tests that a context menu opened on a node that is not selected acts on its object alone, also
	 * where another node of the object is selected.
	 */
	public void testContextMenuOnOtherNodeOfASelectedObject() {
		_children.get(ROOT).add(A1);
		bind(true, NodeLocator.SEARCHING);
		Map<Object, String> ids = nodeIds();
		_selectionModel.setSelection(Set.of(node(A).getChildAt(0), node(B)));
		assertEquals(Set.of(A1, B), _channel.get());

		requestMenu(ids.get(A1));

		assertEquals(ContextMenuTarget.only(A1), _menuTarget);
	}

	private void selectNode(DefaultTreeUINode node) {
		_selectionDisplay.showSelection(Set.of(node), Set.of(node));
	}

	/**
	 * Builds the tree, its tree control and the binding under test, observed for input changes.
	 */
	private void bindTree() {
		bind(false, NodeLocator.SEARCHING);
		observe(ObservableTreeModel.Display.of(_treeControl));
	}

	/**
	 * Builds the tree, a table displaying it as its rows and the binding under test, observed for
	 * input changes.
	 */
	private void bindTable() {
		bindTable(SelectionMode.SINGLE);
	}

	/**
	 * Builds what {@link #bindTable()} builds, with a table selecting its rows in the given mode,
	 * except the {@link #_locked} ones.
	 */
	private void bindTable(SelectionMode mode) {
		_tree = new DefaultTreeUINodeModel(builder(), ROOT);
		TreePlaces places = new TreePlaces(() -> _tree);
		TreeStructure<DefaultTreeUINode, Object> structure = new TreeStructure<>() {
			@Override
			public List<DefaultTreeUINode> roots() {
				return root().getChildren();
			}

			@Override
			public List<DefaultTreeUINode> children(DefaultTreeUINode node) {
				return node.getChildren();
			}

			@Override
			public boolean isLeaf(DefaultTreeUINode node) {
				return node.getChildren().isEmpty();
			}

			@Override
			public Object businessObject(DefaultTreeUINode node) {
				return node.getBusinessObject();
			}

			@Override
			public Object key(DefaultTreeUINode node) {
				return places.key(node);
			}

			@Override
			public Object rootParent() {
				return root().getBusinessObject();
			}
		};
		List<Column<Object, ?>> columns =
			List.of(DefaultColumn.<Object, String> builder("name", String::valueOf).build());
		TreeRowSource<DefaultTreeUINode, Object> source = new TreeRowSource<>(structure, columns);
		_tableView = DefaultTableView.create(columns, source);
		TableViewControl<Object> table = new TableViewControl<>(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), _tableView,
			true);
		table.setSelectionMode(mode);
		table.setSelectable(object -> !_locked.contains(object));

		_selectionDisplay = TreeSelectionDisplay.of(table, places, Function.identity());
		_binding = new TreeSelectionBinding(_selectionDisplay, () -> _tree, NodeLocator.SEARCHING, _channel);
		observe(new ObservableTreeModel.Display() {
			@Override
			public void invalidateNode(DefaultTreeUINode node) {
				// All rows are rendered anew on nodesChanged().
			}

			@Override
			public void nodesChanged() {
				source.refresh();
				table.refreshData();
			}

			@Override
			public void treeReplaced(DefaultTreeUINodeModel treeModel, List<DefaultTreeUINode> opened,
					boolean rootChanged) {
				// As the element displaying a tree as rows does: a tree of another root object
				// starts afresh, with exactly the opened rows expanded.
				List<Object> keys = new ArrayList<>();
				for (DefaultTreeUINode node : opened) {
					keys.add(node.getBusinessObject());
				}
				if (rootChanged) {
					source.setExpandedKeys(keys);
				} else {
					source.expand(keys);
				}
				nodesChanged();
			}
		});
	}

	/**
	 * Builds the tree anew from {@link #_input}, as the element owning the tree does, telling the
	 * given display and then the binding about every change.
	 */
	private void observe(ObservableTreeModel.Display display) {
		_treeDisplay = new ObservableTreeModel.Display() {
			@Override
			public void invalidateNode(DefaultTreeUINode node) {
				display.invalidateNode(node);
			}

			@Override
			public void nodesChanged() {
				display.nodesChanged();
			}

			@Override
			public void treeReplaced(DefaultTreeUINodeModel treeModel, List<DefaultTreeUINode> opened,
					boolean rootChanged) {
				_tree = treeModel;
				display.treeReplaced(treeModel, opened, rootChanged);
			}
		};
		ObservableTreeModel observable = new ObservableTreeModel(_treeDisplay, _tree,
			values -> OTHER_ROOT.equals(values[0]) ? OTHER_ROOT : ROOT, builder(), null, Set.of(), List.of(_input));
		observable.addRebuildListener(_binding::beforeRebuild);
		observable.addStructureListener(_binding::structureChanged);
		_input.addListener(observable);
	}

	/**
	 * Moves the given object from one node to another, as a drop does: the structure changes, the
	 * node it hung in loses it, and the node it went to gets it where its children were computed.
	 */
	private void move(Object businessObject, Object from, Object to) {
		_children.get(from).remove(businessObject);
		_children.computeIfAbsent(to, x -> new ArrayList<>()).add(businessObject);
		DefaultTreeUINode target = node(to);
		removeChild(node(from), businessObject);
		if (target.isInitialized() && findChild(target, businessObject) == null) {
			target.createChild(businessObject);
		}
		_treeDisplay.nodesChanged();
		_binding.structureChanged();
	}

	/**
	 * Whether the node of the given object is open.
	 */
	private boolean isOpen(Object businessObject) {
		if (_tableView == null) {
			return node(businessObject).isExpanded();
		}
		for (Row<Object> row : displayedRows()) {
			if (businessObject.equals(row.key())) {
				return row.expanded();
			}
		}
		return false;
	}

	/**
	 * Whether the node of the given object is displayed: every node above it is open.
	 */
	private boolean isVisible(Object businessObject) {
		if (_tableView == null) {
			for (DefaultTreeUINode parent = node(businessObject).getParent(); parent != null; parent =
				parent.getParent()) {
				if (!parent.isExpanded()) {
					return false;
				}
			}
			return true;
		}
		for (Row<Object> row : displayedRows()) {
			if (businessObject.equals(row.key())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Closes the node of the given object, as the user does.
	 */
	private void collapse(Object businessObject) {
		if (_tableView == null) {
			node(businessObject).setExpanded(false);
		} else {
			_tableView.setExpanded(businessObject, false);
		}
	}

	/**
	 * The rows the table displays, the ones closed rows hide left out.
	 */
	private List<Row<Object>> displayedRows() {
		return _tableView.rows(0, _tableView.rowCount());
	}

	/**
	 * A locator that records what it was asked for, and refuses an object that is gone, as a
	 * locator computing over the object does.
	 */
	private static NodeLocator recordingLocator(List<Object> lookedFor) {
		return (root, businessObject) -> {
			assertTrue("Nothing can be computed over a deleted object.",
				!(businessObject instanceof DeletableItem item) || item.tValid());
			lookedFor.add(businessObject);
			return NodeLocator.SEARCHING.locate(root, businessObject);
		};
	}

	/**
	 * Sends the click on the node of the given business object, the way the client sends it.
	 *
	 * @param nodeIds
	 *        The ids the tree gave its nodes, see {@link #nodeIds()}.
	 * @param businessObject
	 *        The object whose node is clicked.
	 * @param shiftKey
	 *        Whether the click extends the selection as a range from the node clicked before.
	 */
	private void click(Map<Object, String> nodeIds, Object businessObject, boolean shiftKey) {
		Map<String, Object> arguments = new LinkedHashMap<>();
		arguments.put(SelectNodeArguments.NODE_ID, nodeIds.get(businessObject));
		arguments.put(SelectNodeArguments.CTRL_KEY, Boolean.FALSE);
		arguments.put(SelectNodeArguments.SHIFT_KEY, Boolean.valueOf(shiftKey));
		_treeControl.executeCommand(ReactTreeControl.SELECT_COMMAND, arguments);
	}

	/**
	 * The id the tree gave each displayed node, keyed by the node's business object.
	 *
	 * <p>
	 * Read from the state the tree sends to the client, which is where the client takes the id it
	 * sends back with a gesture from.
	 * </p>
	 */
	private Map<Object, String> nodeIds() {
		_tree.setExpanded(root(), true);
		_treeControl.updateVisibleState();

		List<?> nodeStates;
		try {
			Map<?, ?> state = (Map<?, ?>) JSON.fromString(_treeControl.stateAsJSON());
			nodeStates = (List<?>) state.get(ReactTreeControl.NODES);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}

		List<DefaultTreeUINode> nodes = new ArrayList<>();
		if (_tree.isRootVisible()) {
			nodes.add(root());
		}
		nodes.addAll(root().getChildren());
		assertEquals("The tree displays the nodes below its root, and the root where it shows it.",
			nodes.size(), nodeStates.size());

		Map<Object, String> result = new LinkedHashMap<>();
		for (int n = 0, cnt = nodes.size(); n < cnt; n++) {
			Map<?, ?> nodeState = (Map<?, ?>) nodeStates.get(n);
			result.put(nodes.get(n).getBusinessObject(),
				(String) nodeState.get(ReactTreeControl.NODE_ID));
		}
		return result;
	}

	/**
	 * Builds the tree, its display and the binding under test.
	 *
	 * @param multi
	 *        Whether the tree selects any number of nodes instead of a single one.
	 * @param locator
	 *        How the node of an object of the channel is found.
	 */
	private void bind(boolean multi, NodeLocator locator) {
		ReactContext reactContext =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
				@Override
				public ContextMenuTargetSink getContextMenuTargetSink() {
					return target -> _menuTarget = target;
				}
			};
		_tree = new DefaultTreeUINodeModel(builder(), ROOT);
		_selectionModel = multi
			? new DefaultMultiSelectionModel<>(SelectionModelOwner.NO_OWNER)
			: new DefaultSingleSelectionModel<>(SelectionModelOwner.NO_OWNER);
		_treeControl = new ReactTreeControl(reactContext, _tree, _selectionModel,
			(context, model) -> new ReactTextControl(context, String.valueOf(model)));
		if (multi) {
			_treeControl.setSelectionMode(SelectionMode.MULTI);
		}

		_selectionDisplay = TreeSelectionDisplay.of(_treeControl, _selectionModel);
		_binding = new TreeSelectionBinding(_selectionDisplay, () -> _tree, locator, _channel);
	}

	/**
	 * The builder computing the children of a node from the structure the test holds.
	 */
	private TreeBuilder<DefaultTreeUINode> builder() {
		return new TreeBuilder<>() {
			@Override
			public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> model,
					DefaultTreeUINode parent, Object userObject) {
				return new DefaultTreeUINode(model, parent, userObject);
			}

			@Override
			public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
				_childListCalls++;
				List<DefaultTreeUINode> children = new ArrayList<>();
				for (Object child : _children.getOrDefault(node.getBusinessObject(), List.of())) {
					children.add(createNode(node.getModel(), node, child));
				}
				return children;
			}

			@Override
			public boolean isFinite() {
				return true;
			}
		};
	}

	/**
	 * What holds the given object in the structure the test holds, {@code null} at its root and for
	 * an object it does not hold at all.
	 */
	private Object parentOf(Object businessObject) {
		for (Map.Entry<Object, List<Object>> entry : _children.entrySet()) {
			if (entry.getValue().contains(businessObject)) {
				return entry.getKey();
			}
		}
		return null;
	}

	/**
	 * The root of the test tree.
	 */
	private DefaultTreeUINode root() {
		return _tree.getRoot();
	}

	/**
	 * The node of the test tree standing for the given business object.
	 */
	private DefaultTreeUINode node(Object businessObject) {
		DefaultTreeUINode node = TreeNodes.findNode(root(), businessObject);
		if (node == null) {
			throw new IllegalArgumentException("No node for '" + businessObject + "'.");
		}
		return node;
	}

	/**
	 * The child of the given node standing for the given business object, {@code null} where there
	 * is none.
	 */
	private static DefaultTreeUINode findChild(DefaultTreeUINode node, Object businessObject) {
		for (DefaultTreeUINode child : node.getChildren()) {
			if (businessObject.equals(child.getBusinessObject())) {
				return child;
			}
		}
		return null;
	}

	/**
	 * Takes the node standing for the given business object out of the given node, as a change of
	 * the displayed model does.
	 */
	private static void removeChild(DefaultTreeUINode node, Object businessObject) {
		node.removeChild(node.getChildren().indexOf(findChild(node, businessObject)));
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTreeSelectionBinding.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
