/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.tabbar;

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
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.SelectTabArguments;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.TabBarState;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * A {@link ReactTabBarControl} never displays a hidden tab: while all tabs are hidden, none is
 * selected and the empty content is displayed, which gives way to the start tab, or the first visible
 * one, as soon as a tab is shown.
 */
public class TestTabBarHiddenTabs extends TestCase {

	private static final String FIRST = "first";

	private static final String SECOND = "second";

	/** The configured start tab. */
	private static final String START = "start";

	private ReactContext _context;

	private SSEUpdateQueue _queue;

	private RouteManager _routes;

	private List<String> _reported;

	/** Whether the URL reported last replaces the one shown before. */
	private boolean _replaced;

	/** The IDs of the tabs whose content was created, in this order. */
	private List<String> _created;

	/** The empty contents created, in this order. */
	private List<ReactControl> _emptyContents;

	/** The scope enclosing the tab bar: the page. */
	private DirtyChannel _pageChanges;

	private DirtyChannel _emptyChanges;

	/** The unsaved changes of the tab {@link #SECOND}. */
	private DirtyChannel _secondChanges;

	private ReactTabBarControl _tabs;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_created = new ArrayList<>();
		_emptyContents = new ArrayList<>();
		_pageChanges = new DirtyChannel();
		_emptyChanges = new DirtyChannel(_pageChanges);
		_secondChanges = new DirtyChannel(_pageChanges);
		_routes = _context.getRouteManager();
		_queue.setRouteManager(_routes);
		_routes.setApplicationTitle(ResKey.text("Demo"));
		_reported = new ArrayList<>();
		_routes.setUrlChangeHandler((url, title, replace) -> {
			_reported.add(url);
			_replaced = replace;
		});
		_tabs = tabBar(true);
	}

	/** While all tabs are hidden, no content of a tab is created and the empty content is displayed. */
	public void testNoTabShown() {
		display();

		assertEmptyContentShown(1);
		assertEquals("", _routes.currentUrl());
		assertEquals("Demo", _routes.currentTitle());
	}

	/** Without an empty content, the tab bar displays nothing while the user sees no tab. */
	public void testNoTabShownWithoutEmptyContent() {
		_tabs.setEmptyContent(EmptyContent.NONE);
		display();

		assertNull(_tabs.getActiveTabId());
		assertEquals(List.of(), _tabs.displayedChildren());
		assertEquals(List.of(), _created);

		_tabs.setTabHidden(FIRST, false);
		assertShown(FIRST);
	}

	/** A tab bar without a single tab shows its empty content, also with a start tab configured. */
	public void testWithoutTabs() {
		_tabs = withEmptyContent(new ReactTabBarControl(_context, null, List.of(), START));
		_routes.adoptUrl(FIRST);
		display();

		assertEmptyContentShown(1);
		assertEquals("", _routes.currentUrl());
	}

	/** A URL naming a hidden tab, the select command and a reveal leave the empty content standing. */
	public void testHiddenTabNotOpenedInPlaceOfEmptyContent() {
		_routes.adoptUrl(START);
		display();

		assertEmptyContentShown(1);
		assertEquals("The address bar is corrected.", List.of(""), _reported);

		moveTo(FIRST);
		assertEmptyContentShown(1);
		assertEquals("", _routes.shownUrl());

		assertNotNull(CommandFailures.failure("The hidden tab must not be selectable.",
			() -> _tabs.executeCommand(ReactTabBarControl.SELECT_TAB_COMMAND,
				Map.of(SelectTabArguments.TAB_ID, START))));
		assertNotNull(CommandFailures.failure("The hidden tab must not be revealed.",
			() -> _tabs.revealChild(START)));
		assertEmptyContentShown(1);
	}

	/**
	 * The first tab shown is opened in place of the empty content, which is disposed. The address bar is
	 * completed without a history entry, and a tab shown later does not take the user away.
	 */
	public void testTabShownIsOpened() {
		display();

		_tabs.setTabHidden(SECOND, false);

		assertShown(SECOND);
		assertEquals(List.of(SECOND), _created);
		assertTrue("The empty content is disposed.", _emptyContents.get(0).isDisposed());
		assertEquals(SECOND, _routes.shownUrl());
		assertTrue("Nobody navigated, so there is nothing to go back to.", _replaced);

		_tabs.setTabHidden(START, false);
		assertShown(SECOND);
	}

	/** Of several tabs shown by one interaction, the start tab is opened, whichever is reported first. */
	public void testStartTabPreferredWhenSeveralAreShown() {
		display();

		inOneInteraction(() -> {
			_tabs.setTabHidden(FIRST, false);
			_tabs.setTabHidden(START, false);
			assertNull("Decided when the interaction has completed.", _tabs.getActiveTabId());
		});

		assertShown(START);
		assertEquals("No other tab is opened on the way.", List.of(START), _created);
	}

	/** Without the start tab among the ones shown, the first visible tab is opened. */
	public void testFirstVisibleTabIsOpened() {
		display();

		inOneInteraction(() -> {
			_tabs.setTabHidden(SECOND, false);
			_tabs.setTabHidden(FIRST, false);
		});

		assertShown(FIRST);
	}

	/** Hiding the last visible tab displays the empty content; the tab shown again keeps its content. */
	public void testLastTabHidden() {
		_tabs = tabBar(false);
		display();
		assertShown(START);
		ReactControl content = _tabs.displayedChildren().get(0);

		_tabs.setTabHidden(FIRST, true);
		_tabs.setTabHidden(SECOND, true);
		assertShown(START);
		_tabs.setTabHidden(START, true);

		assertNull(_tabs.getActiveTabId());
		assertEquals(_emptyContents, _tabs.displayedChildren());
		assertFalse(content.isAttached());
		assertEquals("", _routes.shownUrl());
		assertTrue("Nobody navigated.", _replaced);

		_tabs.setTabHidden(START, false);
		assertShown(START);
		assertEquals(List.of(content), _tabs.displayedChildren());
	}

	/** Hiding the selected tab and further ones creates no content of a tab hidden as well. */
	public void testNoHiddenTabOpenedOnTheWay() {
		_tabs = tabBar(false);
		display();
		_tabs.revealChild(FIRST);
		_created.clear();

		inOneInteraction(() -> {
			_tabs.setTabHidden(FIRST, true);
			_tabs.setTabHidden(SECOND, true);
		});

		assertShown(START);
		assertEquals(List.of(), _created);
	}

	/** A tab shown is opened also if the empty content it replaces fails to be disposed. */
	public void testEmptyContentFailsToBeDisposed() {
		display();
		RuntimeException failure = new RuntimeException("Expected in test.");
		_emptyContents.get(0).addCleanupAction(() -> {
			throw failure;
		});

		try {
			_tabs.setTabHidden(FIRST, false);
			fail("The failure is reported.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}

		assertShown(FIRST);
		assertEquals(List.of(FIRST), _created);
	}

	/** Tabs hidden and shown again within one interaction leave the selection alone. */
	public void testHiddenAndShownWithinOneInteraction() {
		_tabs = tabBar(false);
		display();
		_tabs.revealChild(SECOND);
		_reported.clear();

		inOneInteraction(() -> {
			for (String tab : List.of(FIRST, SECOND, START)) {
				_tabs.setTabHidden(tab, true);
			}
			for (String tab : List.of(FIRST, SECOND, START)) {
				_tabs.setTabHidden(tab, false);
			}
		});

		assertShown(SECOND);
		assertEquals("The empty content is not displayed on the way.", List.of(), _emptyContents);
		assertEquals(List.of(), _reported);
	}

	/**
	 * Unsaved input of a tab that is hidden is not lost: the page keeps reporting it as unsaved while
	 * the empty content or another tab is displayed, and it is there when the user returns to the tab.
	 */
	public void testUnsavedChangesInHiddenTab() {
		_tabs = tabBar(false);
		display();
		_tabs.revealChild(SECOND);
		ReactControl content = _tabs.displayedChildren().get(0);
		StateHandler form = new UnsavedChanges();
		_secondChanges.updateState(form, true);

		inOneInteraction(() -> {
			for (String tab : List.of(FIRST, SECOND, START)) {
				_tabs.setTabHidden(tab, true);
			}
		});
		assertNull(_tabs.getActiveTabId());
		assertFalse("The input is kept.", content.isDisposed());
		assertEquals("Leaving the page asks.", List.of(form), _pageChanges.getDirtyHandlers());

		inOneInteraction(() -> {
			_tabs.setTabHidden(SECOND, false);
			_tabs.setTabHidden(START, false);
		});
		assertShown(START);
		assertEquals("Leaving the page asks.", List.of(form), _pageChanges.getDirtyHandlers());

		_tabs.revealChild(SECOND);
		assertEquals(List.of(content), _tabs.displayedChildren());
	}

	/** An empty content holding unsaved changes is left only with the consent of the user. */
	public void testUnsavedChangesInEmptyContent() {
		display();
		StateHandler form = new UnsavedChanges();
		_emptyChanges.updateState(form, true);

		_tabs.setTabHidden(FIRST, false);
		assertEmptyContentShown(1);
		try {
			_tabs.revealChild(FIRST);
			fail("The unsaved changes must not be dropped.");
		} catch (ChannelVetoException ex) {
			_emptyChanges.updateState(form, false);
			ex.getContinuation().run();
		}
		assertShown(FIRST);
	}

	/** A tab hidden in the interaction that renders the tab bar is not created. */
	public void testTabHiddenBeforeRendering() {
		_tabs = tabBar(false);

		inOneInteraction(() -> {
			_tabs.setTabHidden(START, true);
			display();
			assertShown(SECOND);
		});

		assertEquals(List.of(SECOND), _created);
	}

	/** What the empty content displays has no URL. */
	public void testEmptyContentHasNoUrl() {
		_tabs.setEmptyContent(new EmptyContent(() -> new ReactTabBarControl(_context, null,
			List.of(new TabDefinition("inner", "Inner", () -> content("inner"), null).withRoute("inner"))), null));
		display();

		assertEquals("", _routes.currentUrl());
		assertEquals("Demo", _routes.currentTitle());
	}

	/** Moving through the history works after a tab was opened in place of the empty content. */
	public void testHistoryAfterTabShown() {
		display();
		_tabs.setTabHidden(FIRST, false);
		_tabs.setTabHidden(SECOND, false);
		_tabs.revealChild(SECOND);
		assertEquals(SECOND, _routes.shownUrl());
		assertFalse("The user navigated.", _replaced);

		moveTo(FIRST);
		assertShown(FIRST);
		moveTo(SECOND);
		assertShown(SECOND);
	}

	/** Disposing the tab bar disposes the empty content displayed. */
	public void testEmptyContentDisposedWithTabBar() {
		display();

		_tabs.cleanupTree();
		assertTrue(_emptyContents.get(0).isDisposed());

		_tabs.setTabHidden(FIRST, false);
		assertEquals("A disposed tab bar opens nothing.", List.of(), _created);
	}

	private ReactTabBarControl tabBar(boolean hidden) {
		List<TabDefinition> tabs = List.of(
			tab(FIRST, null).withHidden(hidden),
			tab(SECOND, _secondChanges).withHidden(hidden),
			tab(START, null).withHidden(hidden));
		return withEmptyContent(new ReactTabBarControl(_context, null, tabs, START));
	}

	private ReactTabBarControl withEmptyContent(ReactTabBarControl tabBar) {
		tabBar.setEmptyContent(new EmptyContent(() -> {
			ReactControl result = new ReactControl(_context, null, "TestContent");
			_emptyContents.add(result);
			return result;
		}, _emptyChanges));
		return tabBar;
	}

	private TabDefinition tab(String id, DirtyChannel changes) {
		return new TabDefinition(id, id, () -> content(id), changes).withRoute(id);
	}

	private ReactControl content(String id) {
		_created.add(id);
		return new ReactControl(_context, null, "TestContent");
	}

	private static void inOneInteraction(Runnable changes) {
		DeliveryScope.enter();
		try {
			changes.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	private void assertShown(String tabId) {
		assertEquals(tabId, _tabs.getActiveTabId());
		assertEquals(1, _tabs.displayedChildren().size());
		assertTrue(_tabs.displayedChildren().get(0).isAttached());
	}

	/** Checks that no tab is selected and the given number of empty contents was created so far. */
	private void assertEmptyContentShown(int created) {
		assertNull(_tabs.getActiveTabId());
		assertNull(_tabs.scriptingScalarState().get(TabBarState.ACTIVE_TAB_ID__PROP));
		assertEquals("No content of a hidden tab is created.", List.of(), _created);
		assertEquals(created, _emptyContents.size());
		ReactControl shown = _emptyContents.get(created - 1);
		assertEquals(List.of(shown), _tabs.displayedChildren());
		assertTrue(shown.isAttached());
	}

	/** Moves to the given URL as the browser does over its history. */
	private void moveTo(String url) {
		_routes.navigateToRoute(url);
		_routes.finishAdoption();
	}

	/** Attaches and renders the tab bar as a page load does, ending the adoption of its URL. */
	private void display() {
		_queue.setRootControl(_tabs);
		_tabs.attach();
		try {
			_tabs.write(new TagWriter());
		} catch (IOException ex) {
			throw new AssertionError("Rendering the tab bar failed.", ex);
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
			ServiceTestSetup.createSetup(new TestSuite(TestTabBarHiddenTabs.class),
				ResourcesModule.Module.INSTANCE));
	}

}
