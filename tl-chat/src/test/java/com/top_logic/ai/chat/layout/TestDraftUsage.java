/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The revision of a draft is booked on the account that asked for it, as what it is.
 */
public class TestDraftUsage extends BasicTestCase {

	/** An agent on the scripted model. */
	private static final String AGENT = "TestChatPlanner";

	private Person _previousPerson;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previousPerson = subSession.getPerson();
		subSession.setPerson(PersonManager.getManager().getRoot());
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previousPerson);
		super.tearDown();
	}

	/** One record of the purpose, on the account and on no conversation. */
	public void testTheRevisionIsBookedAsDraft() {
		Person account = PersonManager.getManager().getRoot();
		ScriptedModel.install((request, turn) -> List.of(new TextContent("Show all invoices.")));

		PromptImprovementProcessor.Result result = PromptImprovementProcessor.improve(new PromptImprovements(AGENT),
			UUID.randomUUID().toString(), "show all invoices");
		assertEquals("Show all invoices.", result.improvedText());

		// Reads on the thread that writes the records, and hence after them.
		assertTrue(AgentExecutionStore.getInstance().usageLedger().spentSince(account, null).tokens() > 0);
		HistoryUtils.updateSessionRevision();
		List<UsageRecord> drafts =
			MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getUsageRecordType(), UsageRecord.class).stream()
				.filter(record -> UsagePurpose.draftClassifier().equals(record.getPurpose()))
				.toList();
		assertEquals(1, drafts.size());
		assertEquals(account, drafts.get(0).getAccount());
		assertEquals(AGENT, drafts.get(0).getAgent());
		assertNull(drafts.get(0).getSession());
	}

	/** The suite, on the services a chat run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestDraftUsage.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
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
