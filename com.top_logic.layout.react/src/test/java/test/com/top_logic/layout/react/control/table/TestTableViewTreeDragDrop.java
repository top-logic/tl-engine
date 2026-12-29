/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.react.control.InteractionWithoutSession;
import test.com.top_logic.layout.react.control.dnd.DropOperations;
import test.com.top_logic.layout.react.control.dnd.DropOperations.Operation;
import test.com.top_logic.layout.react.control.dnd.DropRecording;

import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropEvent;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMarker;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropProbeArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.table.ExpandArguments;
import com.top_logic.layout.react.control.table.ScrollArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.mig.html.DefaultMultiSelectionModel;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.table.Column;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.Row;
import com.top_logic.table.SelectionMode;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableView;
import com.top_logic.table.TreeStructure;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.table.impl.TreeRowSource;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests dragging and dropping the rows of a {@link TableViewControl} whose rows form a tree.
 *
 * <p>
 * Such a table resolves a drop by the rules a tree resolves it by, over its rows. The test table
 * holds below the object {@link #ROOT} the rows {@link #A} (with the children {@link #A1},
 * {@link #A2}, expanded), {@link #B} (with the child {@link #B1}, collapsed) and {@link #C} (a
 * leaf).
 * </p>
 */
public class TestTableViewTreeDragDrop extends TestCase {

	private static final String ROOT = "root";

	private static final String A = "a";

	private static final String A1 = "a1";

	private static final String A2 = "a2";

	private static final String B = "b";

	private static final String B1 = "b1";

	private static final String C = "c";

	/** The drag kind the tests' sources and targets agree on. */
	private static final String ITEM = "item";

	/** The name of the single column of the test table. */
	private static final String NAME = "name";

	private final Map<String, List<String>> _children = new HashMap<>();

	private ReactContext _context;

	private TreeTable _table;

	/** A {@link TableViewControl} whose client state the test reads. */
	private static final class TreeTable extends TableViewControl<String> {

		TreeTable(ReactContext context, TableView<String> view) {
			super(context, view, true);
		}

		Object clientState(String key) {
			return getState(key);
		}

	}

	/** A {@link ReactTreeControl} whose client state the test reads. */
	private static final class Tree extends ReactTreeControl {

		Tree(ReactContext context, DefaultTreeUINodeModel model) {
			super(context, model, new DefaultMultiSelectionModel<>(SelectionModelOwner.NO_OWNER),
				(ctx, object) -> new ReactTextControl(ctx, String.valueOf(object)));
		}

		/** The id of the single node of the tree, as the client knows it. */
		@SuppressWarnings("unchecked")
		String singleNodeId() {
			List<Map<String, Object>> nodes = (List<Map<String, Object>>) getState(NODES);
			assertEquals("The test tree displays a single node.", 1, nodes.size());
			return (String) nodes.get(0).get(NODE_ID);
		}

	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_children.put(ROOT, List.of(A, B, C));
		_children.put(A, List.of(A1, A2));
		_children.put(B, List.of(B1));

		// One context, hence one control registry: a drop resolves its source control out of it.
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_table = treeTable();
		_table.setDragSource(ITEM);
		expand(A);
	}

	private TreeTable treeTable() {
		TreeStructure<String, String> structure = new TreeStructure<>() {
			@Override
			public List<String> roots() {
				return _children.get(ROOT);
			}

			@Override
			public List<String> children(String node) {
				return _children.getOrDefault(node, List.of());
			}

			@Override
			public boolean isLeaf(String node) {
				return children(node).isEmpty();
			}

			@Override
			public String businessObject(String node) {
				return node;
			}

			@Override
			public Object rootParent() {
				return ROOT;
			}
		};
		List<Column<String, ?>> columns = columns();
		TreeTable result = new TreeTable(_context, DefaultTableView.create(columns, new TreeRowSource<>(structure, columns)));
		// Only a displayed control can be addressed by its ID.
		result.attach();
		return result;
	}

	private static List<Column<String, ?>> columns() {
		return List.of(DefaultColumn.<String, String> builder(NAME, value -> value).sort(() -> Comparator.naturalOrder()).build());
	}

	/** A table whose rows form a tree tells the client to split them as tree nodes. */
	public void testTreeZonesAreAnnounced() {
		assertEquals(Boolean.TRUE, _table.clientState(TableViewControl.DROP_TREE_ZONES));

		List<Column<String, ?>> columns = columns();
		TreeTable flat = new TreeTable(_context, DefaultTableView.create(columns, new ListRowSource<>(List.of(A, B), columns)));
		assertEquals(Boolean.FALSE, flat.clientState(TableViewControl.DROP_TREE_ZONES));
	}

	/**
	 * The upper part of a row inserts before it among its siblings, the middle part as its first
	 * child (computing the children of a collapsed row), the lower part as the first child of an
	 * expanded row with children and after the row otherwise, and beside the rows as the last
	 * top-level row - under the object the top-level rows are the children of.
	 */
	public void testOrderedLocations() {
		Operation ordered = new Operation(DropMode.ORDERED);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, ordered));

		assertInserted(ordered, A, DropZone.UPPER, ROOT, A);
		assertInserted(ordered, A2, DropZone.UPPER, A, A2);
		assertInserted(ordered, B, DropZone.MIDDLE, B, B1);
		assertInserted(ordered, C, DropZone.MIDDLE, C, null);
		assertInserted(ordered, A, DropZone.LOWER, A, A1);
		assertInserted(ordered, B, DropZone.LOWER, ROOT, C);
		assertInserted(ordered, A2, DropZone.LOWER, A, null);
		assertInserted(ordered, C, DropZone.LOWER, ROOT, null);
		assertInserted(ordered, null, DropZone.NONE, ROOT, null);
	}

	/**
	 * Siblings are taken in the order they are displayed in: sorted in descending order, the first
	 * child of an expanded row is the one displayed first, and the sibling a row is followed by the
	 * one displayed after it.
	 */
	public void testOrderFollowsTheDisplayedSort() {
		Operation ordered = new Operation(DropMode.ORDERED);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, ordered));
		_table.getView().sort(new SortSpec(List.of(new SortColumn(NAME, false))));
		_table.refreshData();

		assertInserted(ordered, A, DropZone.LOWER, A, A2);
		assertInserted(ordered, C, DropZone.LOWER, ROOT, B);
		assertInserted(ordered, A1, DropZone.LOWER, A, null);
	}

	private void assertInserted(Operation ordered, String row, DropZone zone, Object parent, Object before) {
		assertApplied("An insertion at " + row + "/" + zone + " must be applied.", drop(dropAt(C, row, zone)));
		assertEquals("Insertion at " + row + "/" + zone + ".", new DropLocation.Insert(parent, before),
			ordered.lastLocation());
	}

	/**
	 * The marker of an insertion is a line before the row in its upper part, a highlight of the row
	 * in its middle, a line after it in its lower part, and a highlight of the table as a whole
	 * beside the rows.
	 */
	public void testOrderedMarkers() {
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, new Operation(DropMode.ORDERED)));

		probe("drag1", "upper", dropAt(C, B, DropZone.UPPER));
		probe("drag1", "middle", dropAt(C, B, DropZone.MIDDLE));
		probe("drag1", "lower", dropAt(C, B, DropZone.LOWER));
		probe("drag1", "beside", dropAt(C, null, DropZone.NONE));

		Map<String, Map<String, Object>> verdicts = verdicts();
		assertMarker(verdicts.get("upper"), DropMarker.BEFORE, rowKey(B));
		assertMarker(verdicts.get("middle"), DropMarker.INTO, rowKey(B));
		assertMarker(verdicts.get("lower"), DropMarker.AFTER, rowKey(B));
		assertMarker(verdicts.get("beside"), DropMarker.CONTROL, null);
	}

	/**
	 * A drop onto a row is made onto it in any of its zones and highlights it; beside the rows there
	 * is no row to drop onto.
	 */
	public void testOnto() {
		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.of(List.of(ITEM)), onto));

		for (DropZone zone : List.of(DropZone.UPPER, DropZone.MIDDLE, DropZone.LOWER)) {
			assertApplied("A drop onto a row applies in its " + zone + " zone.", drop(dropAt(C, A1, zone)));
			assertEquals(new DropLocation.Onto(A1), onto.lastLocation());
		}
		assertEquals(List.of(C), onto.applied().get(0).objects());

		probe("drag1", "p1", dropAt(C, A1, DropZone.MIDDLE));
		assertMarker(verdicts().get("p1"), DropMarker.INTO, rowKey(A1));

		assertRefused("Beside the rows there is nothing to drop onto.", drop(dropAt(C, null, DropZone.NONE)));
	}

	/**
	 * Of an insertion declared before a drop onto rows, the insertion takes the middle of a row -
	 * except where it refuses, there the drop onto the row takes over.
	 */
	public void testDeclaredOrderAndFallThrough() {
		Operation ordered = new Operation(DropMode.ORDERED,
			location -> C.equals(((DropLocation.Insert) location).parent()) ? DropOperations.REFUSAL : null);
		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, ordered, onto));

		assertApplied("", drop(dropAt(A1, B, DropZone.MIDDLE)));
		assertEquals(new DropLocation.Insert(B, B1), ordered.lastLocation());
		assertEquals(List.of(), onto.applied());

		assertApplied("", drop(dropAt(A1, C, DropZone.MIDDLE)));
		assertEquals("The refused insertion falls through to the drop onto the row.",
			new DropLocation.Onto(C), onto.lastLocation());
	}

	/** Dragging a selected row drags the whole selection, in display order. */
	public void testDragOfTheSelection() {
		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, onto));
		_table.selectRows(List.of(C, A1));

		Map<String, Object> ofSelection = dropAt(A1, B, DropZone.MIDDLE);
		ofSelection.put(DropArguments.SELECTION, Boolean.TRUE);
		assertApplied("", drop(ofSelection));
		assertEquals(List.of(A1, C), onto.applied().get(0).objects());
	}

	/**
	 * The same object at two places of the tree: the path of a dragged row names the objects of the
	 * place it was dragged from, and a recorded drop replays from that place.
	 */
	public void testPathOfAnObjectAtTwoPlaces() {
		TableViewControl<String> source = placeTable(List.of(
			new Place(A, List.of(new Place(A1), new Place(A2))),
			new Place(B, List.of(new Place(B1), new Place(A1)))));
		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, onto));
		assertEquals(List.of(A, A1, A2, B, B1, A1), objects(source));

		Map<String, Object> second = dropFrom(source, 5);
		assertApplied("", drop(second));
		assertEquals(List.of(A1), onto.applied().get(0).objects());
		assertEquals(List.of(List.of(B, A1)), onto.applied().get(0).paths());

		assertApplied("", drop(dropFrom(source, 1)));
		assertEquals(List.of(List.of(A, A1)), onto.applied().get(1).paths());

		String secondId = source.rowIdAt(5);
		String key = ScriptingModelKey.toJson(source.objectIdentities().keyOf(secondId));
		assertEquals("The second row is named by its path.", ScriptingModelKey.toJson(null, List.of(B, A1)), key);
		assertEquals("The first row is named by its object.", ScriptingModelKey.toJson(null, A1),
			ScriptingModelKey.toJson(source.objectIdentities().keyOf(source.rowIdAt(1))));
		String located = new InteractionWithoutSession().runWithContext(
			() -> source.objectIdentities().idOfKey(ScriptingModelKey.fromJson(key)));
		assertEquals("The path designates the second row.", secondId, located);
	}

	/**
	 * A path starts at the topmost displayed row: the object the top-level rows are the children of
	 * is not part of it, an object displayed as the only top-level row is.
	 */
	public void testPathStartsAtTheTopmostDisplayedRow() {
		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, onto));
		assertApplied("", drop(dropAt(A1, C, DropZone.MIDDLE)));
		assertEquals(List.of(List.of(A, A1)), onto.applied().get(0).paths());
		assertApplied("", drop(dropAt(B, C, DropZone.MIDDLE)));
		assertEquals(List.of(List.of(B)), onto.applied().get(1).paths());

		TableViewControl<String> withRoot =
			placeTable(List.of(new Place(ROOT, List.of(new Place(A, List.of(new Place(A1)))))));
		assertApplied("", drop(dropFrom(withRoot, 2)));
		assertEquals(List.of(List.of(ROOT, A, A1)), onto.applied().get(2).paths());
	}

	/**
	 * The paths of a dragged selection are in display order, like its objects. A selected row that is
	 * not displayed - below a collapsed row, or hidden by the filter - is not dragged and has no path.
	 */
	public void testPathsOfTheSelection() {
		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, onto));
		expand(B);
		_table.selectRows(List.of(C, B1, A2, A));
		Map<String, Object> ofSelection = dropAt(A, C, DropZone.MIDDLE);
		ofSelection.put(DropArguments.SELECTION, Boolean.TRUE);

		assertApplied("", drop(ofSelection));
		assertEquals(List.of(A, A2, B1, C), onto.applied().get(0).objects());
		assertEquals(List.of(List.of(A), List.of(A, A2), List.of(B, B1), List.of(C)),
			onto.applied().get(0).paths());

		collapse(B);
		assertApplied("", drop(ofSelection));
		assertEquals(List.of(List.of(A), List.of(A, A2), List.of(C)), onto.applied().get(1).paths());

		_table.search(A2);
		assertEquals("The filter keeps the ancestors of a match.", List.of(A, A2), objects(_table));
		ofSelection.put(DropArguments.TARGET_KEY, rowKey(A));
		assertApplied("", drop(ofSelection));
		assertEquals(List.of(List.of(A), List.of(A, A2)), onto.applied().get(2).paths());
	}

	/**
	 * A row whose holder the filter displays only for its sake, and a row whose holder is outside the
	 * rows the client was sent, have their complete path.
	 */
	public void testPathThroughFilteredAndUnsentRows() {
		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, onto));
		_table.search(A2);
		assertApplied("", drop(dropAt(A2, A, DropZone.MIDDLE)));
		assertEquals(List.of(List.of(A, A2)), onto.applied().get(0).paths());
		_table.search(null);

		List<Place> many = new ArrayList<>();
		for (int n = 0; n < 1000; n++) {
			many.add(new Place("p" + n));
		}
		TableViewControl<String> source = placeTable(List.of(new Place(A), new Place(B, many)));
		source.executeCommand("scroll", Map.of(ScrollArguments.START, 900, ScrollArguments.COUNT, 20));
		assertApplied("", drop(dropFrom(source, 911)));
		assertEquals(List.of(List.of(B, "p909")), onto.applied().get(1).paths());
	}

	/** The rows of a grouped table are below group headers, which stand for no object. */
	public void testPathInAGroupedTable() {
		List<Column<String, ?>> columns = List.of(
			DefaultColumn.<String, String> builder(NAME, value -> value).build(),
			DefaultColumn.<String, String> builder("first", value -> value.substring(0, 1)).build());
		TreeTable grouped = new TreeTable(_context,
			DefaultTableView.create(columns, new ListRowSource<>(List.of(A1, B1, A2), columns)));
		grouped.attach();
		grouped.setDragSource(ITEM);
		grouped.getView().group(new GroupSpec(List.of("first", NAME)));
		grouped.refreshData();
		List<Row<String>> rows = grouped.getView().rows(0, grouped.getView().rowCount());
		int last = -1;
		for (int n = 0; n < rows.size(); n++) {
			if (B1.equals(rows.get(n).data())) {
				last = n;
			}
		}
		assertTrue("The row is below two group headers.", last >= 0 && rows.get(last).depth() == 2);

		Operation onto = new Operation(DropMode.ONTO);
		_table.setDropTarget(new DropOperations(AcceptedKinds.ANY, onto));
		assertApplied("", drop(dropFrom(grouped, last)));
		assertEquals(List.of(List.of(B1)), onto.applied().get(0).paths());

		grouped.setSelectionMode(SelectionMode.MULTI);
		grouped.selectRows(List.of(A1, B1, A2));
		Map<String, Object> ofSelection = dropFrom(grouped, last);
		ofSelection.put(DropArguments.SELECTION, Boolean.TRUE);
		assertApplied("", drop(ofSelection));
		assertEquals(List.of(List.of(A1), List.of(A2), List.of(B1)), onto.applied().get(1).paths());
	}

	/** One place an object is displayed at: a node with an identity of its own. */
	private static final class Place {

		final String _object;

		final List<Place> _parts;

		Place(String object) {
			this(object, List.of());
		}

		Place(String object, List<Place> parts) {
			_object = object;
			_parts = parts;
		}

	}

	/** A table displaying the given places as a completely expanded tree. */
	private TableViewControl<String> placeTable(List<Place> roots) {
		TreeStructure<Place, String> structure = new TreeStructure<>() {
			@Override
			public List<Place> roots() {
				return roots;
			}

			@Override
			public List<Place> children(Place node) {
				return node._parts;
			}

			@Override
			public boolean isLeaf(Place node) {
				return node._parts.isEmpty();
			}

			@Override
			public String businessObject(Place node) {
				return node._object;
			}
		};
		List<Column<String, ?>> columns = columns();
		TreeRowSource<Place, String> rows = new TreeRowSource<>(structure, columns);
		rows.expand(rows.allRows().stream().map(Row::key).toList());
		TreeTable result = new TreeTable(_context, DefaultTableView.create(columns, rows));
		result.attach();
		result.setDragSource(ITEM);
		return result;
	}

	private static List<String> objects(TableViewControl<String> table) {
		return table.getView().rows(0, table.getView().rowCount()).stream().map(Row::data).toList();
	}

	/** A drop of the given row of the given table onto the row {@link #C} of the test table. */
	private Map<String, Object> dropFrom(TableViewControl<String> source, int rowIndex) {
		Map<String, Object> result = dropAt(C, C, DropZone.MIDDLE);
		result.put(DropArguments.SOURCE, source.getID());
		result.put(DropArguments.KEYS, List.of(source.rowIdAt(rowIndex)));
		return result;
	}

	/**
	 * A row dragged out of a tree table is dropped onto a node of a tree, and a node dragged out of
	 * a tree is inserted among the rows of a tree table: each drop resolves the other control as its
	 * source.
	 */
	public void testDragBetweenTreeTableAndTree() {
		Tree tree = tree();
		tree.setDragSource(ITEM, null);
		Operation ontoNode = new Operation(DropMode.ONTO);
		tree.setDropTarget(new DropOperations(AcceptedKinds.of(List.of(ITEM)), ontoNode));
		String nodeX = tree.singleNodeId();

		Map<String, Object> tableToTree = new HashMap<>();
		tableToTree.put(DropArguments.SOURCE, _table.getID());
		tableToTree.put(DropArguments.KEYS, List.of(rowKey(A2)));
		tableToTree.put(DropArguments.SELECTION, Boolean.FALSE);
		tableToTree.put(DropArguments.TARGET_KEY, nodeX);
		tableToTree.put(DropArguments.ZONE, DropZone.MIDDLE.wireName());
		assertApplied("A row is dropped onto a tree node.",
			CommandFailures.outcome(() -> tree.executeClientCommand(DropSupport.CMD_DROP, tableToTree)));
		assertEquals(List.of(A2), ontoNode.applied().get(0).objects());
		assertSame(_table, ontoNode.applied().get(0).source());
		assertEquals(new DropLocation.Onto("x"), ontoNode.lastLocation());

		Operation ordered = new Operation(DropMode.ORDERED);
		_table.setDropTarget(new DropOperations(AcceptedKinds.of(List.of(ITEM)), ordered));
		Map<String, Object> treeToTable = new HashMap<>();
		treeToTable.put(DropArguments.SOURCE, tree.getID());
		treeToTable.put(DropArguments.KEYS, List.of(nodeX));
		treeToTable.put(DropArguments.SELECTION, Boolean.FALSE);
		treeToTable.put(DropArguments.TARGET_KEY, rowKey(A1));
		treeToTable.put(DropArguments.ZONE, DropZone.LOWER.wireName());
		assertApplied("A tree node is inserted among the rows.", drop(treeToTable));
		assertEquals(List.of("x"), ordered.applied().get(0).objects());
		assertSame(tree, ordered.applied().get(0).source());
		assertEquals(new DropLocation.Insert(A, A2), ordered.lastLocation());
	}

	/**
	 * A drop is recorded with the keys of the dragged and the target row, and its replay inserts
	 * at the same place - also into a collapsed row and among the top-level rows.
	 */
	public void testRecordingRoundTrip() {
		Operation ordered = new Operation(DropMode.ORDERED);
		_table.setDropTarget(new DropOperations(AcceptedKinds.of(List.of(ITEM)), ordered));

		DropArguments lower = record(dropAt(C, A, DropZone.LOWER));
		assertEquals(List.of(ScriptingModelKey.toJson(null, C)), lower.getKeys());
		assertEquals(ScriptingModelKey.toJson(null, A), lower.getTargetKey());
		assertEquals("Recording applies nothing.", List.of(), ordered.applied());
		assertEquals(new DropLocation.Insert(A, A1), replay(ordered, lower).location());
		assertEquals(List.of(C), ordered.applied().get(0).objects());
		assertSame("A replayed drop names its source control.", _table, ordered.applied().get(0).source());
		assertEquals(ITEM, ordered.applied().get(0).kind());

		DropArguments intoCollapsed = record(dropAt(C, B, DropZone.MIDDLE));
		assertEquals(new DropLocation.Insert(B, B1), replay(ordered, intoCollapsed).location());

		DropArguments beside = record(dropAt(C, null, DropZone.NONE));
		assertNull(beside.getTargetKey());
		assertEquals(new DropLocation.Insert(ROOT, null), replay(ordered, beside).location());
	}

	/**
	 * A recorded drop onto a row that is no longer displayed - its parent was collapsed - fails
	 * naming the row's object rather than being applied somewhere else.
	 */
	public void testReplayOntoAnUndisplayedRowFails() {
		Operation ordered = new Operation(DropMode.ORDERED);
		_table.setDropTarget(new DropOperations(AcceptedKinds.of(List.of(ITEM)), ordered));
		DropArguments recorded = record(dropAt(C, A1, DropZone.UPPER));
		collapse(A);

		TopLogicException result = DropRecording.replay(_table, recorded);
		assertNotNull("A drop onto a row that is not displayed must not replay.", result);
		assertEquals(ErrorSeverity.ERROR, result.getSeverity());
		assertEquals(List.of(), ordered.applied());
	}

	private DropArguments record(Map<String, Object> arguments) {
		return DropRecording.record(_table, _table, arguments);
	}

	/** Replays the given recorded drop, and returns the event the given operation applied. */
	private DropEvent replay(Operation operation, DropArguments recorded) {
		int before = operation.applied().size();
		assertApplied("The recorded drop must replay.", DropRecording.replay(_table, recorded));
		assertEquals(before + 1, operation.applied().size());
		return operation.applied().get(before);
	}

	private TopLogicException drop(Map<String, Object> arguments) {
		return CommandFailures.outcome(() -> _table.executeClientCommand(DropSupport.CMD_DROP, arguments));
	}

	private void probe(String drag, String probe, Map<String, Object> drop) {
		Map<String, Object> arguments = new HashMap<>(drop);
		arguments.put(DropProbeArguments.DRAG, drag);
		arguments.put(DropProbeArguments.PROBE, probe);
		assertApplied("A probe never fails.", CommandFailures.outcome(() -> _table.executeClientCommand(DropSupport.CMD_DROP_PROBE, arguments)));
	}

	/**
	 * The arguments of a drop of the row of the given object in the given zone of the row of the
	 * given target object, beside the rows for a {@code null} target.
	 */
	private Map<String, Object> dropAt(String dragged, String target, DropZone zone) {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(DropArguments.SOURCE, _table.getID());
		arguments.put(DropArguments.KEYS, List.of(rowKey(dragged)));
		arguments.put(DropArguments.SELECTION, Boolean.FALSE);
		if (target != null) {
			arguments.put(DropArguments.TARGET_KEY, rowKey(target));
		}
		arguments.put(DropArguments.ZONE, zone.wireName());
		return arguments;
	}

	private void expand(String object) {
		_table.executeCommand(TableViewControl.CMD_EXPAND,
			Map.of(ExpandArguments.ROW_ID, rowKey(object),
				ExpandArguments.EXPANDED, Boolean.TRUE));
	}

	private void collapse(String object) {
		_table.executeCommand(TableViewControl.CMD_EXPAND,
			Map.of(ExpandArguments.ROW_ID, rowKey(object),
				ExpandArguments.EXPANDED, Boolean.FALSE));
	}

	/** The client-side key of the displayed row of the given object: the id the table displays it under. */
	private String rowKey(String object) {
		return _table.rowIdAt(rowIndex(object));
	}

	private int rowIndex(String object) {
		List<Row<String>> rows = _table.getView().rows(0, _table.getView().rowCount());
		for (int n = 0; n < rows.size(); n++) {
			if (object.equals(rows.get(n).data())) {
				return n;
			}
		}
		throw new IllegalArgumentException("The table displays no row for '" + object + "'.");
	}

	@SuppressWarnings("unchecked")
	private Map<String, Map<String, Object>> verdicts() {
		return (Map<String, Map<String, Object>>) _table.clientState(DropSupport.DROP_VERDICTS);
	}

	/** A tree of the single node {@code x} below a hidden root. */
	private Tree tree() {
		DefaultTreeUINodeModel model = new DefaultTreeUINodeModel(new TreeBuilder<>() {
			@Override
			public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> treeModel,
					DefaultTreeUINode parent, Object userObject) {
				return new DefaultTreeUINode(treeModel, parent, userObject);
			}

			@Override
			public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
				List<DefaultTreeUINode> children = new ArrayList<>();
				if (node.getParent() == null) {
					children.add(createNode(node.getModel(), node, "x"));
				}
				return children;
			}

			@Override
			public boolean isFinite() {
				return true;
			}
		}, "treeRoot");
		Tree result = new Tree(_context, model);
		result.attach();
		return result;
	}

	private static void assertMarker(Map<String, Object> verdict, DropMarker marker, String markerKey) {
		assertEquals("The drop must be accepted: " + verdict, Boolean.TRUE, verdict.get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(marker.wireName(), verdict.get(DropSupport.VERDICT_MARKER));
		assertEquals(markerKey, verdict.get(DropSupport.VERDICT_MARKER_KEY));
	}

	private static void assertRefused(String message, TopLogicException result) {
		assertNotNull(message, result);
		assertEquals(message + " A refused drop is a warning.", ErrorSeverity.WARNING, result.getSeverity());
	}

	private static void assertApplied(String message, TopLogicException result) {
		assertNull(message + " Refused with: " + result, result);
	}

	/**
	 * The test suite, started with the resource bundles a refused drop's message needs, and the
	 * {@link ModelResolver} a recorded drop names its objects with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTableViewTreeDragDrop.class, ResourcesModule.Module.INSTANCE,
				ModelResolver.Module.INSTANCE));
	}

}
