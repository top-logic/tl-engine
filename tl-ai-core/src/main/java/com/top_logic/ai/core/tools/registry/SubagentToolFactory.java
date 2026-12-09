/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.registry;

import java.util.List;

import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.registry.ToolFactory;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.tools.interaction.CancelSubagentTool;
import com.top_logic.ai.core.tools.interaction.DelegationTool;
import com.top_logic.ai.core.tools.interaction.ListAgentsTool;
import com.top_logic.ai.core.tools.interaction.ReplyToSubagentTool;
import com.top_logic.ai.core.tools.interaction.SendToSubagentTool;
import com.top_logic.ai.core.tools.interaction.SpawnSubagentTool;
import com.top_logic.ai.core.tools.interaction.SubagentStatusTool;
import com.top_logic.ai.core.tools.interaction.WaitForSubagentTool;

/**
 * A {@link ToolFactory} that provides the generic asynchronous-subagent orchestration tools:
 * {@link SpawnSubagentTool spawn_subagent} (fire-and-forget spawn), {@link ListAgentsTool
 * list_agents}, {@link SubagentStatusTool subagent_status} (non-blocking status probe),
 * {@link WaitForSubagentTool wait_for_subagent} (opt-in blocking join), {@link SendToSubagentTool
 * send_to_subagent} (a message a running subagent reads at its next turn), {@link CancelSubagentTool
 * cancel_subagent} (stop one) and {@link ReplyToSubagentTool reply_to_subagent} (answer a question a
 * subagent asked with {@code ask_lead}).
 *
 * <p>
 * These tools are independent of the pre-wired {@link DelegationTool delegation} flow: any agent
 * can select them by name to spawn an arbitrary predefined agent chosen at call time. The target
 * {@link AgentFactory} is resolved lazily per call so the factory can be created before the agent
 * services have started.
 * </p>
 *
 * @implNote Not offered as the type of a new factory of the {@link ToolRegistryService}
 *           ({@link Hidden}): the shipped configuration registers this factory, it has no setting, and
 *           a second entry would add nothing.
 */
@Hidden
public class SubagentToolFactory implements ToolFactory {

	/**
	 * Configuration for {@link SubagentToolFactory}.
	 */
	public interface Config extends PolymorphicConfiguration<SubagentToolFactory> {
		// No configuration properties: the produced tools are fixed.
	}

	/**
	 * Resolves the agent-loop factory lazily, avoiding a hard startup-order dependency on
	 * {@link AgentFactory} when the tool registry initializes.
	 */
	private static final DelegationTool.AgentLoopFactory LOOP_FACTORY = new DelegationTool.AgentLoopFactory() {

		@Override
		public AgentLoop buildAgentLoop(String agentName, SecurityContext security) {
			return AgentFactory.getInstance().buildAgentLoop(agentName, security);
		}

		@Override
		public AgentLoop buildSubagentLoop(String agentName, SecurityContext security) {
			return AgentFactory.getInstance().buildSubagentLoop(agentName, security);
		}
	};

	/**
	 * Creates a new {@link SubagentToolFactory} from the given configuration.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The configuration.
	 */
	public SubagentToolFactory(InstantiationContext context, Config config) {
		// Nothing to configure.
	}

	@Override
	public List<Tool> createTools() {
		return List.of(
			new SpawnSubagentTool(LOOP_FACTORY),
			new ListAgentsTool(),
			new SubagentStatusTool(),
			new WaitForSubagentTool(),
			new SendToSubagentTool(),
			new CancelSubagentTool(),
			new ReplyToSubagentTool());
	}

}
