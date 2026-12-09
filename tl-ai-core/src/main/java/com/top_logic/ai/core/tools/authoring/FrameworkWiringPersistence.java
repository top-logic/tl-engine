/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.authoring;

import java.util.List;

import com.top_logic.ai.core.agent.AgentService;
import com.top_logic.ai.core.agent.AgentService.AgentConfig;
import com.top_logic.ai.core.agent.AgentService.SkillConfig;
import com.top_logic.ai.core.agent.DelegationRef;
import com.top_logic.ai.core.agent.SkillRef;
import com.top_logic.ai.core.agent.ToolRef;
import com.top_logic.ai.core.tools.interaction.ToolRegistryReloadFlag;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.admin.component.TLServiceUtils;

/**
 * Stores which tools, skills and delegations a configured agent or skill has, in the configuration
 * of {@link AgentService}, and restarts the service so that the change takes effect at once.
 *
 * <p>
 * The change is stored the way the service editor of the engine stores a service configuration, see
 * {@link TLServiceUtils#storeServiceConfiguration(com.top_logic.basic.module.BasicRuntimeModule, com.top_logic.basic.module.ManagedClass.ServiceConfiguration)}:
 * the stored file holds only what differs from the configuration of the other configuration files.
 * So the definitions of a later release still arrive, and the service editor and this class write
 * one file.
 * </p>
 */
public class FrameworkWiringPersistence {

	/**
	 * An editable copy of the configuration of {@link AgentService} in effect.
	 *
	 * <p>
	 * A wiring operation reads it, applies its change and {@link #persist(AgentService.Config)
	 * stores} it.
	 * </p>
	 */
	public static AgentService.Config<?> load() {
		return (AgentService.Config<?>) TLServiceUtils.getServiceConfiguration(AgentService.Module.INSTANCE);
	}

	/**
	 * Ensures an {@link AgentConfig} entry exists in the configuration for the given agent name.
	 */
	public static AgentConfig ensureAgent(AgentService.Config<?> config, String agentName) {
		AgentConfig agent = config.getAgents().get(agentName);
		if (agent == null) {
			agent = TypedConfiguration.newConfigItem(AgentConfig.class);
			agent.setName(agentName);
			config.getAgents().put(agentName, agent);
		}
		return agent;
	}

	/**
	 * Ensures a {@link SkillConfig} entry exists in the configuration for the given skill name.
	 */
	public static SkillConfig ensureSkill(AgentService.Config<?> config, String skillName) {
		SkillConfig skill = config.getSkills().get(skillName);
		if (skill == null) {
			skill = TypedConfiguration.newConfigItem(SkillConfig.class);
			skill.setName(skillName);
			config.getSkills().put(skillName, skill);
		}
		return skill;
	}

	/**
	 * Adds a tool reference to a framework agent's tool list.
	 */
	public static void addToolToAgent(AgentService.Config<?> config,
			String agentName, String toolName) {
		AgentConfig agent = ensureAgent(config, agentName);
		addNameRef(agent.getTools(), toolName, ToolRef.class);
	}

	/**
	 * Removes a tool reference from a framework agent's tool list.
	 */
	public static void removeToolFromAgent(AgentService.Config<?> config,
			String agentName, String toolName) {
		AgentConfig agent = ensureAgent(config, agentName);
		removeByName(agent.getTools(), toolName);
	}

	/**
	 * Adds a skill reference to a framework agent's skill list.
	 */
	public static void addSkillToAgent(AgentService.Config<?> config,
			String agentName, String skillName) {
		AgentConfig agent = ensureAgent(config, agentName);
		addNameRef(agent.getSkills(), skillName, SkillRef.class);
	}

	/**
	 * Removes a skill reference from a framework agent's skill list.
	 */
	public static void removeSkillFromAgent(AgentService.Config<?> config,
			String agentName, String skillName) {
		AgentConfig agent = ensureAgent(config, agentName);
		removeByName(agent.getSkills(), skillName);
	}

	/**
	 * Adds a delegation reference to a framework agent's delegation list.
	 */
	public static void addDelegationToAgent(AgentService.Config<?> config,
			String agentName, String delegationName) {
		AgentConfig agent = ensureAgent(config, agentName);
		addNameRef(agent.getDelegations(), delegationName, DelegationRef.class);
	}

	/**
	 * Removes a delegation reference from a framework agent's delegation list.
	 */
	public static void removeDelegationFromAgent(AgentService.Config<?> config,
			String agentName, String delegationName) {
		AgentConfig agent = ensureAgent(config, agentName);
		removeByName(agent.getDelegations(), delegationName);
	}

	/**
	 * Adds a tool reference to a framework skill's tool list.
	 */
	public static void addToolToSkill(AgentService.Config<?> config,
			String skillName, String toolName) {
		SkillConfig skill = ensureSkill(config, skillName);
		addNameRef(skill.getTools(), toolName, ToolRef.class);
	}

	/**
	 * Removes a tool reference from a framework skill's tool list.
	 */
	public static void removeToolFromSkill(AgentService.Config<?> config,
			String skillName, String toolName) {
		SkillConfig skill = ensureSkill(config, skillName);
		removeByName(skill.getTools(), toolName);
	}

	/**
	 * Stores the given configuration of {@link AgentService} and restarts the service.
	 *
	 * @param config
	 *        The configuration {@link #load() loaded} here, with the change of the wiring operation.
	 */
	public static void persist(AgentService.Config<?> config) {
		TLServiceUtils.storeServiceConfiguration(AgentService.Module.INSTANCE, config);
		TLServiceUtils.restartService(AgentService.Module.INSTANCE);
		ToolRegistryReloadFlag.request();
	}

	private static <T extends NamedConfigMandatory> void addNameRef(
			List<T> list, String name, Class<T> type) {
		for (T existing : list) {
			if (name.equals(existing.getName())) {
				return; // already present — idempotent
			}
		}
		T ref = TypedConfiguration.newConfigItem(type);
		ref.setName(name);
		list.add(ref);
	}

	private static void removeByName(List<? extends NamedConfigMandatory> list, String name) {
		list.removeIf(ref -> name.equals(ref.getName()));
	}
}
