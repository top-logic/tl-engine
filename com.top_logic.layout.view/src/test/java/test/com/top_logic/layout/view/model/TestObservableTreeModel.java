/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.LongID;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.dob.identifier.DefaultObjectKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOClassImpl;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.model.DisplayedInputs;
import com.top_logic.layout.view.model.ObservableTreeModel;
import com.top_logic.layout.view.model.TreeNodes;
import com.top_logic.mig.html.DefaultSingleSelectionModel;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientTLObjectImpl;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that a tree follows the model it displays: a node whose object is gone disappears, an
 * object that appeared gets a node, and the subtrees the user opened stay open through all of it.
 *
 * <p>
 * The structure the tree is built from is a map of objects to their children, which the test edits
 * as a command editing the persistent model does, and the changes are delivered through a
 * {@link ModelScope} standing in for the one of a browser window.
 * </p>
 */
public class TestObservableTreeModel extends TestCase {

	/** Name of the channel the root object is held on. */
	private static final String ROOT_CHANNEL = "root";

	/** The children of each object, as the tree computes them. */
	private final Map<TLObject, List<TLObject>> _children = new HashMap<>();

	/** The objects a child list was computed for, to see which parts of the tree were touched. */
	private final List<Object> _childListsComputed = new ArrayList<>();

	/** Whether the tree says to be of bounded depth. */
	private boolean _finite = true;

	private TLClass _itemType;

	private ReportingScope _scope;

	private ViewChannel _input;

	/** The channels only the cells of the tree under test read. */
	private List<ViewChannel> _cellInputs = List.of();

	private ObservableTreeModel _observer;

	private ReactTreeControl _treeControl;

	private Item _root;

	private Item _a;

	private Item _b;

	private Item _a1;

	private Item _a2;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, "test.observableTree");
		_itemType = TLModelUtil.addClass(module, "Item");

		_scope = new ReportingScope();
		_input = new DefaultViewChannel(ROOT_CHANNEL);

		_root = item("root");
		_a = item("a");
		_b = item("b");
		_a1 = item("a1");
		_a2 = item("a2");
		_children.put(_root, new ArrayList<>(List.of(_a, _b)));
		_children.put(_a, new ArrayList<>(List.of(_a1, _a2)));
		_input.set(_root);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_observer != null) {
			_observer.detach();
		}
		_observer = null;
		_treeControl = null;
		_scope = null;
		_input = null;
		_children.clear();
		_childListsComputed.clear();

		super.tearDown();
	}

	/**
	 * Tests that an object taken out of the child list of an updated object loses its node, while
	 * the nodes of its siblings are the ones the display was working with and stay open.
	 */
	public void testChildTakenOutOfAnUpdatedObject() {
		startTree(Set.of());
		DefaultTreeUINode nodeA = expand(_a);

		_children.put(_root, new ArrayList<>(List.of(_a)));
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _root);

		assertEquals("The object taken out of the child list is not displayed any more.",
			List.of(_a), childObjects(root()));
		assertNull("The node of the object that is no longer a child is gone.", node(_b));
		assertSame("The node of the object that stayed is the one the display was working with.",
			nodeA, node(_a));
		assertTrue("The subtree the user opened is still open.", nodeA.isExpanded());
		assertEquals("The subtree the user opened is untouched.", List.of(_a1, _a2), childObjects(nodeA));
	}

	/**
	 * Tests that a created object of an observed type gets a node where the child list of what
	 * holds it has it, while the tree keeps its nodes and the subtrees the user opened.
	 */
	public void testCreatedObjectAppears() {
		startTree(Set.of(_itemType), this::parentOf);
		DefaultTreeUINode nodeA = expand(_a);

		Item c = item("c");
		_children.put(_root, new ArrayList<>(List.of(_a, c, _b)));
		_scope.report(ModelChangeEvent.ChangeType.CREATED, c);

		assertEquals("The created object is displayed where the child list has it.",
			List.of(_a, c, _b), childObjects(root()));
		assertSame("The nodes that were there are the ones the display was working with.",
			nodeA, node(_a));
		assertTrue("The subtree the user opened stays open although the tree grew.", nodeA.isExpanded());
	}

	/**
	 * Tests that an object that has a node already when its creation is reported is treated as a
	 * changed one: it may have changed since the node was built.
	 */
	public void testCreationOfADisplayedObjectInvalidatesItsNode() {
		startTree(Set.of(), this::parentOf);
		DefaultTreeUINode nodeA = expand(_a);

		_children.put(_a, new ArrayList<>(List.of(_a1)));
		_scope.report(ModelChangeEvent.ChangeType.CREATED, _a);

		assertSame(nodeA, node(_a));
		assertEquals("The children are computed again.", List.of(_a1), childObjects(nodeA));
	}

	/**
	 * Tests that a created object of an observed type is not placed by a tree that does not say
	 * what holds an object: no child list is computed to find out where it belongs.
	 */
	public void testCreatedObjectWithoutAParentFunctionIsNotPlaced() {
		startTree(Set.of(_itemType));
		expand(_a);
		int computedBefore = _childListsComputed.size();

		Item c = item("c");
		_children.put(_root, new ArrayList<>(List.of(_a, c, _b)));
		_scope.report(ModelChangeEvent.ChangeType.CREATED, c);

		assertEquals("The created object is not displayed.", List.of(_a, _b), childObjects(root()));
		assertEquals("No child list was computed.", computedBefore, _childListsComputed.size());
	}

	/**
	 * Tests that a created object of an observed type is placed under what holds it alone: the
	 * child lists of the other open nodes are not computed again (the node of the created object
	 * itself has its children computed to tell whether it is a leaf).
	 */
	public void testCreatedObjectReconcilesOnlyItsHolder() {
		Item b1 = item("b1");
		_children.put(_b, new ArrayList<>(List.of(b1)));
		startTree(Set.of(_itemType), this::parentOf);
		DefaultTreeUINode nodeA = expand(_a);
		DefaultTreeUINode nodeB = expand(_b);
		int computedBefore = _childListsComputed.size();

		Item a3 = item("a3");
		_children.get(_a).add(a3);
		_scope.report(ModelChangeEvent.ChangeType.CREATED, a3);

		assertEquals("The created object is displayed under what holds it.",
			List.of(_a1, _a2, a3), childObjects(nodeA));
		assertEquals(List.of(b1), childObjects(nodeB));
		List<Object> computed = _childListsComputed.subList(computedBefore, _childListsComputed.size());
		assertTrue("The child list of what holds the created object was computed.", computed.contains(_a));
		assertFalse("The child list of the root was not computed again.", computed.contains(_root));
		assertFalse("The child list of another open node was not computed again.", computed.contains(_b));
	}

	/**
	 * Tests that an object of an observed type the tree has no node for appears under the open
	 * node of what holds it, once a change makes it a child there - the object is in no displayed
	 * child list, so nobody else reports anything the tree displays.
	 */
	public void testUpdatedUndisplayedObjectAppearsUnderItsHolder() {
		Item device = item("device");
		startTree(Set.of(_itemType), this::parentOf);
		DefaultTreeUINode nodeA = expand(_a);
		int[] announced = { 0 };
		_observer.addStructureListener(() -> announced[0]++);

		move(device, _a);
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, device);

		assertEquals("The object is displayed under what holds it now.",
			List.of(_a1, _a2, device), childObjects(nodeA));
		assertTrue("The node it appeared in stays open.", nodeA.isExpanded());
		assertEquals("The change of the tree is announced.", 1, announced[0]);
	}

	/**
	 * Tests that an object of an observed type the tree has no node for computes nothing where the
	 * tree has no computed node for what holds it, and appears when that node is opened.
	 */
	public void testUpdatedUndisplayedObjectUnderAHolderWithoutANode() {
		Item device = item("device");
		startTree(Set.of(_itemType), this::parentOf);
		int computedBefore = _childListsComputed.size();

		move(device, _a1);
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, device);

		assertEquals("No child list was computed for a node the tree does not have.",
			computedBefore, _childListsComputed.size());

		expand(_a);
		DefaultTreeUINode nodeA1 = expand(_a1);
		assertEquals("The object is displayed when the node is opened.", List.of(device), childObjects(nodeA1));
	}

	/**
	 * Tests that an object of an observed type the tree has no node for is placed under a collapsed
	 * node of what holds it whose child list is computed already - a visible node of a finite tree
	 * has its children computed to tell whether it is a leaf - and that the node stays collapsed.
	 */
	public void testUpdatedUndisplayedObjectUnderACollapsedComputedHolder() {
		Item device = item("device");
		startTree(Set.of(_itemType), this::parentOf);
		DefaultTreeUINode nodeB = node(_b);

		move(device, _b);
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, device);

		assertEquals("The object is in the computed child list of what holds it.",
			List.of(device), childObjects(nodeB));
		assertFalse("The node stays collapsed.", nodeB.isExpanded());
	}

	/**
	 * Tests that a change of an object the tree has no node for is ignored where its type is not
	 * observed, although the tree says what holds it.
	 */
	public void testUpdatedUndisplayedObjectOfAnUnobservedTypeIsIgnored() {
		Item device = item("device");
		startTree(Set.of(), this::parentOf);
		DefaultTreeUINode nodeA = expand(_a);
		int computedBefore = _childListsComputed.size();

		move(device, _a);
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, device);

		assertEquals("Nothing was computed again.", computedBefore, _childListsComputed.size());
		assertEquals(List.of(_a1, _a2), childObjects(nodeA));
	}

	/**
	 * Tests that a deleted object the tree has no node for is ignored: it was in no displayed child
	 * list.
	 */
	public void testDeletedUndisplayedObjectIsIgnored() {
		startTree(Set.of(_itemType), this::parentOf);
		expand(_a);
		int computedBefore = _childListsComputed.size();

		_scope.report(ModelChangeEvent.ChangeType.DELETED, item("gone"));

		assertEquals("No child list was computed.", computedBefore, _childListsComputed.size());
		assertEquals(List.of(_a, _b), childObjects(root()));
	}

	/**
	 * Tests that a deleted object displayed at several places loses all its nodes, also where one of
	 * them hangs below another one, and that a changed one is updated at all of them.
	 */
	public void testObjectAtSeveralPlaces() {
		_children.put(_b, new ArrayList<>(List.of(_a1)));
		startTree(Set.of());
		DefaultTreeUINode nodeA = expand(_a);
		DefaultTreeUINode nodeB = expand(_b);
		DefaultTreeUINode second = nodeB.getChildAt(0);
		nodeA.getChildAt(0).setExpanded(true);
		second.setExpanded(true);

		_children.put(_a1, new ArrayList<>(List.of(_a2)));
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _a1);
		assertEquals(List.of(_a2), childObjects(nodeA.getChildAt(0)));
		assertEquals(List.of(_a2), childObjects(second));

		_children.get(_a).remove(_a1);
		_children.get(_b).remove(_a1);
		_scope.report(ModelChangeEvent.ChangeType.DELETED, _a1);
		assertEquals(List.of(_a2), childObjects(nodeA));
		assertEquals(List.of(), childObjects(nodeB));
	}

	/**
	 * Tests that a deleted object loses its node, and that the node it hung in stays open.
	 */
	public void testDeletedObjectDisappears() {
		startTree(Set.of());
		DefaultTreeUINode nodeA = expand(_a);

		_children.put(_a, new ArrayList<>(List.of(_a2)));
		_scope.report(ModelChangeEvent.ChangeType.DELETED, _a1);

		assertNull("The node of the deleted object is gone.", node(_a1));
		assertEquals("What is left of the child list is displayed.", List.of(_a2), childObjects(nodeA));
		assertTrue("The node the deleted object hung in stays open.", nodeA.isExpanded());
	}

	/**
	 * Tests that a deleted leaf is gone when the display is told about a change of a channel only the
	 * cells read, and that the deletion reported afterwards changes nothing more.
	 */
	public void testDeletedLeafGoneBeforeCellInputChange() {
		checkGoneBeforeInputChange(true, _a1, List.of(_a2), List.of(_a, _b));
	}

	/**
	 * Tests the same for a change of a channel the tree does not depend on, which tells the display
	 * about the nodes as well where some are gone.
	 */
	public void testDeletedLeafGoneBeforeRowIndependentInputChange() {
		checkGoneBeforeInputChange(false, _a1, List.of(_a2), List.of(_a, _b));
	}

	/**
	 * Tests that a deleted object with displayed children is gone with them.
	 */
	public void testDeletedOpenNodeGoneBeforeCellInputChange() {
		checkGoneBeforeInputChange(true, _a, null, List.of(_b));
	}

	/**
	 * Tests that a deleted object displayed at two places loses both nodes, and that the nodes it
	 * hung in stay open.
	 */
	public void testObjectAtSeveralPlacesGoneBeforeCellInputChange() {
		_children.put(_b, new ArrayList<>(List.of(_a1, _a2)));

		checkGoneBeforeInputChange(true, _a1, List.of(_a2), List.of(_a, _b));

		assertEquals(List.of(_a2), childObjects(node(_b)));
		assertTrue(node(_b).isExpanded());
	}

	/**
	 * Tests that the nodes of deleted objects below a deleted root object are dropped before a change
	 * of a cell input is told.
	 */
	public void testDeletedNodesGoneBelowDeletedRootOnCellInputChange() {
		checkGoneBelowDeletedRoot((cell, independent) -> cell.set("changed"));
	}

	/**
	 * Tests that the nodes of deleted objects below a deleted root object are dropped before a change
	 * of a row-independent input is told.
	 */
	public void testDeletedNodesGoneBelowDeletedRootOnRowIndependentInputChange() {
		checkGoneBelowDeletedRoot((cell, independent) -> independent.set("changed"));
	}

	/**
	 * Tests that the nodes of deleted objects below a deleted root object are dropped on request.
	 */
	public void testDeletedNodesGoneBelowDeletedRootOnRequest() {
		checkGoneBelowDeletedRoot((cell, independent) -> _observer.dropDeletedNodes());
	}

	/**
	 * Checks that the given trigger drops the nodes of the deleted objects below the deleted root
	 * only, without computing the children of the root.
	 *
	 * @param trigger
	 *        Receives the channel only the cells read and the one the tree does not depend on.
	 */
	private void checkGoneBelowDeletedRoot(BiConsumer<ViewChannel, ViewChannel> trigger) {
		ViewChannel cell = new DefaultViewChannel("cell");
		ViewChannel independent = new DefaultViewChannel("independent");
		_cellInputs = List.of(cell);
		RecordingDisplay display = new RecordingDisplay();
		startTree(Set.of(), null, List.of(_input, independent), List.of(independent), display);
		expand(_a);
		display.clear();
		_childListsComputed.clear();

		_root.markDeleted();
		_b.markDeleted();
		_a1.markDeleted();
		trigger.accept(cell, independent);

		assertEquals(List.of(_a), childObjects(root()));
		assertEquals(List.of(_a2), childObjects(node(_a)));
		assertTrue(node(_a).isExpanded());
		assertEquals(1, display._nodesChanged);
		assertEquals(0, display._inputsChanged);

		_scope.report(ModelChangeEvent.ChangeType.DELETED, _b);
		assertEquals("The living child stays.", List.of(_a), childObjects(root()));
		assertFalse("Nothing is computed over the deleted root.", _childListsComputed.contains(_root));

		_input.set(null);
		assertEquals(1, display._replaced);
		assertEquals(List.of(), childObjects(root()));
	}

	/**
	 * Tests that a tree whose root object is deleted tells its display nothing about a changed input,
	 * and is built anew once its input names another root.
	 */
	public void testNothingRedrawnBelowDeletedRoot() {
		ViewChannel cell = new DefaultViewChannel("cell");
		ViewChannel independent = new DefaultViewChannel("independent");
		_cellInputs = List.of(cell);
		RecordingDisplay display = new RecordingDisplay();
		startTree(Set.of(), null, List.of(_input, independent), List.of(independent), display);
		display.clear();

		_root.markDeleted();
		cell.set("changed");
		independent.set("changed");
		assertEquals(0, display._nodesChanged);
		assertEquals(0, display._inputsChanged);
		assertEquals(0, display._replaced);

		_input.set(_a);
		assertEquals(1, display._replaced);
		assertEquals(List.of(_a1, _a2), childObjects(root()));
	}

	/**
	 * Deletes the given object, changes an input first and reports the deletion afterwards.
	 *
	 * @param cellInput
	 *        Whether the cells read the input, otherwise the tree does not depend on it.
	 * @param childrenOfA
	 *        The children {@link #_a} has left, {@code null} where it has no node any more.
	 * @param topLevel
	 *        The children the root has left.
	 */
	private void checkGoneBeforeInputChange(boolean cellInput, Item deleted, List<TLObject> childrenOfA,
			List<TLObject> topLevel) {
		ViewChannel changed = new DefaultViewChannel("changed");
		_cellInputs = cellInput ? List.of(changed) : List.of();
		RecordingDisplay display = new RecordingDisplay();
		startTree(Set.of(), null, cellInput ? List.of(_input) : List.of(_input, changed),
			cellInput ? List.of() : List.of(changed), display);
		int[] structureChanges = { 0 };
		_observer.addStructureListener(() -> structureChanges[0]++);
		expand(_a);
		expand(_b);
		display.clear();

		deleted.markDeleted();
		changed.set("changed");

		assertEquals("The display never sees a node of the deleted object.", List.of(), display._deletedSeen);
		assertNull(node(deleted));
		assertEquals(topLevel, childObjects(root()));
		if (childrenOfA != null) {
			assertEquals(childrenOfA, childObjects(node(_a)));
			assertTrue("The node the deleted object hung in stays open.", node(_a).isExpanded());
		}
		assertTrue("The other nodes stay open.", node(_b).isExpanded());
		assertEquals(1, display._nodesChanged);
		assertEquals(cellInput ? 0 : 1, display._inputsChanged);
		assertEquals("The selection is told about the gone node.", 1, structureChanges[0]);

		display.clear();
		_scope.report(ModelChangeEvent.ChangeType.DELETED, deleted);
		assertEquals("The deletion reported afterwards changes nothing.", 0, display._nodesChanged);
		assertEquals(1, structureChanges[0]);

		changed.set("changed again");
		assertEquals(cellInput ? 1 : 0, display._nodesChanged);
		assertEquals("Nothing is gone, so the structure did not change.", 1, structureChanges[0]);
	}

	/**
	 * Tests that an input naming another root builds the tree anew, starting afresh: a subtree the
	 * user opened in the tree before is closed in the new one, also where the new tree holds its
	 * object.
	 */
	public void testInputChangeToAnotherRootStartsAfresh() {
		startTree(Set.of());
		DefaultTreeUINode nodeA = expand(_a);

		Item otherRoot = item("otherRoot");
		Item c = item("c");
		_children.put(otherRoot, new ArrayList<>(List.of(_a, c)));
		_input.set(otherRoot);

		assertSame("The tree is built from the root the input names.",
			otherRoot, root().getBusinessObject());
		assertEquals(List.of(_a, c), childObjects(root()));
		assertNotSame("The tree built anew has its own nodes.", nodeA, node(_a));
		assertFalse("A tree of another root starts with its top level closed.", node(_a).isExpanded());
	}

	/**
	 * Tests that an input change keeping the root builds the tree anew, opening the subtrees that
	 * were open again where the new tree holds their objects.
	 */
	public void testInputChangeKeepingTheRootKeepsTheOpenSubtrees() {
		ViewChannel other = new DefaultViewChannel("other");
		startTree(Set.of(), null, List.of(_input, other), List.of(), Function.identity());
		DefaultTreeUINode nodeA = expand(_a);

		other.set("changed");

		assertSame(_root, root().getBusinessObject());
		assertNotSame("The tree built anew has its own nodes.", nodeA, node(_a));
		assertTrue("The subtree the user opened is open again.", node(_a).isExpanded());
		assertEquals(List.of(_a1, _a2), childObjects(node(_a)));
	}

	/**
	 * Tests that a tree built anew opens an object displayed at two places only where the user had
	 * opened it.
	 */
	public void testRebuildKeepsTheExpansionOfEachPlace() {
		ViewChannel other = new DefaultViewChannel("other");
		_children.put(_b, new ArrayList<>(List.of(_a1)));
		_children.put(_a1, new ArrayList<>(List.of(_a2)));
		startTree(Set.of(), null, List.of(_input, other), List.of(), Function.identity());
		expand(_a);
		DefaultTreeUINode nodeB = expand(_b);
		nodeB.getChildAt(0).setExpanded(true);

		other.set("changed");
		assertFalse("Closed below the first parent.", node(_a).getChildAt(0).isExpanded());
		assertTrue("Open below the second parent.", node(_b).getChildAt(0).isExpanded());

		// The place that was open is gone, the other one was there before and stays closed.
		_children.get(_b).remove(_a1);
		other.set("changed again");
		assertFalse(node(_a).getChildAt(0).isExpanded());
	}

	/**
	 * Tests that an object that has another parent in the tree built anew takes along what is open
	 * below it, while a closed one stays closed.
	 */
	public void testRebuildKeepsTheExpansionOfAMovedObject() {
		ViewChannel other = new DefaultViewChannel("other");
		Item a11 = item("a11");
		_children.put(_a1, new ArrayList<>(List.of(a11)));
		_children.put(a11, new ArrayList<>(List.of(item("a111"))));
		_children.put(_a2, new ArrayList<>(List.of(item("a21"))));
		startTree(Set.of(), null, List.of(_input, other), List.of(), Function.identity());
		expand(_a);
		expand(_b);
		expand(_a1);
		expand(a11);

		move(_a1, _b);
		move(_a2, _b);
		other.set("changed");

		assertEquals(List.of(_a1, _a2), childObjects(node(_b)));
		assertTrue("The moved object is open.", node(_a1).isExpanded());
		assertTrue("The object below it is open.", node(a11).isExpanded());
		assertFalse("The object that was closed is closed.", node(_a2).isExpanded());

		// The object below leaves the moved one, which moves as well.
		move(a11, _a);
		move(_a1, _a);
		other.set("changed again");
		assertTrue(node(a11).isExpanded());
		assertTrue(node(_a1).isExpanded());
		assertEquals(List.of(), childObjects(node(_a1)));
	}

	/**
	 * Tests that a further place of an object that is open where it was before is closed.
	 */
	public void testRebuildLeavesAFurtherPlaceClosed() {
		ViewChannel other = new DefaultViewChannel("other");
		_children.put(_a1, new ArrayList<>(List.of(_a2)));
		startTree(Set.of(), null, List.of(_input, other), List.of(), Function.identity());
		expand(_a);
		expand(_b);
		expand(_a1);

		_children.put(_b, new ArrayList<>(List.of(_a1)));
		other.set("changed");

		assertTrue(node(_a).getChildAt(0).isExpanded());
		assertFalse(node(_b).getChildAt(0).isExpanded());
	}

	/**
	 * Tests that a tree narrowed by its filter is open completely, that what the user closes in it
	 * stays closed until the filter changes, and that the expansion from before is back once the
	 * filter is cleared.
	 */
	public void testFilterShowsHits() {
		ViewChannel filter = new DefaultViewChannel("filter");
		ViewChannel other = new DefaultViewChannel("other");
		_children.put(_a1, new ArrayList<>(List.of(_a2)));
		_children.put(_b, new ArrayList<>(List.of(item("b1"))));
		startTree(Set.of(), null, List.of(_input, filter, other), List.of(), Function.identity());
		_observer.withFilter(filter);
		expand(_b);

		filter.set("a");
		assertTrue(node(_a).isExpanded());
		assertTrue(node(_a1).isExpanded());

		node(_a1).setExpanded(false);
		other.set("changed");
		assertFalse("Another input leaves closed what the user closed.", node(_a1).isExpanded());
		assertTrue(node(_a).isExpanded());

		filter.set("a2");
		assertTrue("Another filter has other hits.", node(_a1).isExpanded());

		filter.set(" ");
		assertFalse(node(_a).isExpanded());
		assertTrue("Open as before the filter.", node(_b).isExpanded());
	}

	/**
	 * Tests that a node opened below one the user has closed is open again once the filter is
	 * cleared, and after another input has built the tree anew.
	 */
	public void testExpansionBelowClosedNodeIsKept() {
		ViewChannel filter = new DefaultViewChannel("filter");
		ViewChannel other = new DefaultViewChannel("other");
		_children.put(_a1, new ArrayList<>(List.of(_a2)));
		startTree(Set.of(), null, List.of(_input, filter, other), List.of(), Function.identity());
		_observer.withFilter(filter);
		expand(_a);
		expand(_a1);
		node(_a).setExpanded(false);

		filter.set("a");
		assertTrue(node(_a).isExpanded());
		filter.set("");
		assertFalse(node(_a).isExpanded());
		assertTrue(node(_a1).isExpanded());
		assertFalse("Nothing was open in this node.", node(_b).isExpanded());

		other.set("changed");
		assertFalse(node(_a).isExpanded());
		node(_a).setExpanded(true);
		assertTrue(node(_a1).isExpanded());
	}

	/**
	 * Tests that an object displayed at two places stays closed where it was closed when the place
	 * where it was open is gone.
	 */
	public void testClosedPlaceTakesOverNothing() {
		Item shared = item("shared");
		_children.put(shared, new ArrayList<>(List.of(item("below"))));
		_children.put(_b, new ArrayList<>(List.of(item("b1"), shared)));
		_children.put(_a, new ArrayList<>(List.of(shared)));
		ViewChannel other = new DefaultViewChannel("other");
		startTree(Set.of(), null, List.of(_input, other), List.of(), Function.identity());
		expand(_a);
		expand(_b);
		node(_a).getChildAt(0).setExpanded(true);

		_children.put(_a, new ArrayList<>());
		other.set("changed");
		assertTrue(node(_b).isExpanded());
		assertFalse(node(_b).getChildAt(1).isExpanded());
	}

	/**
	 * Tests that an object appearing in a tree narrowed by its filter is displayed with what is below
	 * it, while a node the user closed stays closed.
	 */
	public void testAppearingHitIsShown() {
		ViewChannel filter = new DefaultViewChannel("filter");
		startTree(Set.of(), null, List.of(_input, filter), List.of(), Function.identity());
		_observer.withFilter(filter);
		filter.set("a");
		node(_a).setExpanded(false);

		_children.put(_b, new ArrayList<>(List.of(_a1)));
		_children.put(_a1, new ArrayList<>(List.of(_a2)));
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _b);

		assertFalse(node(_a).isExpanded());
		assertTrue(node(_b).isExpanded());
		assertTrue(node(_b).getChildAt(0).isExpanded());
	}

	/**
	 * Tests that a tree narrowed by its filter that is built from another root object starts afresh
	 * once the filter is cleared.
	 */
	public void testFilterClearedAfterRootChange() {
		ViewChannel filter = new DefaultViewChannel("filter");
		startTree(Set.of(), null, List.of(_input, filter), List.of(), Function.identity());
		_observer.withFilter(filter);
		expand(_a);
		filter.set("a");

		Item otherRoot = item("otherRoot");
		_children.put(otherRoot, new ArrayList<>(List.of(_a, _b)));
		_input.set(otherRoot);
		assertTrue("The hits of the other tree are shown.", node(_a).isExpanded());

		filter.set(null);
		assertFalse(node(_a).isExpanded());
	}

	/**
	 * Tests that a filter set while the tree is not displayed shows its hits when it is displayed
	 * again.
	 */
	public void testFilterChangeWhileDetachedIsCaughtUp() {
		ViewChannel filter = new DefaultViewChannel("filter");
		startTree(Set.of(), null, List.of(_input, filter), List.of(), Function.identity());
		_observer.withFilter(filter);
		_observer.detach();
		filter.set("a");
		_observer.attach(_scope);
		assertTrue(node(_a).isExpanded());
	}

	/**
	 * Tests that a tree of unbounded depth is not opened by its filter.
	 */
	public void testFilterOfUnboundedTree() {
		ViewChannel filter = new DefaultViewChannel("filter");
		_children.put(_a1, new ArrayList<>(List.of(_a)));
		_finite = false;
		startTree(Set.of(), null, List.of(_input, filter), List.of(), Function.identity());
		_observer.withFilter(filter);
		expand(_b);
		filter.set("a");
		assertFalse(node(_a).isExpanded());
	}

	/**
	 * Tests that a change of a row-independent input builds nothing: the tree, its nodes and its
	 * open subtrees stay, and the display is only told that the inputs changed.
	 */
	public void testRowIndependentInputChangeKeepsTheTree() {
		ViewChannel selection = new DefaultViewChannel("selection");
		int[] replaced = { 0 };
		int[] inputsChanged = { 0 };
		startTree(Set.of(), null, List.of(_input, selection), List.of(selection), display -> new ObservableTreeModel.Display() {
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
				replaced[0]++;
				display.treeReplaced(treeModel, opened, rootChanged);
			}

			@Override
			public void inputsChanged() {
				inputsChanged[0]++;
			}
		});
		DefaultTreeUINode nodeA = expand(_a);
		DefaultTreeUINode rootNode = root();
		int callsBefore = _childListsComputed.size();

		selection.set(_a1);

		assertEquals("The tree is not built anew.", 0, replaced[0]);
		assertEquals("The display is told that the inputs changed.", 1, inputsChanged[0]);
		assertEquals("No child list is computed again.", callsBefore, _childListsComputed.size());
		assertSame(rootNode, root());
		assertSame(nodeA, node(_a));
		assertTrue("The subtree the user opened stays open.", nodeA.isExpanded());

		Item otherRoot = item("otherRoot");
		_children.put(otherRoot, new ArrayList<>(List.of(_a)));
		_input.set(otherRoot);

		assertEquals("A change of another input builds the tree anew.", 1, replaced[0]);
		assertSame(otherRoot, root().getBusinessObject());
		assertEquals("Only a row-independent input tells about an input change.", 1, inputsChanged[0]);
	}

	/**
	 * Tests that a display returning on screen shows the model as it is now: what changed while
	 * nobody was observing reaches the tree when the observation begins again.
	 */
	public void testChangeWhileDetachedIsCaughtUp() {
		startTree(Set.of());
		DefaultTreeUINode nodeA = expand(_a);

		_observer.detach();
		Item c = item("c");
		_children.put(_root, new ArrayList<>(List.of(_a, c)));
		assertEquals("A suspended observation follows nothing.", List.of(_a, _b), childObjects(root()));

		_observer.attach(_scope);

		assertEquals("The observation resuming shows the children as they are now.",
			List.of(_a, c), childObjects(root()));
		assertSame("The node of the object that stayed is the one the display was working with.",
			nodeA, node(_a));
		assertTrue("The subtree the user opened is still open.", nodeA.isExpanded());
	}

	/**
	 * Tests that a change of an object made while nobody was observing reaches the display when the
	 * observation begins again, although it leaves the tree as it is: what a display shows of an
	 * object may be an attribute that changed.
	 */
	public void testAttributeChangeWhileDetachedReachesTheDisplay() {
		RecordingDisplay recorder = new RecordingDisplay();
		startTree(Set.of(), null, List.of(_input), List.of(), recorder);
		DefaultTreeUINode nodeA = expand(_a);
		DefaultTreeUINode nodeA1 = node(_a1);
		DefaultTreeUINode nodeB = node(_b);

		_observer.detach();
		recorder.clear();
		_observer.attach(_scope);

		assertSame("The tree stays as it is.", nodeA, node(_a));
		assertSame("The tree stays as it is.", nodeA1, node(_a1));
		assertTrue("Every displayed node is invalidated.",
			recorder._invalidated.containsAll(List.of(root(), nodeA, nodeB, nodeA1, node(_a2))));
		assertEquals("The display is told that its nodes changed.", 1, recorder._nodesChanged);
	}

	/**
	 * Tests that the structure listeners are told when the observation begins again, so that what
	 * they compute from the tree follows what happened while nobody was observing.
	 */
	public void testResumeIsAnnounced() {
		startTree(Set.of());
		expand(_a);
		int[] announced = { 0 };
		_observer.addStructureListener(() -> announced[0]++);

		_observer.detach();
		_observer.attach(_scope);
		assertEquals("Resuming announces the tree, even where it stays as it is.", 1, announced[0]);

		_observer.detach();
		_children.put(_root, new ArrayList<>(List.of(_a)));
		_observer.attach(_scope);
		assertEquals("Resuming announces the tree that changed meanwhile.", 2, announced[0]);
		assertEquals(List.of(_a), childObjects(root()));
	}

	/**
	 * Tests that an observation beginning for the first time tells the display nothing: the tree
	 * was just built from the objects as they are.
	 */
	public void testFirstAttachTellsTheDisplayNothing() {
		RecordingDisplay recorder = new RecordingDisplay();
		startTree(Set.of(), null, List.of(_input), List.of(), recorder);

		assertEquals("Nothing is invalidated.", List.of(), recorder._invalidated);
		assertEquals("The display is not told about changed nodes.", 0, recorder._nodesChanged);
		assertEquals("The tree is not replaced.", 0, recorder._replaced);
	}

	/**
	 * Tests that an input written before the observation begins is answered as a change of it is
	 * answered later, though the root object is the same, where the display declares the values it was
	 * computed with: by building the tree anew for an ordinary input, by telling the display for a
	 * cell input and a row-independent input.
	 */
	public void testDisplayedInputChangeBeforeAttachIsCaughtUp() {
		ViewChannel ordinary = new DefaultViewChannel("ordinary");
		ViewChannel independent = new DefaultViewChannel("independent");
		ViewChannel cell = new DefaultViewChannel("cell");
		List<ViewChannel> inputs = List.of(_input, ordinary, independent);
		for (ViewChannel changed : Arrays.asList(ordinary, independent, cell, null)) {
			for (boolean rebuilt : new boolean[] { false, true }) {
				List<String> told = new ArrayList<>();
				createTree(Set.of(), null, inputs, List.of(independent), display -> new ObservableTreeModel.Display() {
					@Override
					public void invalidateNode(DefaultTreeUINode node) {
						told.add("invalidated");
					}

					@Override
					public void nodesChanged() {
						told.add("cell");
					}

					@Override
					public void treeReplaced(DefaultTreeUINodeModel treeModel, List<DefaultTreeUINode> opened,
							boolean rootChanged) {
						assertFalse(rootChanged);
						told.add("ordinary");
					}

					@Override
					public void inputsChanged() {
						told.add("independent");
					}
				});
				_observer.withCellInputs(List.of(cell))
					.withDisplayedInputs(DisplayedInputs.of(inputs, List.of(cell)));
				if (changed != null) {
					changed.set(new Object());
				}
				if (rebuilt) {
					_observer.attachRebuilt(_scope);
				} else {
					_observer.attach(_scope);
				}
				assertEquals("A display built from the tree as it is now is told nothing.",
					rebuilt || changed == null ? List.of() : List.of(((DefaultViewChannel) changed).getName()), told);
				_observer.detach();
			}
		}
	}

	/**
	 * Tests that a filter set before the observation begins is one change for a display that also
	 * declares the values it was computed with: the tree is built anew once, open down to the hits,
	 * and is open as before once the filter is cleared.
	 */
	public void testFilterSetBeforeAttachIsCaughtUpOnce() {
		ViewChannel filter = new DefaultViewChannel("filter");
		List<ViewChannel> inputs = List.of(_input, filter);
		_children.put(_a1, new ArrayList<>(List.of(_a2)));
		RecordingDisplay recorder = new RecordingDisplay();
		createTree(Set.of(), null, inputs, List.of(), recorder);
		_observer.withFilter(filter).withDisplayedInputs(DisplayedInputs.of(inputs));

		filter.set("a");
		_observer.attach(_scope);
		assertEquals("The tree is replaced once.", 1, recorder._replaced);
		assertTrue(node(_a).isExpanded());
		assertTrue(node(_a1).isExpanded());

		filter.set("");
		assertFalse("Open as before the filter.", node(_a).isExpanded());
	}

	/**
	 * Tests that a change of an object the tree does not display leaves it alone: no child list is
	 * computed for an object nobody displays.
	 */
	public void testUnrelatedChangeIsIgnored() {
		startTree(Set.of(_itemType));
		expand(_a);
		int callsBefore = _childListsComputed.size();

		_scope.report(ModelChangeEvent.ChangeType.UPDATED, item("unrelated"));

		assertEquals("Nothing was computed again for an object nobody displays.",
			callsBefore, _childListsComputed.size());
		assertEquals(List.of(_a, _b), childObjects(root()));
	}

	/**
	 * Tests that a change of the tree is announced to the listeners, and that a change of an object
	 * that leaves the tree as it is announces nothing.
	 */
	public void testStructureChangeIsAnnounced() {
		startTree(Set.of());
		int[] announced = { 0 };
		_observer.addStructureListener(() -> announced[0]++);

		_scope.report(ModelChangeEvent.ChangeType.UPDATED, item("unrelated"));
		assertEquals("A change that leaves the tree as it is announces nothing.", 0, announced[0]);

		_children.put(_root, new ArrayList<>(List.of(_a)));
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _root);
		assertEquals("The node that is gone is announced.", 1, announced[0]);

		Item otherRoot = item("otherRoot");
		_children.put(otherRoot, new ArrayList<>(List.of(_a)));
		_input.set(otherRoot);
		assertEquals("The tree built anew is announced.", 2, announced[0]);
	}

	/**
	 * Tests that a listener dropped again is not announced to any more.
	 */
	public void testDroppedStructureListenerIsNotAnnouncedTo() {
		startTree(Set.of());
		int[] announced = { 0 };
		Runnable listener = () -> announced[0]++;
		_observer.addStructureListener(listener);
		_observer.removeStructureListener(listener);

		_children.put(_root, new ArrayList<>(List.of(_a)));
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _root);

		assertEquals(0, announced[0]);
	}

	/**
	 * Tests that an object reporting its own change loses its node where the list it hung in does
	 * not hold it any more - the object holding it is not reported as changed at all, which is what
	 * a change over the backwards side of a reference looks like.
	 */
	public void testUpdatedObjectLeavingTheListItHungIn() {
		startTree(Set.of());
		DefaultTreeUINode nodeA = expand(_a);

		_children.put(_a, new ArrayList<>(List.of(_a2)));
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _a1);

		assertNull("The node of the object that is no longer a child is gone.", node(_a1));
		assertEquals("What is left of the child list is displayed.", List.of(_a2), childObjects(nodeA));
		assertTrue("The node it hung in stays open.", nodeA.isExpanded());
	}

	/**
	 * Tests that an object that moved appears where it went, where the tree says what holds an
	 * object.
	 */
	public void testUpdatedObjectMovedToAnotherNode() {
		Item b1 = item("b1");
		_children.put(_b, new ArrayList<>(List.of(b1)));
		startTree(Set.of(), this::parentOf);
		DefaultTreeUINode nodeA = expand(_a);
		DefaultTreeUINode nodeB = expand(_b);

		move(_a1, _b);
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _a1);

		assertEquals("The object is gone from the node it came from.",
			List.of(_a2), childObjects(nodeA));
		assertEquals("The object is displayed where it went.",
			List.of(b1, _a1), childObjects(nodeB));
	}

	/**
	 * Tests that a tree that does not say what holds an object still loses the node of an object
	 * that moved away, while the node it went to is not computed again.
	 */
	public void testUpdatedObjectMovedWithoutAParentFunction() {
		Item b1 = item("b1");
		_children.put(_b, new ArrayList<>(List.of(b1)));
		startTree(Set.of());
		DefaultTreeUINode nodeA = expand(_a);
		DefaultTreeUINode nodeB = expand(_b);

		move(_a1, _b);
		int computedBefore = _childListsComputed.size();
		_scope.report(ModelChangeEvent.ChangeType.UPDATED, _a1);

		assertNull("The node of the object that left is gone.", node(_a1));
		assertEquals(List.of(_a2), childObjects(nodeA));
		assertEquals("The node the object went to is not computed again.",
			List.of(b1), childObjects(nodeB));
		assertFalse("The list of a node nothing was reported about is not computed again.",
			_childListsComputed.subList(computedBefore, _childListsComputed.size()).contains(_b));
	}

	/**
	 * Builds the tree over the structure the test holds and begins observing it.
	 *
	 * @param observedTypes
	 *        The types whose objects the tree places even while it has no node for them.
	 */
	private void startTree(Set<TLStructuredType> observedTypes) {
		startTree(observedTypes, null);
	}

	/**
	 * Builds the tree over the structure the test holds and begins observing it.
	 *
	 * @param observedTypes
	 *        The types whose objects the tree places even while it has no node for them.
	 * @param parentFunction
	 *        What holds an object in the structure, {@code null} for a tree that does not say.
	 */
	private void startTree(Set<TLStructuredType> observedTypes, Function<Object, Object> parentFunction) {
		startTree(observedTypes, parentFunction, List.of(_input), List.of(), Function.identity());
	}

	/**
	 * Builds the tree over the structure the test holds and begins observing it.
	 *
	 * @param observedTypes
	 *        The types whose objects the tree places even while it has no node for them.
	 * @param parentFunction
	 *        What holds an object in the structure, {@code null} for a tree that does not say.
	 * @param inputs
	 *        The input channels; the first one names the root.
	 * @param rowIndependentInputs
	 *        Those of the inputs whose changes cannot change the tree.
	 * @param display
	 *        Wraps the display of the tree control.
	 */
	private void startTree(Set<TLStructuredType> observedTypes, Function<Object, Object> parentFunction,
			List<ViewChannel> inputs, List<ViewChannel> rowIndependentInputs,
			Function<ObservableTreeModel.Display, ObservableTreeModel.Display> display) {
		createTree(observedTypes, parentFunction, inputs, rowIndependentInputs, display);
		_observer.attach(_scope);
	}

	/**
	 * Builds the tree as {@link #startTree(Set, Function, List, List, Function)} without observing
	 * it.
	 */
	private void createTree(Set<TLStructuredType> observedTypes, Function<Object, Object> parentFunction,
			List<ViewChannel> inputs, List<ViewChannel> rowIndependentInputs,
			Function<ObservableTreeModel.Display, ObservableTreeModel.Display> display) {
		ReactContext reactContext =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		TreeBuilder<DefaultTreeUINode> builder = builder();
		DefaultTreeUINodeModel treeModel = new DefaultTreeUINodeModel(builder, _input.get());
		_treeControl = new ReactTreeControl(reactContext, treeModel,
			new DefaultSingleSelectionModel<>(SelectionModelOwner.NO_OWNER),
			(context, model) -> new ReactTextControl(context, String.valueOf(model)));

		_observer = new ObservableTreeModel(display.apply(ObservableTreeModel.Display.of(_treeControl)), treeModel,
			args -> args[0], builder, parentFunction, observedTypes, inputs)
				.withRowIndependentInputs(rowIndependentInputs)
				.withCellInputs(_cellInputs);
	}

	/**
	 * The builder computing the children of a node from the structure the test holds, without the
	 * deleted ones.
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
				_childListsComputed.add(node.getBusinessObject());
				List<DefaultTreeUINode> children = new ArrayList<>();
				for (TLObject child : _children.getOrDefault(node.getBusinessObject(), List.of())) {
					if (!child.tValid()) {
						continue;
					}
					children.add(createNode(node.getModel(), node, child));
				}
				return children;
			}

			@Override
			public boolean isFinite() {
				return _finite;
			}
		};
	}

	/**
	 * Moves the given object out of the list it is in and into the list of the given object, as a
	 * command changing what holds it does.
	 */
	private void move(TLObject businessObject, TLObject newParent) {
		for (List<TLObject> children : _children.values()) {
			children.remove(businessObject);
		}
		_children.computeIfAbsent(newParent, key -> new ArrayList<>()).add(businessObject);
	}

	/**
	 * What holds the given object in the structure the test holds, {@code null} at its root and for
	 * an object it does not hold at all.
	 */
	private Object parentOf(Object businessObject) {
		for (Map.Entry<TLObject, List<TLObject>> entry : _children.entrySet()) {
			if (entry.getValue().contains(businessObject)) {
				return entry.getKey();
			}
		}
		return null;
	}

	/**
	 * Opens the subtree of the node standing for the given object, as the user does.
	 */
	private DefaultTreeUINode expand(TLObject businessObject) {
		DefaultTreeUINode node = node(businessObject);
		assertNotNull("No node for '" + businessObject + "'.", node);
		node.setExpanded(true);
		_treeControl.updateVisibleState();
		return node;
	}

	/**
	 * The root of the tree displayed now.
	 */
	private DefaultTreeUINode root() {
		return _observer.getTreeModel().getRoot();
	}

	/**
	 * The node standing for the given object, {@code null} where the tree holds none.
	 */
	private DefaultTreeUINode node(TLObject businessObject) {
		return TreeNodes.findComputedNode(root(), businessObject);
	}

	/**
	 * The objects the children of the given node stand for.
	 */
	private static List<Object> childObjects(DefaultTreeUINode node) {
		List<Object> result = new ArrayList<>();
		for (DefaultTreeUINode child : node.getChildren()) {
			result.add(child.getBusinessObject());
		}
		return result;
	}

	/**
	 * An object of the observed type with the given name.
	 */
	private Item item(String name) {
		return new Item(_itemType, name);
	}

	/**
	 * Object of the displayed structure, identified so that its changes can be observed.
	 */
	private static class Item extends TransientTLObjectImpl {

		private static final MOClassImpl TABLE = new MOClassImpl("test");

		private static long _nextId = 1;

		private final ObjectKey _id =
			new DefaultObjectKey(1, Revision.CURRENT_REV, TABLE, LongID.valueOf(_nextId++));

		private final String _name;

		private boolean _deleted;

		Item(TLStructuredType type, String name) {
			super(type, null);
			_name = name;
		}

		/**
		 * Makes this object one that was deleted.
		 */
		void markDeleted() {
			_deleted = true;
		}

		@Override
		public boolean tValid() {
			return !_deleted;
		}

		@Override
		public ObjectKey tId() {
			return _id;
		}

		@Override
		public String toString() {
			return _name;
		}
	}

	/**
	 * Wraps the display of the tree control and records what it is told.
	 */
	private class RecordingDisplay
			implements Function<ObservableTreeModel.Display, ObservableTreeModel.Display> {

		/** The nodes invalidated, in the order they were. */
		final List<DefaultTreeUINode> _invalidated = new ArrayList<>();

		/** How often the display was told that its nodes changed. */
		int _nodesChanged;

		/** How often the display was told that its inputs changed. */
		int _inputsChanged;

		/** How often the tree was replaced. */
		int _replaced;

		/** The deleted objects that had a node when the display was told anything. */
		final List<Object> _deletedSeen = new ArrayList<>();

		/**
		 * Forgets what was recorded so far.
		 */
		void clear() {
			_invalidated.clear();
			_nodesChanged = 0;
			_inputsChanged = 0;
			_replaced = 0;
			_deletedSeen.clear();
		}

		private void recordDeleted(DefaultTreeUINode node) {
			if (node.getBusinessObject() instanceof TLObject object && !object.tValid()) {
				_deletedSeen.add(object);
			}
			if (node.isInitialized()) {
				node.getChildren().forEach(this::recordDeleted);
			}
		}

		@Override
		public ObservableTreeModel.Display apply(ObservableTreeModel.Display display) {
			return new ObservableTreeModel.Display() {
				@Override
				public void invalidateNode(DefaultTreeUINode node) {
					_invalidated.add(node);
					display.invalidateNode(node);
				}

				@Override
				public void nodesChanged() {
					_nodesChanged++;
					recordDeleted(root());
					display.nodesChanged();
				}

				@Override
				public void inputsChanged() {
					_inputsChanged++;
					recordDeleted(root());
					display.inputsChanged();
				}

				@Override
				public void treeReplaced(DefaultTreeUINodeModel treeModel, List<DefaultTreeUINode> opened,
					boolean rootChanged) {
					_replaced++;
					display.treeReplaced(treeModel, opened, rootChanged);
				}
			};
		}
	}

	/**
	 * {@link ModelScope} the test delivers changes through.
	 *
	 * <p>
	 * A change reaches everybody observing anything, so that a display filtering the changes it acts
	 * on is asked to do that filtering.
	 * </p>
	 */
	private static class ReportingScope implements ModelScope {

		private final Set<ModelListener> _listeners = new LinkedHashSet<>();

		@Override
		public Registration addModelListener(ModelListener listener) {
			_listeners.add(listener);
			return Registration.onDispose(() -> removeModelListener(listener));
		}

		@Override
		public Registration addModelListener(TLStructuredType type, ModelListener listener) {
			_listeners.add(listener);
			return Registration.onDispose(() -> removeModelListener(type, listener));
		}

		@Override
		public Registration addModelListener(TLObject object, ModelListener listener) {
			_listeners.add(listener);
			return Registration.onDispose(() -> removeModelListener(object, listener));
		}

		@Deprecated
		@Override
		public boolean removeModelListener(ModelListener listener) {
			return _listeners.remove(listener);
		}

		@Deprecated
		@Override
		public boolean removeModelListener(TLStructuredType type, ModelListener listener) {
			return true;
		}

		@Deprecated
		@Override
		public boolean removeModelListener(TLObject object, ModelListener listener) {
			return true;
		}

		/**
		 * Reports the given change of the given object.
		 */
		void report(ModelChangeEvent.ChangeType kind, TLObject object) {
			ModelChangeEvent event = new Change(kind, object);
			for (ModelListener listener : Set.copyOf(_listeners)) {
				listener.notifyChange(event);
			}
		}
	}

	/**
	 * The change of a single object, as a {@link ModelScope} reports it.
	 *
	 * @param kind
	 *        What happened to the object.
	 * @param object
	 *        The object that changed.
	 */
	private record Change(ModelChangeEvent.ChangeType kind, TLObject object) implements ModelChangeEvent {

		@Override
		public ChangeType getChange(TLObject existingObject) {
			return existingObject == object ? kind : ChangeType.NONE;
		}

		@Override
		public Stream<? extends TLObject> getUpdated() {
			return objects(ChangeType.UPDATED);
		}

		@Override
		public Stream<? extends TLObject> getUpdated(TLStructuredType type) {
			return ofType(getUpdated(), type);
		}

		@Override
		public Stream<? extends TLObject> getCreated() {
			return objects(ChangeType.CREATED);
		}

		@Override
		public Stream<? extends TLObject> getCreated(TLStructuredType type) {
			return ofType(getCreated(), type);
		}

		@Override
		public Stream<? extends TLObject> getDeleted() {
			return objects(ChangeType.DELETED);
		}

		@Override
		public Stream<? extends TLObject> getDeleted(TLStructuredType type) {
			return ofType(getDeleted(), type);
		}

		private Stream<? extends TLObject> objects(ChangeType reported) {
			return kind == reported ? Stream.of(object) : Stream.empty();
		}

		private static Stream<? extends TLObject> ofType(Stream<? extends TLObject> objects,
				TLStructuredType type) {
			return objects.filter(object -> object.tType() == type);
		}
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestObservableTreeModel.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
