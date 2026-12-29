/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.run.HeadlessChatOutcome;
import com.top_logic.ai.chat.run.HeadlessChatOutcome.Status;
import com.top_logic.ai.chat.run.HeadlessChatRequest;
import com.top_logic.ai.chat.run.HeadlessChatRun;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.limits.CapacityConfig;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.core.limits.RunLimitsConfig;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A chat run without a window acts as the account of its chat, also when it waits for a worker
 * while the thread that sent it already acts as somebody else.
 */
public class TestWindowlessRunAccount extends BasicTestCase {

	private static final String AGENT = "TestChatPlanner";

	private static final long TIMEOUT_SECONDS = 60;

	private static Person account;

	private static Person caller;

	private RunLimitSettings.Overridden _limits;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = TestPerson.createPerson("windowless-run-account");
			caller = TestPerson.createPerson("windowless-run-caller");
		}
		_limits = RunLimitSettings.override(oneChatWorker());
		ChatRunExecutor.resetForTest();
	}

	@Override
	protected void tearDown() throws Exception {
		_limits.close();
		ChatRunExecutor.resetForTest();
		super.tearDown();
	}

	/**
	 * A run sent while the only worker is busy starts after the sending thread went back to acting
	 * as somebody else, and still acts as its account.
	 */
	public void testAWaitingRunActsAsItsAccount() throws Exception {
		CountDownLatch firstWorks = new CountDownLatch(1);
		CountDownLatch releaseFirst = new CountDownLatch(1);
		List<Person> actors = new CopyOnWriteArrayList<>();
		ScriptedModel.install((request, turn) -> {
			actors.add(TLContext.currentUser());
			if (actors.size() == 1) {
				firstWorks.countDown();
				await(releaseFirst);
			}
			return List.<ContentPart> of(new TextContent("Done."));
		});

		CompletableFuture<HeadlessChatOutcome> first = start();
		CompletableFuture<HeadlessChatOutcome> second;
		try {
			assertTrue("The first run did not start.", firstWorks.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
			second = TLContextManager.inPersonContext(caller, TestWindowlessRunAccount::start);
			assertFalse("The second run did not wait for the worker.", second.isDone());
		} finally {
			releaseFirst.countDown();
		}

		assertEquals(Status.COMPLETED, first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).status());
		assertEquals(Status.COMPLETED, second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).status());
		assertEquals(List.of(account, account), actors);
	}

	private static CompletableFuture<HeadlessChatOutcome> start() {
		return HeadlessChatRun.start(
			new HeadlessChatRequest(account, "Go.", new ChatRunOptions(AGENT, null, false, List.of()),
				ApprovalMode.AUTO_APPROVE, null, null),
			CancellationToken.UNCANCELLABLE).toCompletableFuture();
	}

	private static RunLimitsConfig oneChatWorker() {
		RunLimitsConfig config = RunLimitSettings.newConfig();
		config.update(config.descriptor().getProperty(CapacityConfig.CHAT_WORKERS), Integer.valueOf(1));
		return config;
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue("The test did not release the run.", latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new AssertionError(ex);
		}
	}

	/** The services of a chat run on the scripted model, and of the access policy for conversations. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestWindowlessRunAccount.class),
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
				ChatThreads.Module.INSTANCE));
	}
}
