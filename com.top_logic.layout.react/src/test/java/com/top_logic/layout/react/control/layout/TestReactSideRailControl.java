/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.TestCase;

import test.com.top_logic.layout.react.servlet.FakeAsyncRequest;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactSideRailControl.Section;
import com.top_logic.layout.react.control.layout.ReactSideRailControl.Side;
import com.top_logic.layout.react.control.layout.ReactSplitPanelControl.ChildConstraint;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.SideRailState;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.layout.structure.OrientationAware.Orientation;

/**
 * Tests {@link ReactSideRailControl}: opening and closing as a column and as a drawer, the sections,
 * the unseen badges, and how the rail takes part in a split panel.
 */
public class TestReactSideRailControl extends TestCase {

	private static final String TASKS = "tasks";

	private static final String SOURCES = "sources";

	private static final String WIDE = "wide";

	private ReactContext _context;

	private List<String> _events;

	private int _unseen;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_events = new ArrayList<>();
		_unseen = 0;
	}

	/**
	 * A click on the icon of a section opens the rail with the section expanded; a second click on
	 * the shown section collapses it, as its header does, and leaves the rail open.
	 */
	public void testStripOpensTheRailAndCollapsesTheSection() {
		ReactSideRailControl rail = rail(false, Set.of());

		show(rail, SOURCES);
		assertTrue(rail.isOpen());
		assertTrue(rail.isExpanded(SOURCES));
		assertEquals(Boolean.TRUE, state(rail).get(SideRailState.OPEN__PROP));
		assertEquals(List.of("open true", "column true", "expanded sources true"), _events);

		show(rail, SOURCES);
		assertTrue("Collapsing a section does not close the rail.", rail.isOpen());
		assertFalse(rail.isExpanded(SOURCES));
		assertEquals(List.of("open true", "column true", "expanded sources true", "expanded sources false"),
			_events);

		show(rail, SOURCES);
		assertTrue(rail.isOpen());
		assertTrue("A click on the icon of a collapsed section expands it.", rail.isExpanded(SOURCES));
	}

	/**
	 * A section without header cannot be collapsed: a click on its icon while it is shown closes the
	 * rail, the only way left to close it from the strip.
	 */
	public void testStripClosesTheRailOfAHeadlessSection() {
		ReactSideRailControl rail = new ReactSideRailControl(_context, Side.LEFT, true, 0, 280, true,
			List.of(new Section(TASKS, "Tasks", null, 0, true, 0, text())), Set.of());

		show(rail, TASKS);
		assertFalse(rail.isOpen());
		assertTrue("The section stays expanded.", rail.isExpanded(TASKS));

		show(rail, TASKS);
		assertTrue(rail.isOpen());
	}

	/**
	 * In the drawer state, opening opens the drawer and leaves the user's column choice alone; leaving
	 * the drawer state gives the rail its column choice back.
	 */
	public void testDrawerKeepsTheColumnChoice() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		ReactDrawerControl drawer = drawer(rail);

		setDrawer(rail, true);
		assertFalse("A narrowing area does not open the drawer over the neighbour.", rail.isOpen());
		assertFalse(drawer.isOpen());

		show(rail, SOURCES);
		assertTrue(drawer.isOpen());
		assertTrue(rail.isOpen());

		// Escape or a click on the scrim.
		drawer.executeCommand(ReactDrawerControl.CMD_CLOSE, Map.of());
		assertFalse(drawer.isOpen());
		assertFalse(rail.isOpen());

		setDrawer(rail, false);
		assertTrue("The column is open as the user left it.", rail.isOpen());
		assertFalse("Nothing in the drawer state changed the column choice.", _events.contains("column false"));
		assertFalse(_events.contains("column true"));
	}

	/**
	 * Dismissing closes the drawer of a rail that is a drawer, and leaves the column of one that is
	 * none as it is; neither is a choice of the user.
	 */
	public void testDismissDrawer() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		rail.dismissDrawer();
		assertTrue("The column is left as it is.", rail.isOpen());

		setDrawer(rail, true);
		rail.setOpen(true);
		assertTrue(drawer(rail).isOpen());
		rail.dismissDrawer();
		assertFalse(drawer(rail).isOpen());
		assertFalse(rail.isOpen());
		assertFalse("Nothing about the column is reported.", _events.contains("column false"));
	}

	/** A listener that sets the open state itself while it is told one decides it. */
	public void testListenerDecides() {
		ReactSideRailControl rail = rail(false, Set.of(TASKS));
		rail.setListener(new ReactSideRailControl.Listener() {
			@Override
			public void openChanged(boolean open) {
				rail.setOpen(open);
				rail.setOpen(false);
			}

			@Override
			public void columnOpenChanged(boolean open) {
				fail("Nothing changed.");
			}
		});

		rail.setOpen(true);
		assertFalse(rail.isOpen());
		assertEquals(Boolean.FALSE, state(rail).get(SideRailState.OPEN__PROP));
	}

	/**
	 * A section header expands and collapses its section; the change is reported.
	 */
	public void testToggleSection() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));

		body(rail).executeCommand(ReactSideRailControl.TOGGLE_SECTION_COMMAND,
			Map.of(ReactSideRailControl.NAME_ARG, TASKS));
		assertFalse(rail.isExpanded(TASKS));
		assertEquals(List.of("expanded tasks false"), _events);
	}

	/**
	 * What a section counts beyond what was seen of it is the unseen sum; a section counts as seen
	 * while it is shown, and a hidden or collapsed section is not shown.
	 */
	public void testUnseenBadges() {
		ReactSideRailControl rail = rail(false, Set.of(TASKS));

		rail.setBadge(TASKS, count("3"));
		rail.setBadge(SOURCES, count("2"));
		assertEquals(5, _unseen);

		rail.setOpen(true);
		assertEquals("The expanded section is seen, the collapsed one not.", 2, _unseen);

		rail.setBadge(TASKS, count("4"));
		assertEquals("A count rising in a shown section is seen.", 2, _unseen);

		rail.setOpen(false);
		rail.setBadge(TASKS, count("6"));
		assertEquals(4, _unseen);

		rail.setHidden(SOURCES, true);
		rail.setExpanded(SOURCES, true);
		rail.setOpen(true);
		assertEquals("A hidden section is not shown.", 2, _unseen);

		rail.setHidden(SOURCES, false);
		assertEquals(0, _unseen);

		rail.setOpen(false);
		rail.setBadge(SOURCES, count("1"));
		assertEquals("A count going down is seen as far as it goes.", 0, _unseen);

		rail.setBadge(SOURCES, count("99+"));
		assertEquals("An overflow counts one more than the largest count with digits.", 99, _unseen);
	}

	/**
	 * What was seen of a section is remembered for each object its badge counts for: tickets seen of one
	 * project are not taken off the count of another one.
	 */
	public void testUnseenBadgesOfAnotherObject() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		rail.setBadge(TASKS, count("2"), "P2");
		assertEquals(0, _unseen);

		rail.setExpanded(TASKS, false);
		rail.setBadge(TASKS, count("3"), "P1");
		assertEquals("Nothing was seen of the other object.", 3, _unseen);

		rail.setBadge(TASKS, count("2"), "P2");
		assertEquals("The first object was seen.", 0, _unseen);
		rail.setBadge(TASKS, count("2"), "P3");
		assertEquals("The same count of another object is not seen.", 2, _unseen);
		rail.setBadge(TASKS, count("4"), "P2");
		assertEquals("Two more than were seen.", 2, _unseen);
	}

	/**
	 * A rail whose sections are all hidden takes no room in a split panel and displays nothing; with the
	 * first section shown again it is back as it was.
	 */
	public void testRailWithoutSectionsTakesNoRoom() {
		ReactSplitPanelControl split = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		split.addChild(rail, ChildConstraint.pixels(300));
		split.addChild(text(), ChildConstraint.percent(100));

		rail.setHidden(TASKS, true);
		rail.setHidden(SOURCES, true);
		assertFalse(rail.isEmpty());
		assertPaneHidden(split, false);

		rail.setHidden(WIDE, true);
		assertTrue(rail.isEmpty());
		assertPaneHidden(split, true);
		assertEquals(List.of(), rail.visibleChildren());

		rail.setHidden(TASKS, false);
		assertPaneHidden(split, false);
		assertPane(split, 300, DisplayUnit.PIXEL, false);
		assertTrue(rail.isOpen());
	}

	/**
	 * A withheld badge is neither shown nor counted, also while its section is displayed; what was seen
	 * of it before is still seen when it is shown again.
	 */
	public void testWithheldBadge() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		rail.setBadge(TASKS, count("4"));
		assertEquals(0, _unseen);

		rail.setBadgeWithheld(TASKS, true);
		rail.setBadge(TASKS, count("6"));
		rail.setOpen(false);
		assertEquals(0, _unseen);
		assertFalse(state(rail).toString().contains("content=6"));

		rail.setBadgeWithheld(TASKS, false);
		assertEquals("Two more than were seen.", 2, _unseen);
		assertTrue(state(rail).toString().contains("content=6"));
	}

	/**
	 * A hidden section is refused by the commands of the strip and of its header, and by
	 * {@link ReactSideRailControl#reveal(String)}.
	 */
	public void testHiddenSectionIsRefused() {
		ReactSideRailControl rail = rail(false, Set.of());
		rail.setHidden(SOURCES, true);

		assertRefused(() -> show(rail, SOURCES));
		assertRefused(() -> body(rail).executeCommand(ReactSideRailControl.TOGGLE_SECTION_COMMAND,
			Map.of(ReactSideRailControl.NAME_ARG, SOURCES)));
		assertRefused(() -> rail.reveal(SOURCES));
		assertFalse(rail.isOpen());
		assertFalse(rail.isExpanded(SOURCES));

		rail.setHidden(SOURCES, false);
		show(rail, SOURCES);
		assertTrue(rail.isOpen());
	}

	private static void assertRefused(Runnable command) {
		try {
			command.run();
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_NAVIGATION_NOT_AVAILABLE, ex.getErrorKey());
			return;
		}
		fail("A hidden section must be refused.");
	}

	/**
	 * In a split panel, the closed rail and the rail as drawer shrink their pane to the strip; the
	 * open rail fills its pane, without a handle of its own.
	 */
	public void testCollapsesInSplitPanel() {
		ReactSplitPanelControl split = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		split.addChild(rail, ChildConstraint.pixels(300));
		split.addChild(text(), ChildConstraint.percent(100));

		assertEquals(Boolean.FALSE, state(rail).get(SideRailState.RESIZABLE__PROP));
		assertPane(split, 300, DisplayUnit.PIXEL, false);

		rail.setOpen(false);
		assertPane(split, ReactSideRailControl.STRIP_SIZE, DisplayUnit.PIXEL, true);

		rail.setOpen(true);
		assertPane(split, 300, DisplayUnit.PIXEL, false);

		setDrawer(rail, true);
		assertPane(split, ReactSideRailControl.STRIP_SIZE, DisplayUnit.PIXEL, true);
		setDrawer(rail, false);
		assertPane(split, 300, DisplayUnit.PIXEL, false);
	}

	/**
	 * The rail decides whether it is open, even against the collapse state a split panel restored.
	 */
	public void testOwnStateOverridesRestoredState() {
		ReactSplitPanelControl split = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		split.addChild(rail(true, Set.of(TASKS)), ChildConstraint.pixels(300), true, 300, DisplayUnit.PIXEL);
		split.addChild(text(), ChildConstraint.percent(100));
		assertPane(split, 300, DisplayUnit.PIXEL, false);

		ReactSplitPanelControl other = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		other.addChild(rail(false, Set.of(TASKS)), ChildConstraint.pixels(300));
		other.addChild(text(), ChildConstraint.percent(100));
		assertPane(other, ReactSideRailControl.STRIP_SIZE, DisplayUnit.PIXEL, true);
	}

	/**
	 * A shown section asking for a width requests it from the split panel while it is shown; the
	 * user's size of the pane is not changed and comes back when the section is no longer shown.
	 */
	public void testSectionWidthIsRequestedWhileShown() {
		List<Map<String, Float>> saved = new ArrayList<>();
		ReactSplitPanelControl split =
			new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true, saved::add, null);
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		ReactTextControl detail = text();
		split.addChild(rail, ChildConstraint.percent(25));
		split.addChild(detail, ChildConstraint.percent(75));

		show(rail, WIDE);
		assertEquals(480, rail.getSectionWidth());
		assertEquals(480, ((Number) state(rail).get(SideRailState.SECTION_WIDTH__PROP)).intValue());
		assertPane(split, 480, DisplayUnit.PIXEL, false);

		split.executeCommand(ReactSplitPanelControl.UPDATE_SIZES_COMMAND,
			Map.of(ReactSplitPanelControl.SIZES_ARG, Map.of(rail.getID(), 500, detail.getID(), 100)));
		assertEquals("The requested width is not the user's size.", 25f,
			saved.get(0).get(rail.getID()).floatValue(), 0.001f);

		body(rail).executeCommand(ReactSideRailControl.TOGGLE_SECTION_COMMAND,
			Map.of(ReactSideRailControl.NAME_ARG, WIDE));
		assertEquals(0, rail.getSectionWidth());
		assertPane(split, 25, DisplayUnit.PERCENT, false);
	}

	/**
	 * The drawer is named by the labels of the sections it shows, and follows them.
	 */
	public void testDrawerIsNamedByItsSections() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		assertEquals("Tasks", state(drawer(rail)).get(ReactDrawerControl.LABEL));

		rail.setExpanded(SOURCES, true);
		assertEquals("Tasks, Sources", state(drawer(rail)).get(ReactDrawerControl.LABEL));

		rail.setHidden(TASKS, true);
		assertEquals("Sources", state(drawer(rail)).get(ReactDrawerControl.LABEL));
	}

	/**
	 * A section without header is always expanded: it starts expanded and cannot be collapsed.
	 */
	public void testHeadlessSectionStaysExpanded() {
		ReactSideRailControl rail = new ReactSideRailControl(_context, Side.LEFT, true, 0, 280, true,
			List.of(new Section(TASKS, "Tasks", null, 0, true, 0, text())), Set.of());
		assertTrue(rail.isExpanded(TASKS));

		body(rail).executeCommand(ReactSideRailControl.TOGGLE_SECTION_COMMAND,
			Map.of(ReactSideRailControl.NAME_ARG, TASKS));
		assertTrue("There is nothing to expand it again.", rail.isExpanded(TASKS));
	}

	/**
	 * What was seen is remembered for the objects looked at last only; an object of which nothing was
	 * seen takes no place.
	 */
	public void testSeenBadgesAreBounded() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		rail.setBadge(TASKS, count("2"), "first");
		rail.setBadge(TASKS, count("2"), "second");
		for (int n = 0; n < ReactSideRailControl.MAX_SEEN_SUBJECTS; n++) {
			rail.setBadge(TASKS, count("0"), "empty" + n);
		}
		rail.setExpanded(TASKS, false);
		rail.setBadge(TASKS, count("2"), "first");
		assertEquals("Objects without entries displace nothing.", 0, _unseen);

		rail.setExpanded(TASKS, true);
		for (int n = 0; n < ReactSideRailControl.MAX_SEEN_SUBJECTS - 1; n++) {
			rail.setBadge(TASKS, count("1"), "other" + n);
		}
		rail.setExpanded(TASKS, false);
		rail.setBadge(TASKS, count("2"), "first");
		assertEquals("Among the objects looked at last.", 0, _unseen);
		rail.setBadge(TASKS, count("2"), "second");
		assertEquals("Not looked at for the longest time.", 2, _unseen);
	}

	/**
	 * A badge withheld in the interaction that computed it does not reach the client: neither in the
	 * update of the rail, nor in the one of the split panel, which is written when the rail opens.
	 */
	public void testWithheldBadgeIsNotSentWithTheContainer() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry("test");
		SSEUpdateQueue queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", queue, registry);
		ReactSideRailControl rail = rail(false, Set.of(TASKS));
		ReactSplitPanelControl split = new ReactSplitPanelControl(_context, Orientation.HORIZONTAL, true);
		split.addChild(rail, ChildConstraint.pixels(300));
		split.addChild(text(), ChildConstraint.percent(100));
		split.write(new TagWriter());
		FakeAsyncRequest stream = new FakeAsyncRequest();
		queue.setConnection(stream.context());
		int start = stream.body().length();

		try (Interaction interaction = registry.beginInteraction()) {
			rail.setBadge(TASKS, count("4711"));
			rail.setOpen(true);
			rail.setBadgeWithheld(TASKS, true);
		}
		String written = stream.body().substring(start);
		queue.shutdown();

		assertTrue(written, written.contains(split.getID()));
		assertFalse(written, written.contains("4711"));
	}

	/**
	 * Outside a split panel, the column has a width of its own; a drag reports it.
	 */
	public void testOwnWidthOutsideSplit() {
		ReactSideRailControl rail = rail(true, Set.of(TASKS));
		assertEquals(Boolean.TRUE, state(rail).get(SideRailState.RESIZABLE__PROP));

		rail.executeCommand(ReactSideRailControl.SET_WIDTH_COMMAND, Map.of(ReactSideRailControl.WIDTH_ARG, 340));
		assertEquals(340, ((Number) state(rail).get(SideRailState.WIDTH__PROP)).intValue());
		assertEquals(List.of("width 340"), _events);
	}

	private ReactSideRailControl rail(boolean open, Set<String> expanded) {
		List<Section> sections = List.of(
			new Section(TASKS, "Tasks", "css:fa-solid fa-list-check", 0, false, 0, text()),
			new Section(SOURCES, "Sources", null, 0, false, 0, text()),
			new Section(WIDE, "Wide", null, 480, false, 0, text()));
		ReactSideRailControl rail =
			new ReactSideRailControl(_context, Side.RIGHT, true, 44, 280, open, sections, expanded);
		rail.setListener(new ReactSideRailControl.Listener() {
			@Override
			public void openChanged(boolean isOpen) {
				_events.add("open " + isOpen);
			}

			@Override
			public void columnOpenChanged(boolean isOpen) {
				_events.add("column " + isOpen);
			}

			@Override
			public void sectionExpandedChanged(String name, boolean isExpanded) {
				_events.add("expanded " + name + " " + isExpanded);
			}

			@Override
			public void widthChanged(int width) {
				_events.add("width " + width);
			}

			@Override
			public void unseenChanged(int unseen) {
				_unseen = unseen;
			}
		});
		return rail;
	}

	private ReactTextControl text() {
		return new ReactTextControl(_context, "content");
	}

	private static BadgeDisplay count(String content) {
		return new BadgeDisplay(content, false, null, null);
	}

	private static void show(ReactSideRailControl rail, String name) {
		rail.executeCommand(ReactSideRailControl.SHOW_SECTION_COMMAND, Map.of(ReactSideRailControl.NAME_ARG, name));
	}

	private static void setDrawer(ReactSideRailControl rail, boolean drawer) {
		rail.executeCommand(ReactSideRailControl.SET_DRAWER_COMMAND,
			Map.of(ReactSideRailControl.DRAWER_ARG, Boolean.valueOf(drawer)));
	}

	private static ReactDrawerControl drawer(ReactSideRailControl rail) {
		return rail.getDrawer();
	}

	private static ReactControl body(ReactSideRailControl rail) {
		return rail.getBody();
	}

	private static void assertPaneHidden(ReactSplitPanelControl split, boolean hidden) {
		Map<?, ?> pane = (Map<?, ?>) ((List<?>) state(split).get("children")).get(0);
		assertEquals(Boolean.valueOf(hidden), Boolean.valueOf(Boolean.TRUE.equals(pane.get("hidden"))));
	}

	private static void assertPane(ReactSplitPanelControl split, float size, DisplayUnit unit, boolean collapsed) {
		Map<?, ?> child = (Map<?, ?>) ((List<?>) state(split).get("children")).get(0);
		assertEquals(size, ((Number) child.get("size")).floatValue(), 0.001f);
		assertEquals(unit.getExternalName(), child.get("unit"));
		assertEquals(Boolean.valueOf(collapsed), child.get("collapsed"));
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}
}
