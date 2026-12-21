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

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatSessionRegistry;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.security.AccessControl;
import com.top_logic.layout.view.security.DeniedUnitDisplay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A card of {@code <prompts>} with an {@code <access-control>} is offered only to an account that
 * holds its operation, decided for the account the cards are computed for.
 *
 * <p>
 * The check on the security root uses the engine's operation {@link #ADMINISTRATION}, which the
 * root account holds and a new account does not. The check on an object uses {@code Read} on a
 * chat, which the shipped policy gives its owner {@link #anna} and not {@link #carl}.
 * </p>
 */
public class TestChatPromptAccess extends BasicTestCase {

	private static final String WINDOW = "promptAccessWindow";

	/** The operation the engine declares for the security root. */
	private static final String ADMINISTRATION = "Administration";

	/** The channel the object check of a card reads its chat from. */
	private static final String SESSION_CHANNEL = "promptSession";

	private static final String OPEN_LABEL = "Everybody";

	private static final String GUARDED_LABEL = "Administrators";

	private static final String CHAT_LABEL = "About this chat";

	private static Person anna;

	private static Person carl;

	private static TLObject annasChat;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-asks-about-her-chat");
			carl = TestPerson.createPerson("carl-asks-nothing");
			annasChat = ChatHistoryService.createSession("Annas Chat", anna);
			HistoryUtils.updateSessionRevision();
		}
		ChatSessionRegistry.register(TLContextManager.getSubSession(), null, new TaskProgressTracker());
	}

	/**
	 * A card checked on the security root is offered to the account holding the operation there,
	 * a card without check to everybody.
	 */
	public void testCardOnTheSecurityRoot() throws Exception {
		String prompts = "<prompts>"
			+ card(OPEN_LABEL, "")
			+ card(GUARDED_LABEL, "<access-control operation='" + ADMINISTRATION + "'/>")
			+ "</prompts>";
		ChatCommandDriver driver = driver();
		try {
			ChatCommandDriver.Conversation forRoot = driver.conversation(PersonManager.getManager().getRoot(), prompts);
			try {
				assertEquals(List.of(OPEN_LABEL, GUARDED_LABEL), labels(forRoot));
			} finally {
				forRoot.cleanupTree();
			}

			ChatCommandDriver.Conversation forCarl = driver.conversation(carl, prompts);
			try {
				assertEquals("An account without the operation is not offered the guarded card.",
					List.of(OPEN_LABEL), labels(forCarl));
			} finally {
				forCarl.cleanupTree();
			}
		} finally {
			driver.close();
		}
	}

	/**
	 * A card checked on an object is offered while the operation is allowed on the object its own
	 * inputs compute, and follows these inputs.
	 */
	public void testCardOnAnObject() throws Exception {
		String prompts = "<prompts>"
			+ card(OPEN_LABEL, "")
			+ card(CHAT_LABEL, "<access-control operation='Read' inputs='" + SESSION_CHANNEL + "' object='$"
				+ SESSION_CHANNEL + "' type='tl.ai.execution:AgentSession'/>")
			+ "</prompts>";
		ChatCommandDriver driver = driver();
		try {
			DefaultViewChannel session = new DefaultViewChannel(SESSION_CHANNEL);
			driver.registerChannel(SESSION_CHANNEL, session);

			ChatCommandDriver.Conversation forAnna = driver.conversation(anna, prompts);
			try {
				assertEquals("Without an object there is nothing to ask about.", List.of(OPEN_LABEL),
					labels(forAnna));

				driver.actAs(anna);
				write(session, annasChat);
				assertEquals("The owner reads her chat.", List.of(OPEN_LABEL, CHAT_LABEL), labels(forAnna));

				write(session, null);
				assertEquals(List.of(OPEN_LABEL), labels(forAnna));
			} finally {
				forAnna.cleanupTree();
			}

			session.set(annasChat);
			ChatCommandDriver.Conversation forCarl = driver.conversation(carl, prompts);
			try {
				assertEquals("Another account may not read the chat.", List.of(OPEN_LABEL), labels(forCarl));
			} finally {
				forCarl.cleanupTree();
			}
		} finally {
			driver.close();
		}
	}

	/** A card has no "no access" placeholder, so a configuration asking for one is refused. */
	public void testNoPlaceholder() throws Exception {
		ChatConversationElement.Config config = parse("<prompts>"
			+ card(GUARDED_LABEL, "<access-control operation='" + ADMINISTRATION + "' "
				+ AccessControl.DENIED + "='" + DeniedUnitDisplay.PLACEHOLDER.getExternalName() + "'/>")
			+ "</prompts>");
		try {
			ChatConversationElement.promptAccess(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
			fail("A card with a placeholder for a denied operation must be refused.");
		} catch (ConfigurationError ex) {
			// Expected: the card says it has no placeholder.
		}
	}

	/** Writes the channel as a command of a browser window does: with the security checks on. */
	private static void write(DefaultViewChannel channel, Object value) {
		ThreadContext.withSecurityChecks(true, () -> {
			channel.set(value);
		});
	}

	private static String card(String label, String accessControl) {
		return "<prompt><label><en>" + label + "</en></label><value>\"" + label + "?\"</value>" + accessControl
			+ "</prompt>";
	}

	private static ChatConversationElement.Config parse(String content) throws Exception {
		return (ChatConversationElement.Config) TypedConfiguration.parse(
			CharacterContents.newContent("<chat-conversation xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + ChatConversationElement.Config.class.getName() + "' input='chatSession'>" + content
				+ "</chat-conversation>"));
	}

	private static List<String> labels(ChatCommandDriver.Conversation conversation) {
		List<String> labels = new ArrayList<>();
		for (Object card : (List<?>) conversation.state(ChatConversationControl.STATE_PROMPTS)) {
			labels.add((String) ((Map<?, ?>) card).get(ChatConversationControl.PROMPT_LABEL));
		}
		return labels;
	}

	private ChatCommandDriver driver() {
		return new ChatCommandDriver(WINDOW, "prompt-access-" + getName());
	}

	/** The model, the model-based security, a login, the agents and the services a chat control reads. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatPromptAccess.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE));
	}
}
