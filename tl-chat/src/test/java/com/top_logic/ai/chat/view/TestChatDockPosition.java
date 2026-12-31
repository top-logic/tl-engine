/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.overlay.ResizeArguments;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The position of the launcher of a {@code <chat-dock>}: where the user moves it, which is remembered
 * for the account under the dock's personalization key.
 */
public class TestChatDockPosition extends BasicTestCase {

	private static final String WINDOW = "dockPositionWindow";

	private static Person user;

	private LiveWindow _window;

	private Person _previousAccount;

	private ViewContext _view;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousAccount = subSession().getPerson();
		subSession().setPerson(PersonManager.getManager().getRoot());
		if (user == null) {
			user = TestPerson.createPerson("dockMover");
		}
		_window = LiveWindow.open(user, WINDOW, subSession());
		ReactWindowRegistry registry = _window.registry();
		// A place of its own for each test, so that no test sees the position another one remembered.
		_view = new DefaultViewContext(
			new DefaultReactContext("/app", WINDOW, registry.getOrCreateQueue(WINDOW), registry))
				.childContext(getName());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_window != null) {
			_window.close();
			_window = null;
		}
		subSession().setPerson(_previousAccount);
		super.tearDown();
	}

	/** Without a remembered position the dock sends none: the stylesheet's applies. */
	public void testNoPosition() throws Exception {
		ChatDockControl dock = dock();
		try {
			assertPosition(null, dock);
		} finally {
			dock.cleanupTree();
		}
	}

	/** The position the user moves the launcher to is remembered: a dock built later starts with it. */
	public void testMoveIsRemembered() throws Exception {
		ChatDockControl dock = dock();
		ChatDockControl later = null;
		try {
			move(dock, 300);
			assertPosition(300, dock);

			later = dock();
			assertPosition(300, later);
		} finally {
			dock.cleanupTree();
			if (later != null) {
				later.cleanupTree();
			}
		}
	}

	/** The launcher at the very edge of the window is a position like any other. */
	public void testZeroIsAPosition() throws Exception {
		ChatDockControl dock = dock();
		ChatDockControl later = null;
		try {
			move(dock, 0);
			later = dock();
			assertPosition(0, later);
		} finally {
			dock.cleanupTree();
			if (later != null) {
				later.cleanupTree();
			}
		}
	}

	/** A value that is no position is refused: the dock and the account keep the one before. */
	public void testInvalidPositionIsRefused() throws Exception {
		ChatDockControl dock = dock();
		ChatDockControl later = null;
		try {
			move(dock, 300);
			for (Object invalid : new Object[] { -1, 12.5, 1e12, Double.NaN, "200", Boolean.TRUE, List.of(1) }) {
				assertRefused(dock, Map.of(ChatDockControl.ARG_POSITION, invalid));
			}
			assertRefused(dock, Map.of());

			assertPosition(300, dock);
			later = dock();
			assertPosition(300, later);
		} finally {
			dock.cleanupTree();
			if (later != null) {
				later.cleanupTree();
			}
		}
	}

	/** Resetting the size of the panel leaves the launcher where it is, and moving it keeps the size. */
	public void testIndependentOfTheSize() throws Exception {
		ChatDockControl dock = dock();
		ChatDockControl resized = null;
		ChatDockControl reset = null;
		try {
			dock.executeCommand(ChatDockControl.CMD_RESIZE,
				Map.of(ResizeArguments.WIDTH, 900, ResizeArguments.HEIGHT, 500));
			move(dock, 300);
			resized = dock();
			assertPosition(300, resized);
			assertEquals(900, ((Number) state(resized).get(ChatDockControl.STATE_SAVED_WIDTH)).intValue());

			dock.executeCommand(ChatDockControl.CMD_RESET_SIZE, Map.of());
			assertPosition(300, dock);
			reset = dock();
			assertPosition(300, reset);
			assertNull(state(reset).get(ChatDockControl.STATE_SAVED_WIDTH));
		} finally {
			dock.cleanupTree();
			if (resized != null) {
				resized.cleanupTree();
			}
			if (reset != null) {
				reset.cleanupTree();
			}
		}
	}

	/**
	 * Two docks of one account displayed at the same time, as in two windows, behave as with the size:
	 * each keeps what it shows, and the last move is what the account remembers.
	 */
	public void testTwoDisplayedDocks() throws Exception {
		ChatDockControl first = dock();
		ChatDockControl second = dock();
		ChatDockControl later = null;
		try {
			move(first, 300);
			resize(first, 900);
			assertPosition(null, second);
			assertNull(state(second).get(ChatDockControl.STATE_SAVED_WIDTH));

			move(second, 500);
			resize(second, 700);
			assertPosition(300, first);
			assertEquals(900, ((Number) state(first).get(ChatDockControl.STATE_SAVED_WIDTH)).intValue());

			later = dock();
			assertPosition(500, later);
			assertEquals(700, ((Number) state(later).get(ChatDockControl.STATE_SAVED_WIDTH)).intValue());
		} finally {
			first.cleanupTree();
			second.cleanupTree();
			if (later != null) {
				later.cleanupTree();
			}
		}
	}

	/**
	 * Moving the launcher and resizing the panel are adjustments of the display: no script records them,
	 * no agent is offered them.
	 */
	public void testNotRecorded() throws Exception {
		ChatDockControl dock = dock();
		try {
			for (String command : List.of(ChatDockControl.CMD_MOVE, ChatDockControl.CMD_RESIZE,
				ChatDockControl.CMD_RESET_SIZE)) {
				assertFalse(command, dock.isRecordable(command));
				assertFalse(command, dock.scriptingCommands().contains(command));
			}
			assertTrue("Opening the dock is recorded.", dock.isRecordable(ChatDockControl.CMD_SET_OPEN));
		} finally {
			dock.cleanupTree();
		}
	}

	private static void move(ChatDockControl dock, int position) {
		dock.executeCommand(ChatDockControl.CMD_MOVE, Map.of(ChatDockControl.ARG_POSITION, position));
	}

	private static void resize(ChatDockControl dock, int width) {
		dock.executeCommand(ChatDockControl.CMD_RESIZE,
			Map.of(ResizeArguments.WIDTH, width, ResizeArguments.HEIGHT, 500));
	}

	private static void assertRefused(ChatDockControl dock, Map<String, Object> args) {
		try {
			dock.move(args);
		} catch (IllegalArgumentException ex) {
			return;
		}
		fail("Not refused: " + args);
	}

	private static void assertPosition(Integer expected, ChatDockControl dock) throws Exception {
		Number position = (Number) state(dock).get(ChatDockControl.STATE_SAVED_POSITION);
		assertEquals(expected, position == null ? null : Integer.valueOf(position.intValue()));
	}

	/** A dock in this test's place. */
	private ChatDockControl dock() throws Exception {
		UIElement element = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(ChatDockElement.Config) TypedConfiguration.parse(CharacterContents.newContent(
				"<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatDockElement.Config.class.getName() + "'/>")));
		return (ChatDockControl) element.createControl(_view);
	}

	private static Map<?, ?> state(ChatDockControl dock) throws Exception {
		return (Map<?, ?>) JSON.fromString(dock.stateAsJSON());
	}

	private static TLSubSessionContext subSession() {
		return TLContextManager.getSubSession();
	}

	/**
	 * The services a chat control needs, with a person manager for the window's login.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatDockPosition.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
