/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.react.control.overlay.ReactDrawerControl;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactSideRailControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ControlState;
import com.top_logic.layout.react.state.SideRailState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.SideRailElement;
import com.top_logic.model.TransientObject;
import com.top_logic.util.TLContextManager;

/**
 * Tests {@link SideRailElement}: the sections a {@code <side-rail>} is written with, its channels
 * {@code open-channel} and {@code badge-channel}, the visibility of its sections, and what it
 * remembers per user.
 */
public class TestSideRailElement extends BasicTestCase {

	/** A rail with three sections: one with icon and badge, one collapsed, one with visibility. */
	private static final String FIXTURE = "side-rail.view.xml";

	private static final String COUNT_CHANNEL = "count";

	private static final String PRESENT_CHANNEL = "present";

	private static final String OPEN_CHANNEL = "railOpen";

	private static final String BADGE_CHANNEL = "railBadge";

	private static final String SHOWN_CHANNEL = "railShown";

	private static final String OTHER_CHANNEL = "other";

	private static final String PICKED_CHANNEL = "picked";

	private static final String EXTRA = "extra";

	private static final String TASKS = "tasks";

	private static final String SOURCES = "sources";

	private static final String DOCUMENT = "document";

	/** The personalization key of the context the rails are created in. */
	private static final String CONTEXT_KEY = "view";

	/** The personalization key the rail of the fixture remembers its state under. */
	private static final String KEY = CONTEXT_KEY + "." + SideRailElement.SIDE_RAIL_SEGMENT;

	private ViewContext _context;

	private ViewChannel _count;

	private ViewChannel _present;

	private ViewChannel _open;

	private ViewChannel _badge;

	private ViewChannel _shown;

	private ViewChannel _other;

	private ViewChannel _picked;

	private Locale _previousLocale;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousLocale = TLContextManager.getSubSession().getCurrentLocale();
		TLContextManager.getSubSession().setCurrentLocale(Locale.ENGLISH);

		newContext(new DefaultViewChannel(COUNT_CHANNEL));
		assertEquals(CONTEXT_KEY, _context.getPersonalizationKey());
		PersonalConfiguration.getPersonalConfiguration().setJSONValue(KEY, null);
	}

	/** Creates the context the rail is built in, with the given channel as the count of its badge. */
	private void newContext(ViewChannel count) {
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_count = count;
		_context.registerChannel(COUNT_CHANNEL, count);
		_present = register(PRESENT_CHANNEL);
		_open = register(OPEN_CHANNEL);
		_badge = register(BADGE_CHANNEL);
		_shown = register(SHOWN_CHANNEL);
		_other = register(OTHER_CHANNEL);
		_picked = register(PICKED_CHANNEL);
	}

	@Override
	protected void tearDown() throws Exception {
		PersonalConfiguration.getPersonalConfiguration().setJSONValue(KEY, null);
		_context = null;
		TLContextManager.getSubSession().setCurrentLocale(_previousLocale);
		super.tearDown();
	}

	private ViewChannel register(String name) {
		ViewChannel channel = new DefaultViewChannel(name);
		_context.registerChannel(name, channel);
		return channel;
	}

	/**
	 * The sections reach the client in the order they are written in, with label, icon and
	 * expansion; a section whose visibility condition does not hold is hidden.
	 */
	public void testSectionsReachTheClient() {
		ReactSideRailControl rail = rail();
		Map<?, ?> state = state(rail);

		assertEquals("my-rail", state.get(ControlState.CSS_CLASS__PROP));
		assertEquals("right", state.get(SideRailState.SIDE__PROP));
		assertEquals(Boolean.FALSE, state.get(SideRailState.OPEN__PROP));
		assertEquals(320, ((Number) state.get(SideRailState.WIDTH__PROP)).intValue());

		List<?> sections = (List<?>) state.get(SideRailState.SECTIONS__PROP);
		assertEquals(4, sections.size());
		Map<?, ?> tasks = (Map<?, ?>) sections.get(0);
		assertEquals(TASKS, tasks.get(SideRailState.Section.NAME__PROP));
		assertEquals("Tasks", tasks.get(SideRailState.Section.LABEL__PROP));
		assertEquals("css:fa-solid fa-list-check", tasks.get(SideRailState.Section.ICON__PROP));
		assertEquals(Boolean.TRUE, tasks.get(SideRailState.Section.EXPANDED__PROP));

		Map<?, ?> sources = (Map<?, ?>) sections.get(1);
		assertEquals("Without a label, the name is shown.", SOURCES, sources.get(SideRailState.Section.LABEL__PROP));
		assertFalse(sources.containsKey(SideRailState.Section.ICON__PROP));
		assertEquals(Boolean.FALSE, sources.get(SideRailState.Section.EXPANDED__PROP));

		Map<?, ?> document = (Map<?, ?>) sections.get(2);
		assertEquals("The visibility condition does not hold.", Boolean.TRUE,
			document.get(SideRailState.Section.HIDDEN__PROP));
		assertEquals("A section without header.", Boolean.TRUE, document.get(SideRailState.Section.HEADLESS__PROP));
		assertFalse(tasks.containsKey(SideRailState.Section.HEADLESS__PROP));
	}

	/**
	 * A section appears and disappears with the channel of its visibility condition; while it is
	 * shown, its width is the width of the column.
	 */
	public void testVisibilityFollowsTheChannel() {
		ReactSideRailControl rail = rail();
		rail.setOpen(true);
		assertEquals(0, rail.getSectionWidth());

		_present.set("table");
		assertEquals(Boolean.FALSE, section(rail, 2).get(SideRailState.Section.HIDDEN__PROP));
		assertEquals(560, rail.getSectionWidth());

		_present.set(null);
		assertEquals(Boolean.TRUE, section(rail, 2).get(SideRailState.Section.HIDDEN__PROP));
		assertEquals(0, rail.getSectionWidth());
	}

	/**
	 * The open channel follows the rail, and writing it opens and closes the rail.
	 */
	public void testOpenChannel() {
		ReactSideRailControl rail = rail();
		assertEquals("The channel starts with the state of the rail.", Boolean.FALSE, _open.get());

		rail.executeCommand(ReactSideRailControl.SHOW_SECTION_COMMAND,
			Map.of(ReactSideRailControl.NAME_ARG, SOURCES));
		assertEquals(Boolean.TRUE, _open.get());

		_open.set(Boolean.FALSE);
		assertFalse(rail.isOpen());

		_open.set(Boolean.TRUE);
		assertTrue(rail.isOpen());
	}

	/**
	 * The badge channel holds what the sections count beyond what the user has seen; a badge counts
	 * as seen while its section is shown.
	 */
	public void testBadgeChannel() {
		ReactSideRailControl rail = rail();
		assertEquals(Integer.valueOf(0), _badge.get());

		_count.set(Integer.valueOf(3));
		assertEquals(Integer.valueOf(3), _badge.get());
		assertNotNull("The badge stands on the section.", section(rail, 0).get(SideRailState.Section.BADGE__PROP));

		_open.set(Boolean.TRUE);
		assertEquals("The open rail shows the section.", Integer.valueOf(0), _badge.get());

		_open.set(Boolean.FALSE);
		_count.set(Integer.valueOf(5));
		assertEquals(Integer.valueOf(2), _badge.get());
	}

	/**
	 * A badge computed for an object counts anew for another object, also where both have the same count:
	 * what was seen of the one is not seen of the other.
	 */
	public void testBadgeOfAnotherObject() {
		TransientObject first = new TransientObject() {
			// Has no properties.
		};
		TransientObject second = new TransientObject() {
			// Has no properties.
		};
		TransientObject third = new TransientObject() {
			// Has no properties.
		};
		Map<Object, Integer> counts = Map.of(first, 2, second, 3, third, 3);
		ViewChannel object = new DefaultViewChannel("object");
		DerivedViewChannel count = new DerivedViewChannel(COUNT_CHANNEL);
		count.bind(List.of(object), inputs -> inputs[0] == null ? Integer.valueOf(0) : counts.get(inputs[0]));
		newContext(count);

		object.set(first);
		rail();
		_open.set(Boolean.TRUE);
		_open.set(Boolean.FALSE);
		assertEquals("The first object was seen.", Integer.valueOf(0), _badge.get());

		object.set(second);
		assertEquals("Nothing was seen of the second object.", Integer.valueOf(3), _badge.get());
		_open.set(Boolean.TRUE);
		_open.set(Boolean.FALSE);
		assertEquals(Integer.valueOf(0), _badge.get());

		object.set(third);
		assertEquals("The same count for another object.", Integer.valueOf(3), _badge.get());

		object.set(null);
		object.set(first);
		assertEquals("The first object is still seen.", Integer.valueOf(0), _badge.get());
	}

	/**
	 * An open drawer closes with the last section it shows, and does not open again by itself.
	 */
	public void testDrawerClosesWithoutSections() {
		ReactSideRailControl rail = rail();
		setDrawer(rail, true);
		_open.set(Boolean.TRUE);
		rail.setHidden(TASKS, true);
		rail.setHidden(SOURCES, true);
		_other.set(Boolean.TRUE);
		assertTrue(rail.isOpen());

		_other.set(Boolean.FALSE);
		assertFalse(rail.isOpen());
		assertEquals(Boolean.FALSE, _open.get());

		_other.set(Boolean.TRUE);
		assertFalse(rail.isOpen());
	}

	/**
	 * A rail that is not on screen, e.g. inside a closed dock, sees nothing although it is open;
	 * coming on screen marks what it shows as seen. Its open state does not change.
	 */
	public void testShownChannel() {
		_shown.set(Boolean.FALSE);
		_count.set(Integer.valueOf(2));
		ReactSideRailControl rail = rail();
		_open.set(Boolean.TRUE);
		assertTrue(rail.isOpen());
		assertEquals("Open, but not on screen: nothing is seen.", Integer.valueOf(2), _badge.get());

		_count.set(Integer.valueOf(4));
		assertEquals(Integer.valueOf(4), _badge.get());

		_shown.set(Boolean.TRUE);
		assertEquals("On screen, the open section is seen.", Integer.valueOf(0), _badge.get());
		assertTrue(rail.isOpen());

		_shown.set(Boolean.FALSE);
		_count.set(Integer.valueOf(5));
		assertEquals(Integer.valueOf(1), _badge.get());
		assertTrue("Leaving the screen does not close the rail.", rail.isOpen());
	}

	/**
	 * A revealing section shows itself for every new value of its inputs for which it is visible,
	 * also after the user closed the rail; this is no choice of the user and is not remembered.
	 */
	public void testReveal() {
		ReactSideRailControl rail = rail();
		assertFalse(rail.isOpen());

		_present.set("table");
		assertTrue("The section appearing opens the rail.", rail.isOpen());
		assertTrue(rail.isExpanded(DOCUMENT));
		assertNull("Revealing is no choice of the user.", stored());

		_open.set(Boolean.FALSE);
		_present.set("chart");
		assertTrue("Something new while the section is visible opens the rail again.", rail.isOpen());

		_open.set(Boolean.FALSE);
		_present.set("chart");
		assertFalse("The same value again shows nothing new.", rail.isOpen());

		_present.set(null);
		assertFalse("A section disappearing opens nothing.", rail.isOpen());
	}

	/**
	 * A new value of a channel a section names in {@code dismiss-on} closes the drawer of a rail that
	 * is a drawer; the column of a rail that is none stays open, and other channels close nothing.
	 */
	public void testDismissOn() {
		ReactSideRailControl rail = rail();
		_open.set(Boolean.TRUE);

		_picked.set("first");
		assertTrue("The column stays open.", rail.isOpen());

		rail.executeCommand(ReactSideRailControl.SET_DRAWER_COMMAND,
			Map.of(ReactSideRailControl.DRAWER_ARG, Boolean.TRUE));
		_open.set(Boolean.TRUE);
		assertTrue(rail.isOpen());

		_other.set("unrelated");
		assertTrue("A channel no section names closes nothing.", rail.isOpen());

		_picked.set("second");
		assertFalse("A pick closes the drawer.", rail.isOpen());
		assertEquals(Boolean.FALSE, _open.get());
	}

	/**
	 * A section without reveal does not open the rail when it appears.
	 */
	public void testNoRevealWithoutTheFlag() {
		ReactSideRailControl rail = rail();
		_other.set("x");
		assertEquals(Boolean.FALSE, section(rail, 3).get(SideRailState.Section.HIDDEN__PROP));
		assertFalse(rail.isOpen());
		assertFalse(rail.isExpanded(EXTRA));
	}

	/**
	 * The remembered state of the user takes precedence over the configured one.
	 */
	public void testRememberedState() {
		store(Map.of(SideRailElement.OPEN_ENTRY, Boolean.TRUE, SideRailElement.WIDTH_ENTRY, Integer.valueOf(400),
			SideRailElement.SECTIONS_ENTRY, Map.of(TASKS, Boolean.FALSE, SOURCES, Boolean.TRUE)));

		ReactSideRailControl rail = rail();
		assertTrue(rail.isOpen());
		assertFalse(rail.isExpanded(TASKS));
		assertTrue(rail.isExpanded(SOURCES));
		assertTrue("Nothing remembered: configured.", rail.isExpanded(DOCUMENT));
		assertEquals(400, ((Number) state(rail).get(SideRailState.WIDTH__PROP)).intValue());
	}

	/**
	 * The user's choices for the column, the sections and the width are remembered; opening the rail
	 * as a drawer is not.
	 */
	public void testChoicesAreRemembered() {
		ReactSideRailControl rail = rail();

		rail.executeCommand(ReactSideRailControl.SHOW_SECTION_COMMAND,
			Map.of(ReactSideRailControl.NAME_ARG, SOURCES));
		rail.executeCommand(ReactSideRailControl.SET_WIDTH_COMMAND,
			Map.of(ReactSideRailControl.WIDTH_ARG, Integer.valueOf(360)));
		assertEquals(Boolean.TRUE, stored().get(SideRailElement.OPEN_ENTRY));
		assertEquals(Map.of(SOURCES, Boolean.TRUE), stored().get(SideRailElement.SECTIONS_ENTRY));
		assertEquals(360, ((Number) stored().get(SideRailElement.WIDTH_ENTRY)).intValue());

		rail.executeCommand(ReactSideRailControl.SET_DRAWER_COMMAND,
			Map.of(ReactSideRailControl.DRAWER_ARG, Boolean.TRUE));
		assertEquals("The drawer starts closed.", Boolean.FALSE, _open.get());
		_open.set(Boolean.TRUE);
		_open.set(Boolean.FALSE);
		assertEquals("The drawer does not change the column choice.", Boolean.TRUE,
			stored().get(SideRailElement.OPEN_ENTRY));
	}

	/**
	 * A strip icon opening the rail asks about unsaved input the open channel decides about: nothing
	 * of the click is shown or remembered until the user answers, and all of it after "Discard".
	 */
	public void testOpeningAsks() {
		VetoFixture window = askingWindow();
		ReactSideRailControl rail = rail();
		window.form.edit();

		show(rail, SOURCES);
		assertTrue(window.dialogs.isOpen());
		assertOpen(rail, false);
		window.dialogs.cancel();
		assertOpen(rail, false);
		assertFalse("The section of the icon is not expanded.", rail.isExpanded(SOURCES));
		assertNull("Nothing is remembered.", stored());

		show(rail, SOURCES);
		window.dialogs.discard();
		assertOpen(rail, true);
		assertTrue(rail.isExpanded(SOURCES));
		assertEquals(Boolean.TRUE, stored().get(SideRailElement.OPEN_ENTRY));
		assertEquals(2, window.dialogs.opened());
	}

	/** A change of the open channel that is refused for good leaves the rail as it is. */
	public void testRefusedOpening() {
		VetoFixture window = askingWindow();
		ReactSideRailControl rail = rail();
		window.refuseFinally = true;

		try {
			show(rail, SOURCES);
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertOpen(rail, false);
		assertFalse(rail.isExpanded(SOURCES));
		assertNull(stored());
	}

	/** Closing the drawer asks as well, and leaves it open until the user answers. */
	public void testClosingTheDrawerAsks() {
		VetoFixture window = askingWindow();
		ReactSideRailControl rail = rail();
		setDrawer(rail, true);
		show(rail, TASKS);
		assertOpen(rail, true);
		window.form.edit();
		ReactControl drawer = (ReactControl) rail.visibleChildren().get(0);

		drawer.executeCommand(ReactDrawerControl.CMD_CLOSE, Map.of());
		window.dialogs.cancel();
		assertOpen(rail, true);
		assertEquals("The drawer stays.", List.of(drawer), rail.visibleChildren());

		drawer.executeCommand(ReactDrawerControl.CMD_CLOSE, Map.of());
		window.dialogs.discard();
		assertOpen(rail, false);
	}

	/**
	 * A browser window getting too narrow for the column closes the rail; while the user keeps the
	 * unsaved input, the rail stays open, as a drawer.
	 */
	public void testNarrowingAsks() {
		VetoFixture window = askingWindow();
		ReactSideRailControl rail = rail();
		rail.setOpen(true);
		window.form.edit();

		setDrawer(rail, true);
		assertTrue(window.dialogs.isOpen());
		assertTrue("The room is a fact.", rail.isDrawer());
		assertOpen(rail, true);
		window.dialogs.cancel();
		assertOpen(rail, true);

		setDrawer(rail, false);
		assertOpen(rail, true);
		setDrawer(rail, true);
		window.dialogs.discard();
		assertOpen(rail, false);

		window.form.edit();
		setDrawer(rail, false);
		assertFalse(rail.isDrawer());
		assertOpen(rail, false);
		window.dialogs.discard();
		assertOpen(rail, true);
		assertEquals("The choice of the user.", Boolean.TRUE, stored().get(SideRailElement.OPEN_ENTRY));
	}

	/** A section revealing itself, and a pick closing the drawer, ask before the rail changes. */
	public void testRevealAndDismissAsk() {
		VetoFixture window = askingWindow();
		ReactSideRailControl rail = rail();
		window.form.edit();

		_present.set("table");
		assertTrue(window.dialogs.isOpen());
		assertOpen(rail, false);
		window.dialogs.discard();
		assertOpen(rail, true);
		assertTrue(rail.isExpanded(DOCUMENT));
		assertNull("Revealing is no choice of the user.", stored());

		setDrawer(rail, true);
		rail.setOpen(true);
		window.form.edit();
		_picked.set("first");
		assertTrue(window.dialogs.isOpen());
		assertOpen(rail, true);
		window.dialogs.discard();
		assertOpen(rail, false);
	}

	private void assertOpen(ReactSideRailControl rail, boolean open) {
		assertEquals("The channel.", Boolean.valueOf(open), _open.get());
		assertEquals("The rail.", open, rail.isOpen());
		assertEquals("What the client is told.", Boolean.valueOf(open), state(rail).get(SideRailState.OPEN__PROP));
		assertEquals("The content is displayed.", open ? 1 : 0, rail.visibleChildren().size());
	}

	/** A window whose open channel asks about unsaved input, which there is none of yet. */
	private VetoFixture askingWindow() {
		VetoFixture window = new VetoFixture();
		window.form.executeDiscard();
		_context = window.context;
		_open = window.channel(OPEN_CHANNEL, null);
		_context.registerChannel(OPEN_CHANNEL, _open);
		_count = register(COUNT_CHANNEL);
		_present = register(PRESENT_CHANNEL);
		_badge = register(BADGE_CHANNEL);
		_shown = register(SHOWN_CHANNEL);
		_other = register(OTHER_CHANNEL);
		_picked = register(PICKED_CHANNEL);
		return window;
	}

	private static void show(ReactSideRailControl rail, String section) {
		rail.executeCommand(ReactSideRailControl.SHOW_SECTION_COMMAND, Map.of(ReactSideRailControl.NAME_ARG, section));
	}

	private static void setDrawer(ReactSideRailControl rail, boolean drawer) {
		rail.executeCommand(ReactSideRailControl.SET_DRAWER_COMMAND,
			Map.of(ReactSideRailControl.DRAWER_ARG, Boolean.valueOf(drawer)));
	}

	private static void store(Map<String, Object> state) {
		PersonalConfiguration.getPersonalConfiguration().setJSONValue(KEY, new HashMap<>(state));
	}

	private static Map<?, ?> stored() {
		return (Map<?, ?>) PersonalConfiguration.getPersonalConfiguration().getJSONValue(KEY);
	}

	private ReactSideRailControl rail() {
		try {
			ChildGroup group = new FixtureViews(TestSideRailElement.class).getView(FIXTURE).getChildGroups().get(0);
			UIElement element = ((ChildGroup.Elements) group).children().get(0);
			ReactSideRailControl result = (ReactSideRailControl) element.createControl(_context);
			result.attach();
			return result;
		} catch (ConfigurationException ex) {
			throw new AssertionError("Not a readable view: " + FIXTURE, ex);
		}
	}

	private static Map<?, ?> section(ReactControl rail, int index) {
		return (Map<?, ?>) ((List<?>) state(rail).get(SideRailState.SECTIONS__PROP)).get(index);
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestSideRailElement.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}

}
