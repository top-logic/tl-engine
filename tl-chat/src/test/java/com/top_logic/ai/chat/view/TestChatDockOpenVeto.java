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
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The panel of a {@code <chat-dock>} and its {@link ChatDockElement.Config#getOpenChannel() open channel}
 * agree while opening or closing the panel asks about unsaved input, and after a refusal.
 */
public class TestChatDockOpenVeto extends BasicTestCase {

	private static final String OPEN_CHANNEL = "dockOpen";

	private static Person user;

	private LiveWindow _live;

	private Person _previousAccount;

	private VetoFixture _window;

	private ViewChannel _open;

	private ChatDockControl _dock;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousAccount = subSession().getPerson();
		subSession().setPerson(PersonManager.getManager().getRoot());
		if (user == null) {
			user = TestPerson.createPerson("dockOpener");
		}
		_live = LiveWindow.open(user, "dockOpenWindow", subSession());
		_window = new VetoFixture();
		_window.form.executeDiscard();
		_open = _window.channel(OPEN_CHANNEL, null);
		_window.context.registerChannel(OPEN_CHANNEL, _open);
		UIElement element = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
			(ChatDockElement.Config) TypedConfiguration.parse(CharacterContents.newContent(
				"<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatDockElement.Config.class.getName() + "'"
					+ " open-channel='" + OPEN_CHANNEL + "'/>")));
		_dock = (ChatDockControl) element.createControl(_window.context);
		_window.form.edit();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_dock != null) {
			_dock.cleanupTree();
		}
		if (_live != null) {
			_live.close();
			_live = null;
		}
		subSession().setPerson(_previousAccount);
		super.tearDown();
	}

	/** Opening asks: the panel opens after "Discard" only. */
	public void testOpeningAsks() throws Exception {
		setOpen(true);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertOpen(false);
		_window.dialogs.cancel();
		assertOpen(false);

		setOpen(true);
		_window.dialogs.discard();
		assertOpen(true);
		assertEquals(2, _window.dialogs.opened());
	}

	/** Closing asks: the panel stays open until the user answers. */
	public void testClosingAsks() throws Exception {
		_window.form.executeDiscard();
		setOpen(true);
		assertOpen(true);
		_window.form.edit();

		setOpen(false);
		assertOpen(true);
		_window.dialogs.cancel();
		assertOpen(true);

		setOpen(false);
		_window.dialogs.discard();
		assertOpen(false);
	}

	/** A change that is refused for good leaves the panel as it is. */
	public void testRefusal() throws Exception {
		_window.refuseFinally = true;
		try {
			setOpen(true);
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertOpen(false);

		_window.refuseFinally = false;
		_window.form.executeDiscard();
		_open.set(Boolean.TRUE);
		assertOpen(true);
	}

	private void setOpen(boolean open) {
		_dock.executeCommand(ChatDockControl.CMD_SET_OPEN, Map.of(ChatDockControl.ARG_OPEN, Boolean.valueOf(open)));
	}

	private void assertOpen(boolean open) throws Exception {
		assertEquals("The channel.", Boolean.valueOf(open), _open.get());
		assertEquals("The conversations inside.", open, _dock.isOpen());
		assertEquals("What the client is told.", Boolean.valueOf(open),
			((Map<?, ?>) JSON.fromString(_dock.stateAsJSON())).get(ChatDockControl.STATE_OPEN));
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
				new TestSuite(TestChatDockOpenVeto.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
