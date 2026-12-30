/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.routing;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.slot.AbstractSlotViewTest;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.tiles.ReactTileStackControl;
import com.top_logic.layout.view.tiles.TileStackElement;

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

	/** Marks a reported address that becomes a history entry of its own. */
	private static final String PUSH = "push ";

	/** Marks a reported address written into the current history entry. */
	private static final String REPLACE = "replace ";

	/** The names of the {@link Probe}s created, in the order of their creation. */
	private static final List<String> CREATED = new ArrayList<>();

	/** The channel of the view with a case for each of its values. */
	private static final String CHOICE = "choice";

	/** The {@link #CHOICE} channel of the view displayed. */
	private static ViewChannel _choice;

	private RouteManager _routes;

	private List<String> _corrections;

	/** The addresses reported, marked with the way each of them is written to the history. */
	private List<String> _reports;

	@Override
	protected String[] fixtures() {
		return new String[] { ROOT_VIEW, "route-order-dates.view.xml", "route-order-day.view.xml",
			"route-order-search.view.xml", "route-order-note.view.xml", "route-order-people.view.xml",
			"route-order-frame.view.xml", "route-order-choice.view.xml" };
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		CREATED.clear();
		_choice = null;
		createView(ROOT_VIEW);
		SSEUpdateQueue queue = root().getReactContext().getSSEQueue();
		_routes = root().getReactContext().getRouteManager();
		queue.setRootControl(root());
		queue.setRouteManager(_routes);
		_corrections = new ArrayList<>();
		_reports = new ArrayList<>();
		_routes.setUrlChangeHandler((url, title, replace) -> {
			_corrections.add(url);
			_reports.add((replace ? REPLACE : PUSH) + url);
		});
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

	/**
	 * Tests that leaving an item of the sidebar for another one is a single history entry, and that
	 * the entry left keeps its address.
	 */
	public void testLeavingSidebarItem() throws IOException {
		display("area/1/dates/calendar/friday");
		control(ReactSidebarControl.class).selectItem("search");
		assertReported(PUSH + "area/1/search");

		display("area/1/people/person/1/person/2/accounts");
		control(ReactSidebarControl.class).selectItem("search");
		assertReported(PUSH + "area/1/search");

		control(ReactSidebarControl.class).selectItem("people");
		assertReported(PUSH + "area/1/people/person/1/person/2/accounts");
	}

	/**
	 * Tests that an object display leaving an item of the sidebar, which selects the item by
	 * revealing it, is a single history entry.
	 */
	public void testRevealingSidebarItem() throws IOException {
		display("area/1/dates/calendar/friday");
		RouteManager.Navigation navigation = _routes.beginNavigation();
		control(ReactSidebarControl.class).revealChild("search");
		navigation.end();
		assertReported(PUSH + "area/1/search");
	}

	/**
	 * Tests that leaving a tab whose content contributes to the address is a single history entry.
	 */
	public void testLeavingTab() throws IOException {
		display("area/1/dates/calendar/friday");
		control(ReactTabBarControl.class).selectTab("list");
		assertReported(PUSH + "area/1/dates/list");
	}

	/**
	 * Tests that opening and closing a frame that contains a tab bar is a single history entry each.
	 */
	public void testOpeningAndClosingFrame() throws IOException {
		display("area/1/people/person/1/person/2/accounts");

		control(ReactTileStackControl.class).revealChild(ReactTileStackControl.frameKey(0));
		assertReported(PUSH + "area/1/people/person/1/contact");

		control(ReactTileStackControl.class).revealChild(TileStackElement.Config.INITIAL);
		assertReported(PUSH + "area/1/people/contact");
	}

	/**
	 * Tests that a value in the address that decides what is displayed behind it adds a single
	 * history entry, and the entry left keeps its address.
	 */
	public void testLeavingCase() throws IOException {
		display("area/1/choice/tabs/more");

		_choice.set("plain");
		assertEquals("The entry left was changed: " + _reports, PUSH, _reports.get(0).substring(0, PUSH.length()));
		assertEquals(1, _reports.stream().filter(report -> report.startsWith(PUSH)).count());
		assertEquals("area/1/choice/plain", _routes.currentUrl());
	}

	/** Loads a page with the given URL, whose client is connected, and forgets what was reported. */
	private void display(String url) throws IOException {
		_corrections.clear();
		load(url);
		openEventStream();
		_reports.clear();
	}

	/** Checks the addresses reported since the last check. */
	private void assertReported(String... expected) {
		assertEquals(List.of(expected), _reports);
		_reports.clear();
	}

	/** The displayed control of the given type. */
	private <T extends ReactControl> T control(Class<T> type) {
		Set<ReactControl> displayed = new LinkedHashSet<>();
		collect(root(), displayed);
		return displayed.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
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
			ChannelRef choice = new ChannelRef(CHOICE);
			if (context.hasChannel(choice)) {
				_choice = context.resolveChannel(choice);
			}
			return new ReactStackControl(context, List.of());
		}
	}

	/**
	 * The case of the {@link #CHOICE} view that displays a tab bar.
	 */
	public static class TabsChosen implements InputFunction {
		@Override
		public Object compute(InputValues inputs) {
			return "tabs".equals(inputs.get(CHOICE));
		}
	}

	/**
	 * Test suite with the services of {@link AbstractSlotViewTest#createSuite(Class)}.
	 */
	public static Test suite() {
		return createSuite(TestRouteOrder.class);
	}
}
