/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.TlAiCoreFactory;
import com.top_logic.base.services.InitialGroupManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link AgentAccounts}: which account an agent runs as when no person starts the run, and
 * why an agent has none.
 *
 * <p>
 * The configured agent {@value #CONFIGURED_AGENT} names the account {@value #CONFIGURED_ACCOUNT}
 * in the configuration of this test.
 * </p>
 */
public class TestAgentAccounts extends BasicTestCase {

	private static final String CONFIGURED_AGENT = "TL_ModelExplorer";

	private static final String CONFIGURED_ACCOUNT = "agentAccountsConfigured";

	/** A stored agent of the name of {@link #CONFIGURED_AGENT}, in another case. */
	private static final String OVERRIDE = "tl_modelexplorer";

	private static final String STORED_AGENT = "agent-accounts-stored";

	private Agent _stored;

	private Person _account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		change(() -> {
			_account = Person.create(kb(), "agentAccountsStored", null);
			_account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			_stored = TlAiCoreFactory.getInstance().createAgent();
			_stored.setName(STORED_AGENT);
		});
	}

	@Override
	protected void tearDown() throws Exception {
		change(() -> {
			for (Agent agent : AgentDefinitionQuery.getInstance().getAllKBAgents()) {
				if (agent.tValid() && (STORED_AGENT.equals(agent.getName()) || OVERRIDE.equals(agent.getName()))) {
					agent.tDelete();
				}
			}
			for (String name : new String[] { "agentAccountsStored", CONFIGURED_ACCOUNT }) {
				Person account = Person.byName(name);
				if (account != null) {
					account.tDelete();
				}
			}
		});
		super.tearDown();
	}

	/** A stored agent runs as the agent account it links. */
	public void testStoredAgent() {
		assertRefused(I18NConstants.ERROR_NO_AGENT_ACCOUNT__AGENT.fill(STORED_AGENT), STORED_AGENT);

		change(() -> _stored.setAccount(_account));

		assertEquals(_account, AgentAccounts.require(STORED_AGENT));
	}

	/** A configured agent runs as the agent account its configuration names by the login name. */
	public void testConfiguredAgent() {
		assertRefused(I18NConstants.ERROR_UNKNOWN_AGENT_ACCOUNT__AGENT_ACCOUNT.fill(CONFIGURED_AGENT,
			CONFIGURED_ACCOUNT), CONFIGURED_AGENT);

		Person configured = compute(() -> {
			Person result = Person.create(kb(), CONFIGURED_ACCOUNT, null);
			result.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			return result;
		});

		assertEquals(configured, AgentAccounts.require(CONFIGURED_AGENT));
	}

	/**
	 * A stored agent that overrides a configured agent has its own link only: it never takes the
	 * account of the configured agent.
	 */
	public void testOverrideHasItsOwnLink() {
		change(() -> {
			Person configured = Person.create(kb(), CONFIGURED_ACCOUNT, null);
			configured.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
		});
		Agent override = compute(() -> {
			Agent result = TlAiCoreFactory.getInstance().createAgent();
			result.setName(OVERRIDE);
			return result;
		});

		assertRefused(I18NConstants.ERROR_NO_AGENT_ACCOUNT__AGENT.fill(CONFIGURED_AGENT), CONFIGURED_AGENT);

		change(() -> override.setAccount(_account));

		assertEquals(_account, AgentAccounts.require(CONFIGURED_AGENT));
	}

	/**
	 * An account whose mark was cleared after the link, or that is locked, is no agent account the
	 * agent runs as.
	 */
	public void testClearedMarkAndLock() {
		change(() -> _stored.setAccount(_account));

		change(() -> _account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, false));
		assertRefused(I18NConstants.ERROR_NOT_AN_AGENT_ACCOUNT__AGENT_ACCOUNT.fill(STORED_AGENT, _account.getName()),
			STORED_AGENT);

		change(() -> {
			_account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			_account.setLocked(true);
		});
		assertRefused(I18NConstants.ERROR_AGENT_ACCOUNT_LOCKED__AGENT_ACCOUNT.fill(STORED_AGENT, _account.getName()),
			STORED_AGENT);
	}

	/** An agent that does not exist has no account. */
	public void testUnknownAgent() {
		assertRefused(I18NConstants.ERROR_UNKNOWN_AGENT__AGENT.fill("agent-accounts-unknown"),
			"agent-accounts-unknown");
	}

	private static void assertRefused(ResKey reason, String agent) {
		try {
			AgentAccounts.require(agent);
			fail("No agent account expected: " + reason);
		} catch (TopLogicException ex) {
			assertEquals(reason, ex.getErrorKey());
		}
	}

	/** Commits the given change in a system context. */
	private static void change(Runnable change) {
		compute(() -> {
			change.run();
			return null;
		});
	}

	/** Commits the change of the given computation in a system context. */
	private static <T> T compute(Supplier<T> change) {
		return ThreadContext.inSystemContext(TestAgentAccounts.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				T result = change.get();
				tx.commit();
				return result;
			}
		});
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite of tests to execute, with the model rights that decide which agent the run of an
	 * agent account finds.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestAgentAccounts.class),
			ModelService.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			InitialGroupManager.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			TopLogicAgentDefinitions.Module.INSTANCE);
		String config = CustomPropertiesDecorator.createFileName(TestAgentAccounts.class);
		return PersonManagerSetup.createPersonManagerSetup(new CustomPropertiesSetup(test, config, true));
	}

}
