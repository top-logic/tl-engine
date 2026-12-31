/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.algorithm.ValueConstraint;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.func.Function0;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.ai.core.security.AllAgentNames;
import com.top_logic.util.TLCollator;

/**
 * The agents that an entry of the agent application knowledge is for.
 *
 * <p>
 * One rule for every entry that names agents: the choice of the agents in the service editor, the
 * check of the names when the service is saved, and "empty means every agent".
 * </p>
 */
public interface AgentFilter extends ConfigurationItem {

	/** Configuration property name for {@link #getAgents()}. */
	String AGENTS = "agents";

	/**
	 * The agents that get this entry.
	 *
	 * <p>
	 * The choice offers every agent of the application: the agents of the configuration and the
	 * agents created in the running application. Left empty, every agent gets the entry, also the
	 * ones the application runs for a user, such as the chat's prompt improver. Pick the agents when
	 * the entry is about the application's data: an agent that only rewrites a draft does not need
	 * it, and pays for it on every run.
	 * </p>
	 *
	 * @see #AGENTS
	 */
	@Name(AGENTS)
	@Label("Agents")
	@Format(CommaSeparatedStrings.class)
	@Options(fun = AgentNames.class)
	@Constraint(KnownAgents.class)
	List<String> getAgents();

	/**
	 * Whether the agent with the given technical name gets an entry for the given agents.
	 *
	 * @param agents
	 *        The {@link #getAgents() agents} of the entry; empty means every agent.
	 */
	static boolean appliesTo(Collection<String> agents, String agentName) {
		return agents.isEmpty() || agents.contains(agentName);
	}

	/**
	 * The agents an administrator can pick from: the agents of the configuration and the agents
	 * created in the running application.
	 */
	class AgentNames extends Function0<List<String>> {

		@Override
		public List<String> apply() {
			Set<String> names = new TreeSet<>(new TLCollator());
			names.addAll(AllAgentNames.existingAgentNames());
			return List.copyOf(names);
		}
	}

	/**
	 * Refuses an agent name that no agent of the application has.
	 *
	 * <p>
	 * Asked when an administrator saves the service in the service editor. It does not refuse
	 * anything while the application starts: the agent definitions are not readable yet when the
	 * engine checks the configuration, and an agent of the knowledge base is not readable before
	 * the knowledge base is up. A name that matches no agent then simply gets the entry nowhere.
	 * </p>
	 */
	class KnownAgents extends ValueConstraint<List<String>> {

		/**
		 * Creates a {@link KnownAgents} constraint.
		 */
		@SuppressWarnings({ "unchecked", "rawtypes" })
		@CalledByReflection
		public KnownAgents() {
			super((Class) List.class);
		}

		@Override
		protected void checkValue(PropertyModel<List<String>> property) {
			List<String> agents = property.getValue();
			if (agents == null || agents.isEmpty() || !TopLogicAgentDefinitions.Module.INSTANCE.isActive()) {
				return;
			}
			List<String> unknown = unknownAgents(agents, AllAgentNames.existingAgentNames());
			if (!unknown.isEmpty()) {
				property.setProblemDescription(
					I18NConstants.UNKNOWN_AGENTS__NAMES.fill(String.join(", ", unknown)));
			}
		}

		/**
		 * The names of the given agents that are not among the existing ones, in order.
		 */
		static List<String> unknownAgents(List<String> agents, Collection<String> existing) {
			Set<String> known = new HashSet<>(existing);
			return agents.stream().filter(name -> !known.contains(name)).distinct().toList();
		}
	}
}
