/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.list;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.command.ArgumentsProbe;
import test.com.top_logic.layout.view.element.AbstractSelectableTest;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.layout.ActivateItemArguments;
import com.top_logic.layout.react.control.layout.ReactLayoutControl;
import com.top_logic.layout.react.control.layout.SelectItemArguments;
import com.top_logic.layout.react.control.datagrid.SelectCardArguments;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.list.DataGridElement;
import com.top_logic.layout.view.list.ObjectListElement;
import com.top_logic.model.TLObject;

/**
 * Tests the conditions which elements of an {@code <object-list>}
 * ({@link ObjectListElement.Config#getSelectable()}) and which cards of a {@code <data-grid>}
 * ({@link DataGridElement.Config#getSelectable()}) can be selected.
 */
public class TestItemsSelectable extends AbstractSelectableTest {

	private static final String A = "a";

	private static final String B = "b";

	private static final String C = "c";

	private static final String MULTI = "selection-mode=\"multi\"";

	private static final String BOUND = "selection=\"selected\"";

	/** A list of names, of which the one on the input channel is locked. */
	private static final String LIST = """
		<view>
			<object-list element-as="item" inputs="locked" items='["a", "b", "c"]' %s>
				<selectable>$item != $locked</selectable>
				<item><text input="element"/></item>
				%s
			</object-list>
		</view>
		""";

	private static final String ON_ACTIVATE =
		"<on-activate class=\"" + GenericViewCommand.class.getName() + "\"><action class=\""
			+ ArgumentsProbe.class.getName() + "\"/></on-activate>";

	/** The same names as the cards of a single column. */
	private static final String GRID = """
		<view>
			<data-grid column='"x"' columns='["x"]' element-as="item" inputs="locked" items='["a", "b", "c"]' %s>
				<selectable>$item != $locked</selectable>
				<card><text input="element"/></card>
			</data-grid>
		</view>
		""";

	/** The channel of the elements that change. */
	private static final String VALUES = "values";

	/** A list of the elements on the channel {@link #VALUES}. */
	private static final String VALUE_LIST = """
		<view>
			<object-list element-as="item" inputs="values" items="$values" %s>
				<item><text input="element"/></item>
				%s
			</object-list>
		</view>
		""";

	/** The same elements as the cards of a single column. */
	private static final String VALUE_GRID = """
		<view>
			<data-grid column='"x"' columns='["x"]' inputs="values" items="$values" %s>
				<card><text input="element"/></card>
			</data-grid>
		</view>
		""";

	/** The steps of the project in an element of the tag TAG, closed ones locked. */
	private static final String STEPS_VIEW = """
		<view>
			<TAG inputs="project" items="$project.get(`PROJECT#STEPS`)" %s>
				<selectable>$element.get(`STEP#NAME`) != "closed"</selectable>
				<CONTENT><text input="element"/></CONTENT>
			</TAG>
		</view>
		""".replace("PROJECT", qualified(PROJECT)).replace("STEPS", STEPS).replace("STEP", qualified(STEP))
		.replace("NAME", NAME);

	private static final String STEP_LIST =
		STEPS_VIEW.replace("TAG", "object-list").replace("CONTENT", "item");

	private static final String STEP_GRID = STEPS_VIEW.replace("TAG", "data-grid")
		.replace("CONTENT", "card").replace("%s", "column='\"x\"' columns='[\"x\"]' %s");

	/** A locked element is neither selected nor activated, and leaves the selection as it is. */
	public void testLockedElement() throws Exception {
		_locked.set(B);
		for (String mode : List.of("", MULTI)) {
			Items list = list(LIST.formatted(BOUND + " " + mode, ON_ACTIVATE));
			assertEquals(List.of(1), list.locked());
			assertNull("No open button.", list.actions().get(1));
			assertNotNull(list.actions().get(0));

			list.select(0);
			assertEquals(A, _selected.get());
			list.select(1);
			assertEquals("A click leaves the selection.", A, _selected.get());
			list.activate(1);
			assertEquals(A, _selected.get());
			assertEquals(List.of(), ArgumentsProbe.SEEN);

			list.activate(2);
			assertEquals(C, _selected.get());
			assertEquals(1, ArgumentsProbe.SEEN.size());
			ArgumentsProbe.reset();
			_selected.set(null);
			dispose(list.control());
		}
	}

	/** Without a selection channel, the condition decides which elements can be activated. */
	public void testActivationWithoutSelection() throws Exception {
		_locked.set(B);
		Items list = list(LIST.formatted("", ON_ACTIVATE));
		assertEquals(List.of(1), list.locked());
		list.activate(1);
		assertEquals(List.of(), ArgumentsProbe.SEEN);
		list.activate(0);
		assertEquals(A, ArgumentsProbe.SEEN.get(0).value());

		_locked.set(A);
		assertEquals(List.of(0), list.locked());
		assertNull(list.actions().get(0));
		assertNotNull("The element is unlocked.", list.actions().get(1));
		list.activate(0);
		assertEquals(1, ArgumentsProbe.SEEN.size());
	}

	/** A list that is neither selectable nor activatable only displays its elements. */
	public void testDisplayOnly() throws Exception {
		_locked.set(B);
		Items list = list(LIST.formatted("", ""));
		assertNull(list.state().get(ReactLayoutControl.LOCKED));
		assertNull(list.state().get(ReactLayoutControl.ITEM_KEYS));
	}

	/** A locked card is not selected, with and without a selection channel, and skipped by a range. */
	public void testLockedCard() throws Exception {
		_locked.set(B);
		for (String channel : List.of(BOUND, "")) {
			Items grid = grid(GRID.formatted(channel));
			assertEquals(List.of(1), grid.locked());
			grid.select(1);
			assertEquals(List.of(), grid.selected());
			grid.select(0);
			grid.select(1);
			assertEquals("A click leaves the selection.", List.of(0), grid.selected());
			assertEquals(channel.isEmpty() ? null : A, _selected.get());
			_selected.set(null);
			dispose(grid.control());

			grid = grid(GRID.formatted(channel + " " + MULTI));
			grid.select(0);
			grid.select(2, false, true);
			assertEquals("A range skips the locked card.", List.of(0, 2), grid.selected());
			grid.select(1, true, false);
			assertEquals(List.of(0, 2), grid.selected());
			assertEquals(channel.isEmpty() ? null : Set.of(A, C), _selected.get());
			_selected.set(null);
			dispose(grid.control());
		}
	}

	/** A value on the channel loses exactly the locked objects. */
	public void testChannelReduced() throws Exception {
		_locked.set(A);
		for (Factory view : bound(MULTI)) {
			_selected.set(Set.of(A, B, FOREIGN));
			Items items = view.create();
			assertEquals("The value the element starts with.", Set.of(B, FOREIGN), _selected.get());
			assertEquals(List.of(1), items.selected());

			_selected.set(Set.of(A, C, FOREIGN));
			assertEquals("A value written later.", Set.of(C, FOREIGN), _selected.get());
			assertEquals(List.of(2), items.selected());
			dispose(items.control());
			_selected.set(null);
		}
		for (Factory view : bound("")) {
			Items items = view.create();
			_selected.set(A);
			assertNull(_selected.get());
			_selected.set(FOREIGN);
			assertEquals("An object of another display stays.", FOREIGN, _selected.get());
			dispose(items.control());
			_selected.set(null);
		}
	}

	/** An input locks and unlocks items and keeps their content; no other item is selected instead. */
	public void testInputChange() throws Exception {
		for (Factory view : bound("")) {
			_locked.set(null);
			Items items = view.create();
			assertEquals(List.of(), items.locked());
			items.select(1);
			List<Object> contents = items.contents();
			_locked.set(C);
			assertEquals("Another item is locked.", B, _selected.get());
			assertEquals(List.of(1), items.selected());

			_locked.set(B);
			assertNull(_selected.get());
			assertEquals(List.of(), items.selected());
			assertEquals(List.of(1), items.locked());
			assertEquals("The contents are kept.", contents, items.contents());

			items.select(2);
			assertEquals("The item is unlocked.", C, _selected.get());
			dispose(items.control());
			_selected.set(null);
		}
	}

	/** An input written between building and displaying the element locks an item of the same objects. */
	public void testInputChangedBeforeDisplay() throws Exception {
		ReactLayoutControl list = (ReactLayoutControl) createdControl(LIST.formatted(BOUND, ""));
		ReactControl grid = createdControl(GRID.formatted(BOUND));
		for (Items items : List.of(new Items(list, (ReactLayoutControl) list.getChildren().get(0)),
			new Items(grid, grid))) {
			_locked.set(null);
			_selected.set(B);
			assertEquals(List.of(1), items.selected());
			_locked.set(B);
			items.control().attach();
			assertNull(_selected.get());
			assertEquals(List.of(), items.selected());
			assertEquals(List.of(1), items.locked());
			items.control().detach();
		}
	}

	/** The columns of a grid follow an input written between building and displaying it. */
	public void testColumnsFollowInputChangedBeforeDisplay() throws Exception {
		ReactControl grid = createdControl("""
			<view>
				<data-grid column='"x"' columns='["x", $locked]' inputs="locked" items='["a"]'>
					<card><text input="element"/></card>
				</data-grid>
			</view>
			""");
		_locked.set("y");
		grid.attach();
		List<?> columns = (List<?>) new Items(grid, grid).state().get(ReactDataGridControl.COLUMNS);
		assertEquals("y", ((Map<?, ?>) columns.get(1)).get(ReactDataGridControl.COLUMN_LABEL));
	}

	/** An input change takes only the locked item out of several, and keeps foreign objects. */
	public void testInputChangeMulti() throws Exception {
		for (Factory view : bound(MULTI)) {
			_locked.set(null);
			_selected.set(Set.of(A, B, FOREIGN));
			Items items = view.create();
			_locked.set(A);
			assertEquals(Set.of(B, FOREIGN), _selected.get());
			assertEquals(List.of(1), items.selected());
			dispose(items.control());
			_selected.set(null);
		}
	}

	/** A change of the displayed object locks its item. */
	public void testDataChange() throws Exception {
		for (boolean cards : new boolean[] { false, true }) {
			String view = (cards ? STEP_GRID : STEP_LIST).formatted(BOUND);
			renameStep(_first, "first");
			renameStep(_second, "second");
			Items items = cards ? grid(view) : list(view);
			items.select(0);
			renameStep(_second, "closed");
			assertEquals("Another item is locked.", _first, _selected.get());
			assertEquals(List.of(1), items.locked());

			renameStep(_first, "closed");
			assertNull(_selected.get());
			assertEquals(List.of(0, 1), items.locked());

			renameStep(_first, "open");
			assertNull("An unlocked item is not selected by itself.", _selected.get());
			items.select(0);
			assertEquals(_first, _selected.get());
			dispose(items.control());
			_selected.set(null);
		}
	}

	/** Without a selection channel, a card that becomes locked leaves the selection as well. */
	public void testCardWithoutChannel() throws Exception {
		Items grid = grid(STEP_GRID.formatted(MULTI));
		grid.select(0);
		grid.select(1, true, false);
		renameStep(_first, "closed");
		assertEquals(List.of(1), grid.selected());
		assertEquals(Set.<TLObject> of(_second), ((ReactDataGridControl) grid.control()).getSelection());
	}

	/** Equal elements are an item each, which keeps its key and content; they are selected together. */
	public void testEqualElements() throws Exception {
		DefaultViewChannel values = register(VALUES);
		List<Factory> displays = List.of(
			() -> list(VALUE_LIST.formatted(BOUND, "")),
			() -> grid(VALUE_GRID.formatted(BOUND)));
		for (Factory display : displays) {
			values.set(List.of(A, B, A));
			_selected.set(null);
			Items items = display.create();
			List<Object> keys = items.keys();
			assertEquals(3, new HashSet<>(keys).size());
			List<Object> contents = items.contents();
			assertEquals(3, new HashSet<>(contents).size());

			items.select(2);
			assertEquals(A, _selected.get());
			assertEquals(List.of(0, 2), items.selected());

			values.set(List.of(A, C, B, A));
			assertEquals(keys, List.of(items.keys().get(0), items.keys().get(2), items.keys().get(3)));
			assertEquals(contents, List.of(items.contents().get(0), items.contents().get(2), items.contents().get(3)));
			assertEquals(List.of(0, 3), items.selected());

			values.set(List.of(B, A));
			assertEquals(List.of(1), items.selected());
			values.set(List.of(B));
			assertNull(_selected.get());
			dispose(items.control());
		}
	}

	/** A toggle takes equal elements out together, and a range starts and ends at the element clicked. */
	public void testSeveralEqualElements() throws Exception {
		DefaultViewChannel values = register(VALUES);
		List<Factory> displays = List.of(
			() -> list(VALUE_LIST.formatted(BOUND + " " + MULTI, "")),
			() -> grid(VALUE_GRID.formatted(BOUND + " " + MULTI)));
		for (Factory display : displays) {
			values.set(List.of(A, B, A, C));
			_selected.set(null);
			Items items = display.create();
			items.select(0);
			assertEquals(List.of(0, 2), items.selected());
			items.select(1, true, false);
			assertEquals(List.of(0, 1, 2), items.selected());
			items.select(2, true, false);
			assertEquals(List.of(1), items.selected());

			items.select(2);
			items.select(3, false, true);
			assertEquals("Not from the first of the equal elements.", Set.of(A, C), _selected.get());
			dispose(items.control());
		}
	}

	/** A stored object is one item, however often it is given. */
	public void testStoredElementGivenTwice() throws Exception {
		DefaultViewChannel values = register(VALUES);
		values.set(List.of(_first, _second, _first));
		assertEquals(2, list(VALUE_LIST.formatted(BOUND, "")).keys().size());
		assertEquals(2, list(VALUE_LIST.formatted("", ON_ACTIVATE)).keys().size());
		assertEquals(2, grid(VALUE_GRID.formatted("")).keys().size());
	}

	/** Each of equal elements is opened by itself, in a selectable list and in one that is not. */
	public void testActivateEqualElement() throws Exception {
		register(VALUES).set(List.of(A, B, A));
		for (String attributes : List.of("", BOUND)) {
			ArgumentsProbe.reset();
			Items list = list(VALUE_LIST.formatted(attributes, ON_ACTIVATE));
			assertEquals(3, list.actions().size());
			list.activate(2);
			assertEquals(1, ArgumentsProbe.SEEN.size());
			assertEquals(A, ArgumentsProbe.SEEN.get(0).value());
			if (!attributes.isEmpty()) {
				assertEquals(List.of(0, 2), list.selected());
			}
			dispose(list.control());
		}
	}

	/** Creates the display of the names. */
	private interface Factory {
		Items create() throws Exception;
	}

	private List<Factory> bound(String mode) {
		return List.of(
			() -> list(LIST.formatted(BOUND + " " + mode, "")),
			() -> grid(GRID.formatted(BOUND + " " + mode)));
	}

	private Items list(String view) throws Exception {
		ReactLayoutControl display = (ReactLayoutControl) attachedControl(view);
		return new Items(display, (ReactLayoutControl) display.getChildren().get(0));
	}

	private Items grid(String view) throws Exception {
		ReactControl display = attachedControl(view);
		return new Items(display, display);
	}

	/**
	 * The items the client sees and operates.
	 *
	 * @param control
	 *        The control displaying the element.
	 * @param selector
	 *        The control displaying the items: the arrangement of the list, or the grid.
	 */
	private record Items(ReactControl control, ReactControl selector) {

		Map<?, ?> state() throws Exception {
			return (Map<?, ?>) JSON.fromString(selector.stateAsJSON());
		}

		private boolean isGrid() {
			return selector instanceof ReactDataGridControl;
		}

		private List<Map<?, ?>> cards() throws Exception {
			Map<?, ?> column = maps(state().get(ReactDataGridControl.COLUMNS)).get(0);
			return maps(column.get(ReactDataGridControl.COLUMN_CARDS));
		}

		private List<Object> keys() throws Exception {
			if (isGrid()) {
				return new ArrayList<>(cards().stream().map(card -> card.get(ReactDataGridControl.CARD_KEY)).toList());
			}
			return new ArrayList<>((List<?>) state().get(ReactLayoutControl.ITEM_KEYS));
		}

		/** The controls the items show. */
		List<Object> contents() {
			return new ArrayList<>(selector instanceof ReactLayoutControl layout ? layout.getChildren()
				: ((ReactDataGridControl) selector).scriptingItems().stream().flatMap(item -> item.controls().stream())
					.toList());
		}

		List<?> actions() throws Exception {
			return (List<?>) state().get(ReactLayoutControl.ITEM_ACTIONS);
		}

		/** The indices of the locked items. */
		List<Integer> locked() throws Exception {
			if (isGrid()) {
				List<Integer> result = new ArrayList<>();
				List<Map<?, ?>> cards = cards();
				for (int n = 0; n < cards.size(); n++) {
					if (Boolean.TRUE.equals(cards.get(n).get(ReactDataGridControl.CARD_LOCKED))) {
						result.add(n);
					}
				}
				return result;
			}
			return indices(state().get(ReactLayoutControl.LOCKED));
		}

		/** The indices of the selected items. */
		List<Integer> selected() throws Exception {
			return indices(state().get(isGrid() ? ReactDataGridControl.SELECTED : ReactLayoutControl.SELECTED));
		}

		private List<Integer> indices(Object itemKeys) throws Exception {
			List<Object> keys = keys();
			return ((List<?>) itemKeys).stream().map(keys::indexOf).sorted().toList();
		}

		void select(int index) throws Exception {
			select(index, false, false);
		}

		void select(int index, boolean toggle, boolean range) throws Exception {
			selector.executeClientCommand(
				isGrid() ? ReactDataGridControl.CMD_SELECT_CARD : ReactLayoutControl.CMD_SELECT_ITEM,
				Map.of(isGrid() ? SelectCardArguments.CARD : SelectItemArguments.KEY, keys().get(index),
					SelectItemArguments.TOGGLE, toggle, SelectItemArguments.RANGE, range));
		}

		void activate(int index) throws Exception {
			selector.executeClientCommand(ReactLayoutControl.CMD_ACTIVATE_ITEM,
				Map.of(ActivateItemArguments.KEY, keys().get(index)));
		}

		@SuppressWarnings("unchecked")
		private static List<Map<?, ?>> maps(Object value) {
			return (List<Map<?, ?>>) value;
		}

	}

	/** The test suite. */
	public static Test suite() {
		return selectableSuite(TestItemsSelectable.class);
	}

}
