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

import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.util.model.ModelService;

/**
 * The agent, the model, the effort and the MCP servers picked in the composer of a conversation
 * agree with their channels while the pick asks about unsaved input, and after a refusal.
 */
public class TestChatTurnSettingsVeto extends BasicTestCase {

	private static final Map<String, Object> ALBERT = settings("Albert", "m1", "low", List.of("files"));

	private static final Map<String, Object> BERTA = settings("Berta", "m2", "high", List.of());

	private VetoFixture _window;

	private ViewChannel _agent;

	private ViewChannel _model;

	private ViewChannel _effort;

	private ViewChannel _servers;

	private ChatCommandDriver _driver;

	private ChatCommandDriver.Conversation _conversation;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_window = new VetoFixture();
		_window.form.executeDiscard();
		_driver = new ChatCommandDriver("turnSettingsWindow");
	}

	@Override
	protected void tearDown() throws Exception {
		if (_conversation != null) {
			_conversation.cleanupTree();
		}
		_driver.close();
		super.tearDown();
	}

	/** Displays a conversation with the given channel attributes, its composer set to {@link #ALBERT}. */
	private void display(String attributes) throws Exception {
		_agent = channel("agent");
		_model = channel("model");
		_effort = channel("effort");
		_servers = channel("servers");
		_conversation = _driver.conversation(PersonManager.getManager().getRoot(), attributes, "");
		_conversation.getReactContext().getSSEQueue().setDialogManager(_window.dialogs);
		publish(ALBERT);
		assertNull(told());
		_window.form.edit();
	}

	private ViewChannel channel(String name) {
		ViewChannel channel = _window.channel(name, null);
		_driver.registerChannel(name, channel);
		return channel;
	}

	/** The composer goes back to all of its settings, and takes the picked ones after "Discard". */
	public void testAsks() throws Exception {
		display("agent='agent' model='model' effort='effort' mcp-servers='servers'");

		publish(BERTA);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertChannels(ALBERT);
		assertTold(ALBERT);

		// The composer reports what it went back to, which asks nothing.
		publish(ALBERT);
		_window.dialogs.cancel();
		assertChannels(ALBERT);
		assertEquals(1, _window.dialogs.opened());

		Object before = told();
		publish(BERTA);
		assertFalse("The same refusal is told again.", before.equals(told()));
		_window.dialogs.discard();
		assertChannels(BERTA);
		assertTold(BERTA);
	}

	/** A choice refused for good is taken back, and is the failure of the command. */
	public void testRefusal() throws Exception {
		display("agent='agent' model='model' effort='effort' mcp-servers='servers'");
		_window.refuseFinally = true;

		try {
			publish(BERTA);
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertChannels(ALBERT);
		assertTold(ALBERT);
	}

	/**
	 * A choice refused by one of the channels is taken back from the others as well, and a setting
	 * without a channel goes back to what the composer showed.
	 */
	public void testRefusalOfOneChannel() throws Exception {
		display("agent='agent' effort='effort'");
		_window.form.executeDiscard();
		boolean[] refusing = { true };
		_effort.addVetoListener((sender, oldValue, newValue) -> {
			if (refusing[0]) {
				throw new VetoFixture.Refused();
			}
			return List.of();
		});

		try {
			publish(BERTA);
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertEquals("Albert", _agent.get());
		assertEquals("low", _effort.get());
		assertTold(ALBERT);

		refusing[0] = false;
		publish(BERTA);
		assertEquals("Berta", _agent.get());
		assertEquals("high", _effort.get());
	}

	/** A composer without an effort goes back to having none. */
	public void testBackToNoEffort() throws Exception {
		display("effort='effort'");
		_window.form.executeDiscard();
		Map<String, Object> none = settings("Albert", "m1", "", List.of("files"));
		publish(none);
		_window.form.edit();

		publish(ALBERT);
		assertNull(_effort.get());
		assertTold(none);
	}

	private void publish(Map<String, Object> settings) {
		_driver.command(_conversation, ChatConversationControl.CMD_PUBLISH_TURN_SETTINGS, settings);
	}

	private void assertChannels(Map<String, Object> settings) {
		assertEquals(settings.get(ChatConversationControl.ARG_AGENT), _agent.get());
		assertEquals(settings.get(ChatConversationControl.ARG_MODEL), _model.get());
		assertEquals(settings.get(ChatConversationControl.ARG_EFFORT), _effort.get());
		assertEquals(settings.get(ChatConversationControl.ARG_MCP_SERVERS), _servers.get());
	}

	private void assertTold(Map<String, Object> settings) {
		Map<?, ?> told = (Map<?, ?>) told();
		assertNotNull("The composer is told what to show.", told);
		settings.forEach((key, value) -> assertEquals(key, value, told.get(key)));
	}

	private Object told() {
		return _conversation.state(ChatConversationControl.STATE_TURN_SETTINGS_WRITE);
	}

	private static Map<String, Object> settings(String agent, String model, String effort, List<String> servers) {
		return Map.of(ChatConversationControl.ARG_AGENT, agent, ChatConversationControl.ARG_MODEL, model,
			ChatConversationControl.ARG_EFFORT, effort, ChatConversationControl.ARG_MCP_SERVERS, servers);
	}

	/**
	 * The services a chat control needs, with a person manager for the window's login.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatTurnSettingsVeto.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
