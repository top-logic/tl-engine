/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.react.servlet.FakeAsyncRequest;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactSideRailControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.SideRailState;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.SideRailElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the sections of a {@link SideRailElement} with an access check: neither their content nor
 * their badge is shown or counted while the check does not allow the content.
 */
public class TestSideRailAccess extends AbstractModelAccessTest {

	private static final String VIEW = "side-rail-access.view.xml";

	/** Section left out while denied, shown while {@link #_shown} holds a value; its badge is the title. */
	private static final String GUARDED = "guarded";

	/** Section showing a placeholder while denied, shown while {@link #_presented} holds a value; its badge is {@link #_fixed}. */
	private static final String PLACEHOLDER = "placeholder";

	/** Section without access check, shown while {@link #_shown} holds a value; its badge is {@link #_fixed}. */
	private static final String CONDITIONAL = "conditional";

	private GlobalModelEventForwarder _scope;

	private ReactWindowRegistry _registry;

	private SSEUpdateQueue _queue;

	private ViewContext _context;

	private DefaultViewChannel _object;

	private DefaultViewChannel _shown;

	private DefaultViewChannel _fixed;

	private DefaultViewChannel _presented;

	private DefaultViewChannel _open;

	private DefaultViewChannel _badge;

	private ReactControl _root;

	private ReactSideRailControl _rail;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		// The names are the counts the badge of the guarded section shows.
		rename(_project, "3");
		rename(_otherProject, "77");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_otherProject.tUpdateByName(VIEWER, _responsible);
			tx.commit();
		}
		_scope = GlobalModelEventForwarder.createForWindow();
		_registry = new ReactWindowRegistry("test");
		_queue = new SSEUpdateQueue();
		_context = new DefaultViewContext(new DefaultReactContext("", "test", _queue, _registry) {
			@Override
			public ModelScope getModelScope() {
				return _scope;
			}
		});
		_object = channel("object", _project);
		_shown = channel("shown", "yes");
		_fixed = channel("fixed", null);
		_presented = channel("presented", "yes");
		_open = channel("railOpen", null);
		_badge = channel("railBadge", null);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_root != null) {
			_root.cleanupTree();
		}
		_queue.shutdown();
		super.tearDown();
	}

	private DefaultViewChannel channel(String name, Object value) {
		DefaultViewChannel result = new DefaultViewChannel(name);
		result.set(value);
		_context.registerChannel(name, result);
		return result;
	}

	/** An allowed section shows content and badge; both go with the right and come back with it. */
	public void testFollowsTheObject() throws Exception {
		display();
		assertBadge(GUARDED, true);
		assertEquals(Integer.valueOf(3), _badge.get());
		assertTrue(content(GUARDED).contains("\"3\""));

		_object.set(_otherProject);
		assertTrue(isHidden(GUARDED));
		assertBadge(GUARDED, false);
		assertEquals("A refused section does not count.", Integer.valueOf(0), _badge.get());
		assertFalse("No content is sent.", _rail.stateAsJSON().contains("77"));

		_object.set(_project);
		assertFalse(isHidden(GUARDED));
		assertBadge(GUARDED, true);
		assertEquals(Integer.valueOf(3), _badge.get());
		assertTrue(content(GUARDED).contains("\"3\""));
	}

	/** What was seen of a badge is not counted again when the right comes back. */
	public void testSeenBadgeIsRemembered() throws Exception {
		display();
		_open.set(Boolean.TRUE);
		assertEquals(Integer.valueOf(0), _badge.get());
		_open.set(Boolean.FALSE);

		_object.set(_otherProject);
		_object.set(_project);
		assertEquals(Integer.valueOf(0), _badge.get());
	}

	/** A section the user can perform the operation of on no object is left out until a commit offers it. */
	public void testFollowsTheRole() throws Exception {
		_object.set(_project);
		_fixed.set(Integer.valueOf(5));
		display(_roleless);
		for (String name : List.of(GUARDED, PLACEHOLDER)) {
			assertTrue(name, isHidden(name));
			assertBadge(name, false);
		}
		assertEquals("Only the section without access check counts.", Integer.valueOf(5), _badge.get());

		setResponsible(_roleless);
		for (String name : List.of(GUARDED, PLACEHOLDER)) {
			assertFalse(name, isHidden(name));
			assertBadge(name, true);
		}
		assertEquals(Integer.valueOf(3 + 5 + 5), _badge.get());

		setResponsible(null);
		assertEquals(Integer.valueOf(5), _badge.get());
	}

	/** A section with a placeholder stays in the rail and can be opened, but shows no badge. */
	public void testPlaceholder() throws Exception {
		_fixed.set(Integer.valueOf(5));
		_object.set(_otherProject);
		_shown.set(null);
		display();
		assertFalse(isHidden(PLACEHOLDER));
		assertBadge(PLACEHOLDER, false);
		assertTrue("The placeholder is shown.", content(PLACEHOLDER).contains("TLAlert"));
		assertFalse(content(PLACEHOLDER).contains("77"));
		assertEquals("Only the section without access check counts.", Integer.valueOf(5), _badge.get());

		show(PLACEHOLDER);
		assertTrue(_rail.isOpen());
	}

	/** Without an object, the check allows nothing: the section is empty and shows no badge. */
	public void testNoObject() throws Exception {
		_fixed.set(Integer.valueOf(5));
		_object.set(null);
		_shown.set(null);
		display();
		assertFalse(isHidden(PLACEHOLDER));
		assertBadge(PLACEHOLDER, false);
		assertEquals(Integer.valueOf(5), _badge.get());
	}

	/** A section hidden by its condition alone keeps counting, unless it has an access check. */
	public void testHiddenByCondition() throws Exception {
		_fixed.set(Integer.valueOf(5));
		display();
		assertEquals(Integer.valueOf(3 + 5 + 5), _badge.get());

		_shown.set(null);
		assertTrue(isHidden(GUARDED));
		assertTrue(isHidden(CONDITIONAL));
		assertBadge(GUARDED, false);
		assertBadge(CONDITIONAL, true);
		assertEquals(Integer.valueOf(5 + 5), _badge.get());
	}

	/** A hidden section is neither opened nor revealed by a command. */
	public void testCommandsRefused() throws Exception {
		_object.set(_otherProject);
		display();
		assertRefused(() -> show(GUARDED));
		assertRefused(() -> _rail.reveal(GUARDED));
		assertFalse(_rail.isOpen());
	}

	/** A section shows itself for a new value of its condition only while the check allows its content. */
	public void testReveal() throws Exception {
		_object.set(_otherProject);
		display();
		for (String name : List.of(GUARDED, PLACEHOLDER, CONDITIONAL)) {
			_rail.setExpanded(name, false);
		}

		_presented.set("refused");
		assertFalse("A placeholder does not show itself.", _rail.isOpen());
		_shown.set("refused");
		assertTrue("The section without access check shows itself.", _rail.isExpanded(CONDITIONAL));
		assertFalse(_rail.isExpanded(GUARDED));
		assertFalse(_rail.isExpanded(PLACEHOLDER));

		_object.set(_project);
		assertFalse("The right alone shows nothing new.", _rail.isExpanded(GUARDED));
		_presented.set("allowed");
		_shown.set("allowed");
		assertTrue(_rail.isExpanded(PLACEHOLDER));
		assertTrue(_rail.isExpanded(GUARDED));
	}

	/** The rail stays open when the open section loses its right, and shows it again with the right. */
	public void testOpenSectionLosesRight() throws Exception {
		_shown.set("yes");
		display();
		_open.set(Boolean.TRUE);
		assertTrue(_rail.isShown(GUARDED));

		_object.set(_otherProject);
		assertTrue(_rail.isOpen());
		assertFalse(_rail.isShown(GUARDED));
		assertTrue("The choice of the user is kept.", _rail.isExpanded(GUARDED));
		assertFalse(_rail.stateAsJSON().contains("77"));

		_object.set(_project);
		assertTrue(_rail.isShown(GUARDED));
	}

	/** An interaction delivers neither content, badge nor count of the refused object. */
	public void testNothingRefusedDelivered() throws Exception {
		display();
		interact(() -> _object.set(_otherProject));
		interact(() -> _object.set(_project));
	}

	private void interact(Runnable action) throws Exception {
		try (Interaction interaction = _registry.beginInteraction()) {
			action.run();
		}
		FakeAsyncRequest poll = new FakeAsyncRequest();
		_queue.poll(poll.context(), 0, false);
		assertTrue(poll.done());
		assertTrue(poll.body(), poll.body().contains("PatchEvent"));
		assertFalse(poll.body(), poll.body().contains("77"));
	}

	private void display() throws Exception {
		display(_responsible);
	}

	private void display(Person user) throws Exception {
		becomeUser(user);
		ViewElement view = new FixtureViews(TestSideRailAccess.class).getView(VIEW);
		_root = (ReactControl) view.createControl(_context);
		_root.write(new TagWriter());
		_rail = find(_root);
	}

	private static ReactSideRailControl find(ReactControl control) {
		if (control instanceof ReactSideRailControl rail) {
			return rail;
		}
		for (ReactControl child : control.visibleChildren()) {
			ReactSideRailControl result = find(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private void setResponsible(Object person) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(RESPONSIBLE, person);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	private void show(String name) {
		_rail.executeCommand(ReactSideRailControl.SHOW_SECTION_COMMAND, Map.of(ReactSideRailControl.NAME_ARG, name));
	}

	private static void assertRefused(Runnable command) {
		try {
			command.run();
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.layout.react.I18NConstants.ERROR_NAVIGATION_NOT_AVAILABLE, ex.getErrorKey());
			return;
		}
		fail("A hidden section must be refused.");
	}

	private boolean isHidden(String name) {
		return Boolean.TRUE.equals(section(name).get(SideRailState.Section.HIDDEN__PROP));
	}

	private void assertBadge(String name, boolean badge) {
		assertEquals("Badge of " + name, badge, section(name).containsKey(SideRailState.Section.BADGE__PROP));
	}

	private Map<?, ?> section(String name) {
		return section(state(_rail).get(SideRailState.SECTIONS__PROP), name);
	}

	/** The content of the section as it is sent. */
	private String content(String name) {
		Map<?, ?> body = (Map<?, ?>) ((Map<?, ?>) state(_rail).get(SideRailState.BODY__PROP)).get("state");
		return JSON.toString(section(body.get(SideRailState.SECTIONS__PROP), name).get(SideRailState.Section.CONTENT__PROP));
	}

	private static Map<?, ?> section(Object sections, String name) {
		for (Object section : (List<?>) sections) {
			if (name.equals(((Map<?, ?>) section).get(SideRailState.Section.NAME__PROP))) {
				return (Map<?, ?>) section;
			}
		}
		throw new AssertionError("No section " + name);
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestSideRailAccess.class, LockService.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
