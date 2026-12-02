/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.error.TopLogicException;

/**
 * The agent account of an agent: the account for the runs of the agent that no person starts.
 *
 * <p>
 * A configured agent names its account by its login name ({@link TopLogicAgentDefinitions.AgentConfig#getAccount()}),
 * a stored agent by the reference <code>tl.ai.core:Agent#account</code>. Only an administrator sets
 * either link. A stored agent that overrides a configured one has its own link only.
 * </p>
 */
@FrameworkInternal
public final class AgentAccounts {

	private AgentAccounts() {
		// Static access only.
	}

	/**
	 * The agent account of the agent with the given name.
	 *
	 * <p>
	 * The agent is looked up without the model rights of a reader
	 * ({@link ModelSecurity#UNCHECKED}): the engine decides which account a run without a person
	 * acts as, not the account that asks.
	 * </p>
	 *
	 * <p>
	 * The run of the account looks up the agent again by its name, with the model rights of the
	 * account. One lookup for both would need the run to take the definition instead of the name,
	 * through the chat, the runner and the agent factory. Two rules make the second lookup safe
	 * instead. First, the run of an agent account knows only the stored agents that link its own
	 * account, and no stored skill ({@link AgentDefinitionQuery}), so a stored definition that a
	 * person who is no administrator wrote never runs with the rights of an agent account, also when
	 * it is created between the two lookups. Second, this method refuses the account if its run
	 * finds an agent that does not link it, for example because the account may not read its stored
	 * agent and a configured agent of the same name would run in its place.
	 * </p>
	 *
	 * @param agentName
	 *        The name of the agent.
	 * @return The agent account, never <code>null</code>.
	 * @throws TopLogicException
	 *         If no agent has the given name, the agent has no agent account, the linked account does
	 *         not exist, is no agent account or is locked, or the run of the account would not find
	 *         an agent that links it. The message names the agent.
	 */
	public static Person require(String agentName) {
		AgentDefinition agent = AgentDefinitionQuery.getInstance().findAgentByName(agentName, ModelSecurity.UNCHECKED);
		if (agent == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_AGENT__AGENT.fill(agentName));
		}
		String login = agent.account();
		if (login == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_AGENT_ACCOUNT__AGENT.fill(agentName));
		}
		Person account = Person.byName(login);
		if (account == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_AGENT_ACCOUNT__AGENT_ACCOUNT.fill(agentName, login));
		}
		if (!account.isAgentAccount()) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_AN_AGENT_ACCOUNT__AGENT_ACCOUNT.fill(agentName, login));
		}
		if (account.isLocked()) {
			throw new TopLogicException(I18NConstants.ERROR_AGENT_ACCOUNT_LOCKED__AGENT_ACCOUNT.fill(agentName, login));
		}
		AgentDefinition run =
			AgentDefinitionQuery.getInstance().findAgentByName(agentName, ModelSecurity.forAccount(account));
		if (run == null || !login.equals(run.account())) {
			throw new TopLogicException(
				I18NConstants.ERROR_AGENT_UNKNOWN_TO_ITS_ACCOUNT__AGENT_ACCOUNT.fill(agentName, login));
		}
		return account;
	}

	/**
	 * The account that answers what a run of the given account asks: the responsible person of an
	 * agent account, otherwise the account itself.
	 *
	 * <p>
	 * Nobody signs in as an agent account, so an agent account never answers: an approval or a
	 * question of its run must reach the windows of a person. An agent account without a responsible
	 * person has nobody to answer, and its runs are not asked.
	 * </p>
	 *
	 * @param account
	 *        The account a run acts as; may be <code>null</code>.
	 * @return The account that answers; <code>null</code> when nobody answers: for
	 *         <code>null</code>, and for an agent account without a responsible person.
	 */
	public static Person responderOf(Person account) {
		if (account == null || !account.isAgentAccount()) {
			return account;
		}
		Object responsible = account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR);
		return responsible instanceof Person person && !person.isAgentAccount() ? person : null;
	}

}
