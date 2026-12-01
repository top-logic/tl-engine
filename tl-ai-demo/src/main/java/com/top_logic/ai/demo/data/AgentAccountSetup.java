/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.data;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.migration.StartupAction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.StartupHooks;

/**
 * {@link StartupHooks Startup hook} of the demo that seeds an agent account: the account that a run
 * of an agent acts as when no person starts it, for example a scheduled agent task.
 *
 * <p>
 * Creates the account without a password if it does not exist, marks it as agent account, adds it
 * to the configured groups, and names the configured responsible person if the account has none.
 * Each step is skipped when it is done already, so the hook runs at every start.
 * </p>
 */
public class AgentAccountSetup extends AbstractConfiguredInstance<AgentAccountSetup.Config<?>>
		implements StartupAction {

	/**
	 * Configuration options for {@link AgentAccountSetup}.
	 */
	public interface Config<I extends AgentAccountSetup> extends PolymorphicConfiguration<I> {

		/** @see #getLogin() */
		String LOGIN = "login";

		/** @see #getGroups() */
		String GROUPS = "groups";

		/** @see #getResponsiblePerson() */
		String RESPONSIBLE_PERSON = "responsible-person";

		/**
		 * Login name of the agent account.
		 */
		@Name(LOGIN)
		@Mandatory
		String getLogin();

		/**
		 * Names of the groups the agent account joins. The roles of these groups decide what the
		 * runs of the account may read and which tools they may use.
		 */
		@Name(GROUPS)
		@Format(CommaSeparatedStrings.class)
		List<String> getGroups();

		/**
		 * Login name of the person who reads the runs of the agent account and answers what they ask.
		 *
		 * <p>
		 * Set only if the account has no responsible person yet. Without a value, the account has
		 * none, and an agent task with manual approval does not start.
		 * </p>
		 */
		@Name(RESPONSIBLE_PERSON)
		@Nullable
		String getResponsiblePerson();
	}

	/**
	 * Creates a {@link AgentAccountSetup} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AgentAccountSetup(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public void perform() {
		ThreadContext.inSystemContext(AgentAccountSetup.class, this::setup);
	}

	private void setup() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		String login = getConfig().getLogin();
		try (Transaction tx = kb.beginTransaction(ResKey.text("Seeding the agent account " + login + "."))) {
			Person account = Person.byName(login);
			if (account == null) {
				account = Person.create(kb, login, null);
				account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				Logger.info("Created the agent account '" + login + "'.", AgentAccountSetup.class);
			} else if (!account.isAgentAccount()) {
				Logger.warn("The account '" + login + "' is no agent account; the demo does not change it.",
					AgentAccountSetup.class);
				return;
			}
			for (String groupName : getConfig().getGroups()) {
				Group group = Group.getGroupByName(groupName);
				if (group == null) {
					throw new RuntimeException("Group '" + groupName + "' of the agent account '" + login
						+ "' does not exist, check the InitialGroupManager configuration.");
				}
				if (!group.getMembers().contains(account)) {
					group.addMember(account);
				}
			}
			String responsibleLogin = getConfig().getResponsiblePerson();
			if (responsibleLogin != null && account.tValueByName(Person.RESPONSIBLE_PERSON_ATTR) == null) {
				Person responsible = Person.byName(responsibleLogin);
				if (responsible == null) {
					Logger.warn("The responsible person '" + responsibleLogin + "' of the agent account '" + login
						+ "' does not exist.", AgentAccountSetup.class);
				} else {
					account.tUpdateByName(Person.RESPONSIBLE_PERSON_ATTR, responsible);
				}
			}
			tx.commit();
		}
	}

}
