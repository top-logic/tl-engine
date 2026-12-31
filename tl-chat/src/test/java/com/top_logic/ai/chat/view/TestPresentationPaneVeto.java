/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.ActivateRowArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.DetachedPanels;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * The {@code <presentation-pane>} while a form with unsaved input depends on one of its channels:
 * what the pane shows, where it is shown, and what the channels say agree after every answer.
 */
public class TestPresentationPaneVeto extends BasicTestCase {

	private static final String INPUT = "paneObject";

	private static final String DETACHED = "paneDetached";

	private static Person owner;

	private static int _nextPerson;

	private VetoFixture _window;

	private final DirtyChannel _dirty = new DirtyChannel();

	private DetachedPanels _panels;

	private ReactWindowRegistry _registry;

	private ViewChannel _input;

	private ViewChannel _detached;

	private PresentationPaneControl _pane;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = person("owner");
		}
		TLContext.getContext().setPerson(owner);
		_window = new VetoFixture();
		_window.form.executeDiscard();
		_window.context.setDirtyChannel(_dirty);
		_panels = DetachedPanels.unlisted();
		_registry = _window.context.getWindowRegistry();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_pane != null) {
			_pane.cleanupTree();
		}
		super.tearDown();
	}

	/** Detaching asks: neither does the pane leave nor does a window open before the answer. */
	public void testDetachingAsks() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		_window.form.edit();

		popOut();
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertInPlace(null);
		_window.dialogs.cancel();
		assertInPlace(null);

		popOut();
		_window.dialogs.discard();
		assertInWindow();
		assertEquals(2, _window.dialogs.opened());
	}

	/** Detaching that is refused for good leaves the pane where it is. */
	public void testRefusedDetaching() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		_window.refuseFinally = true;
		try {
			popOut();
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertInPlace(null);

		_window.refuseFinally = false;
		popOut();
		assertInWindow();
	}

	/** Bringing the pane back by its button asks: the window stays open until the answer. */
	public void testBringingBackAsks() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		popOut();
		PresentationPaneControl shown = paneInWindow();
		_window.form.edit();

		shown.executeCommand(PresentationPaneControl.CMD_DOCK, Map.of());
		assertInWindow();
		assertTrue("The pane in the window is still shown.", shown.isOpen());
		_window.dialogs.cancel();
		assertInWindow();
		assertTrue("The pane in the window is still shown.", shown.isOpen());

		shown.executeCommand(PresentationPaneControl.CMD_DOCK, Map.of());
		_window.dialogs.discard();
		assertInPlace(Boolean.FALSE);
	}

	/** A return that is refused for good leaves the pane in its window. */
	public void testRefusedBringingBack() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		popOut();
		PresentationPaneControl shown = paneInWindow();
		_window.refuseFinally = true;
		try {
			shown.executeCommand(PresentationPaneControl.CMD_DOCK, Map.of());
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertInWindow();
		assertTrue("The pane in the window is still shown.", shown.isOpen());
	}

	/**
	 * A window the user closed is gone: the pane is back at once, and the channel follows with the
	 * answer.
	 */
	public void testClosedWindow() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		popOut();
		_window.form.edit();

		_registry.windowClosed(windowId());
		assertTrue("The pane is back.", _pane.isOpen());
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		_window.dialogs.discard();
		assertInPlace(Boolean.FALSE);
	}

	/**
	 * Who keeps the unsaved input after the window was closed keeps it: the channel follows as soon
	 * as the input is settled.
	 */
	public void testClosedWindowKeepingTheInput() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		popOut();
		_window.form.edit();

		_registry.windowClosed(windowId());
		_window.dialogs.cancel();
		_dirty.updateState(_window.form, true);
		assertTrue("The pane is back.", _pane.isOpen());
		assertTrue("The input is kept.", _window.form.isDirty());
		assertEquals(Boolean.TRUE, _detached.get());

		_window.form.executeDiscard();
		_dirty.updateState(_window.form, false);
		assertInPlace(Boolean.FALSE);
		assertEquals("Nobody is asked again.", 1, _window.dialogs.opened());
	}

	/** A window the browser blocks brings the pane back, with the channel. */
	public void testBlockedWindow() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		popOut();
		_window.form.edit();

		_registry.windowBlocked(windowId());
		assertTrue("The pane is back.", _pane.isOpen());
		_window.dialogs.discard();
		assertInPlace(Boolean.FALSE);
	}

	/** Going back asks: the step stays until the answer. */
	public void testBackAsks() throws Exception {
		createPane(_window.channel(INPUT, null), null);
		Person second = person("second");
		Object first = _input.get();
		_input.set(second);
		_window.form.edit();

		_pane.executeCommand(PresentationPaneControl.CMD_BACK, Map.of());
		assertSteps(2, second);
		_window.dialogs.cancel();
		assertSteps(2, second);

		_pane.executeCommand(PresentationPaneControl.CMD_BACK, Map.of());
		_window.dialogs.discard();
		assertSteps(1, first);
	}

	/** Going back that is refused for good leaves the step. */
	public void testRefusedBack() throws Exception {
		createPane(_window.channel(INPUT, null), null);
		Person second = person("second");
		_input.set(second);
		_window.refuseFinally = true;
		try {
			_pane.executeCommand(PresentationPaneControl.CMD_BACK, Map.of());
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertSteps(2, second);
	}

	/** Opening a row asks: it is not selected before the answer, so it can be clicked again. */
	public void testOpeningARowAsks() throws Exception {
		createPane(_window.channel(INPUT, null), null);
		List<Person> rows = List.of(person("rowA"), person("rowB"));
		_input.set(rows);
		TableViewControl<?> table = find(_pane, TableViewControl.class);
		assertNotNull("The objects are shown as a table.", table);
		_window.form.edit();

		select(table);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertSteps(2, rows);
		_window.dialogs.cancel();
		assertSteps(2, rows);

		select(table);
		assertTrue("The same row asks again.", _window.dialogs.isOpen());
		_window.dialogs.discard();
		assertStepCount(3);
		assertTrue("The row is opened.", rows.contains(_input.get()));
	}

	/** Closing the pane in its window asks: with the answer the pane is emptied and the window goes. */
	public void testClosingInTheWindowAsks() throws Exception {
		createPane(_window.channel(INPUT, null), new DefaultViewChannel(DETACHED));
		Object shownObject = _input.get();
		popOut();
		PresentationPaneControl shown = paneInWindow();
		_window.form.edit();

		shown.executeCommand(PresentationPaneControl.CMD_CLOSE, Map.of());
		_window.dialogs.cancel();
		assertInWindow();
		assertSame(shownObject, _input.get());

		shown.executeCommand(PresentationPaneControl.CMD_CLOSE, Map.of());
		_window.dialogs.discard();
		assertNull("The pane is emptied.", _input.get());
		assertEquals("The window is closed.", List.of(), _panels.getDetached());
		assertEquals(Boolean.FALSE, _detached.get());
		assertEquals(2, _window.dialogs.opened());
	}

	/** The same when a form depends on where the pane is shown: nothing is emptied before the answer. */
	public void testClosingInTheWindowAsksForThePlace() throws Exception {
		createPane(new DefaultViewChannel(INPUT), _window.channel(DETACHED, null));
		Object shownObject = _input.get();
		popOut();
		PresentationPaneControl shown = paneInWindow();
		_window.form.edit();

		shown.executeCommand(PresentationPaneControl.CMD_CLOSE, Map.of());
		_window.dialogs.cancel();
		assertInWindow();
		assertSame(shownObject, _input.get());

		shown.executeCommand(PresentationPaneControl.CMD_CLOSE, Map.of());
		_window.dialogs.discard();
		assertNull("The pane is emptied.", _input.get());
		assertInPlace(Boolean.FALSE);
	}

	private void createPane(ViewChannel input, ViewChannel detached) throws Exception {
		_input = input;
		_detached = detached;
		ViewContext context = _window.context.withScope(DetachedPanels.class, _panels);
		context.registerChannel(INPUT, input);
		if (detached != null) {
			context.registerChannel(DETACHED, detached);
		}
		UIElement element = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(PresentationPaneElement.Config) TypedConfiguration.parse(CharacterContents.newContent(
				"<presentation-pane xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + PresentationPaneElement.Config.class.getName() + "'"
					+ " input='" + INPUT + "' detachable='true'"
					+ (detached == null ? "" : " detached='" + DETACHED + "'") + "/>")));
		_pane = (PresentationPaneControl) element.createControl(context);
		_input.set(person("shown"));
	}

	private void popOut() {
		_pane.executeCommand(PresentationPaneControl.CMD_POP_OUT, Map.of());
	}

	private String windowId() {
		for (String name : _registry.windowNames()) {
			WindowEntry entry = _registry.getWindow(name);
			if (entry != null && entry.getControlProvider() != null) {
				return name;
			}
		}
		return null;
	}

	/** Builds the content of the window, as the page of the window does. */
	private PresentationPaneControl paneInWindow() {
		WindowEntry entry = _registry.getWindow(windowId());
		ReactControl root = entry.getControlProvider().createControl(_window.context, entry.getModel());
		PresentationPaneControl result = find(root, PresentationPaneControl.class);
		assertNotNull("The window shows the pane.", result);
		return result;
	}

	private static <C extends ReactControl> C find(ReactControl control, Class<C> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		List<ReactControl> children = new ArrayList<>(control.displayedChildren());
		for (int n = children.size() - 1; n >= 0; n--) {
			C result = find(children.get(n), type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private void assertInPlace(Object channelValue) {
		assertEquals("The pane is shown in the main window.", _input.get() != null, _pane.isOpen());
		assertNull("No window is open.", windowId());
		assertEquals(List.of(), _panels.getDetached());
		assertEquals("The channel.", channelValue, _detached.get());
	}

	private void assertInWindow() {
		assertFalse("The pane left the main window.", _pane.isOpen());
		assertNotNull("The window is open.", windowId());
		assertEquals(1, _panels.getDetached().size());
		assertEquals("The channel.", Boolean.TRUE, _detached.get());
	}

	private void assertSteps(int count, Object top) throws Exception {
		assertEquals("The channel.", top, _input.get());
		assertStepCount(count);
	}

	private void assertStepCount(int count) throws Exception {
		assertEquals("The steps shown.", count, ((List<?>) ((Map<?, ?>) JSON.fromString(_pane.stateAsJSON()))
			.get(PresentationPaneControl.STEPS)).size());
	}

	private static void select(TableViewControl<?> table) {
		table.executeCommand(TableViewControl.CMD_SELECT, Map.of(ActivateRowArguments.ROW_ID, table.rowIdAt(1)));
	}

	private static Person person(String name) {
		return TestPerson.createPerson("pane-veto-" + name + "-" + (_nextPerson++));
	}

	/** The model, and what the forms and tables of the pane are built with. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestPresentationPaneVeto.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				TimeZones.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE));
	}
}
