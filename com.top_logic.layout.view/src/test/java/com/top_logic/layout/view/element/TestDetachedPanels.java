/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.state.MenuState.EntryType;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that the open menu of {@link DetachedPanels} follows the panels it lists.
 */
public class TestDetachedPanels extends BasicTestCase {

	/** The menu of the window, remembering what it shows. */
	private static final class Menu implements MenuRenderer {

		List<MenuEntry> _items;

		Consumer<String> _select;

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> select, Runnable close) {
			_items = items;
			_select = select;
		}

		@Override
		public void show(String anchorId, List<MenuEntry> items, Consumer<String> select, Runnable close) {
			show(0, 0, items, select, close);
		}

		@Override
		public void update(List<MenuEntry> items) {
			_items = items;
		}

		@Override
		public void hide() {
			_items = null;
		}

		List<MenuEntry> entries() {
			return _items.stream().filter(entry -> entry.type() == EntryType.ITEM).toList();
		}

		List<String> labels() {
			return entries().stream().map(MenuEntry::label).toList();
		}
	}

	private final Menu _menu = new Menu();

	private final ContextMenuOpener _opener = new ContextMenuOpener(_menu);

	private final CommandScope _scope = new CommandScope(List.of());

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ReactWindowRegistry registry = new ReactWindowRegistry("test");
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", registry.getOrCreateQueue("test"), registry) {
				@Override
				public ContextMenuOpener getContextMenuOpener() {
					return _opener;
				}
			}).withScope(DetachedPanels.class, new DetachedPanels(_scope));
	}

	/**
	 * The entries of a panel whose window is closed vanish from the open menu, and the menu closes with
	 * the last one. Choosing an entry of a panel that is back is reported.
	 */
	public void testOpenMenuFollowsClosedWindows() {
		ViewDetachment first = detach("First");
		ViewDetachment second = detach("Second");
		openMenu();
		assertEquals(List.of("First", "Second", "First", "Second"), _menu.labels());
		String vanishing = _menu.entries().get(0).id();
		String staying = _menu.entries().get(1).id();

		first.dock();
		assertEquals(List.of("Second", "Second"), _menu.labels());
		assertEquals("An entry keeps its ID.", staying, _menu.entries().get(0).id());

		second.dock();
		assertNull("The menu closes with the last entry.", _menu._items);
		try {
			_menu._select.accept(vanishing);
		} catch (TopLogicException ex) {
			return;
		}
		fail("Choosing a vanished entry is reported.");
	}

	/** The open menu shows the new title of a panel. */
	public void testOpenMenuFollowsTitle() {
		ViewDetachment panel = detach("Before");
		openMenu();

		panel.titleChanged("After");

		assertEquals(List.of("After", "After"), _menu.labels());
	}

	private void openMenu() {
		List<CommandModel> commands = _scope.getAllCommands();
		assertEquals(1, commands.size());
		commands.get(0).createButton(_context);
		commands.get(0).executeCommand(_context);
		assertNotNull("The menu is open.", _menu._items);
	}

	private ViewDetachment detach(String title) {
		UIElement element = context -> new ReactControl(context, null, "TestPanel");
		ViewDetachment result = ViewDetachment.inPlace(element, ViewDetachment.context(element, _context),
			new AtomicReference<>(title)::get, new ViewDetachment.Place() {
				@Override
				public void leave() {
					// No display.
				}

				@Override
				public void comeBack() {
					// No display.
				}
			});
		result.detach(0, 0);
		return result;
	}

	/** The test suite. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestDetachedPanels.class,
			ServiceTestSetup.createStarterFactoryForModules(ThemeFactory.Module.INSTANCE));
	}

}
