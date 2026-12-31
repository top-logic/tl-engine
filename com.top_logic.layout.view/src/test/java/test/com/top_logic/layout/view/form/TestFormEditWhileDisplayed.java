/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import static test.com.top_logic.layout.view.form.TestFormLocking.*;

import java.io.IOException;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.navigation.FixtureViews;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.reveal.ChildRevealer;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;

/**
 * A form that enters edit mode by itself holds its edit session - and the lock of its object -
 * only while it is displayed, whatever container stops displaying it.
 *
 * <p>
 * Each fixture shows two forms in edit mode on the same object, one at a time: on two tabs, and on
 * two sidebar items.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestFormEditWhileDisplayed extends AbstractModelAccessTest {

	private static final String INPUT = "item";

	private static final String FIRST = "first";

	private static final String SECOND = "second";

	private static final String TABS = "form-tabs.view.xml";

	private static final String SIDEBAR = "form-sidebar.view.xml";

	/** A tab bar whose tabs are shown depending on {@link #SHOWN} and {@link #OTHER}. */
	private static final String HIDDEN_TABS = "form-tabs-hidden.view.xml";

	/** A tab bar whose first tab has an access check, and is shown depending on {@link #SHOWN}. */
	private static final String GUARDED_TABS = "form-tabs-guarded.view.xml";

	/** One view for each container, displaying a form in a unit like in {@link #GUARDED_TABS}. */
	private static final List<String> GUARDED = List.of(GUARDED_TABS, "form-sidebar-guarded.view.xml",
		"form-accordion-guarded.view.xml", "form-dashboard-guarded.view.xml");

	/** Channel deciding whether the tab {@link #FIRST} is shown. */
	private static final String SHOWN = "shown";

	/** ID of the start tab, and channel deciding whether it is shown. */
	private static final String OTHER = "other";

	private ViewContext _context;

	private ReactControl _display;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		DefaultViewChannel input = new DefaultViewChannel(INPUT);
		input.set(_project);
		_context.registerChannel(INPUT, input);
	}

	@Override
	protected Person initialUser() {
		// Bypasses the model access rights: the tests are about the edit session, not the edit right.
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		if (_display != null) {
			_display.cleanupTree();
		}
		super.tearDown();
	}

	/** Switching tabs moves the edit session and the lock to the form shown. */
	public void testTabsMoveTheEditSession() throws Exception {
		ReactTabBarControl tabs = (ReactTabBarControl) display(TABS);
		FormControl first = shownForm();
		assertTrue(first.isEditMode());
		assertLocked(_project);

		tabs.revealChild(SECOND);
		FormControl second = shownForm();
		assertNotSame(first, second);
		assertFalse("The form left released its edit session.", first.isEditMode());
		assertTrue("The form shown edits the object.", second.isEditMode());
		assertLocked(_project);

		tabs.revealChild(FIRST);
		assertTrue(first.isEditMode());
		assertFalse(second.isEditMode());
	}

	/** Leaving a tab with unsaved changes asks first; discarding drops them and moves on. */
	public void testDirtyTabDiscard() throws Exception {
		ReactTabBarControl tabs = (ReactTabBarControl) display(TABS);
		FormControl first = shownForm();
		Object before = _project.tValueByName(NAME);
		first.getOverlay().tUpdateByName(NAME, "Discarded");
		first.updateDirtyState();

		ChannelVetoException veto = vetoOf(() -> tabs.revealChild(SECOND));
		assertEquals(FIRST, tabs.getActiveTabId());
		assertTrue("The form keeps its changes while the user decides.", first.isDirty());

		for (StateHandler handler : veto.getDirtyHandlers()) {
			handler.executeDiscard();
		}
		veto.getContinuation().run();

		assertEquals(SECOND, tabs.getActiveTabId());
		assertFalse(first.isEditMode());
		assertTrue(shownForm().isEditMode());
		assertEquals(before, _project.tValueByName(NAME));
	}

	/** Leaving a tab with unsaved changes asks first; saving stores them and moves on. */
	public void testDirtyTabSave() throws Exception {
		ReactTabBarControl tabs = (ReactTabBarControl) display(TABS);
		FormControl first = shownForm();
		first.getOverlay().tUpdateByName(NAME, "Saved");
		first.updateDirtyState();

		ChannelVetoException veto = vetoOf(() -> tabs.revealChild(SECOND));
		for (StateHandler handler : veto.getDirtyHandlers()) {
			handler.executeSave();
		}
		veto.getContinuation().run();

		assertEquals(SECOND, tabs.getActiveTabId());
		assertEquals("Saved", _project.tValueByName(NAME));
		assertFalse(first.isEditMode());
		assertTrue(shownForm().isEditMode());
	}

	/** Not only tabs: leaving a sidebar item moves the edit session the same way. */
	public void testSidebarMovesTheEditSession() throws Exception {
		ReactSidebarControl sidebar = (ReactSidebarControl) display(SIDEBAR);
		FormControl first = shownForm();
		assertTrue(first.isEditMode());

		sidebar.revealChild(SECOND);
		FormControl second = shownForm();
		assertFalse(first.isEditMode());
		assertTrue(second.isEditMode());
		assertLocked(_project);
	}

	/**
	 * Tabs and a sidebar name the unsaved changes they would ask about without switching, and none for
	 * what they display already.
	 */
	public void testUnsavedChangesInTheWay() throws Exception {
		for (String view : List.of(TABS, SIDEBAR)) {
			ReactControl container = display(view);
			ChildRevealer revealer = (ChildRevealer) container;
			assertEquals(List.of(), revealer.dirtyHandlers(SECOND));

			FormControl form = shownForm();
			form.getOverlay().tUpdateByName(NAME, "Changed");
			form.updateDirtyState();

			assertEquals(List.of(), revealer.dirtyHandlers(FIRST));
			List<? extends StateHandler> dirtyHandlers = revealer.dirtyHandlers(SECOND);
			assertFalse(dirtyHandlers.isEmpty());
			assertSame("Nothing was switched.", form, shownForm());
			assertEquals(List.copyOf(vetoOf(() -> revealer.revealChild(SECOND)).getDirtyHandlers()), dirtyHandlers);

			dirtyHandlers.forEach(StateHandler::executeDiscard);
			container.detach();
		}
	}

	/** A form no longer displayed at all holds no lock. */
	public void testHiddenFormHoldsNoLock() throws Exception {
		display(TABS);
		FormControl first = shownForm();
		assertLocked(_project);

		_display.detach();
		assertFalse(first.isEditMode());
		assertNotLocked(_project);

		_display.attach();
		assertTrue(first.isEditMode());
		assertLocked(_project);
	}

	/**
	 * Input in the last visible tab is kept when the tab is hidden: the page reports it as unsaved while
	 * the empty content or the start tab is displayed, and it is there when the user returns.
	 */
	public void testInputInHiddenTab() throws Exception {
		DefaultViewChannel shown = channel(SHOWN, Boolean.TRUE);
		DefaultViewChannel other = channel(OTHER, Boolean.FALSE);
		DirtyChannel page = new DirtyChannel();
		_context.setDirtyChannel(page);
		ReactTabBarControl tabs = (ReactTabBarControl) display(HIDDEN_TABS);
		FormControl form = shownForm();
		form.getOverlay().tUpdateByName(NAME, "Entered");
		form.updateDirtyState();

		shown.set(Boolean.FALSE);
		assertNull(tabs.getActiveTabId());
		assertTrue("Leaving the page asks about the input.", page.hasDirtyHandlers());

		other.set(Boolean.TRUE);
		shown.set(Boolean.TRUE);
		assertEquals("The start tab is opened.", OTHER, tabs.getActiveTabId());
		assertTrue("Leaving the page asks about the input.", page.hasDirtyHandlers());

		tabs.revealChild(FIRST);
		assertSame(form, shownForm());
		assertTrue(form.isDirty());
		assertEquals("Entered", form.getOverlay().tValueByName(NAME));
	}

	/**
	 * Input in a unit with an access check is kept while only the visibility condition of the unit
	 * fails, whatever container displays the unit: the page reports it as unsaved meanwhile.
	 */
	public void testInputInHiddenGuardedUnit() throws Exception {
		DefaultViewChannel shown = channel(SHOWN, Boolean.TRUE);
		for (String view : GUARDED) {
			DirtyChannel page = new DirtyChannel();
			_context.setDirtyChannel(page);
			ReactControl container = display(view);
			FormControl form = shownForm();
			form.getOverlay().tUpdateByName(NAME, "Entered");
			form.updateDirtyState();

			shown.set(Boolean.FALSE);
			assertNull(view, find(container));
			assertTrue("Leaving the page asks about the input: " + view, page.hasDirtyHandlers());

			shown.set(Boolean.TRUE);
			if (container instanceof ReactTabBarControl tabs) {
				tabs.revealChild(FIRST);
			}
			assertSame(view, form, shownForm());
			assertTrue(view, form.isDirty());
			assertEquals(view, "Entered", form.getOverlay().tValueByName(NAME));

			container.cleanupTree();
		}
	}

	/**
	 * A new object on the input channel asks about the input in a hidden tab first, with an access
	 * check of the tab as without.
	 */
	public void testNewObjectAsksAboutHiddenInput() throws Exception {
		DefaultViewChannel shown = channel(SHOWN, Boolean.TRUE);
		channel(OTHER, Boolean.TRUE);
		ViewChannel item = _context.resolveChannel(new ChannelRef(INPUT));
		for (String view : List.of(HIDDEN_TABS, GUARDED_TABS)) {
			ReactTabBarControl tabs = (ReactTabBarControl) display(view);
			tabs.revealChild(FIRST);
			FormControl form = shownForm();
			form.getOverlay().tUpdateByName(NAME, "Entered");
			form.updateDirtyState();
			shown.set(Boolean.FALSE);

			ChannelVetoException veto = vetoOf(() -> item.set(_otherProject));
			assertSame(view, _project, item.get());
			assertFalse(view, form.isDisposed());

			for (StateHandler handler : veto.getDirtyHandlers()) {
				handler.executeDiscard();
			}
			veto.getContinuation().run();
			assertSame(view, _otherProject, item.get());

			tabs.cleanupTree();
			shown.set(Boolean.TRUE);
			item.set(_project);
		}
	}

	private DefaultViewChannel channel(String name, Object value) {
		DefaultViewChannel result = new DefaultViewChannel(name);
		result.set(value);
		_context.registerChannel(name, result);
		return result;
	}

	private ReactControl display(String view) throws ConfigurationException, IOException {
		ChildGroup group = new FixtureViews(TestFormEditWhileDisplayed.class).getView(view).getChildGroups().get(0);
		UIElement element = ((ChildGroup.Elements) group).children().get(0);
		_display = (ReactControl) element.createControl(_context);
		_display.attach();
		// Rendering opens the start item of a sidebar.
		_display.write(new TagWriter());
		return _display;
	}

	/** The form the container shows now. */
	private FormControl shownForm() {
		FormControl result = find(_display);
		assertNotNull("A form is shown.", result);
		return result;
	}

	private static FormControl find(ReactControl control) {
		if (control instanceof FormControl form) {
			return form;
		}
		for (ReactControl child : control.visibleChildren()) {
			FormControl found = find(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private static ChannelVetoException vetoOf(Runnable switchAway) {
		try {
			switchAway.run();
		} catch (ChannelVetoException veto) {
			return veto;
		}
		throw new AssertionError("Leaving a form with unsaved changes must ask first.");
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestFormEditWhileDisplayed.class, LockService.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}
}
