/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.overlay;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.overlay.MenuSelectItemArguments;
import com.top_logic.layout.react.control.overlay.ReactMenuControl;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

import test.com.top_logic.layout.react.control.CommandFailures;

/**
 * Tests the selection of an entry of a {@link ReactMenuControl}: a disabled entry is refused with
 * its state, and the result of an offered entry's select handler is the result of the selection.
 */
public class TestReactMenuControl extends TestCase {

	private static final String ENTRY = "entry";

	private final List<String> _selected = new ArrayList<>();

	private ReactContext createTestContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	private ReactMenuControl createMenu(MenuEntry entry, TopLogicException selectFailure) {
		return new ReactMenuControl(createTestContext(), null, List.of(entry),
			itemId -> {
				_selected.add(itemId);
				if (selectFailure != null) {
					throw selectFailure;
				}
			},
			() -> {
				// Not observed.
			});
	}

	private static TopLogicException select(ReactMenuControl menu, String itemId) {
		return CommandFailures.outcome(() -> menu.executeClientCommand(ReactMenuControl.SELECT_ITEM_COMMAND,
			Map.of(MenuSelectItemArguments.ITEM_ID, itemId)));
	}

	/**
	 * A disabled entry is not selected, whatever the client sends, and the refusal carries the
	 * reason of the entry's state.
	 */
	public void testADisabledEntryIsRefusedWithItsReason() {
		ResKey reason = ResKey.text("Only for open tickets.");
		ReactMenuControl menu = createMenu(
			MenuEntry.item(ENTRY, "Close", null, ExecutableState.createDisabledState(reason), null, false),
			null);

		TopLogicException result = select(menu, ENTRY);

		assertEquals("A disabled entry must not be selected.", List.of(), _selected);
		assertNotNull(result);
		assertEquals("A refusal is no malfunction.", ErrorSeverity.WARNING, result.getSeverity());
		assertEquals("The user learns why.", reason, result.getDetails());
	}

	/** The failure of the select handler is the failure of the selection. */
	public void testTheSelectHandlersFailureIsReported() {
		TopLogicException failure = new TopLogicException(ResKey.text("Storage is full."));
		ReactMenuControl menu = createMenu(MenuEntry.item(ENTRY, "Save"), failure);

		TopLogicException result = select(menu, ENTRY);

		assertEquals(List.of(ENTRY), _selected);
		assertSame("The selection's failure must not be dropped.", failure, result);
	}

	/** An offered entry is selected, and its success is the result of the selection. */
	public void testAnOfferedEntryIsSelected() {
		ReactMenuControl menu = createMenu(MenuEntry.item(ENTRY, "Save"), null);

		TopLogicException result = select(menu, ENTRY);

		assertEquals(List.of(ENTRY), _selected);
		assertNull(result);
	}

	/** A page is opened by the client: the server refuses to select it, and the menu stays open. */
	public void testAPageIsNotSelected() {
		ReactMenuControl menu = new ReactMenuControl(createTestContext(), null,
			List.of(MenuEntry.page("page:0", "Theme", null, "Dark"), MenuEntry.item(ENTRY, "Dark").onPage("page:0")),
			itemId -> _selected.add(itemId), () -> {
				// Not observed.
			});
		menu.open();

		TopLogicException result = select(menu, "page:0");

		assertNotNull(result);
		assertEquals("A page is not selected.", List.of(), _selected);
		assertTrue("The menu stays open.", menu.isOpen());
	}

	/** The head of a menu is no entry: whatever the client sends, nothing is selected. */
	public void testAnIdentityIsNotSelected() {
		ReactMenuControl menu = new ReactMenuControl(createTestContext(), null,
			List.of(MenuEntry.identity("Giulia Ferrante", "gferrante"), MenuEntry.item(ENTRY, "Settings")),
			itemId -> _selected.add(itemId), () -> {
				// Not observed.
			});
		menu.open();

		assertNotNull(select(menu, "identity"));
		assertNotNull(select(menu, "null"));
		assertEquals(List.of(), _selected);
		assertTrue("The menu stays open.", menu.isOpen());
	}

	/** An entry of the first level closes the menu, a switch leaves it open. */
	public void testASwitchLeavesTheMenuOpen() {
		ReactMenuControl menu = new ReactMenuControl(createTestContext(), null, List.of(
			MenuEntry.item("a", "Dark"),
			MenuEntry.item("t", "Striped", null, ExecutableState.EXECUTABLE, null, true, true, ButtonTone.DEFAULT)),
			itemId -> _selected.add(itemId), () -> {
				// Not observed.
			});
		menu.open();

		assertNull(select(menu, "t"));
		assertTrue("A switch leaves the menu open.", menu.isOpen());

		assertNull(select(menu, "a"));
		assertFalse("An entry of the first level closes the menu.", menu.isOpen());
		assertEquals(List.of("t", "a"), _selected);
	}

	/** An alternative on a page leaves the menu open, as a switch does; an entry of the first level closes it. */
	public void testAnAlternativeOnAPageLeavesTheMenuOpen() {
		ReactMenuControl menu = new ReactMenuControl(createTestContext(), null,
			List.of(MenuEntry.item("out", "Log out"), MenuEntry.page("page:0", "Theme", null, "Dark"),
				MenuEntry.item("dark", "Dark").onPage("page:0"), MenuEntry.item("light", "Light").onPage("page:0")),
			itemId -> _selected.add(itemId), () -> {
				// Not observed.
			});
		menu.open();

		assertNull(select(menu, "light"));
		assertTrue("An alternative on a page leaves the menu open.", menu.isOpen());

		assertNull(select(menu, "out"));
		assertFalse("An entry of the first level closes the menu.", menu.isOpen());
		assertEquals(List.of("light", "out"), _selected);
	}

}
