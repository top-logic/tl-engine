/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingControl;
import com.top_logic.layout.react.control.accordion.ReactAccordionControl;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.element.SidebarElement;
import com.top_logic.layout.view.element.UnitVisibility;
import com.top_logic.layout.view.element.VisibilityCondition;
import com.top_logic.layout.view.element.WithVisibility;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.AccessGuardControl;
import com.top_logic.layout.view.security.UnitAccess.Display;
import com.top_logic.layout.view.security.UnitHiding;

/**
 * Tests the visibility condition of UI units: {@link UnitVisibility} and its effect on the
 * {@link UnitHiding} of a unit and on the {@link AccessGuardControl} of its content, for tabs,
 * accordion sections, tiles, and the items and groups of a sidebar.
 */
public class TestUnitVisibility extends AbstractModelAccessTest {

	/** The channel the conditions and checks read their object from. */
	private static final String OBJECT_CHANNEL = "object";

	/**
	 * A tab bar with a tab shown for projects and checked on them, a tab whose condition yields the
	 * object itself, and an unconditional tab.
	 */
	private static final String VISIBILITY_TABS = "tabs-visibility.view.xml";

	/** An accordion with a section shown for projects beside an unconditional one. */
	private static final String VISIBILITY_ACCORDION = "accordion-visibility.view.xml";

	/** A dashboard with a tile shown for projects and checked on them beside an unconditional one. */
	private static final String VISIBILITY_DASHBOARD = "dashboard-visibility.view.xml";

	/**
	 * A sidebar with an open navigation item shown for projects and checked on them, a group shown
	 * for projects holding an item checked on them, and an unconditional item.
	 */
	private static final String VISIBILITY_SIDEBAR = "sidebar-visibility.view.xml";

	/** The ID of the group shown for projects in {@link #VISIBILITY_SIDEBAR}. */
	private static final String PROJECT_GROUP = "projects";

	/** The wire name of the items of a sidebar. */
	private static final String ITEMS = "items";

	/** The wire name of the tiles of a dashboard. */
	private static final String CHILDREN = "children";

	/** The wire name of the id of a sidebar item or a tile. */
	private static final String ID = "id";

	/** The wire name of the flag of a sidebar item or a tile that is not drawn. */
	private static final String HIDDEN = "hidden";

	/** A tab bar whose selected tab is checked on a project and hidden while denied. */
	private static final String HIDE_TABS = "tabs-hide.view.xml";

	/** The ID of the unit shown for projects in the fixtures. */
	private static final String PROJECT_UNIT = "project";

	/** The ID of the tab whose condition yields the object itself. */
	private static final String VALUE_UNIT = "value";

	/** The ID of the unconditional unit in the fixtures. */
	private static final String OPEN = "open";

	/** The ID of the unit checked on the object in {@link #HIDE_TABS}. */
	private static final String GUARDED = "guarded";

	private ViewChannel _object;

	private ViewContext _context;

	private CollectingLogListener _warnings;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_object = new DefaultViewChannel(OBJECT_CHANNEL);
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_context.registerChannel(OBJECT_CHANNEL, _object);
		_warnings = new CollectingLogListener(Set.of(Level.WARN), false);
	}

	@Override
	protected void tearDown() throws Exception {
		_warnings.deactivate();
		_warnings = null;
		_context = null;
		_object = null;
		super.tearDown();
	}

	/**
	 * Tests that a tab is shown while its condition holds and hidden while it does not, following
	 * the input channel.
	 */
	public void testTabFollowsCondition() throws ConfigurationException {
		becomeUser(_responsible);
		_object.set(_project);
		ReactTabBarControl tabs = (ReactTabBarControl) content(VISIBILITY_TABS).createControl(_context);
		tabs.attach();
		assertFalse(tabs.isTabHidden(PROJECT_UNIT));
		assertEquals(PROJECT_UNIT, tabs.getActiveTabId());

		_object.set(_category);
		assertTrue("A category is no project.", tabs.isTabHidden(PROJECT_UNIT));
		assertFalse("A category is an object, so the condition of the value tab holds.", tabs.isTabHidden(VALUE_UNIT));
		assertEquals("The selection moves to the next visible tab.", VALUE_UNIT, tabs.getActiveTabId());

		_object.set(_project);
		assertFalse("The tab is shown again.", tabs.isTabHidden(PROJECT_UNIT));
	}

	/**
	 * Tests that a unit is shown while its condition yields a value TL-Script takes as true.
	 */
	public void testTruthValue() throws ConfigurationException {
		becomeUser(_responsible);
		_object.set(_project);
		ReactTabBarControl tabs = (ReactTabBarControl) content(VISIBILITY_TABS).createControl(_context);
		tabs.attach();
		assertFalse("An object is true.", tabs.isTabHidden(VALUE_UNIT));

		_object.set(Boolean.FALSE);
		assertTrue(tabs.isTabHidden(VALUE_UNIT));

		_object.set(List.of(_project));
		assertFalse("A non-empty collection is true.", tabs.isTabHidden(VALUE_UNIT));

		_object.set(List.of());
		assertTrue("An empty collection is not true.", tabs.isTabHidden(VALUE_UNIT));

		_object.set(null);
		assertTrue("Nothing is not true.", tabs.isTabHidden(VALUE_UNIT));
		assertTrue("Nothing is no project.", tabs.isTabHidden(PROJECT_UNIT));
	}

	/**
	 * Tests that an accordion section is shown while its condition holds, and that the content of an
	 * expanded one is created when it is shown for the first time.
	 */
	public void testAccordionSectionFollowsCondition() throws ConfigurationException {
		becomeUser(_responsible);
		ReactAccordionControl accordion =
			(ReactAccordionControl) content(VISIBILITY_ACCORDION).createControl(_context);
		accordion.attach();
		assertTrue("Without object, the condition does not hold.", accordion.isSectionHidden(PROJECT_UNIT));
		assertFalse(accordion.isSectionHidden(OPEN));
		assertNull("The user does not see the section.", sectionContent(accordion));

		_object.set(_project);
		assertFalse(accordion.isSectionHidden(PROJECT_UNIT));
		ReactControl content = sectionContent(accordion);
		assertNotNull(content);
		assertTrue(content.isAttached());

		_object.set(_category);
		assertTrue(accordion.isSectionHidden(PROJECT_UNIT));
		assertNull(sectionContent(accordion));
		assertFalse(content.isAttached());

		_object.set(_project);
		assertSame("The section keeps its content.", content, sectionContent(accordion));
	}

	/**
	 * The content of the section {@link #PROJECT_UNIT} the accordion displays, {@code null} for none.
	 */
	private static ReactControl sectionContent(ReactAccordionControl accordion) {
		String slot = ScriptingControl.slotSegment(ReactAccordionControl.SECTION_SLOT, PROJECT_UNIT);
		return accordion.displayedChildren().stream()
			.filter(child -> slot.equals(accordion.scriptingChildSlot(child)))
			.findFirst().orElse(null);
	}

	/**
	 * Tests that the state of a unit with a condition is reported to its container whenever it
	 * changes, and only then.
	 */
	public void testHidingReportsChanges() throws ConfigurationException {
		UnitVisibility visibility = visibility(
			"<visibility inputs='object' expr='$object.instanceOf(`" + qualified(PROJECT) + "`)'/>");
		UnitHiding hiding = AccessChecks.hiding(null, UnitVisibility.bind(visibility, _context), _context);
		assertNotNull("A unit with a condition can be hidden.", hiding);
		assertTrue(hiding.isHidden());

		List<Boolean> changes = new ArrayList<>();
		ReactControl container = ContentControls.toControl(List.of(), _context);
		hiding.bind(container, changes::add);
		container.attach();

		_object.set(_project);
		assertEquals(List.of(Boolean.FALSE), changes);
		assertFalse(hiding.isHidden());

		_object.set(newObject(qualified(PROJECT), "other"));
		assertEquals("Still a project, no change.", List.of(Boolean.FALSE), changes);

		_object.set(_category);
		assertEquals(List.of(Boolean.FALSE, Boolean.TRUE), changes);
		assertTrue(hiding.isHidden());
	}

	/**
	 * Tests that a unit without condition and without access check hiding it gets no state.
	 */
	public void testNoHidingWithoutCondition() {
		assertNull(AccessChecks.hiding(null, UnitVisibility.bind(null, _context), _context));
	}

	/**
	 * Tests that the access check of a unit is not consulted while its condition does not hold: an
	 * object of another type is not checked, so nothing is logged about it, and the content of the
	 * unit is not displayed.
	 */
	public void testAccessNotCheckedWhileHidden() throws ConfigurationException {
		becomeUser(_responsible);
		_object.set(_project);
		ReactTabBarControl tabs = (ReactTabBarControl) content(VISIBILITY_TABS).createControl(_context);
		tabs.attach();
		AccessGuardControl guard = guard(tabs);
		assertEquals(Display.CONTENT, guard.getDisplay());

		_warnings.activate();
		_object.set(_category);
		assertEquals("Nothing is logged: " + messages(), 0, _warnings.getLogEntries().size());
		assertTrue(tabs.isTabHidden(PROJECT_UNIT));
		assertEquals("The content of a unit left out is not displayed.", Display.EMPTY, guard.getDisplay());

		_object.set(_project);
		assertEquals(Display.CONTENT, guard.getDisplay());
	}

	/**
	 * Tests that the warning missing in {@link #testAccessNotCheckedWhileHidden()} is logged for a
	 * unit checking the same object without condition, so that its absence there is significant.
	 */
	public void testAccessCheckedWithoutCondition() throws ConfigurationException {
		becomeUser(_responsible);
		_object.set(_project);
		ReactTabBarControl tabs = (ReactTabBarControl) content(HIDE_TABS).createControl(_context);
		tabs.attach();

		_warnings.activate();
		_object.set(_category);
		assertTrue(tabs.isTabHidden(GUARDED));
		assertFalse("The category is checked against the project type.", _warnings.getLogEntries().isEmpty());
	}

	/**
	 * Tests that a tile is withheld from the dashboard while its condition does not hold, without
	 * its access check being consulted.
	 */
	public void testTileFollowsCondition() throws ConfigurationException {
		becomeUser(_responsible);
		_object.set(_category);
		_warnings.activate();
		ReactControl dashboard = (ReactControl) content(VISIBILITY_DASHBOARD).createControl(_context);
		dashboard.attach();
		assertEquals("A category is no project.", Boolean.TRUE, tile(dashboard, PROJECT_UNIT).get(HIDDEN));
		assertNull(tile(dashboard, OPEN).get(HIDDEN));

		_object.set(_project);
		assertNull("The tile is drawn again.", tile(dashboard, PROJECT_UNIT).get(HIDDEN));

		_object.set(_category);
		assertEquals(Boolean.TRUE, tile(dashboard, PROJECT_UNIT).get(HIDDEN));
		assertEquals("Nothing is logged: " + messages(), 0, _warnings.getLogEntries().size());
	}

	/**
	 * Tests that a navigation item and a group are withheld from the sidebar while their
	 * conditions do not hold, that the open item then shows nothing, and that neither the access
	 * check of the item nor that of an item in the group is consulted meanwhile.
	 */
	public void testNavItemFollowsCondition() throws IOException, ConfigurationException {
		becomeUser(_responsible);
		_object.set(_project);
		ReactSidebarControl sidebar = (ReactSidebarControl) content(VISIBILITY_SIDEBAR).createControl(_context);
		// Rendering the sidebar opens its active item.
		sidebar.write(new TagWriter());
		assertNull(item(sidebar, PROJECT_UNIT).get(HIDDEN));
		assertNull(item(sidebar, PROJECT_GROUP).get(HIDDEN));
		AccessGuardControl guard = guard(sidebar);
		assertEquals(Display.CONTENT, guard.getDisplay());

		_warnings.activate();
		_object.set(_category);
		assertEquals("Nothing is logged: " + messages(), 0, _warnings.getLogEntries().size());
		assertEquals(Boolean.TRUE, item(sidebar, PROJECT_UNIT).get(HIDDEN));
		assertEquals(Boolean.TRUE, item(sidebar, PROJECT_GROUP).get(HIDDEN));
		assertNull(item(sidebar, OPEN).get(HIDDEN));
		assertSame("The item stays open.", guard, guard(sidebar));
		assertEquals("The open item shows nothing.", Display.EMPTY, guard.getDisplay());

		_object.set(_project);
		assertNull("The entry is drawn again.", item(sidebar, PROJECT_UNIT).get(HIDDEN));
		assertNull(item(sidebar, PROJECT_GROUP).get(HIDDEN));
		assertEquals(Display.CONTENT, guard.getDisplay());
	}

	/**
	 * Tests that a sidebar whose configured start item is withheld by its condition when the
	 * sidebar is built opens the first item the user sees, and the configured item while its
	 * condition holds.
	 */
	public void testWithheldStartItem() throws ConfigurationException {
		becomeUser(_responsible);
		SidebarElement element = (SidebarElement) content(VISIBILITY_SIDEBAR);

		_object.set(_category);
		ReactSidebarControl withheld = (ReactSidebarControl) element.createControl(_context);
		assertEquals("The item and the group are withheld.", OPEN, withheld.getActiveItemId());

		_object.set(_project);
		ReactSidebarControl shown = (ReactSidebarControl) element.createControl(_context);
		assertEquals(PROJECT_UNIT, shown.getActiveItemId());
	}

	private static Map<String, Object> item(ReactSidebarControl sidebar, String id) {
		return entry(state(sidebar).get(ITEMS), id);
	}

	private static Map<String, Object> tile(ReactControl dashboard, String id) {
		return entry(state(dashboard).get(CHILDREN), id);
	}

	private static Map<String, Object> entry(Object entries, String id) {
		for (Object entry : (List<?>) entries) {
			@SuppressWarnings("unchecked")
			Map<String, Object> map = (Map<String, Object>) entry;
			if (id.equals(map.get(ID))) {
				return map;
			}
		}
		throw new AssertionError("No entry '" + id + "' in " + entries);
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	private String messages() {
		return LogEntry.joinMessages(_warnings.getLogEntries(), "; ");
	}

	private static AccessGuardControl guard(ReactControl container) {
		for (ReactControl child : container.visibleChildren()) {
			if (child instanceof AccessGuardControl guard) {
				return guard;
			}
		}
		throw new AssertionError("No guarded content displayed by " + container);
	}

	private static UnitVisibility visibility(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestUnitVisibility.class);
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(WithVisibility.VISIBILITY,
			TypedConfiguration.getConfigurationDescriptor(VisibilityCondition.class));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml));
		UnitVisibility result = UnitVisibility.create(context, (VisibilityCondition) reader.read());
		context.checkErrors();
		return result;
	}

	private static UIElement content(String viewRef) throws ConfigurationException {
		ViewElement view = new FixtureViews(TestUnitVisibility.class).getView(viewRef);
		ChildGroup group = view.getChildGroups().get(0);
		return ((ChildGroup.Elements) group).children().get(0);
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestUnitVisibility.class, TypeIndex.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
