/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.list;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.datagrid.SelectCardArguments;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.list.DataGridCards;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.table.SelectionMode;

/**
 * Tests how {@link DataGridCards} distributes objects into the cells of a grid - its columns, and
 * its rows where it has them -, keeps their cards, and binds the selected cards to a channel.
 */
public class TestDataGridCards extends TestCase {

	/** Name of the channel holding the object a card displays. */
	private static final String ELEMENT_CHANNEL = "element";

	private static final String OPEN = "open";

	private static final String DOING = "doing";

	private static final String DONE = "done";

	private static final List<String> COLUMNS = List.of(OPEN, DOING, DONE);

	private static final String UI = "ui";

	private static final String API = "api";

	private static final List<String> ROWS = List.of(UI, API);

	private ViewContext _context;

	private Template _template;

	private DataGridCards _cards;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		// The tickets are no objects others observe, so the window reports no model scope - which
		// spares the test the knowledge base one is built from.
		_context = new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test")) {
			@Override
			public ModelScope getModelScope() {
				return null;
			}
		});
		_template = new Template();
		_cards = new DataGridCards(_context, List.of(_template), ELEMENT_CHANNEL, item -> ((Ticket) item)._status,
			column -> "Column " + column);
	}

	/**
	 * Makes the tested grid one with rows: the category of a ticket is its row value.
	 */
	private void useRows() {
		_cards = new DataGridCards(_context, List.of(_template), ELEMENT_CHANNEL, item -> ((Ticket) item)._status,
			column -> "Column " + column, item -> ((Ticket) item)._category, row -> "Row " + row);
	}

	/**
	 * The objects are placed in the columns their column values name, in the order they are given;
	 * an object whose column value is none of the columns is not displayed.
	 */
	public void testDistribution() {
		Ticket a = new Ticket(OPEN);
		Ticket b = new Ticket(DONE);
		Ticket c = new Ticket(OPEN);
		Ticket unknown = new Ticket("rejected");

		_cards.show(COLUMNS, List.of(a, b, c, unknown));

		List<Map<String, Object>> columns = columns();
		assertEquals("One column per column value.", 3, columns.size());
		assertEquals("Column " + OPEN, columns.get(0).get(ReactDataGridControl.COLUMN_LABEL));
		assertEquals("Column " + DOING, columns.get(1).get(ReactDataGridControl.COLUMN_LABEL));
		assertEquals("Column " + DONE, columns.get(2).get(ReactDataGridControl.COLUMN_LABEL));

		assertEquals("The objects of a column keep their order.", List.of(card(a), card(c)), cardIds(columns.get(0)));
		assertEquals(List.of(), cardIds(columns.get(1)));
		assertEquals(List.of(card(b)), cardIds(columns.get(2)));

		assertEquals(2, count(columns.get(0)));
		assertEquals(0, count(columns.get(1)));
		assertEquals(1, count(columns.get(2)));

		assertFalse("An object of an unknown column is not displayed.", grid().displays(unknown));
		assertEquals("No card was built for the object that is not displayed.", 3, _template.created().size());
	}

	/**
	 * An object that changes its column moves to the other column and keeps its card; the column
	 * keys stay the same.
	 */
	public void testMoveKeepsCard() {
		Ticket a = new Ticket(OPEN);
		Ticket b = new Ticket(OPEN);
		_cards.show(COLUMNS, List.of(a, b));
		ReactControl cardOfA = card(a);
		List<Object> keysBefore = columnKeys();

		a._status = DOING;
		_cards.show(COLUMNS, List.of(a, b));

		List<Map<String, Object>> columns = columns();
		assertEquals(List.of(card(b)), cardIds(columns.get(0)));
		assertEquals("The object is displayed in its new column.", List.of(cardOfA), cardIds(columns.get(1)));
		assertEquals(DOING, grid().columnOf(a));
		assertEquals("No card was built anew.", 2, _template.created().size());
		assertEquals("The columns keep their keys.", keysBefore, columnKeys());
	}

	/**
	 * With rows, each object is placed in the cell of its column and its row, in the order the
	 * objects are given; an object whose row value is none of the rows is not displayed. A column
	 * counts its cards over all rows, a row the cards of its cells.
	 */
	public void testRowDistribution() {
		useRows();
		Ticket a = new Ticket(OPEN, UI);
		Ticket b = new Ticket(DONE, API);
		Ticket c = new Ticket(OPEN, API);
		Ticket d = new Ticket(OPEN, UI);
		Ticket unknown = new Ticket(OPEN, "docs");

		_cards.show(COLUMNS, ROWS, List.of(a, b, c, d, unknown));

		List<Map<String, Object>> columns = columns();
		assertEquals(3, columns.size());
		assertEquals("Column " + DOING, columns.get(1).get(ReactDataGridControl.COLUMN_LABEL));
		assertEquals(List.of(3, 0, 1), List.of(count(columns.get(0)), count(columns.get(1)), count(columns.get(2))));
		assertNull("With rows, a column holds no cards of its own.", columns.get(0).get(ReactDataGridControl.COLUMN_CARDS));

		List<Map<String, Object>> rows = rows();
		assertEquals("One row per row value.", 2, rows.size());
		assertEquals("Row " + UI, rows.get(0).get(ReactDataGridControl.ROW_LABEL));
		assertEquals("Row " + API, rows.get(1).get(ReactDataGridControl.ROW_LABEL));
		assertEquals(2, ((Number) rows.get(0).get(ReactDataGridControl.ROW_COUNT)).intValue());
		assertEquals(2, ((Number) rows.get(1).get(ReactDataGridControl.ROW_COUNT)).intValue());

		assertEquals("The objects of a cell keep their order.", List.of(card(a), card(d)), cellCards(0, 0));
		assertEquals(List.of(), cellCards(0, 1));
		assertEquals(List.of(), cellCards(0, 2));
		assertEquals(List.of(card(c)), cellCards(1, 0));
		assertEquals(List.of(card(b)), cellCards(1, 2));

		assertEquals(API, grid().rowOf(b));
		assertEquals(DONE, grid().columnOf(b));
		assertFalse("An object of an unknown row is not displayed.", grid().displays(unknown));
		assertEquals("No card was built for the object that is not displayed.", 4, _template.created().size());
	}

	/**
	 * Rows and columns without cards are left out where requested.
	 */
	public void testHideEmpty() {
		useRows();
		Ticket a = new Ticket(OPEN, UI);
		Ticket b = new Ticket(DONE, UI);

		_cards.setHideEmpty(true, true);
		_cards.show(COLUMNS, ROWS, List.of(a, b));

		assertEquals(List.of("Column " + OPEN, "Column " + DONE), labels(columns(), ReactDataGridControl.COLUMN_LABEL));
		assertEquals(List.of("Row " + UI), labels(rows(), ReactDataGridControl.ROW_LABEL));
		assertEquals(List.of(card(b)), cellCards(0, 1));

		_cards.setHideEmpty(false, false);
		_cards.show(COLUMNS, ROWS, List.of(a, b));

		assertEquals(3, columns().size());
		assertEquals(2, rows().size());
	}

	/**
	 * A grid without rows leaves out the columns without cards where requested.
	 */
	public void testHideEmptyColumnsWithoutRows() {
		_cards.setHideEmpty(true, true);
		_cards.show(COLUMNS, List.of(new Ticket(DOING)));

		assertEquals(List.of("Column " + DOING), labels(columns(), ReactDataGridControl.COLUMN_LABEL));
		assertEquals("A grid without rows has no rows.", List.of(), rows());
	}

	/**
	 * An object that changes its row and its column moves to the other cell and keeps its card;
	 * the rows and the cells keep their keys.
	 */
	public void testRowChangeKeepsCard() {
		useRows();
		Ticket a = new Ticket(OPEN, UI);
		Ticket b = new Ticket(OPEN, UI);
		_cards.show(COLUMNS, ROWS, List.of(a, b));
		ReactControl cardOfA = card(a);
		List<Object> rowKeys = labels(rows(), ReactDataGridControl.ROW_KEY);
		List<Object> cellKeys = cellKeys();

		a._category = API;
		a._status = DOING;
		_cards.show(COLUMNS, ROWS, List.of(a, b));

		assertEquals(List.of(card(b)), cellCards(0, 0));
		assertEquals("The object is displayed in its new cell.", List.of(cardOfA), cellCards(1, 1));
		assertEquals(API, grid().rowOf(a));
		assertEquals("No card was built anew.", 2, _template.created().size());
		assertEquals("The rows keep their keys.", rowKeys, labels(rows(), ReactDataGridControl.ROW_KEY));
		assertEquals("The cells keep their keys.", cellKeys, cellKeys());
	}

	/**
	 * With rows, a range selection extends in display order: the rows from first to last, within a
	 * row the cells from first to last.
	 */
	public void testRangeAcrossRows() {
		useRows();
		Ticket a = new Ticket(DONE, UI);
		Ticket b = new Ticket(OPEN, API);
		Ticket c = new Ticket(DOING, API);
		Ticket d = new Ticket(DONE, API);
		_cards.show(COLUMNS, ROWS, List.of(a, b, c, d));
		grid().setSelectionMode(SelectionMode.MULTI);
		DefaultViewChannel selection = new DefaultViewChannel("selection");
		_cards.bindSelection(selection);

		select(a, false, false);
		select(c, false, true);

		assertEquals(Set.of(a, b, c), selection.get());
	}

	/**
	 * Each card's content is bound to a channel holding its object.
	 */
	public void testCardChannel() {
		Ticket a = new Ticket(OPEN);
		_cards.show(COLUMNS, List.of(a));

		assertSame(a, _template.channels().get(0).get());
	}

	/**
	 * Selecting a card writes its object to the selection channel and highlights it; a value written
	 * to the channel from elsewhere is highlighted as well.
	 */
	public void testSelection() {
		Ticket a = new Ticket(OPEN);
		Ticket b = new Ticket(DONE);
		_cards.show(COLUMNS, List.of(a, b));
		DefaultViewChannel selection = new DefaultViewChannel("selection");
		_cards.bindSelection(selection);

		assertEquals("Nothing is selected initially.", List.of(), state().get(ReactDataGridControl.SELECTED));

		String keyOfA = cardKey(a);
		grid().executeCommand(ReactDataGridControl.CMD_SELECT_CARD, Map.of(SelectCardArguments.CARD, keyOfA));

		assertSame("Selecting a card writes its object to the channel.", a, selection.get());
		assertEquals("The selected card is highlighted.", List.of(keyOfA), state().get(ReactDataGridControl.SELECTED));

		selection.set(b);

		assertEquals("A selection written from elsewhere is highlighted.", List.of(cardKey(b)),
			state().get(ReactDataGridControl.SELECTED));

		select(b, true, false);

		assertNull("A toggle of the selected card gives the single selection up.", selection.get());

		selection.set(Set.of(a, b));

		assertEquals("A single selection displays no set.", List.of(), state().get(ReactDataGridControl.SELECTED));
	}

	/**
	 * In the selection mode {@link SelectionMode#MULTI}, a toggle adds a card or takes it out again,
	 * a range adds the cards from the one clicked last in display order, and the selected cards are
	 * dragged together.
	 */
	public void testMultiSelection() {
		Ticket a = new Ticket(OPEN);
		Ticket b = new Ticket(OPEN);
		Ticket c = new Ticket(DOING);
		Ticket d = new Ticket(DONE);
		_cards.show(COLUMNS, List.of(a, b, c, d));
		grid().setSelectionMode(SelectionMode.MULTI);
		DefaultViewChannel selection = new DefaultViewChannel("selection");
		_cards.bindSelection(selection);
		assertEquals(Boolean.TRUE, state().get(ReactDataGridControl.MULTI_SELECT));

		select(b, false, false);
		assertSame("One selected card is written as its object.", b, selection.get());

		select(d, true, false);
		assertEquals("A toggle adds the card.", Set.of(b, d), selection.get());
		assertEquals(Set.of(cardKey(b), cardKey(d)), Set.copyOf(selectedKeys()));
		assertEquals("The selection is dragged in display order.", List.of(b, d),
			DraggedObject.objects(grid().dragSelection()));

		select(b, true, false);
		assertSame("A toggle of a selected card takes it out.", d, selection.get());

		select(a, false, false);
		select(c, false, true);
		assertEquals("A range adds the cards from the one clicked last, across columns.", Set.of(a, b, c),
			selection.get());

		select(d, false, false);
		assertSame("A plain selection replaces the selection.", d, selection.get());

		selection.set(Set.of(a, c));
		assertEquals("A set written from elsewhere is highlighted.", Set.of(cardKey(a), cardKey(c)),
			Set.copyOf(selectedKeys()));
	}

	private void select(Ticket ticket, boolean toggle, boolean range) {
		grid().executeCommand(ReactDataGridControl.CMD_SELECT_CARD, Map.of(
			SelectCardArguments.CARD, cardKey(ticket),
			SelectCardArguments.TOGGLE, Boolean.valueOf(toggle),
			SelectCardArguments.RANGE, Boolean.valueOf(range)));
	}

	@SuppressWarnings("unchecked")
	private List<Object> selectedKeys() {
		return (List<Object>) state().get(ReactDataGridControl.SELECTED);
	}

	/**
	 * A selected object that leaves the grid gives up the selection channel.
	 */
	public void testSelectedObjectLeaves() {
		Ticket a = new Ticket(OPEN);
		_cards.show(COLUMNS, List.of(a));
		DefaultViewChannel selection = new DefaultViewChannel("selection");
		selection.set(a);
		_cards.bindSelection(selection);
		assertEquals(List.of(cardKey(a)), state().get(ReactDataGridControl.SELECTED));

		a._status = "rejected";
		_cards.show(COLUMNS, List.of(a));

		assertNull("The selection names nothing displayed any more.", selection.get());
		assertEquals(List.of(), state().get(ReactDataGridControl.SELECTED));
	}

	private ReactDataGridControl grid() {
		return _cards.grid();
	}

	/**
	 * The card content control of the given object, as the template built it.
	 */
	private ReactControl card(Ticket ticket) {
		List<ViewChannel> channels = _template.channels();
		for (int n = 0; n < channels.size(); n++) {
			if (channels.get(n).get() == ticket) {
				return (ReactControl) _template.created().get(n);
			}
		}
		throw new AssertionError("No card built for: " + ticket);
	}

	/**
	 * The client key of the card of the given object.
	 */
	private String cardKey(Ticket ticket) {
		String controlId = card(ticket).getID();
		List<List<Map<String, Object>>> cardLists = new ArrayList<>();
		for (Map<String, Object> column : columns()) {
			if (cards(column) != null) {
				cardLists.add(cards(column));
			}
		}
		for (Map<String, Object> row : rows()) {
			for (Map<String, Object> cell : cells(row)) {
				cardLists.add(cellCardDescriptors(cell));
			}
		}
		for (List<Map<String, Object>> cards : cardLists) {
			for (Map<String, Object> card : cards) {
				if (controlId.equals(contentId(card))) {
					return (String) card.get(ReactDataGridControl.CARD_KEY);
				}
			}
		}
		throw new AssertionError("No card for: " + ticket);
	}

	/**
	 * The content controls of the cards of the cell in the given row and column, in display
	 * order.
	 */
	private List<ReactControl> cellCards(int row, int column) {
		return contents(cellCardDescriptors(cells(rows().get(row)).get(column)));
	}

	private List<Object> cellKeys() {
		List<Object> result = new ArrayList<>();
		for (Map<String, Object> row : rows()) {
			result.addAll(labels(cells(row), ReactDataGridControl.CELL_KEY));
		}
		return result;
	}

	/**
	 * The values of the given property of the given descriptors.
	 */
	private static List<Object> labels(List<Map<String, Object>> descriptors, String property) {
		List<Object> result = new ArrayList<>();
		for (Map<String, Object> descriptor : descriptors) {
			result.add(descriptor.get(property));
		}
		return result;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> cells(Map<String, Object> row) {
		return (List<Map<String, Object>>) row.get(ReactDataGridControl.ROW_CELLS);
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> cellCardDescriptors(Map<String, Object> cell) {
		return (List<Map<String, Object>>) cell.get(ReactDataGridControl.CELL_CARDS);
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> rows() {
		return (List<Map<String, Object>>) state().get(ReactDataGridControl.ROWS);
	}

	private List<Object> columnKeys() {
		List<Object> result = new ArrayList<>();
		for (Map<String, Object> column : columns()) {
			result.add(column.get(ReactDataGridControl.COLUMN_KEY));
		}
		return result;
	}

	/**
	 * The content controls of the cards of the given column, in display order.
	 */
	private List<ReactControl> cardIds(Map<String, Object> column) {
		return contents(cards(column));
	}

	/**
	 * The content controls of the given cards, in their order.
	 */
	private List<ReactControl> contents(List<Map<String, Object>> cards) {
		List<ReactControl> result = new ArrayList<>();
		for (Map<String, Object> card : cards) {
			String contentId = contentId(card);
			_template.created().stream()
				.filter(control -> ((ReactControl) control).getID().equals(contentId))
				.forEach(control -> result.add((ReactControl) control));
		}
		return result;
	}

	@SuppressWarnings("unchecked")
	private static String contentId(Map<String, Object> card) {
		Map<String, Object> descriptor = (Map<String, Object>) card.get(ReactDataGridControl.CARD_CONTENT);
		return (String) descriptor.get(ChildControl.CONTROL_ID__PROP);
	}

	private static int count(Map<String, Object> column) {
		return ((Number) column.get(ReactDataGridControl.COLUMN_COUNT)).intValue();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> cards(Map<String, Object> column) {
		return (List<Map<String, Object>>) column.get(ReactDataGridControl.COLUMN_CARDS);
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> columns() {
		return (List<Map<String, Object>>) state().get(ReactDataGridControl.COLUMNS);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> state() {
		try {
			return (Map<String, Object>) JSON.fromString(grid().stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * An object of the grid; its column value and its row value are what the tests switch.
	 */
	private static class Ticket {

		String _status;

		String _category;

		Ticket(String status) {
			this(status, null);
		}

		Ticket(String status, String category) {
			_status = status;
			_category = category;
		}
	}

	/**
	 * Template creating a bare control per instantiation, remembering the channel it is bound to.
	 */
	private static class Template implements UIElement {

		private final List<IReactControl> _created = new ArrayList<>();

		private final List<ViewChannel> _channels = new ArrayList<>();

		@Override
		public IReactControl createControl(ViewContext context) {
			_channels.add(context.resolveChannel(new ChannelRef(ELEMENT_CHANNEL)));

			ReactControl control = new ReactControl(context, null, "TLPanel");
			_created.add(control);
			return control;
		}

		/**
		 * The controls created so far, in creation order.
		 */
		public List<IReactControl> created() {
			return _created;
		}

		/**
		 * The channels the created controls are bound to, in creation order.
		 */
		public List<ViewChannel> channels() {
			return _channels;
		}
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestDataGridCards.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE));
	}

}
