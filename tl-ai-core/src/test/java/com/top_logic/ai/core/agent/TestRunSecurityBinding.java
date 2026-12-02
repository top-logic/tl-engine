/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.security.SecurityContextProxy;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * {@link RunSecurityBinding#modelSecurity()}: what code without a tool context may read - in a run the
 * model access of the run, outside a run the rights of the account.
 *
 * <p>
 * The object is a conversation of one account. Under the access policy that this module ships for
 * conversations, only its owner may read it.
 * </p>
 */
public class TestRunSecurityBinding extends BasicTestCase {

	/** May read {@link #conversation}. */
	private static Person owner;

	/** May not read {@link #conversation}. */
	private static Person stranger;

	private static AgentSession conversation;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner != null) {
			return;
		}
		owner = TestPerson.createPerson("run-read-owner");
		stranger = TestPerson.createPerson("run-read-stranger");
		conversation = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "Release plan");
		HistoryUtils.updateSessionRevision();
	}

	/** Outside a run, a script of an account reads with the rights of that account, as before. */
	public void testOutsideARunTheRightsOfTheAccount() {
		assertNull("Precondition: no run is bound.", RunSecurityBinding.current());

		assertTrue(readsAs(owner));
		assertFalse(readsAs(stranger));
	}

	/** In a run, the model access of the run decides, also where it is narrower than the account. */
	public void testInARunTheModelAccessOfTheRun() {
		SecurityContext narrowed = new SecurityContextProxy(runOf(owner)) {
			@Override
			public ModelSecurity modelSecurity() {
				return ModelSecurity.forAccount(stranger);
			}
		};

		try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(narrowed)) {
			assertFalse("The run reads less than its account.", readsAs(owner));
		}
		assertTrue("After the run, the account reads as before.", readsAs(owner));
	}

	/** In a run of the shipped factory, the model access is the one of the account. */
	public void testTheShippedFactoryReadsAsTheAccount() {
		try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(runOf(owner))) {
			assertTrue(readsAs(owner));
		}
		try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(runOf(stranger))) {
			assertFalse(readsAs(stranger));
		}
	}

	/** The context of a run of the given account, from the shipped factory. */
	private static SecurityContext runOf(Person account) {
		return RunSecurity.contextFor(new RunPrincipal(account, RunEntryPoint.SCRIPT, false));
	}

	/** Whether code of the given account on the current thread may read {@link #conversation}. */
	private static boolean readsAs(Person account) {
		return TLContextManager.inPersonContext(account,
			() -> RunSecurityBinding.modelSecurity().canRead(conversation));
	}

	/**
	 * The services of the conversations and of their access policy, and the tool access the default
	 * context of a run is built with.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRunSecurityBinding.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE));
	}
}
