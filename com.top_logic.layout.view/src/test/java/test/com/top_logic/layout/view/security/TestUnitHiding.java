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

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingScope;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.accordion.ReactAccordionControl;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.AccordionState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.element.UnitVisibility;
import com.top_logic.layout.view.element.VisibilityCondition;
import com.top_logic.layout.view.element.WithVisibility;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.AccessControl;
import com.top_logic.layout.view.security.AccessGuardControl;
import com.top_logic.layout.view.security.DeniedUnitDisplay;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.layout.view.security.UnitAccess.Display;
import com.top_logic.layout.view.security.UnitHiding;
import com.top_logic.layout.view.security.WithAccessControl;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests that the {@link UnitHiding} of a UI unit with an access check follows the roles the user
 * gains and loses in the session: a unit whose operation the user can perform on no object is left
 * out, and it is shown once a commit gives the user a role granting the operation.
 */
public class TestUnitHiding extends AbstractModelAccessTest {

	/** The channel the checks and conditions read their object from. */
	private static final String OBJECT_CHANNEL = "object";

	/**
	 * A tab bar whose selected tab is checked on the object, showing the placeholder while denied,
	 * beside an unguarded tab.
	 */
	private static final String OFFERED_TABS = "tabs-offered.view.xml";

	/** An accordion with an expanded section checked like the tab of {@link #OFFERED_TABS}. */
	private static final String OFFERED_ACCORDION = "accordion-offered.view.xml";

	/**
	 * A sidebar with an open navigation item, a group and a section, each checked like the tab of
	 * {@link #OFFERED_TABS}, beside an unguarded item.
	 */
	private static final String OFFERED_SIDEBAR = "sidebar-offered.view.xml";

	/** A dashboard with a tile checked like the tab of {@link #OFFERED_TABS}. */
	private static final String OFFERED_DASHBOARD = "dashboard-offered.view.xml";

	/** The ID of the checked unit in the fixtures. */
	private static final String GUARDED = "guarded";

	/** The ID of the unguarded unit in the fixtures. */
	private static final String OPEN = "open";

	/** The ID of the checked group in {@link #OFFERED_SIDEBAR}. */
	private static final String GROUP = "group";

	/** The ID of the checked section in {@link #OFFERED_SIDEBAR}. */
	private static final String SECTION = "section";

	/** The wire name of the items of a sidebar. */
	private static final String ITEMS = "items";

	/** The wire name of the tiles of a dashboard. */
	private static final String CHILDREN = "children";

	/** The wire name of the id of a sidebar item or a tile. */
	private static final String ID = "id";

	/** The wire name of the flag of an entry that is not drawn. */
	private static final String HIDDEN = "hidden";

	/** The wire name of the displayed content of a tile. */
	private static final String CONTROL = "control";

	/** The wire name of the action of a tile. */
	private static final String ACTION = "action";

	private RecordingScope _scope;

	private ViewChannel _object;

	private ViewContext _context;

	/** A project the test makes {@link #_roleless} responsible for. */
	private TLObject _ownProject;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = new RecordingScope();
		_object = new DefaultViewChannel(OBJECT_CHANNEL);
		_context = new DefaultViewContext(new ScopedReactContext(_scope));
		_context.registerChannel(OBJECT_CHANNEL, _object);
		_ownProject = newObject(qualified(PROJECT), "ownProject");
	}

	@Override
	protected void tearDown() throws Exception {
		_ownProject = null;
		_context = null;
		_object = null;
		_scope = null;
		super.tearDown();
	}

	/**
	 * Tests that a unit hidden from a user holding no role granting its operation is shown after a
	 * commit giving the user such a role, and hidden again after a commit taking it away.
	 */
	public void testFollowsGainedAndLostRole() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		UnitHiding hiding = hiding(onProject(FINISH, DeniedUnitDisplay.HIDE));
		assertTrue("The user may finish no project.", hiding.isHidden());

		List<Boolean> changes = new ArrayList<>();
		ReactControl container = attachedContainer(hiding, changes);
		assertEquals("A unit with an access check observes all objects.", 1, _scope.globalListeners().size());

		setResponsible(_roleless);
		assertEquals("The role is gained by the commit.", List.of(Boolean.FALSE), changes);
		assertFalse(hiding.isHidden());

		setResponsible(null);
		assertEquals("The role is lost by the commit.", List.of(Boolean.FALSE, Boolean.TRUE), changes);
		assertTrue(hiding.isHidden());

		container.cleanupTree();
		assertEquals("The observation ends with the container.", 0, _scope.globalListeners().size());
	}

	/**
	 * Tests that a unit showing a placeholder while denied is still left out while the user can
	 * perform its operation on no object, and shown once the user gains a role granting it on some
	 * object - even one other than the unit's object.
	 */
	public void testPlaceholderUnitFollowsRole() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_project);
		UnitHiding hiding = hiding(onProject(FINISH, DeniedUnitDisplay.PLACEHOLDER));
		assertNotNull("A unit with an access check can be left out.", hiding);
		assertTrue(hiding.isHidden());

		List<Boolean> changes = new ArrayList<>();
		attachedContainer(hiding, changes);

		setResponsible(_roleless);
		assertEquals("The unit is offered and shows its placeholder on the project of another user.",
			List.of(Boolean.FALSE), changes);
	}

	/**
	 * Tests that a role gained while the container was detached is caught up when it is attached
	 * again.
	 */
	public void testCatchesUpOnAttach() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		UnitHiding hiding = hiding(onProject(FINISH, DeniedUnitDisplay.HIDE));

		List<Boolean> changes = new ArrayList<>();
		ReactControl container = attachedContainer(hiding, changes);
		container.detach();
		assertEquals("Nothing is observed while detached.", 0, _scope.globalListeners().size());

		setResponsible(_roleless);
		assertEquals(List.of(), changes);

		container.attach();
		assertEquals("The gained role is caught up.", List.of(Boolean.FALSE), changes);
	}

	/**
	 * Tests that a unit without access check is decided by its visibility condition only, and does
	 * not observe the commits.
	 */
	public void testUnitWithoutAccessCheckUnaffected() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		UnitHiding hiding = AccessChecks.hiding(null, UnitVisibility.bind(isProject(), _context), _context);
		assertFalse(hiding.isHidden());

		List<Boolean> changes = new ArrayList<>();
		attachedContainer(hiding, changes);
		assertEquals("A unit without access check observes no commits.", 0, _scope.globalListeners().size());

		setResponsible(_roleless);
		assertEquals(List.of(), changes);
		assertFalse(hiding.isHidden());
	}

	/**
	 * Tests that a tab whose operation the user can perform on no object is built but left out, that
	 * its content is not created even when the tab is selected, and that the tab and its content
	 * appear once a commit gives the user a role granting the operation.
	 */
	public void testTabFollowsRole() throws IOException, ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		ReactTabBarControl tabs = (ReactTabBarControl) content(OFFERED_TABS).createControl(_context);
		tabs.attach();
		assertTrue("The tab is built, but left out.", tabs.isTabHidden(GUARDED));
		assertEquals("The selection moves to the visible tab.", OPEN, tabs.getActiveTabId());

		tabs.selectTab(GUARDED);
		// Rendering the tab bar displays the selected tab.
		tabs.write(new TagWriter());
		AccessGuardControl guard = guard(tabs);
		assertEquals("The content of a unit left out is not created.", Display.HIDDEN, guard.getDisplay());

		setResponsible(_roleless);
		assertFalse("The tab appears with the gained role.", tabs.isTabHidden(GUARDED));
		assertEquals("The content is created now.", Display.CONTENT, guard.getDisplay());

		setResponsible(null);
		assertTrue("The tab disappears with the lost role.", tabs.isTabHidden(GUARDED));
		assertEquals(Display.HIDDEN, guard.getDisplay());
	}

	/**
	 * Tests that an expanded accordion section the user can perform the operation of on no object
	 * is built but left out, sends neither header nor content to the client, and appears with its
	 * content once the user gains a role granting the operation.
	 */
	public void testAccordionSectionFollowsRole() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		ReactAccordionControl accordion =
			(ReactAccordionControl) content(OFFERED_ACCORDION).createControl(_context);
		accordion.attach();
		assertTrue(accordion.isSectionHidden(GUARDED));
		Map<String, Object> hidden = entry(state(accordion).get(AccordionState.SECTIONS__PROP), GUARDED);
		assertNull("No content is sent for a section left out.", hidden.get(AccordionState.Section.CONTENT__PROP));
		assertNull("No header actions are sent for a section left out.",
			hidden.get(AccordionState.Section.ACTIONS__PROP));

		setResponsible(_roleless);
		assertFalse(accordion.isSectionHidden(GUARDED));
		Map<String, Object> shown = entry(state(accordion).get(AccordionState.SECTIONS__PROP), GUARDED);
		assertNotNull("The content is sent now.", shown.get(AccordionState.Section.CONTENT__PROP));
		assertEquals(Display.CONTENT, guard(accordion).getDisplay());
	}

	/**
	 * Tests that a navigation item, a group and a section the user can perform the operation of on
	 * no object are built but withheld, and that the sidebar opens the first item the user sees;
	 * and that all three appear once the user gains a role granting the operation, the open item
	 * then showing its content.
	 */
	public void testSidebarFollowsRole() throws IOException, ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		ReactSidebarControl sidebar = (ReactSidebarControl) content(OFFERED_SIDEBAR).createControl(_context);
		// Rendering the sidebar opens its active item.
		sidebar.write(new TagWriter());
		assertEquals("The configured start item is withheld.", OPEN, sidebar.getActiveItemId());
		for (String id : List.of(GUARDED, GROUP, SECTION)) {
			assertEquals("Built, but withheld: " + id, Boolean.TRUE, item(sidebar, id).get(HIDDEN));
		}

		setResponsible(_roleless);
		for (String id : List.of(GUARDED, GROUP, SECTION)) {
			assertNull("Drawn with the gained role: " + id, item(sidebar, id).get(HIDDEN));
		}

		sidebar.selectItem(GUARDED);
		assertEquals(Display.CONTENT, guard(sidebar).getDisplay());

		setResponsible(null);
		assertEquals(Boolean.TRUE, item(sidebar, GUARDED).get(HIDDEN));
		assertEquals("The open item shows nothing anymore.", Display.HIDDEN, guard(sidebar).getDisplay());
	}

	/**
	 * Tests that a tile the user can perform the operation of on no object is built but withheld,
	 * sends neither content nor action to the client, and is drawn with its content once the user
	 * gains a role granting the operation.
	 */
	public void testTileFollowsRole() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		ReactControl dashboard = (ReactControl) content(OFFERED_DASHBOARD).createControl(_context);
		dashboard.attach();
		Map<String, Object> withheld = entry(state(dashboard).get(CHILDREN), GUARDED);
		assertEquals("The tile is built, but withheld.", Boolean.TRUE, withheld.get(HIDDEN));
		assertFalse("No content is sent for a withheld tile.", withheld.containsKey(CONTROL));
		assertFalse("No action is sent for a withheld tile.", withheld.containsKey(ACTION));

		setResponsible(_roleless);
		Map<String, Object> drawn = entry(state(dashboard).get(CHILDREN), GUARDED);
		assertNull("The tile is drawn with the gained role.", drawn.get(HIDDEN));
		assertTrue(drawn.containsKey(CONTROL));
		assertEquals(Display.CONTENT, guard(dashboard).getDisplay());
	}

	private ReactControl attachedContainer(UnitHiding hiding, List<Boolean> changes) {
		ReactControl container = ContentControls.toControl(List.of(), _context);
		hiding.bind(container, changes::add);
		container.attach();
		return container;
	}

	/**
	 * Makes the given person responsible for {@link #_ownProject} in a transaction of its own and
	 * reports the change as the scope of a browser window does after the commit.
	 */
	private void setResponsible(Object person) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_ownProject.tUpdateByName(RESPONSIBLE, person);
			tx.commit();
		}
		_scope.reportUpdate(_ownProject);
	}

	private UnitHiding hiding(String accessControl) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestUnitHiding.class);
		UnitAccess access = UnitAccess.create(context,
			(AccessControl) parse(context, WithAccessControl.ACCESS_CONTROL, AccessControl.class, accessControl));
		context.checkErrors();
		return AccessChecks.hiding(access, null, _context);
	}

	private static UnitVisibility isProject() throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestUnitHiding.class);
		UnitVisibility result = UnitVisibility.create(context, (VisibilityCondition) parse(context,
			WithVisibility.VISIBILITY, VisibilityCondition.class,
			"<visibility inputs='object' expr='$object.instanceOf(`" + qualified(PROJECT) + "`)'/>"));
		context.checkErrors();
		return result;
	}

	private static Object parse(DefaultInstantiationContext context, String tag, Class<?> configType, String xml)
			throws ConfigurationException {
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(tag, TypedConfiguration.getConfigurationDescriptor(configType));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml));
		return reader.read();
	}

	private static String onProject(String operation, DeniedUnitDisplay denied) {
		return "<access-control operation='" + operation + "' inputs='object' object='$object' type='"
			+ qualified(PROJECT) + "' denied='" + denied.getExternalName() + "'/>";
	}

	private static Map<String, Object> item(ReactSidebarControl sidebar, String id) {
		return entry(state(sidebar).get(ITEMS), id);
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

	/**
	 * The guard of the content displayed by the given container.
	 */
	private static AccessGuardControl guard(ReactControl container) {
		AccessGuardControl result = findGuard(container);
		if (result == null) {
			throw new AssertionError("No guarded content displayed by " + container);
		}
		return result;
	}

	private static AccessGuardControl findGuard(ReactControl control) {
		if (control instanceof AccessGuardControl guard) {
			return guard;
		}
		for (ReactControl child : control.visibleChildren()) {
			AccessGuardControl result = findGuard(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static UIElement content(String viewRef) throws ConfigurationException {
		ViewElement view = new FixtureViews(TestUnitHiding.class).getView(viewRef);
		ChildGroup group = view.getChildGroups().get(0);
		return ((ChildGroup.Elements) group).children().get(0);
	}

	/**
	 * React context whose {@link ModelScope} is the one the test reports changes through.
	 */
	private static final class ScopedReactContext extends DefaultReactContext {

		private final ModelScope _modelScope;

		ScopedReactContext(ModelScope scope) {
			super("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
			_modelScope = scope;
		}

		@Override
		public ModelScope getModelScope() {
			return _modelScope;
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestUnitHiding.class, TypeIndex.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
