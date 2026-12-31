/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.list;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropProbeArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.Card;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.Column;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.ColumnHeader;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.Row;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.dnd.DropBinding;
import com.top_logic.layout.view.dnd.DropConfig;
import com.top_logic.layout.view.dnd.DropReference;
import com.top_logic.layout.view.dnd.DropSignature;
import com.top_logic.layout.view.list.DataGridDropConfig;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests dragging cards of a {@link ReactDataGridControl} onto its cells: a drop on another cell
 * runs the action chain of the matching declared drop with the column value and the row value of
 * the cell as its arguments and on its column and row channels, and a reorder function receives the
 * new order of the cell - after the chain for a drop on another cell, alone for a drop within a
 * cell. In a grid without rows, a cell is a column, and its row value is {@code null}.
 *
 * <p>
 * The drop is driven through the control seam the client uses - the {@code drop} command of the
 * grid, naming the grid as the source of the dragged card.
 * </p>
 */
public class TestDataGridDragDrop extends TestCase {

	/** The kind the cards are dragged as. */
	private static final String CARD_KIND = "card";

	/** A kind the grid never drags. */
	private static final String OTHER_KIND = "other";

	private static final String OPEN = "open";

	private static final String DONE = "done";

	private static final String A1 = "a1";

	private static final String A2 = "a2";

	private static final String B1 = "b1";

	private static final String UI = "ui";

	private static final String API = "api";

	private static final String C1 = "c1";

	/** The name the column drop gives the column value of the cell dropped onto. */
	private static final String LANE = "lane";

	/** A {@link ViewAction} remembering what the chain handed it, and when it ran. */
	private final class Recorder implements ViewAction {

		Object _input;

		ActionArguments _arguments;

		boolean _executed;

		@Override
		public void execute(ReactContext context, ActionArguments arguments, Continuation continuation) {
			_arguments = arguments;
			ViewAction.super.execute(context, arguments, continuation);
		}

		@Override
		public Object execute(ReactContext context, Object input) {
			_executed = true;
			_input = input;
			_sequence.add("chain");
			return input;
		}
	}

	/** What ran, in order: the drop chain and the reorder function. */
	private final List<Object> _sequence = new ArrayList<>();

	private ReactContext _context;

	private ReactDataGridControl _grid;

	private ViewChannel _columnChannel;

	private ViewChannel _rowChannel;

	private Recorder _onColumn;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_grid = new ReactDataGridControl(_context);
		_grid.setColumns(List.of(
			new Column(OPEN, OPEN, List.of(card(A1), card(A2))),
			new Column(DONE, DONE, List.of(card(B1)))));
		_grid.setDragSource(CARD_KIND, null);
		// The grid is displayed: only a displayed control can be addressed as the source of a drag.
		_grid.attach();
		_columnChannel = new DefaultViewChannel("dropColumn");
		_rowChannel = new DefaultViewChannel("dropRow");
		_rowChannel.set("stale");
		_onColumn = new Recorder();
	}

	private Card card(String item) {
		return new Card(item, new ReactControl(_context, null, "TLText"));
	}

	/**
	 * A drop onto the cells of the grid, publishing the column and the row value on their channels
	 * and naming the column value {@link #LANE}.
	 */
	private DropBinding.Drop columnDrop(String acceptedKind) {
		return new DropBinding.Drop(AcceptedKinds.of(List.of(acceptedKind)), DropSignature.CELL,
			Map.of(DropReference.COLUMN, _columnChannel, DropReference.ROW, _rowChannel), List.of(_onColumn),
			() -> ExecutableState.EXECUTABLE, ViewExecutabilityRule.ALWAYS_EXECUTABLE, null,
			List.of(DropConfig.OBJECTS_ARGUMENT, com.top_logic.layout.view.dnd.DropArguments.PATHS, LANE,
				com.top_logic.layout.view.dnd.DropArguments.ROW,
				com.top_logic.layout.view.dnd.DropArguments.X, com.top_logic.layout.view.dnd.DropArguments.Y));
	}

	/**
	 * A drop on another column runs the chain of the column drop with the dragged objects; the
	 * column value is published on the drop's column channel before and is an argument of the
	 * chain under its declared name, the row value of a grid without rows is {@code null}.
	 */
	public void testDropOnColumnRunsChain() {
		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(CARD_KIND))));

		assertNull(drop(A1, columnKey(1), DropZone.NONE));

		assertTrue("The chain of the column drop must run.", _onColumn._executed);
		assertEquals("The chain receives the dragged objects.", List.of(A1), _onColumn._input);
		assertEquals("The column value is published on the column channel.", DONE, _columnChannel.get());
		assertEquals("The column value is an argument under its declared name.", DONE,
			_onColumn._arguments.get(LANE));
		assertNull("A grid without rows has no row value.", _rowChannel.get());
		assertTrue(_onColumn._arguments.has(com.top_logic.layout.view.dnd.DropArguments.ROW));
		assertNull(_onColumn._arguments.get(com.top_logic.layout.view.dnd.DropArguments.ROW));
	}

	/**
	 * In a grid with rows, a drop on a cell of another row and column publishes the cell's column
	 * and row values and hands them to the chain; the reorder function then receives the target
	 * cell with its column and row value.
	 */
	public void testDropOnCellOfRowRunsChain() {
		useRows();
		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(CARD_KIND))));
		List<Object> reorders = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> {
			_sequence.add("reorder");
			reorders.add(column);
			reorders.add(row);
			reorders.add(objects);
		});

		assertNull(drop(A1, cellKey(1, 1), DropZone.NONE));

		assertTrue("The chain of the cell drop must run.", _onColumn._executed);
		assertEquals(List.of(A1), _onColumn._input);
		assertEquals("The column value is published on the column channel.", DONE, _columnChannel.get());
		assertEquals("The row value is published on the row channel.", API, _rowChannel.get());
		assertEquals(DONE, _onColumn._arguments.get(LANE));
		assertEquals(API, _onColumn._arguments.get(com.top_logic.layout.view.dnd.DropArguments.ROW));
		assertEquals("The chain runs before the reorder function.", List.of("chain", "reorder"), _sequence);
		assertEquals("The reorder function receives the target cell.", List.of(DONE, API, List.of(C1, A1)),
			reorders);
	}

	/**
	 * In a grid with rows, a drop within a cell runs the reorder function alone with the cell's
	 * column and row value, and a drop on the same column in another row is a drop on another cell.
	 */
	public void testReorderWithinCellOfRow() {
		useRows();
		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(CARD_KIND))));
		List<Object> reorders = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> {
			reorders.add(column);
			reorders.add(row);
			reorders.add(objects);
		});

		assertNull(drop(A2, cardKey(A1), DropZone.UPPER));
		assertFalse("A drop within a cell runs no drop chain.", _onColumn._executed);
		assertEquals(List.of(OPEN, UI, List.of(A2, A1)), reorders);

		reorders.clear();
		assertNull(drop(A2, cellKey(1, 0), DropZone.NONE));
		assertTrue("A drop on the same column in another row is a drop on another cell.", _onColumn._executed);
		assertEquals(OPEN, _columnChannel.get());
		assertEquals(API, _rowChannel.get());
		assertEquals(List.of(OPEN, API, List.of(A2)), reorders);
	}

	/**
	 * In a grid without rows, the reorder function receives no row value.
	 */
	public void testReorderWithoutRowsHasNoRow() {
		List<Object> rows = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> rows.add(row));

		assertNull(drop(A2, cardKey(A1), DropZone.UPPER));
		assertEquals(Collections.singletonList(null), rows);
	}

	/**
	 * Makes the tested grid one with rows: {@link #A1} and {@link #A2} in the cell of
	 * {@link #OPEN} and {@link #UI}, {@link #B1} in that of {@link #DONE} and {@link #UI},
	 * {@link #C1} in that of {@link #DONE} and {@link #API}.
	 */
	private void useRows() {
		_grid.setRows(List.of(new ColumnHeader(OPEN, OPEN), new ColumnHeader(DONE, DONE)), List.of(
			new Row(UI, UI, List.of(List.of(card(A1), card(A2)), List.of(card(B1)))),
			new Row(API, API, List.of(List.of(), List.of(card(C1))))));
	}

	/**
	 * A {@code <drop>} of a grid names the column value by {@value DropConfig#COLUMN_AS}, and a
	 * {@value DropConfig#TARGET_CHANNEL} there is a configuration error: a drop onto a cell has no
	 * target item.
	 */
	public void testDropConfiguration() throws ConfigurationException {
		DeclaredDrop named = compile("<drop column-as='lane' row-as='lane2' column-channel='c' row-channel='r'/>",
			new BufferingProtocol());
		assertEquals(List.of(DropConfig.OBJECTS_ARGUMENT, com.top_logic.layout.view.dnd.DropArguments.PATHS, LANE,
			"lane2", com.top_logic.layout.view.dnd.DropArguments.X, com.top_logic.layout.view.dnd.DropArguments.Y), named.names());

		for (String option : List.of(DropConfig.TARGET_CHANNEL + "='t'", DropConfig.TARGET_AS + "='t'")) {
			BufferingProtocol log = new BufferingProtocol();
			compile("<drop " + option + "/>", log);
			assertTrue("A grid drop must reject " + option + ".", log.hasErrors());
		}
	}

	private static DeclaredDrop compile(String xml, BufferingProtocol log) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(log);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(DropConfig.TAG_NAME,
			TypedConfiguration.getConfigurationDescriptor(DataGridDropConfig.class)));
		reader.setSource(CharacterContents.newContent(xml));
		DataGridDropConfig config = (DataGridDropConfig) reader.read();
		return DeclaredDrop.compile(context, config, DropSignature.CELL);
	}

	/**
	 * A refusal function refuses the drop with its reason: the chain does not run, and a probe
	 * answers the reason.
	 */
	public void testRefuseIfBlocksWithReason() {
		_grid.setDropTarget(new DropBinding(_context, List.of(new DropBinding.Drop(
			AcceptedKinds.of(List.of(CARD_KIND)), DropSignature.CELL, Map.of(DropReference.COLUMN, _columnChannel),
			List.of(_onColumn),
			() -> ExecutableState.EXECUTABLE, ViewExecutabilityRule.ALWAYS_EXECUTABLE,
			arguments -> DONE.equals(arguments.get(com.top_logic.layout.view.dnd.DropArguments.COLUMN)) ? "Not here." : null))));

		assertNotNull("The drop must be refused.", drop(A1, columnKey(1), DropZone.NONE));
		assertFalse("A refused drop runs no chain.", _onColumn._executed);

		Map<?, ?> verdict = probe(A1, columnKey(1), DropZone.NONE);
		assertEquals(Boolean.FALSE, verdict.get(DropSupport.VERDICT_ACCEPTED));
		assertEquals("Not here.", verdict.get(DropSupport.VERDICT_REASON));
	}

	/**
	 * A drag of a kind no drop accepts is refused, and no chain runs.
	 */
	public void testUnacceptedKindIsRefused() {
		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(OTHER_KIND))));

		assertNotNull(drop(A1, columnKey(1), DropZone.NONE));
		assertFalse(_onColumn._executed);
		assertEquals(Boolean.FALSE, probe(A1, columnKey(1), DropZone.NONE).get(DropSupport.VERDICT_ACCEPTED));
	}

	/**
	 * A drop on another column beside a card runs the chain first and then the reorder function,
	 * which receives the column with the dropped object at the drop position.
	 */
	public void testColumnChangeThenReorder() {
		List<Object> reorders = new ArrayList<>();
		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(CARD_KIND))));
		_grid.setReorder((column, row, objects) -> {
			_sequence.add("reorder");
			reorders.add(column);
			reorders.add(objects);
		});

		assertNull(drop(A1, cardKey(B1), DropZone.UPPER));

		assertEquals("The chain runs before the reorder function.", List.of("chain", "reorder"), _sequence);
		assertEquals(List.of(DONE, List.of(A1, B1)), reorders);
		assertEquals(DONE, _columnChannel.get());
	}

	/**
	 * A drop within a column runs the reorder function alone; without one it is refused.
	 */
	public void testReorderWithinColumn() {
		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(CARD_KIND))));

		assertNotNull("Without a reorder function, a drop within a column is refused.",
			drop(A2, cardKey(A1), DropZone.UPPER));
		assertFalse(_onColumn._executed);

		List<Object> reorders = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> {
			reorders.add(column);
			reorders.add(objects);
		});

		assertNull(drop(A2, cardKey(A1), DropZone.UPPER));
		assertFalse("A drop within a column runs no drop chain.", _onColumn._executed);
		assertEquals(List.of(OPEN, List.of(A2, A1)), reorders);

		reorders.clear();
		assertNull(drop(A1, columnKey(0), DropZone.NONE));
		assertEquals("A drop on the column appends.", List.of(OPEN, List.of(A2, A1)), reorders);

		reorders.clear();
		assertNull(drop(A2, cardKey(A1), DropZone.LOWER));
		assertEquals("A drop that keeps the order changes nothing.", List.of(), reorders);
	}

	/** Of equal objects, the card dragged moves, and it is inserted at the card dropped onto. */
	public void testReorderEqualObjects() {
		_grid.setColumns(List.of(new Column(OPEN, OPEN, List.of(card(A1), card(A2), card(A1), card(B1)))));
		List<Object> reorders = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> reorders.add(objects));
		List<String> keys = cardKeys(0);

		assertNull(dropCards(List.of(keys.get(2)), false, keys.get(1), DropZone.UPPER));
		assertNull(dropCards(List.of(keys.get(3)), false, keys.get(2), DropZone.UPPER));
		assertNull(dropCards(List.of(keys.get(1)), false, keys.get(2), DropZone.LOWER));
		assertEquals(List.of(List.of(A1, A1, A2, B1), List.of(A1, A2, B1, A1), List.of(A1, A1, A2, B1)), reorders);

		reorders.clear();
		_grid.setSelection(List.of(A1));
		assertNull(dropCards(List.of(keys.get(0), keys.get(2)), true, keys.get(3), DropZone.LOWER));
		assertEquals("The equal objects are selected and moved together.",
			List.of(List.of(A2, B1, A1, A1)), reorders);
	}

	/** An object dropped into a cell showing an equal one is added to it. */
	public void testDropBesideEqualObject() {
		_grid.setColumns(List.of(
			new Column(OPEN, OPEN, List.of(card(A1), card(A2))),
			new Column(DONE, DONE, List.of(card(B1), card(A1)))));
		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(CARD_KIND))));
		List<Object> reorders = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> reorders.add(objects));

		assertNull(dropCards(List.of(cardKeys(0).get(0)), false, cardKeys(1).get(0), DropZone.UPPER));
		assertTrue(_onColumn._executed);
		assertEquals(List.of(List.of(A1, B1, A1)), reorders);
	}

	/**
	 * An object dragged from elsewhere is moved within the cell where the grid displays it, equal
	 * objects as many cards as are dragged.
	 */
	public void testReorderByEqualObjectsFromElsewhere() {
		_grid.setColumns(List.of(new Column(OPEN, OPEN, List.of(card(A1), card(A2), card(A1), card(A1)))));
		List<Object> reorders = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> reorders.add(objects));
		ReactDataGridControl other = new ReactDataGridControl(_context);
		other.setColumns(List.of(new Column(OPEN, OPEN, List.of(card(A1), card(A1)))));
		other.setDragSource(CARD_KIND, null);
		other.attach();

		Map<String, Object> arguments = dropArguments(A1, columnKey(0), DropZone.NONE);
		arguments.put(DropArguments.SOURCE, other.getID());
		arguments.put(DropArguments.KEYS, cardKeys(other, 0));
		assertNull(CommandFailures.outcome(() -> _grid.executeClientCommand(ReactDataGridControl.CMD_DROP, arguments)));
		assertEquals(List.of(List.of(A2, A1, A1, A1)), reorders);
	}

	/**
	 * The grid announces its own kind as accepted while it reorders, so a drop within a column is
	 * offered, and the kinds of its drop target in any case.
	 */
	public void testAcceptedKinds() {
		assertEquals(List.of(), state().get(ReactDataGridControl.DROP_ACCEPTS));

		_grid.setReorder((column, row, objects) -> {
			// Nothing to do.
		});
		assertEquals(List.of(CARD_KIND), state().get(ReactDataGridControl.DROP_ACCEPTS));
		assertEquals(Boolean.TRUE, state().get(ReactDataGridControl.REORDER));

		_grid.setDropTarget(new DropBinding(_context, List.of(columnDrop(OTHER_KIND))));
		assertEquals(List.of(OTHER_KIND, CARD_KIND), state().get(ReactDataGridControl.DROP_ACCEPTS));
		assertEquals(Boolean.FALSE, state().get(ReactDataGridControl.DROP_ACCEPTS_ANY));
	}

	/**
	 * A grid whose cards are dragged without a kind accepts any drag while it reorders, since its
	 * own drags have no kind to be named by; a drag within a column is then reordered as before.
	 */
	public void testUnkindedGridReordersByAcceptingAny() {
		_grid.setDragSource(null, null);
		List<Object> reorders = new ArrayList<>();
		_grid.setReorder((column, row, objects) -> {
			reorders.add(column);
			reorders.add(objects);
		});

		assertEquals(Boolean.TRUE, state().get(ReactDataGridControl.DROP_ACCEPTS_ANY));
		assertNull(drop(A2, cardKey(A1), DropZone.UPPER));
		assertEquals(List.of(OPEN, List.of(A2, A1)), reorders);
	}

	private TopLogicException drop(String item, String targetKey, DropZone zone) {
		return CommandFailures.outcome(() -> _grid.executeClientCommand(ReactDataGridControl.CMD_DROP, dropArguments(item, targetKey, zone)));
	}

	/** Drops the cards of the given client keys. */
	private TopLogicException dropCards(List<String> cards, boolean selection, String targetKey, DropZone zone) {
		Map<String, Object> arguments = dropArguments(A1, targetKey, zone);
		arguments.put(DropArguments.KEYS, cards);
		arguments.put(DropArguments.SELECTION, Boolean.valueOf(selection));
		return CommandFailures.outcome(() -> _grid.executeClientCommand(ReactDataGridControl.CMD_DROP, arguments));
	}

	/** The client keys of the cards of the column at the given index of a grid without rows. */
	private List<String> cardKeys(int column) {
		return cardKeys(_grid, column);
	}

	private static List<String> cardKeys(ReactDataGridControl grid, int column) {
		List<?> cards = (List<?>) ((Map<?, ?>) ((List<?>) state(grid).get(ReactDataGridControl.COLUMNS)).get(column))
			.get(ReactDataGridControl.COLUMN_CARDS);
		return cards.stream().map(card -> (String) ((Map<?, ?>) card).get(ReactDataGridControl.CARD_KEY)).toList();
	}

	private Map<?, ?> probe(String item, String targetKey, DropZone zone) {
		Map<String, Object> arguments = dropArguments(item, targetKey, zone);
		arguments.put(DropProbeArguments.DRAG, "drag1");
		arguments.put(DropProbeArguments.PROBE, "probe1");
		_grid.executeClientCommand(ReactDataGridControl.CMD_DROP_PROBE, arguments);
		return (Map<?, ?>) ((Map<?, ?>) state().get(ReactDataGridControl.DROP_VERDICTS)).get("probe1");
	}

	private Map<String, Object> dropArguments(String item, String targetKey, DropZone zone) {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(DropArguments.SOURCE, _grid.getID());
		arguments.put(DropArguments.KEYS, List.of(cardKey(item)));
		arguments.put(DropArguments.SELECTION, Boolean.FALSE);
		arguments.put(DropArguments.TARGET_KEY, targetKey);
		arguments.put(DropArguments.ZONE, zone.wireName());
		return arguments;
	}

	/** The client key of the cell in the given row and column of a grid with rows. */
	private String cellKey(int row, int column) {
		Map<?, ?> rowState = rows().get(row);
		Map<?, ?> cell = (Map<?, ?>) ((List<?>) rowState.get(ReactDataGridControl.ROW_CELLS)).get(column);
		return (String) cell.get(ReactDataGridControl.CELL_KEY);
	}

	/** The client key of the column at the given index. */
	private String columnKey(int index) {
		return (String) columns().get(index).get(ReactDataGridControl.COLUMN_KEY);
	}

	/** The client key of the card of the given object. */
	private String cardKey(String item) {
		List<List<?>> cardLists = new ArrayList<>();
		for (Map<?, ?> column : columns()) {
			if (column.get(ReactDataGridControl.COLUMN_CARDS) != null) {
				cardLists.add((List<?>) column.get(ReactDataGridControl.COLUMN_CARDS));
			}
		}
		for (Map<?, ?> row : rows()) {
			for (Object cell : (List<?>) row.get(ReactDataGridControl.ROW_CELLS)) {
				cardLists.add((List<?>) ((Map<?, ?>) cell).get(ReactDataGridControl.CELL_CARDS));
			}
		}
		for (List<?> cards : cardLists) {
			for (Object card : cards) {
				String key = (String) ((Map<?, ?>) card).get(ReactDataGridControl.CARD_KEY);
				if (item.equals(_grid.item(key))) {
					return key;
				}
			}
		}
		throw new AssertionError("No card for: " + item);
	}

	@SuppressWarnings("unchecked")
	private List<Map<?, ?>> rows() {
		return (List<Map<?, ?>>) state().get(ReactDataGridControl.ROWS);
	}

	@SuppressWarnings("unchecked")
	private List<Map<?, ?>> columns() {
		return (List<Map<?, ?>>) state().get(ReactDataGridControl.COLUMNS);
	}

	private Map<?, ?> state() {
		return state(_grid);
	}

	private static Map<?, ?> state(ReactDataGridControl grid) {
		try {
			return (Map<?, ?>) JSON.fromString(grid.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * The test suite, started with the resource bundles a refusal reason is resolved with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestDataGridDragDrop.class, ResourcesModule.Module.INSTANCE));
	}

}
