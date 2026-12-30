/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.routing;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.slot.AbstractSlotViewTest;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;

/**
 * Tests that a URL is read in the order in which the display composes it, with the controls and
 * bindings a view creates.
 *
 * <p>
 * The view binds a value with a prefix around a sidebar. The items of the sidebar display a binding
 * without a prefix, a tab bar with such a binding in its second tab, and a tile stack whose frames
 * all contain the same tab bar. Behind the sidebar, a further view binds a value: it exists from the
 * start, while what the sidebar displays in front of it is created lazily.
 * </p>
 */
public class TestRouteOrder extends AbstractSlotViewTest {

	private static final String ROOT_VIEW = "route-order-root.view.xml";

	/** The names of the {@link Probe}s created, in the order of their creation. */
	private static final List<String> CREATED = new ArrayList<>();

	private RouteManager _routes;

	private List<String> _corrections;

	@Override
	protected String[] fixtures() {
		return new String[] { ROOT_VIEW, "route-order-dates.view.xml", "route-order-day.view.xml",
			"route-order-search.view.xml", "route-order-note.view.xml", "route-order-people.view.xml",
			"route-order-frame.view.xml" };
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		CREATED.clear();
		createView(ROOT_VIEW);
		SSEUpdateQueue queue = root().getReactContext().getSSEQueue();
		_routes = root().getReactContext().getRouteManager();
		queue.setRootControl(root());
		queue.setRouteManager(_routes);
		_corrections = new ArrayList<>();
		_routes.setUrlChangeHandler((url, title, replace) -> _corrections.add(url));
	}

	/**
	 * Tests that a page opened with a URL displays what the URL names, and creates nothing of the
	 * item it starts with otherwise.
	 */
	public void testDirectCall() throws IOException {
		load("area/1/search/tree/note/5");

		assertFalse("Content of the start item was created: " + CREATED, CREATED.contains("list"));
	}

	/**
	 * Tests that the content of the start item, which the sidebar creates lazily, takes up its
	 * segments before the binding behind the sidebar is asked, and that the start tab is not created.
	 */
	public void testDirectCallOfStartItem() throws IOException {
		load("area/1/dates/calendar/friday/note/5");

		assertFalse("Content of the start tab was created: " + CREATED, CREATED.contains("list"));
	}

	/**
	 * Tests that a URL without a segment for the tab bar displays the start tab.
	 */
	public void testStartTab() throws IOException {
		renderPage("area/1/dates");

		assertTrue("The start tab has no content.", CREATED.contains("list"));
		assertEquals("area/1/dates/list", _routes.currentUrl());
		assertEquals("The address bar is completed once.", List.of("area/1/dates/list"), _corrections);
	}

	/**
	 * Tests that a tab bar gets its content where the URL ends before it is asked.
	 */
	public void testUnresolvableUrl() throws IOException {
		renderPage("nowhere");

		assertTrue("The start tab has no content.", CREATED.contains("list"));
		assertEquals("dates/list", _routes.currentUrl());
	}

	/**
	 * Tests that a page loaded into the control tree its window holds displays what the URL names,
	 * whatever the tree displayed before.
	 */
	public void testReload() throws IOException {
		load("area/1/search/tree/note/5");
		load("area/1/search/tree/note/5");
		load("area/2/dates/calendar/monday");
		load("area/2/dates/calendar/monday");
		load("area/3/search/bush/note/7");
	}

	/**
	 * Tests that going back and forward displays what the URL names, and creates nothing of the start
	 * tab on the way.
	 */
	public void testBackAndForward() throws IOException {
		load("area/1/search/tree/note/5");

		navigate("area/1/dates/calendar/friday/note/5");
		assertFalse("Content of the start tab was created: " + CREATED, CREATED.contains("list"));

		navigate("area/2/search/bush");
		navigate("area/1/dates/calendar/monday/note/6");
		navigate("area/1/dates/list/note/6");
		navigate("area/1/search/tree/note/5");
	}

	/**
	 * Tests that the tab bar of the frame on top takes up the segment behind the path, and the one of
	 * the frame it covers does not - for a page opened with the URL as well as for a reload.
	 */
	public void testCoveredFrame() throws IOException {
		load("area/1/people/person/1/accounts/note/5");
		assertEquals(List.of("contact", "accounts"), activeTabs());

		load("area/1/people/person/1/accounts/note/5");
		assertEquals(List.of("contact", "accounts"), activeTabs());

		load("area/1/people/person/2/contact");
		assertEquals(List.of("contact", "contact"), activeTabs());

		load("area/1/people/accounts/note/5");
		assertEquals(List.of("accounts"), activeTabs());

		load("area/1/people/person/3/contact");
		assertEquals("The covered frame keeps its tab.", List.of("accounts", "contact"), activeTabs());
	}

	/**
	 * Tests that going back from a frame to the view it covers hands the segment behind the stack to
	 * that view, not to the frame left, which could take it up as well.
	 */
	public void testBackFromFrame() throws IOException {
		load("area/1/people/person/2/contact");

		navigate("area/1/people/accounts/note/5");
		assertEquals(List.of("accounts"), activeTabs());

		navigate("area/1/people/person/2/contact");
		assertEquals(List.of("accounts", "contact"), activeTabs());
	}

	/**
	 * Tests that no frame displayed already is built again, neither by a reload nor by going back to a
	 * frame below: what the frame displays, a selection for instance, would be lost.
	 */
	public void testFramesAreKept() throws IOException {
		load("area/1/people/person/1/person/2/contact");
		CREATED.clear();

		load("area/1/people/person/1/person/2/contact");
		assertEquals("The reload builds frames again.", List.of(), CREATED);

		navigate("area/1/people/person/1/contact");
		assertEquals("Going back builds the frame gone back to again.", List.of(), CREATED);

		navigate("area/1/people/person/1/person/3/accounts");
		navigate("area/1/people/person/1/accounts/note/5");
		assertEquals("The segment behind the frames is meant for the frame gone back to.",
			List.of("contact", "accounts"), activeTabs());
	}

	/** Loads a page with the given URL, which the display is expected to reproduce. */
	private void load(String url) throws IOException {
		// The page left is unloaded, which is no navigation.
		_routes.unreported(root()::detach);
		renderPage(url);
		assertDisplays(url);
	}

	/** Moves to the given URL in the browser history, which the display is expected to reproduce. */
	private void navigate(String url) {
		_routes.navigateToRoute(url);
		_routes.finishAdoption();
		assertDisplays(url);
	}

	private void assertDisplays(String url) {
		assertEquals(url, _routes.currentUrl());
		// The title of the page is delivered with its unchanged address.
		_corrections.removeIf(url::equals);
		assertEquals("The address of the page displayed was corrected.", List.of(), _corrections);
	}

	/** The active tabs of all tab bars, those of covered frames included. */
	private List<String> activeTabs() {
		List<String> result = new ArrayList<>();
		collectActiveTabs(root(), result);
		return result;
	}

	private static void collectActiveTabs(ReactControl control, List<String> result) {
		if (control instanceof ReactTabBarControl tabs) {
			result.add(tabs.getActiveTabId());
		}
		for (ReactControl child : control.displayedChildren()) {
			collectActiveTabs(child, result);
		}
	}

	/**
	 * An element recording that its control was created.
	 */
	public static class Probe implements UIElement {

		/**
		 * Configuration of a {@link Probe}.
		 */
		public interface Config extends UIElement.Config {

			/** @see #getName() */
			String NAME = "name";

			@Override
			@ClassDefault(Probe.class)
			Class<? extends UIElement> getImplementationClass();

			/**
			 * The name recorded.
			 */
			@Name(NAME)
			String getName();
		}

		private final String _name;

		/**
		 * Creates a {@link Probe}.
		 */
		@CalledByReflection
		public Probe(InstantiationContext context, Config config) {
			_name = config.getName();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			CREATED.add(_name);
			return new ReactStackControl(context, List.of());
		}
	}

	/**
	 * Test suite with the services of {@link AbstractSlotViewTest#createSuite(Class)}.
	 */
	public static Test suite() {
		return createSuite(TestRouteOrder.class);
	}
}
