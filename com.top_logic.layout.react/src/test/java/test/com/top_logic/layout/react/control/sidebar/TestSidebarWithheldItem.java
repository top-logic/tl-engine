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
import test.com.top_logic.layout.react.dirty.UnsavedChanges;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.EmptyContent;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.sidebar.NavigationItem;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.sidebar.SelectItemArguments;
import com.top_logic.layout.react.control.sidebar.SidebarItem;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * A navigation item whose entry the {@link ReactSidebarControl} does not draw is not opened: not as
 * the configured start item, not by a URL naming it, and the select command and a reveal the
 * application asks for are refused. Its route stays declared, so it opens once its entry is drawn again.
 *
 * <p>
 * While no entry is drawn, no item is open and the sidebar shows its empty content, which gives way
 * to the first item drawn.
 * </p>
 */
public class TestSidebarWithheldItem extends TestCase {

	/** The item withheld from the user, the configured start item. */
	private static final String WITHHELD = "chat";

	/** The first item the user sees. */
	private static final String SHOWN = "events";

	/** An item that is never drawn, but reachable by its URL. */
	private static final String BY_URL_ONLY = "about";

	/** The state field naming the open item. */
	private static final String ACTIVE_ITEM_ID = "activeItemId";

	private ReactContext _context;

	private SSEUpdateQueue _queue;

	private RouteManager _routes;

	private List<String> _reported;

	/** Whether the URL reported last replaces the one shown before. */
	private boolean _replaced;

	/** The IDs of the items whose content was created, in this order. */
	private List<String> _created;

	/** The empty contents created, in this order. */
	private List<ReactControl> _emptyContents;

	private DirtyChannel _emptyDirtyChannel;

	private NavigationItem _withheld;

	private ReactSidebarControl _sidebar;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		ReactContext context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_context = context;
		_created = new ArrayList<>();
		_emptyContents = new ArrayList<>();
		_emptyDirtyChannel = new DirtyChannel();
		_routes = context.getRouteManager();
		_queue.setRouteManager(_routes);
		_routes.setApplicationTitle(ResKey.text("Demo"));
		_reported = new ArrayList<>();
		_routes.setUrlChangeHandler((url, title, replace) -> {
			_reported.add(url);
			_replaced = replace;
		});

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

	/**
	 * While the user sees no item, none is open: the content of the start item is not created, and the
	 * empty content is displayed.
	 */
	public void testNoItemShown() {
		withoutShownItem();
		display();

		assertEmptyContentShown(1);
		assertEquals("", _routes.currentUrl());
	}

	/** Without an empty content, the sidebar displays nothing while the user sees no item. */
	public void testNoItemShownWithoutEmptyContent() {
		withoutShownItem();
		_sidebar.setEmptyContent(EmptyContent.NONE);
		display();

		assertNull(_sidebar.getActiveItemId());
		assertEquals(List.of(), _sidebar.displayedChildren());
		assertEquals(List.of(), _created);

		_sidebar.setItemWithheld(SHOWN, false);
		assertEquals(SHOWN, _sidebar.getActiveItemId());
		assertEquals(List.of(SHOWN), _created);
	}

	/**
	 * A URL naming a withheld item, the select command and a reveal leave the empty content standing;
	 * the address bar is corrected.
	 */
	public void testWithheldItemNotOpenedInPlaceOfEmptyContent() {
		withoutShownItem();
		_routes.adoptUrl(WITHHELD);
		display();

		assertEmptyContentShown(1);
		assertEquals("The address bar is corrected.", List.of(""), _reported);

		moveTo(SHOWN);
		assertEmptyContentShown(1);
		assertEquals("", _routes.shownUrl());

		assertNotNull(CommandFailures.failure("The withheld item must not be selectable.",
			() -> _sidebar.executeCommand(ReactSidebarControl.SELECT_ITEM_COMMAND,
				Map.of(SelectItemArguments.ITEM_ID, WITHHELD))));
		assertNotNull(CommandFailures.failure("The withheld item must not be revealed.",
			() -> _sidebar.revealChild(WITHHELD)));
		assertEmptyContentShown(1);
	}

	/** A reload while the empty content is displayed keeps it. */
	public void testReloadOfEmptyContent() {
		withoutShownItem();
		display();

		_routes.unreported(_sidebar::detach);
		_routes.adoptUrl("");
		display();

		assertEmptyContentShown(1);
		assertEquals("", _routes.currentUrl());
	}

	/**
	 * An item shown while none is open is opened in place of the empty content, which is disposed. The
	 * address bar is completed without a history entry. An item withheld again stays open.
	 */
	public void testItemShownIsOpened() {
		withoutShownItem();
		display();

		_sidebar.setItemWithheld(SHOWN, false);

		assertEquals(SHOWN, _sidebar.getActiveItemId());
		assertEquals(List.of(SHOWN), _created);
		assertTrue("The empty content is disposed.", _emptyContents.get(0).isDisposed());
		assertEquals(SHOWN, _routes.shownUrl());
		assertTrue("Nobody navigated, so there is nothing to go back to.", _replaced);

		_sidebar.setItemWithheld(WITHHELD, false);
		assertEquals("Another item shown does not take the user away.", SHOWN, _sidebar.getActiveItemId());

		_sidebar.setItemWithheld(WITHHELD, true);
		_sidebar.setItemWithheld(SHOWN, true);
		assertEquals("The open item stays open.", SHOWN, _sidebar.getActiveItemId());

		// The way back to the URL before the item was open, and a reload.
		moveTo("");
		assertEquals("The open item stays open.", SHOWN, _sidebar.getActiveItemId());
		assertEquals(1, _emptyContents.size());
	}

	/** An item shown is opened also if the empty content it replaces fails to be disposed. */
	public void testEmptyContentFailsToBeDisposed() {
		withoutShownItem();
		display();
		RuntimeException failure = new RuntimeException("Expected in test.");
		_emptyContents.get(0).addCleanupAction(() -> {
			throw failure;
		});

		try {
			_sidebar.setItemWithheld(SHOWN, false);
			fail("The failure is reported.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}

		assertEquals(SHOWN, _sidebar.getActiveItemId());
		assertEquals(1, _sidebar.displayedChildren().size());
		assertTrue(_sidebar.displayedChildren().get(0).isAttached());
	}

	/** Moving through the history works after an item was opened in place of the empty content. */
	public void testHistoryAfterItemShown() {
		withoutShownItem();
		display();
		_sidebar.setItemWithheld(WITHHELD, false);
		_sidebar.setItemWithheld(SHOWN, false);
		assertEquals(WITHHELD, _sidebar.getActiveItemId());

		_sidebar.revealChild(SHOWN);
		assertEquals(SHOWN, _routes.shownUrl());
		assertFalse("The user navigated.", _replaced);

		moveTo(WITHHELD);
		assertEquals(WITHHELD, _sidebar.getActiveItemId());
		moveTo(SHOWN);
		assertEquals(SHOWN, _sidebar.getActiveItemId());
	}

	/** Of several items shown by one interaction, the start item is opened, whichever is reported first. */
	public void testStartItemPreferredWhenSeveralAreShown() {
		withoutShownItem();
		display();

		DeliveryScope.enter();
		try {
			_sidebar.setItemWithheld(SHOWN, false);
			_sidebar.setItemWithheld(WITHHELD, false);
			assertNull("Decided when the interaction has completed.", _sidebar.getActiveItemId());
		} finally {
			DeliveryScope.exit();
		}

		assertEquals(WITHHELD, _sidebar.getActiveItemId());
		assertEquals("No other item is opened on the way.", List.of(WITHHELD), _created);
	}

	/** An item shown before the sidebar is rendered is opened with it, without the empty content. */
	public void testItemShownBeforeRendering() {
		withoutShownItem();
		_sidebar.setItemWithheld(SHOWN, false);
		display();

		assertEquals(SHOWN, _sidebar.getActiveItemId());
		assertEquals(List.of(SHOWN), _created);
		assertEquals(List.of(), _emptyContents);
	}

	/**
	 * An item reachable by its URL only opens in place of the empty content, and the way back leads to
	 * the empty content, created anew.
	 */
	public void testWayBackToEmptyContent() {
		withoutShownItem();
		display();

		_sidebar.revealChild(BY_URL_ONLY);
		assertEquals(BY_URL_ONLY, _sidebar.getActiveItemId());
		assertTrue(_emptyContents.get(0).isDisposed());
		assertEquals(BY_URL_ONLY, _routes.shownUrl());
		assertFalse("The user navigated.", _replaced);

		moveTo("");
		assertEmptyContentShown(2);
		assertEquals("", _routes.shownUrl());

		moveTo(BY_URL_ONLY);
		assertEquals(BY_URL_ONLY, _sidebar.getActiveItemId());
		assertTrue(_emptyContents.get(1).isDisposed());
	}

	/** An empty content holding unsaved changes is left only with the consent of the user. */
	public void testUnsavedChangesInEmptyContent() {
		withoutShownItem();
		display();
		StateHandler form = new UnsavedChanges();
		_emptyDirtyChannel.updateState(form, true);

		_sidebar.setItemWithheld(SHOWN, false);
		assertEmptyContentShown(1);
		try {
			_sidebar.revealChild(SHOWN);
			fail("The unsaved changes must not be dropped.");
		} catch (ChannelVetoException ex) {
			_emptyDirtyChannel.updateState(form, false);
			ex.getContinuation().run();
		}
		assertEquals(SHOWN, _sidebar.getActiveItemId());
	}

	/** What the empty content displays has no URL. */
	public void testEmptyContentHasNoUrl() {
		withoutShownItem();
		_sidebar.setEmptyContent(new EmptyContent(() -> new ReactTabBarControl(_context, null,
			List.of(new TabDefinition("tab", "Tab", () -> content("tab"), null).withRoute("tab"))), null));
		display();

		assertEquals("", _routes.currentUrl());
		assertEquals("Demo", _routes.currentTitle());
	}

	/** Disposing the sidebar disposes the empty content displayed. */
	public void testEmptyContentDisposedWithSidebar() {
		withoutShownItem();
		display();

		_sidebar.cleanupTree();
		assertTrue(_emptyContents.get(0).isDisposed());

		_sidebar.setItemWithheld(SHOWN, false);
		assertEquals("A disposed sidebar opens nothing.", List.of(), _created);
	}

	/** Replaces the sidebar under test by one none of whose items is drawn. */
	private void withoutShownItem() {
		NavigationItem start = item(WITHHELD);
		start.setWithheld(true);
		NavigationItem other = item(SHOWN);
		other.setWithheld(true);
		NavigationItem byUrlOnly = item(BY_URL_ONLY);
		byUrlOnly.withHidden(true);
		_sidebar = new ReactSidebarControl(_context, List.of(byUrlOnly, other, start), WITHHELD, false, null, null);
		_sidebar.setEmptyContent(new EmptyContent(() -> {
			ReactControl result = new ReactControl(_context, null, "TestContent");
			_emptyContents.add(result);
			return result;
		}, _emptyDirtyChannel));
	}

	private NavigationItem item(String id) {
		return new NavigationItem(id, id, null, () -> content(id)).withRoute(id);
	}

	private ReactControl content(String id) {
		_created.add(id);
		return new ReactControl(_context, null, "TestContent");
	}

	/** Checks that no item is open and the given number of empty contents was created so far. */
	private void assertEmptyContentShown(int created) {
		assertNull(_sidebar.getActiveItemId());
		assertNull(_sidebar.scriptingScalarState().get(ACTIVE_ITEM_ID));
		assertFalse("No content of a withheld item is created.",
			_created.contains(WITHHELD) || _created.contains(SHOWN));
		assertEquals(created, _emptyContents.size());
		ReactControl shown = _emptyContents.get(created - 1);
		assertEquals(List.of(shown), _sidebar.displayedChildren());
		assertTrue(shown.isAttached());
	}

	/** Moves to the given URL as the browser does over its history. */
	private void moveTo(String url) {
		_routes.navigateToRoute(url);
		_routes.finishAdoption();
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
