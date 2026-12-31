/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.RunStateFrame;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A window that is built anew while the answer to its message is still being given - its user has
 * changed the language - shows the running answer again: the run goes on, the new page knows of it and
 * is delivered the rest.
 *
 * <p>
 * The run is a real one on a {@link ScriptedModel}.
 * </p>
 */
public class TestRebuiltWindowShowsTheRun extends BasicTestCase {

	private static final String AGENT = "TestChatPlanner";

	private static final String QUESTION = "Question before the rebuild";

	private static final String ANSWER = "Answer after the rebuild";

	private static final long TIMEOUT_SECONDS = 60;

	/** The page built anew carries the question and the run, and receives the answer. */
	public void testAnswerArrivesInTheNewPage() throws Exception {
		Person owner = PersonManager.getManager().getRoot();
		TLObject chat = ChatHistoryService.createSession("Rebuilt window", owner);
		HistoryUtils.updateSessionRevision();
		String chatId = chat.tHandle().getObjectName().toExternalForm();
		ConversationRuntime runtime = ConversationRuntimes.of(chatId);

		CountDownLatch working = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ScriptedModel.install((request, turn) -> {
			working.countDown();
			try {
				release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			} catch (InterruptedException ex) {
				throw new IllegalStateException(ex);
			}
			return List.<ContentPart> of(new TextContent(ANSWER));
		});

		ChatCommandDriver driver = new ChatCommandDriver("rebuiltWindow");
		driver.windowInput().set(chat);
		ChatCommandDriver.Conversation former = driver.window(owner);
		ChatCommandDriver.Conversation rebuilt = null;
		try {
			Map<String, Object> reply = driver.command(former, ChatControl.CMD_SEND, Map.of(
				ChatControl.ARG_TEXT, QUESTION, ChatControl.ARG_SESSION_ID, chatId, ChatControl.ARG_AGENT, AGENT));
			assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));
			assertTrue("The run did not reach the model.", working.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

			former.detach();
			former.cleanupTree();
			rebuilt = driver.window(owner);
			rebuilt.write(new TagWriter());

			assertTrue("The new page knows that the chat is working.",
				rebuilt.snapshot().getRunState().isProcessing());
			assertTrue("It shows what is being answered: " + rebuilt.stateAsJSON(),
				rebuilt.stateAsJSON().contains(QUESTION));

			release.countDown();
			long deadline = System.currentTimeMillis() + TIMEOUT_SECONDS * 1000;
			while (!String.join("", rebuilt.deliveredFrames()).contains(ANSWER)) {
				assertTrue("The new page is delivered the answer: " + rebuilt.deliveredFrames(),
					System.currentTimeMillis() < deadline);
				Thread.sleep(20);
			}
			assertFalse("The former page is delivered nothing any more.",
				String.join("", former.deliveredFrames()).contains(ANSWER));
			while (RunStateFrame.of(runtime, owner).isProcessing()) {
				assertTrue("The run ends.", System.currentTimeMillis() < deadline);
				Thread.sleep(20);
			}
		} finally {
			release.countDown();
			if (rebuilt != null) {
				rebuilt.cleanupTree();
			}
			driver.close();
		}
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRebuiltWindowShowsTheRun.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				ConversationBackendService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
