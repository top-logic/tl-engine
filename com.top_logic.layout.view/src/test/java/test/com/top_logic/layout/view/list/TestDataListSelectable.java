/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.list;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import junit.framework.Test;

import test.com.top_logic.layout.view.element.AbstractSelectableTest;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.state.DataListState;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.list.DataListControl;
import com.top_logic.layout.view.list.DataListElement;

/**
 * Tests the condition which rows of a {@code <data-list>} can be selected
 * ({@link DataListElement.Config#getSelectable()}).
 */
public class TestDataListSelectable extends AbstractSelectableTest {

	private static final String BOUND = "selection=\"selected\"";

	/** The steps of the project, of which the one on the input channel and closed ones are locked. */
	private static final String VIEW = """
		<view>
			<data-list %s>
				<inputs><input channel="locked"/><input channel="project"/></inputs>
				<rows><![CDATA[locked -> project -> $project.get(`PROJECT#STEPS`)]]></rows>
				<selectable><![CDATA[row -> locked -> $row != $locked && $row.get(`STEP#NAME`) != "closed"]]></selectable>
			</data-list>
		</view>
		""".replace("PROJECT", qualified(PROJECT)).replace("STEPS", STEPS).replace("STEP", qualified(STEP))
		.replace("NAME", NAME);

	/** A click on a locked row leaves the selection as it is, with and without a channel. */
	public void testLockedRow() throws Exception {
		_locked.set(_second);
		for (String channel : List.of(BOUND, "")) {
			DataListControl list = list(channel);
			assertEquals(List.of(1), locked(list));
			select(list, 1);
			assertEquals(List.of(), selected(list));
			select(list, 0);
			select(list, 1);
			assertEquals(List.of(0), selected(list));
			assertEquals(channel.isEmpty() ? null : _first, _selected.get());
			dispose(list);
			_selected.set(null);
		}
	}

	/** A locked object leaves the channel; one the list has no row for stays. */
	public void testChannelReduced() throws Exception {
		_locked.set(_first);
		_selected.set(_first);
		DataListControl list = list(BOUND);
		assertNull("The value the list starts with.", _selected.get());
		assertEquals(List.of(), selected(list));

		_selected.set(_second);
		assertEquals(List.of(1), selected(list));
		_selected.set(_first);
		assertNull("A value written later.", _selected.get());
		assertEquals(List.of(), selected(list));

		_selected.set(Set.of(_first, _task));
		assertEquals(_task, _selected.get());
		_selected.set(FOREIGN);
		assertEquals(FOREIGN, _selected.get());
	}

	/** A collection of a single row selects it. */
	public void testSingletonCollection() throws Exception {
		DataListControl list = list(BOUND);
		_selected.set(List.of(_second));
		assertEquals(List.of(1), selected(list));
		_selected.set(List.of(_first, _second));
		assertEquals(List.of(), selected(list));
		assertEquals(List.of(_first, _second), _selected.get());
	}

	/** An input locks and unlocks rows; no other row is selected instead. */
	public void testInputChange() throws Exception {
		for (String channel : List.of(BOUND, "")) {
			_locked.set(null);
			DataListControl list = list(channel);
			assertEquals(List.of(), locked(list));
			select(list, 0);
			_locked.set(_second);
			assertEquals("Another row is locked.", List.of(0), selected(list));

			_locked.set(_first);
			assertNull(_selected.get());
			assertEquals(List.of(), selected(list));
			assertEquals(List.of(0), locked(list));

			_locked.set(null);
			assertEquals("Not selected by itself.", List.of(), selected(list));
			select(list, 0);
			assertEquals(List.of(0), selected(list));
			dispose(list);
			_selected.set(null);
		}
	}

	/** A change of the row object locks its row. */
	public void testDataChange() throws Exception {
		DataListControl list = list(BOUND);
		select(list, 0);
		renameStep(_second, "closed");
		assertEquals(_first, _selected.get());
		renameStep(_first, "closed");
		assertNull(_selected.get());
		assertEquals(List.of(0, 1), locked(list));
	}

	/** A selected row that leaves the list leaves the channel; an id naming no row changes nothing. */
	public void testVanishedRow() throws Exception {
		DataListControl list = list(BOUND);
		String gone = id(list, 0);
		select(list, 0);
		setSteps(List.of(_second));
		assertNull(_selected.get());

		select(list, 0);
		list.executeCommand(DataListControl.CMD_SELECT, Map.of(DataListControl.ARG_ID, gone));
		assertEquals(_second, _selected.get());
	}

	/** A list displays the value of a channel it cannot write, a locked row unselected. */
	public void testReadOnlyChannel() throws Exception {
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(_selected), values -> values[0]);
		register("derived", derived);
		_locked.set(_second);
		_selected.set(_first);

		DataListControl list = list("selection=\"derived\"");
		assertEquals(List.of(0), selected(list));
		_selected.set(_second);
		assertEquals(List.of(), selected(list));
		assertEquals(_second, _selected.get());
	}

	private DataListControl list(String attributes) throws Exception {
		return (DataListControl) attachedControl(VIEW.formatted(attributes));
	}

	private static void select(DataListControl list, int index) throws Exception {
		list.executeCommand(DataListControl.CMD_SELECT, Map.of(DataListControl.ARG_ID, id(list, index)));
	}

	private static String id(DataListControl list, int index) throws Exception {
		return (String) rows(list).get(index).get(DataListState.Row.ID__PROP);
	}

	/** The indices of the locked rows. */
	private static List<Integer> locked(DataListControl list) throws Exception {
		List<Map<?, ?>> rows = rows(list);
		return IntStream.range(0, rows.size())
			.filter(n -> Boolean.TRUE.equals(rows.get(n).get(DataListState.Row.LOCKED__PROP))).boxed().toList();
	}

	/** The index of the selected row. */
	private static List<Integer> selected(DataListControl list) throws Exception {
		List<Map<?, ?>> rows = rows(list);
		Object selected = state(list).get(DataListState.SELECTED_ID__PROP);
		return IntStream.range(0, rows.size())
			.filter(n -> rows.get(n).get(DataListState.Row.ID__PROP).equals(selected)).boxed().toList();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<?, ?>> rows(DataListControl list) throws Exception {
		return (List<Map<?, ?>>) state(list).get(DataListState.ROWS__PROP);
	}

	private static Map<?, ?> state(DataListControl list) throws Exception {
		return (Map<?, ?>) JSON.fromString(list.stateAsJSON());
	}

	/** The test suite. */
	public static Test suite() {
		return selectableSuite(TestDataListSelectable.class);
	}

}
