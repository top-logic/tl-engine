/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.selection;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.layout.react.control.selection.ItemSelection;
import com.top_logic.table.SelectionMode;

/**
 * Test case for {@link ItemSelection}.
 */
public class TestItemSelection extends TestCase {

	private int _nextKey;

	private List<List<String>> _published;

	private List<Set<Object>> _reported;

	private ItemSelection _selection;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_nextKey = 0;
		_published = new ArrayList<>();
		_reported = new ArrayList<>();
		_selection = new ItemSelection(() -> "k" + _nextKey++, _published::add);
		_selection.setListener(selection -> _reported.add(Set.copyOf(selection)));
		_selection.setItems(List.of("a", "b", "c", "d", "e"));
	}

	public void testKeysStableAcrossUpdates() {
		String keyOfB = key("b");
		String keyOfD = key("d");
		_selection.setItems(List.of("d", "x", "b"));
		assertEquals(keyOfB, key("b"));
		assertEquals(keyOfD, key("d"));
		assertNull(key("a"));
		assertFalse(_selection.displays("a"));
		assertTrue(_selection.displays("x"));
		assertEquals("x", _selection.item(key("x")));
		assertNull(_selection.item("unknown"));
		assertEquals(List.of("d", "x", "b"), _selection.getItems());
	}

	public void testSingleReplaces() {
		select("b", false, false);
		assertSelection("b");
		select("d", false, false);
		assertSelection("d");
		assertEquals(List.of(key("d")), _published.get(_published.size() - 1));
		assertEquals(2, _reported.size());
		assertEquals(Set.of("d"), _reported.get(1));
	}

	public void testSingleIgnoresRangeAndToggleAddsNothing() {
		select("b", false, false);
		select("d", true, true);
		assertSelection("d");
	}

	public void testSingleToggleOfSelectedClears() {
		select("b", false, false);
		select("b", true, false);
		assertSelection();
		assertEquals(Set.of(), _reported.get(1));
	}

	public void testMultiToggleAddsAndRemoves() {
		_selection.setMode(SelectionMode.MULTI);
		select("b", false, false);
		select("d", true, false);
		assertSelection("b", "d");
		select("b", true, false);
		assertSelection("d");
	}

	public void testMultiRangeFromAnchor() {
		_selection.setMode(SelectionMode.MULTI);
		select("b", false, false);
		select("d", false, true);
		assertSelection("b", "c", "d");
		// The anchor stays at the item selected last without a range.
		select("a", false, true);
		assertSelection("b", "c", "d", "a");
	}

	public void testMultiRangeKeepsToggledSelection() {
		_selection.setMode(SelectionMode.MULTI);
		select("a", false, false);
		select("d", true, false);
		select("e", false, true);
		assertSelection("a", "d", "e");
	}

	public void testMultiRangeWithoutAnchorReplaces() {
		_selection.setMode(SelectionMode.MULTI);
		select("c", false, true);
		assertSelection("c");
	}

	public void testMultiPlainClickReplaces() {
		_selection.setMode(SelectionMode.MULTI);
		select("a", false, false);
		select("c", true, false);
		select("e", false, false);
		assertSelection("e");
	}

	/** A click on a locked item changes nothing, whatever is held, in both selection modes. */
	public void testLockedItemNotSelected() {
		_selection.setSelectable(item -> !"c".equals(item));
		assertTrue(_selection.isLocked("c"));
		assertFalse(_selection.isLocked("b"));
		assertFalse("Not displayed.", _selection.isLocked("x"));
		assertEquals(List.of(key("c")), _selection.lockedKeys());
		for (SelectionMode mode : SelectionMode.values()) {
			_selection.setMode(mode);
			select("b", false, false);
			int reported = _reported.size();
			select("c", false, false);
			select("c", true, false);
			select("c", false, true);
			assertSelection("b");
			assertEquals(reported, _reported.size());
		}
	}

	/** A range leaves out the locked items, and starts where the last selectable item was clicked. */
	public void testRangeSkipsLocked() {
		_selection.setMode(SelectionMode.MULTI);
		_selection.setSelectable(item -> !"c".equals(item));
		select("b", false, false);
		select("c", false, false);
		select("e", false, true);
		assertSelection("b", "d", "e");
	}

	/** Locked items are taken out without a report; others and those not displayed stay. */
	public void testDropLocked() {
		_selection.setMode(SelectionMode.MULTI);
		_selection.setSelection(List.of("a", "c", "x"));
		_selection.dropLocked();
		assertSelection("a", "c", "x");

		_selection.setSelectable(item -> "a".equals(item));
		_selection.dropLocked();
		assertSelection("a", "x");
		assertEquals(List.of(key("a")), _published.get(_published.size() - 1));
		assertEquals(List.of(), _reported);

		_selection.setSelectable(null);
		assertEquals(List.of(), _selection.lockedKeys());
		select("c", false, false);
		assertSelection("c");
	}

	public void testUnknownKeyIsNoOp() {
		select("b", false, false);
		int published = _published.size();
		assertFalse(_selection.select("unknown", false, false));
		assertSelection("b");
		assertEquals(1, _reported.size());
		assertEquals(published, _published.size());
	}

	public void testVetoRestoresSelection() {
		_selection.setMode(SelectionMode.MULTI);
		select("a", false, false);
		select("b", true, false);
		RuntimeException veto = new RuntimeException("veto");
		_selection.setListener(selection -> {
			throw veto;
		});
		try {
			select("d", false, false);
			fail("Veto expected.");
		} catch (RuntimeException ex) {
			assertSame(veto, ex);
		}
		assertSelection("a", "b");
		assertEquals(List.of(key("a"), key("b")), _published.get(_published.size() - 1));

		// The refused selection did not move the anchor.
		_selection.setListener(null);
		select("c", false, true);
		assertSelection("a", "b", "c");
	}

	public void testUndisplayedSelectionKept() {
		_selection.setMode(SelectionMode.MULTI);
		select("a", false, false);
		select("c", true, false);
		_selection.setItems(List.of("c", "d"));
		assertSelection("a", "c");
		assertEquals(List.of(key("c")), _selection.selectedKeys());
		assertEquals(List.of(key("c")), _selection.displayedSelectedKeys());

		_selection.setItems(List.of("a", "b", "c"));
		assertEquals(List.of(key("a"), key("c")), _selection.selectedKeys());
	}

	public void testProgrammaticSelectionNotReported() {
		_selection.setSelection(List.of("e", "x"));
		assertSelection("e", "x");
		assertTrue(_reported.isEmpty());
		assertEquals(List.of(key("e")), _published.get(_published.size() - 1));
	}

	public void testDisplayedSelectionInDisplayOrder() {
		_selection.setSelection(List.of("d", "a"));
		assertEquals(List.of(key("a"), key("d")), _selection.displayedSelectedKeys());
	}

	public void testItemsBetween() {
		assertEquals(List.of("b", "c", "d"), _selection.itemsBetween(key("d"), key("b")));
		assertEquals(List.of("c"), _selection.itemsBetween(key("c"), key("c")));
	}

	/** Equal objects are items of their own, which are selected, taken out and locked together. */
	public void testEqualItems() {
		_selection.setMode(SelectionMode.MULTI);
		_selection.setItems(List.of("a", "b", "a", "c", "a"));
		List<String> keys = _selection.itemKeys();
		assertEquals(5, Set.copyOf(keys).size());
		assertEquals("The first one.", keys.get(0), key("a"));
		assertEquals(List.of(keys.get(0), keys.get(2), keys.get(4)), _selection.keysOf("a"));

		assertTrue(_selection.select(keys.get(2), false, false));
		assertSelection("a");
		assertEquals("The clicked one first.", List.of(keys.get(2), keys.get(0), keys.get(4)),
			_published.get(_published.size() - 1));
		assertEquals(List.of(keys.get(0), keys.get(2), keys.get(4)), _selection.displayedSelectedKeys());

		assertTrue(_selection.select(keys.get(3), false, true));
		assertEquals("From the clicked one.", Set.of("a", "c"), _selection.getSelection());
		assertTrue(_selection.select(keys.get(4), true, false));
		assertSelection("c");

		_selection.setSelectable(item -> !item.equals("a"));
		assertEquals(List.of(keys.get(0), keys.get(2), keys.get(4)), _selection.lockedKeys());

		_selection.setItems(List.of("a", "a"));
		assertEquals(List.of(keys.get(0), keys.get(2)), _selection.itemKeys());
	}

	/** A refused selection leaves the clicked one of equal items as it was. */
	public void testRefusedSelectionOfEqualItem() {
		_selection.setItems(List.of("a", "b", "a"));
		List<String> keys = _selection.itemKeys();
		assertTrue(_selection.select(keys.get(2), false, false));
		_selection.setListener(selection -> {
			throw new IllegalStateException("Refused.");
		});
		try {
			_selection.select(keys.get(1), false, false);
			fail("The refusal must propagate.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
		assertEquals(List.of(keys.get(2), keys.get(0)), _selection.selectedKeys());
	}

	private String key(Object item) {
		return _selection.keyOf(item);
	}

	private void select(Object item, boolean toggle, boolean range) {
		assertTrue(_selection.select(key(item), toggle, range));
	}

	private void assertSelection(Object... expected) {
		assertEquals(List.of(expected), new ArrayList<>(_selection.getSelection()));
	}

}
