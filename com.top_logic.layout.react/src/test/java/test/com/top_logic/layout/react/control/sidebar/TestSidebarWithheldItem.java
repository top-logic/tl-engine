/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.sidebar;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.sidebar.NavigationItem;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.sidebar.SelectItemArguments;
import com.top_logic.layout.react.control.sidebar.SidebarItem;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * A navigation item whose entry the {@link ReactSidebarControl} does not draw is not opened: not as
 * the configured start item, not by a URL naming it, and the select command and a reveal the
 * application asks for are refused. Its route stays declared, so it opens once its entry is drawn again.
 */
public class TestSidebarWithheldItem extends TestCase {

	/** The item withheld from the user, the configured start item. */
	private static final String WITHHELD = "chat";

	/** The first item the user sees. */
	private static final String SHOWN = "events";

	private SSEUpdateQueue _queue;

	private RouteManager _routes;

	private List<String> _reported;

	private NavigationItem _withheld;

	private ReactSidebarControl _sidebar;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		ReactContext context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_routes = context.getRouteManager();
		_queue.setRouteManager(_routes);
		_routes.setApplicationTitle(ResKey.text("Demo"));
		_reported = new ArrayList<>();
		_routes.setUrlChangeHandler((url, title, replace) -> _reported.add(url));

		_withheld = new NavigationItem(WITHHELD, "Chat", null,
			() -> new ReactControl(context, null, "TestContent")).withRoute(WITHHELD);
		_withheld.setWithheld(true);
		List<SidebarItem> items = List.of(_withheld,
			new NavigationItem(SHOWN, "Events", null,
				() -> new ReactControl(context, null, "TestContent")).withRoute(SHOWN));
		_sidebar = new ReactSidebarControl(context, items, WITHHELD, false, null, null);
	}

	/**
	 * A URL naming the withheld item opens the start item the user sees, and the address bar is
	 * corrected to it.
	 */
	public void testDeepLinkToWithheldItem() {
		_routes.adoptUrl(WITHHELD);
		display();

		assertEquals(SHOWN, _sidebar.getActiveItemId());
		assertEquals(SHOWN, _routes.currentUrl());
		assertEquals("The address bar is corrected.", SHOWN, _reported.get(_reported.size() - 1));
	}

	/** The select command refuses the withheld item. */
	public void testSelectRefused() {
		display();

		assertNotNull(CommandFailures.failure("The withheld item must not be selectable.",
			() -> _sidebar.executeCommand(ReactSidebarControl.SELECT_ITEM_COMMAND,
				Map.of(SelectItemArguments.ITEM_ID, WITHHELD))));
		assertEquals(SHOWN, _sidebar.getActiveItemId());
	}

	/** A reveal the application asks for is refused for the withheld item. */
	public void testRevealRefused() {
		display();

		assertNotNull(CommandFailures.failure("The withheld item must not be revealed.",
			() -> _sidebar.revealChild(WITHHELD)));
		assertEquals(SHOWN, _sidebar.getActiveItemId());
	}

	/**
	 * Once its entry is drawn, the item opens by its URL; an open item whose entry is withheld then
	 * stays open.
	 */
	public void testRoutableWhenShownAgain() {
		display();
		_sidebar.setItemWithheld(WITHHELD, false);

		_routes.adoptUrl(WITHHELD);
		_routes.resolvePending();
		_routes.finishAdoption();
		assertEquals(WITHHELD, _sidebar.getActiveItemId());
		assertEquals(WITHHELD, _routes.currentUrl());

		_sidebar.setItemWithheld(WITHHELD, true);
		assertEquals("The open item stays open.", WITHHELD, _sidebar.getActiveItemId());
	}

	/** Attaches and renders the sidebar as a page load does, ending the adoption of its URL. */
	private void display() {
		_queue.setRootControl(_sidebar);
		_sidebar.attach();
		try {
			_sidebar.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Rendering the sidebar failed.", ex);
		}
		_routes.resolvePending();
		_routes.finishAdoption();
	}

	/**
	 * The suite of tests.
	 *
	 * <p>
	 * The page title is resolved by {@link com.top_logic.util.Resources}, which the services of the
	 * test setup provide.
	 * </p>
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestSidebarWithheldItem.class),
				ResourcesModule.Module.INSTANCE));
	}

}
