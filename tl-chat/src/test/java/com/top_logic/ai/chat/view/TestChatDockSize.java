/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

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
 * The size of the {@code <chat-dock>} panel: the configured one, and the one the user drags it to,
 * which is remembered for the account under the dock's personalization key.
 */
public class TestChatDockSize extends BasicTestCase {

	private static final String WINDOW = "dockSizeWindow";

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
			user = TestPerson.createPerson("dockSizer");
		}
		_window = LiveWindow.open(user, WINDOW, subSession());
		ReactWindowRegistry registry = _window.registry();
		// A place of its own for each test, so that no test sees the size another one remembered.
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

	/** The configured size is sent as it is written; without one the dock sends none. */
	public void testConfiguredSize() throws Exception {
		ChatDockControl configured = dock(" width='800px' height='70%'");
		ChatDockControl plain = dock("");
		try {
			Map<?, ?> state = state(configured);
			assertEquals("800px", state.get(ChatDockControl.STATE_WIDTH));
			assertEquals("70%", state.get(ChatDockControl.STATE_HEIGHT));

			Map<?, ?> plainState = state(plain);
			assertFalse("Without a width the stylesheet's applies.",
				plainState.containsKey(ChatDockControl.STATE_WIDTH));
			assertFalse(plainState.containsKey(ChatDockControl.STATE_HEIGHT));
			assertNull("Nothing remembered yet.", plainState.get(ChatDockControl.STATE_SAVED_WIDTH));
		} finally {
			configured.cleanupTree();
			plain.cleanupTree();
		}
	}

	/** The size the user drags the panel to is remembered: a dock built later starts with it. */
	public void testResizeIsRemembered() throws Exception {
		ChatDockControl dock = dock(" width='800px'");
		ChatDockControl later = null;
		try {
			dock.executeCommand(ChatDockControl.CMD_RESIZE,
				Map.of(ResizeArguments.WIDTH, 900, ResizeArguments.HEIGHT, 500));
			assertSavedSize(dock, 900, 500);

			later = dock(" width='800px'");
			assertSavedSize(later, 900, 500);
			assertEquals("The configured width stays beside it, the browser returns to it on a reset.", "800px",
				state(later).get(ChatDockControl.STATE_WIDTH));
		} finally {
			dock.cleanupTree();
			if (later != null) {
				later.cleanupTree();
			}
		}
	}

	/** Resetting the size forgets it: the dock and every dock built later take the configured size. */
	public void testResetForgetsTheSize() throws Exception {
		ChatDockControl dock = dock(" width='800px'");
		ChatDockControl later = null;
		try {
			dock.executeCommand(ChatDockControl.CMD_RESIZE,
				Map.of(ResizeArguments.WIDTH, 900, ResizeArguments.HEIGHT, 500));
			dock.executeCommand(ChatDockControl.CMD_RESET_SIZE, Map.of());

			Map<?, ?> state = state(dock);
			assertNull(state.get(ChatDockControl.STATE_SAVED_WIDTH));
			assertNull(state.get(ChatDockControl.STATE_SAVED_HEIGHT));

			later = dock(" width='800px'");
			Map<?, ?> laterState = state(later);
			assertNull("Forgotten for the account as well.", laterState.get(ChatDockControl.STATE_SAVED_WIDTH));
			assertNull(laterState.get(ChatDockControl.STATE_SAVED_HEIGHT));
			assertEquals("800px", laterState.get(ChatDockControl.STATE_WIDTH));
		} finally {
			dock.cleanupTree();
			if (later != null) {
				later.cleanupTree();
			}
		}
	}

	private static void assertSavedSize(ChatDockControl dock, int width, int height) throws Exception {
		Map<?, ?> state = state(dock);
		assertEquals(width, ((Number) state.get(ChatDockControl.STATE_SAVED_WIDTH)).intValue());
		assertEquals(height, ((Number) state.get(ChatDockControl.STATE_SAVED_HEIGHT)).intValue());
	}

	/** A dock in this test's place, with the given attributes. */
	private ChatDockControl dock(String attributes) throws Exception {
		UIElement element = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(ChatDockElement.Config) TypedConfiguration.parse(CharacterContents.newContent(
				"<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatDockElement.Config.class.getName() + "'"
					+ attributes + "/>")));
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
				new TestSuite(TestChatDockSize.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
