/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.sidebar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.sidebar.GroupItem;
import com.top_logic.layout.react.control.sidebar.NavigationItem;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.sidebar.SectionItem;
import com.top_logic.layout.react.control.sidebar.SidebarItem;
import com.top_logic.layout.react.control.sidebar.ToggleGroupArguments;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link ReactSidebarControl} restores the expansion state of its groups at every
 * depth, and expands the groups around an item that is selected.
 *
 * <p>
 * A group may hold a group of its own, and the user collapses and expands the inner ones just as
 * the outer ones; the state is kept for whoever persists it and handed back to the sidebar when it
 * is built. Applied to the top level alone, an inner group is saved but never restored: it snaps
 * back to its configured default on the next page load, and again on every refresh of the item
 * list.
 * </p>
 */
public class TestSidebarGroupState extends TestCase {

	/** The state field holding the serialized sidebar items. */
	private static final String ITEMS = "items";

	/** The state field holding a group's child items. */
	private static final String CHILDREN = "children";

	/** The state field holding a group's expansion state. */
	private static final String EXPANDED = "expanded";

	/** The state field holding an item's id. */
	private static final String ID = "id";

	private static final String OUTER = "outer";

	private static final String INNER = "inner";

	private static final String INNER_ITEM = "inner-item";

	private static final String TOP_ITEM = "top-item";

	private static final String SIBLING = "sibling";

	private static final String SECTION = "section";

	private static final String SECTIONED = "sectioned";

	/** The choices handed over for storing, as {@code group=expanded}. */
	private final List<String> _stored = new ArrayList<>();

	/** A group nested in a group starts out in the state that was persisted for it. */
	public void testANestedGroupIsRestored() {
		ReactSidebarControl sidebar = sidebar(Map.of(INNER, Boolean.FALSE));

		assertEquals("The state persisted for the inner group was not applied: it is restored only "
			+ "for the groups at the top level.", Boolean.FALSE, expanded(sidebar, OUTER, INNER));
	}

	/** A group nothing was persisted for keeps the state it is configured with. */
	public void testAnUnmentionedNestedGroupKeepsItsDefault() {
		ReactSidebarControl sidebar = sidebar(Map.of(INNER, Boolean.FALSE));

		assertEquals("A group the persisted state does not name keeps its configured default.",
			Boolean.TRUE, expanded(sidebar, OUTER, SIBLING));
		assertEquals(Boolean.TRUE, expanded(sidebar, OUTER));
	}

	/**
	 * What the user chose for a nested group is what a later refresh of the item list sends.
	 */
	public void testARefreshKeepsTheNestedGroupState() {
		ReactSidebarControl sidebar = sidebar(Map.of());

		sidebar.executeCommand(ReactSidebarControl.TOGGLE_GROUP_COMMAND,
			Map.of(ToggleGroupArguments.ITEM_ID, INNER, ToggleGroupArguments.EXPANDED, Boolean.FALSE));
		sidebar.refreshItems();

		assertEquals("The inner group was collapsed by the user, but the refreshed item list "
			+ "reports it as expanded again.", Boolean.FALSE, expanded(sidebar, OUTER, INNER));
		assertEquals("Only the group the user toggled changes.",
			Boolean.TRUE, expanded(sidebar, OUTER, SIBLING));
	}

	/**
	 * What the user chose is part of the state a reload of the page is written from, whether or not
	 * anything else changes in the sidebar.
	 */
	public void testAReloadKeepsTheGroupState() {
		ReactSidebarControl sidebar = sidebar(Map.of());

		toggle(sidebar, INNER, false);
		assertEquals(Boolean.FALSE, expanded(sidebar, OUTER, INNER));

		toggle(sidebar, INNER, true);
		assertEquals(Boolean.TRUE, expanded(sidebar, OUTER, INNER));
	}

	/**
	 * An item an address selects is visible: all groups around it are expanded, and no other one. This
	 * is no choice of the user, so it is not stored.
	 */
	public void testAnAddressExpandsTheGroupsOfItsItem() {
		ReactSidebarControl sidebar =
			sidebar(Map.of(OUTER, Boolean.FALSE, INNER, Boolean.FALSE, SIBLING, Boolean.FALSE));

		open(sidebar, INNER_ITEM);

		assertEquals(INNER_ITEM, sidebar.getActiveItemId());
		assertEquals(Boolean.TRUE, expanded(sidebar, OUTER));
		assertEquals(Boolean.TRUE, expanded(sidebar, OUTER, INNER));
		assertEquals(Boolean.FALSE, expanded(sidebar, OUTER, SIBLING));
		assertEquals("Only a choice of the user is stored.", List.of(), _stored);
	}

	/**
	 * An address naming the item the sidebar starts with makes it visible as well when the sidebar is
	 * displayed first.
	 */
	public void testAnAddressExpandsTheGroupsOfTheStartItem() {
		ReactSidebarControl sidebar = sidebar(Map.of(OUTER, Boolean.FALSE), INNER_ITEM);

		open(sidebar, INNER_ITEM);

		assertEquals(Boolean.TRUE, expanded(sidebar, OUTER));
	}

	/** Without an address, the group of the start item stays as the user left it. */
	public void testTheStartItemKeepsTheStoredState() {
		ReactSidebarControl sidebar = sidebar(Map.of(OUTER, Boolean.FALSE), INNER_ITEM);

		open(sidebar, "");

		assertEquals(Boolean.FALSE, expanded(sidebar, OUTER));
	}

	/**
	 * A group the user collapses around the current item stays collapsed over a reload, and is expanded
	 * again when an address leads back to the item from another one.
	 */
	public void testACollapsedGroupOfTheCurrentItem() {
		ReactSidebarControl sidebar = sidebar(Map.of());
		open(sidebar, INNER_ITEM);
		toggle(sidebar, OUTER, false);

		sidebar.detach();
		open(sidebar, INNER_ITEM);
		assertEquals("The reload changes the choice of the user.", Boolean.FALSE, expanded(sidebar, OUTER));

		navigate(sidebar, TOP_ITEM);
		assertEquals(Boolean.FALSE, expanded(sidebar, OUTER));
		navigate(sidebar, INNER_ITEM);
		assertEquals(Boolean.TRUE, expanded(sidebar, OUTER));
		assertEquals(List.of(OUTER + "=false"), _stored);
	}

	/** Loads a page with the given URL. */
	private static void open(ReactSidebarControl sidebar, String url) {
		RouteManager routes = sidebar.getReactContext().getRouteManager();
		routes.adoptUrl(url);
		sidebar.attach();
		routes.resolvePending();
		sidebar.createDisplayedContent();
		routes.finishAdoption();
	}

	/** Moves to the given URL in the browser history. */
	private static void navigate(ReactSidebarControl sidebar, String url) {
		RouteManager routes = sidebar.getReactContext().getRouteManager();
		routes.navigateToRoute(url);
		routes.finishAdoption();
	}

	private static void toggle(ReactSidebarControl sidebar, String group, boolean expanded) {
		sidebar.executeCommand(ReactSidebarControl.TOGGLE_GROUP_COMMAND,
			Map.of(ToggleGroupArguments.ITEM_ID, group, ToggleGroupArguments.EXPANDED, Boolean.valueOf(expanded)));
	}

	/** A group within a section starts out in the state that was persisted for it. */
	public void testAGroupInASectionIsRestored() {
		ReactSidebarControl sidebar = sidebar(Map.of(SECTIONED, Boolean.FALSE));

		assertEquals("The state persisted for the group in the section was not applied.",
			Boolean.FALSE, expanded(sidebar, SECTION, SECTIONED));
	}

	/**
	 * The expansion state the client is told for the group reached over the given path of ids.
	 */
	private static Object expanded(ReactSidebarControl sidebar, String... path) {
		List<?> level = items(sidebar);
		Map<String, Object> group = null;
		for (String id : path) {
			group = find(level, id);
			level = (List<?>) group.get(CHILDREN);
		}
		return group.get(EXPANDED);
	}

	private static Map<String, Object> find(List<?> items, String id) {
		for (Object item : items) {
			@SuppressWarnings("unchecked")
			Map<String, Object> state = (Map<String, Object>) item;
			if (id.equals(state.get(ID))) {
				return state;
			}
		}
		throw new AssertionError("The sidebar does not report an item '" + id + "' to the client.");
	}

	private static List<?> items(ReactSidebarControl sidebar) {
		try {
			@SuppressWarnings("unchecked")
			Map<String, Object> state = (Map<String, Object>) JSON.fromString(sidebar.stateAsJSON());
			return (List<?>) state.get(ITEMS);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * A sidebar of a group holding two groups and of a section holding a group, all groups
	 * configured expanded.
	 *
	 * @param initialGroupStates
	 *        The expansion states persisted for an earlier visit.
	 */
	private ReactSidebarControl sidebar(Map<String, Boolean> initialGroupStates) {
		return sidebar(initialGroupStates, TOP_ITEM);
	}

	private ReactSidebarControl sidebar(Map<String, Boolean> initialGroupStates, String startItem) {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		GroupItem inner = new GroupItem(INNER, "Inner", null, List.of(item(context, INNER_ITEM)), true);
		GroupItem sibling = new GroupItem(SIBLING, "Sibling", null, List.of(), true);
		GroupItem sectioned = new GroupItem(SECTIONED, "Sectioned", null, List.of(), true);
		List<SidebarItem> items = List.of(
			item(context, TOP_ITEM),
			new GroupItem(OUTER, "Outer", null, List.of(inner, sibling), true),
			new SectionItem(SECTION, null, null, List.of(sectioned)));
		return new ReactSidebarControl(context, items, startItem, false, initialGroupStates,
			null, (group, expanded) -> _stored.add(group + "=" + expanded), null, null, null, null);
	}

	private static NavigationItem item(ReactContext context, String id) {
		return new NavigationItem(id, id, null, () -> new ReactStackControl(context, List.of())).withRoute(id);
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
			ServiceTestSetup.createSetup(new TestSuite(TestSidebarGroupState.class),
				ResourcesModule.Module.INSTANCE));
	}

}
