/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.MenuRegionControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.util.Resources;

/**
 * Test of the view <code>demo/command-ref-demo.view.xml</code>: the commands of the panel offered at
 * a second place.
 */
public class TestCommandRefDemo extends AbstractSearchExpressionTest {

	private static final String VIEW = "demo/command-ref-demo.view.xml";

	private static final String TICKET = "ticket";

	private static final String SEARCHED = "searched";

	/** Text for the search field no ticket contains. */
	private static final String NO_MATCH = "xyz-no-such-ticket";

	private ReactControl _view;

	private final List<MenuEntry> _menu = new ArrayList<>();

	private TLObject _open;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_menu.clear();
		try (Transaction tx = kb().beginTransaction(ResKey.text("Test ticket"))) {
			_open = (TLObject) execute(search(
				"x -> { t = new(`demo.tickets:Ticket`); $t.set(`demo.tickets:Ticket#name`, 'Printer'); $t; }"),
				(Object) null);
			tx.commit();
		}
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withContextMenuOpener(new ContextMenuOpener(new Menu()));
		_view = (ReactControl) ViewLoader.loadView(ViewLoader.fullPath(VIEW)).createControl(context);
		attach(_view);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_view != null) {
			_view.cleanupTree();
		}
		if (_open != null) {
			try (Transaction tx = kb().beginTransaction(ResKey.text("Test ticket"))) {
				_open.tDelete();
				tx.commit();
			}
		}
		super.tearDown();
	}

	/** The empty state offers the toolbar command under its own label. */
	public void testEmptyState() throws Exception {
		assertNull(button("Create the missing ticket", "Fehlendes Ticket anlegen"));

		channel(SEARCHED).set(NO_MATCH);
		assertNotNull(button("Create the missing ticket", "Fehlendes Ticket anlegen"));

		channel(SEARCHED).set(null);
		assertNull(button("Create the missing ticket", "Fehlendes Ticket anlegen"));
	}

	/** Both buttons closing the ticket follow the selection, and the status of the selected ticket. */
	public void testClose() throws Exception {
		assertDisabled(true);
		channel(TICKET).set(_open);
		assertDisabled(false);

		button("Done, close it", "Erledigt, schließen").executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
		assertEquals("closed", ((TLClassifier) _open.tValueByName("status")).getName());
		// Without a model scope, the test selects the ticket again instead of observing it.
		channel(TICKET).set(null);
		channel(TICKET).set(_open);
		assertDisabled(true);
	}

	private void assertDisabled(boolean expected) throws Exception {
		assertEquals(expected, disabled(button("Close", "Schließen")));
		assertEquals(expected, disabled(button("Done, close it", "Erledigt, schließen")));
	}

	/** The second button of the upload command takes files, the hidden command has its only button at the reference. */
	public void testUploadAndHiddenCommand() throws Exception {
		List<ReactButtonControl> attach = buttons("Attach files", "Dateien anhängen");
		assertEquals(2, attach.size());
		for (ReactButtonControl button : attach) {
			assertTrue(button instanceof UploadHandler);
		}
		assertEquals(1, buttons("Count open tickets", "Offene Tickets zählen").size());
	}

	/** The menu of the table offers the toolbar command. */
	public void testContextMenu() throws Exception {
		MenuRegionControl region = find(_view, MenuRegionControl.class).get(0);
		region.executeClientCommand(MenuRegionControl.CMD_OPEN_MENU, Map.of());
		assertEquals(List.of(text("New ticket", "Neues Ticket")), _menu.stream().map(MenuEntry::label).toList());
	}

	private ViewChannel channel(String name) {
		for (ReactControl control : find(_view, ReactControl.class)) {
			if (control.getReactContext() instanceof ViewContext context && context.hasChannel(name)) {
				return context.resolveChannel(new ChannelRef(name));
			}
		}
		throw new AssertionError("No channel " + name);
	}

	private ReactButtonControl button(String en, String de) throws Exception {
		List<ReactButtonControl> result = buttons(en, de);
		return result.isEmpty() ? null : result.get(0);
	}

	private List<ReactButtonControl> buttons(String en, String de) throws Exception {
		List<ReactButtonControl> result = new ArrayList<>();
		for (ReactButtonControl button : find(_view, ReactButtonControl.class)) {
			if (text(en, de).equals(state(button).get(ButtonState.LABEL__PROP))) {
				result.add(button);
			}
		}
		return result;
	}

	private static String text(String en, String de) {
		return "de".equals(Resources.getInstance().getLocale().getLanguage()) ? de : en;
	}

	private static boolean disabled(ReactButtonControl button) throws Exception {
		return Boolean.TRUE.equals(state(button).get(ButtonState.DISABLED__PROP));
	}

	private static void attach(ReactControl control) {
		control.attach();
		control.displayedChildren().forEach(TestCommandRefDemo::attach);
	}

	private static <T> List<T> find(ReactControl control, Class<T> type) {
		List<T> result = new ArrayList<>();
		if (type.isInstance(control)) {
			result.add(type.cast(control));
		}
		control.displayedChildren().forEach(child -> result.addAll(find(child, type)));
		return result;
	}

	private static Map<?, ?> state(ReactControl control) throws Exception {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	/** Keeps the entries of the menu opened. */
	private final class Menu implements MenuRenderer {

		Menu() {
			super();
		}

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler, Runnable closeHandler) {
			_menu.addAll(items);
		}

		@Override
		public void hide() {
			// Nothing displayed.
		}
	}

	/** The suite of tests. */
	public static Test suite() {
		return suite(TestCommandRefDemo.class, ColumnProviderService.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
