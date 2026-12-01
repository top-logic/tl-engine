/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.migration.StartupAction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.Scheduler.SchedulerConfig;
import com.top_logic.util.sched.task.Task;

/**
 * Migration step that gives each agent that a scheduled agent task starts an agent account.
 *
 * <p>
 * A scheduled agent task ran as the account that its attribute {@code run-as} named, or as
 * {@code root}. It now runs as the agent account of its agent and does not start without one. For
 * each agent of such a task that has no agent account yet, this step creates the account
 * {@code agent-<name of the agent>} without a password. The account gets the groups and the role
 * assignments of the account the tasks ran as, never the administrator right. The role assignments
 * go to a new group {@code agent-<name of the agent>-roles}, which the account joins. If the tasks of the
 * agent ran as different accounts, it gets no groups and roles. A person as previous account becomes
 * the responsible person, but never {@code root}: the runs must stop borrowing its rights. A stored
 * agent is linked to the new account. A configured agent cannot be changed here; the log says which
 * line to add to its configuration. A configured agent that names the login of an account that does
 * not exist yet gets the account under this login.
 * </p>
 *
 * <p>
 * After the commit, the step asks for the account of each agent as a task does
 * ({@link AgentAccounts#require(String)}), and the log names each agent whose tasks would not start,
 * for example because the new account may not read its stored agent. The rights of a new account are
 * not known before the commit.
 * </p>
 *
 * <p>
 * The step reads the task class and its attributes by name, because this module does not depend on
 * the module of the task. It never stops the start of the application for a case it expects, such
 * as a login that belongs to a person: it writes the case to the log.
 * </p>
 */
@FrameworkInternal
public class AgentAccountsOfScheduledTasks implements StartupAction {

	/** The class of the scheduled agent task, in a module that this module does not depend on. */
	static final String AGENT_TASK_CLASS = "com.top_logic.ai.chat.sched.AgentTask";

	/** The attribute of the task that names its agent. */
	static final String AGENT_PROPERTY = "agent";

	/** The removed attribute of the task that named the account it ran as. */
	static final String RUN_AS_PROPERTY = "run-as";

	/** The start of the login name of an agent account that this step creates. */
	static final String LOGIN_PREFIX = "agent-";

	/** The end of the name of the group that holds the roles copied to a new agent account. */
	static final String ROLE_GROUP_SUFFIX = "-roles";

	@Override
	public void perform() {
		SchedulerConfig scheduler;
		try {
			scheduler = (SchedulerConfig) ApplicationConfig.getInstance().getServiceConfiguration(Scheduler.class);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError("The scheduled tasks cannot be read to give their agents agent accounts.", ex);
		}
		// Creates accounts and writes attributes that only an administrator writes.
		ThreadContext.inSystemContext(AgentAccountsOfScheduledTasks.class, () -> {
			Map<String, Set<String>> sourcesByAgent = sourcesByAgent(scheduler.getTasks().values());
			List<String> linked = new ArrayList<>();
			for (Map.Entry<String, Set<String>> entry : sourcesByAgent.entrySet()) {
				if (giveAccount(entry.getKey(), entry.getValue())) {
					linked.add(entry.getKey());
				}
			}
			checkAfterCommit(linked);
		});
	}

	/**
	 * The login names of the accounts that the scheduled agent tasks ran as, by the name of their
	 * agent.
	 */
	private static Map<String, Set<String>> sourcesByAgent(Collection<Task.Config<?>> tasks) {
		Map<String, Set<String>> result = new LinkedHashMap<>();
		String root = PersonManager.getManager().getRoot().getName();
		for (Task.Config<?> task : tasks) {
			if (!isAgentTask(task)) {
				continue;
			}
			String agent = stringValue(task, AGENT_PROPERTY);
			if (agent == null) {
				agent = AgentRuntimeService.chatEntryPoint();
			}
			if (agent == null) {
				Logger.warn("The scheduled agent task '" + task.getName() + "' names no agent, and the application"
					+ " has no entry-point agent. No agent account is created for it.",
					AgentAccountsOfScheduledTasks.class);
				continue;
			}
			String runAs = stringValue(task, RUN_AS_PROPERTY);
			result.computeIfAbsent(agent, key -> new LinkedHashSet<>()).add(runAs == null ? root : runAs);
		}
		return result;
	}

	private static boolean isAgentTask(Task.Config<?> task) {
		for (Class<?> type = task.getImplementationClass(); type != null; type = type.getSuperclass()) {
			if (AGENT_TASK_CLASS.equals(type.getName())) {
				return true;
			}
		}
		return false;
	}

	private static String stringValue(ConfigurationItem config, String propertyName) {
		PropertyDescriptor property = config.descriptor().getProperty(propertyName);
		if (property == null) {
			return null;
		}
		Object value = config.value(property);
		if (!(value instanceof String text) || text.isBlank()) {
			return null;
		}
		return text.trim();
	}

	/**
	 * Gives the given agent an agent account, from the accounts that its tasks ran as.
	 *
	 * @return Whether the agent has an agent account now that this step created or linked.
	 */
	private static boolean giveAccount(String agentName, Set<String> sources) {
		AgentDefinition agent = AgentDefinitionQuery.getInstance().findAgentByName(agentName, ModelSecurity.UNCHECKED);
		if (agent == null) {
			Logger.warn("A scheduled agent task names the agent '" + agentName + "', which does not exist."
				+ " No agent account is created for it.", AgentAccountsOfScheduledTasks.class);
			return false;
		}
		// A configured agent may name its account before the first start after the update.
		String named = agent.account();
		String login = named != null ? named : LOGIN_PREFIX + agentName;
		Person account = Person.byName(login);
		if (account != null && !account.isAgentAccount()) {
			Logger.warn("The login '" + login + "' for the agent account of the agent '" + agentName
				+ "' belongs to an account that is no agent account. It is not changed, and the scheduled tasks"
				+ " of the agent do not start until an administrator links an agent account to it.",
				AgentAccountsOfScheduledTasks.class);
			return false;
		}
		if (account != null && named != null) {
			Logger.info("The agent '" + agentName + "' of a scheduled agent task already has the agent account '"
				+ login + "'.", AgentAccountsOfScheduledTasks.class);
			return false;
		}
		if (account == null) {
			account = createAccount(login, agentName, sources);
		} else {
			Logger.info("The agent '" + agentName + "' of a scheduled agent task gets the existing agent account '"
				+ login + "'.", AgentAccountsOfScheduledTasks.class);
		}
		return named != null || link(agent, account);
	}

	private static Person createAccount(String login, String agentName, Set<String> sources) {
		Person account = Person.create(PersistencyLayer.getKnowledgeBase(), login, null);
		account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
		if (sources.size() != 1) {
			Logger.warn("Created the agent account '" + login + "' of the agent '" + agentName
				+ "' without groups and roles: the scheduled tasks of the agent ran as different accounts "
				+ sources + ". Give the account its groups and roles.", AgentAccountsOfScheduledTasks.class);
			return account;
		}
		String sourceLogin = sources.iterator().next();
		Person source = Person.byName(sourceLogin);
		if (source == null) {
			Logger.warn("Created the agent account '" + login + "' of the agent '" + agentName
				+ "' without groups and roles: the account '" + sourceLogin
				+ "' that its scheduled tasks ran as does not exist. Give the account its groups and roles.",
				AgentAccountsOfScheduledTasks.class);
			return account;
		}
		String copied = copyGroupsAndRoles(source, account);
		boolean root = source.equals(PersonManager.getManager().getRoot());
		if (!root && !source.isAgentAccount()) {
			account.tUpdateByName(Person.RESPONSIBLE_PERSON_ATTR, source);
		}
		Logger.info("Created the agent account '" + login + "' of the agent '" + agentName
			+ "' with the " + copied + " of the account '" + sourceLogin + "', without the administrator right"
			+ (root || source.isAgentAccount() ? ", without a responsible person"
				: ", with '" + sourceLogin + "' as responsible person")
			+ ". Check the rights of the new account.", AgentAccountsOfScheduledTasks.class);
		return account;
	}

	/**
	 * Gives the target the groups of the source and the roles of its representative group. The
	 * administrator right is no group and no role, so it is never copied.
	 *
	 * <p>
	 * The roles go to a group of their own, {@code <login>-roles}, which the target joins: the
	 * representative group of the new account is created only when the transaction of this step
	 * commits, so no role can be assigned to it here.
	 * </p>
	 *
	 * @return What was copied, for the log.
	 */
	private static String copyGroupsAndRoles(Person source, Person target) {
		int groups = 0;
		for (Group group : Group.getGroups(source, false, false)) {
			if (!group.getMembers().contains(target)) {
				group.addMember(target);
				groups++;
			}
		}
		Group representative = source.getRepresentativeGroup();
		if (representative == null) {
			Logger.warn("The account '" + source.getName() + "' has no own group, so it has no role assignments to"
				+ " copy to the agent account '" + target.getName() + "'.", AgentAccountsOfScheduledTasks.class);
			return groups + " groups and no role assignments";
		}
		String roleGroupName = target.getName() + ROLE_GROUP_SUFFIX;
		Group roleGroup = null;
		int roles = 0;
		try (CloseableIterator<KnowledgeObject> assignments =
			BoundedRole.roleAssignmentsForGroup(representative.tHandle())) {
			while (assignments.hasNext()) {
				KnowledgeObject assignment = assignments.next();
				if (roleGroup == null) {
					if (Group.getGroupByName(roleGroupName) != null) {
						Logger.warn("The group '" + roleGroupName + "' exists already. The roles of the account '"
							+ source.getName() + "' are not copied to the agent account '" + target.getName() + "'.",
							AgentAccountsOfScheduledTasks.class);
						break;
					}
					roleGroup = Group.createGroup(roleGroupName);
					roleGroup.addMember(target);
				}
				TLObject context =
					((KnowledgeItem) assignment.getAttributeValue(BoundedRole.ATTRIBUTE_OBJECT)).getWrapper();
				BoundedRole role =
					((KnowledgeItem) assignment.getAttributeValue(BoundedRole.ATTRIBUTE_ROLE)).getWrapper();
				BoundedRole.assignRole(context, roleGroup, role);
				roles++;
			}
		}
		return groups + " groups and " + roles + " role assignments"
			+ (roleGroup == null ? "" : " (in the new group '" + roleGroupName + "', which the account joins: the"
				+ " own group of a new account exists only after the migration commits)");
	}

	/**
	 * Links a stored agent to its agent account; names the line to add for a configured agent.
	 *
	 * @return Whether the agent is linked.
	 */
	private static boolean link(AgentDefinition agent, Person account) {
		if (agent.source() == AgentSource.CONFIG) {
			Logger.warn("The configured agent '" + agent.name() + "' has no agent account. Add account=\""
				+ account.getName() + "\" to its configuration: until then its scheduled tasks do not start.",
				AgentAccountsOfScheduledTasks.class);
			return false;
		}
		Agent stored = AgentDefinitionQuery.getInstance().findStoredAgent(agent.name(), ModelSecurity.UNCHECKED);
		stored.setAccount(account);
		Logger.info("Linked the stored agent '" + agent.name() + "' to its agent account '" + account.getName() + "'.",
			AgentAccountsOfScheduledTasks.class);
		return true;
	}

	/**
	 * Asks for the agent account of each given agent after the commit of this step, as a scheduled
	 * task does, and logs each agent whose tasks would not start.
	 *
	 * <p>
	 * The rights of a new account come from groups and role assignments of this step, which the
	 * security of the application knows only after the commit. The step runs in the transaction of
	 * the migration, so the action is registered on a nested transaction, which runs it after the
	 * outermost commit.
	 * </p>
	 */
	private static void checkAfterCommit(List<String> agentNames) {
		if (agentNames.isEmpty()) {
			return;
		}
		try (Transaction tx = PersistencyLayer.getKnowledgeBase()
			.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			tx.afterCommit(changes -> ThreadContext.inSystemContext(AgentAccountsOfScheduledTasks.class, () -> {
				for (String agentName : agentNames) {
					try {
						AgentAccounts.require(agentName);
					} catch (TopLogicException ex) {
						Logger.warn("The scheduled tasks of the agent '" + agentName + "' do not start with the"
							+ " agent account that the migration gave it: " + ex.getMessage()
							+ " For example, the account may need the right to read its stored agent.",
							AgentAccountsOfScheduledTasks.class);
					}
				}
			}));
			tx.commit();
		}
	}

}
