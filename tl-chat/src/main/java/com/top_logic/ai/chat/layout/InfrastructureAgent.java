/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.UsageScope;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.util.TLContext;

/**
 * Runs an agent the chat uses <em>for</em> the user once on a text, beside the conversation: the one
 * that rewrites a draft, the one that names a chat.
 *
 * <p>
 * The run gets a fresh {@link Conversation}, ephemeral environment state and no
 * {@link com.top_logic.ai.core.execution.model.AgentSession}. It therefore cannot append to a
 * transcript or a memory, emit chat events, register a run of the chat, or create an agent
 * execution. It acts with the rights of the current account.
 * </p>
 *
 * @see AnswerWrapper
 */
final class InfrastructureAgent {

	/**
	 * One run of an agent on a text.
	 */
	@FunctionalInterface
	interface Invocation {

		/**
		 * Runs the agent.
		 *
		 * @param agentName
		 *        The technical name of the agent.
		 * @param text
		 *        What it gets as the message of the user.
		 * @param cancellationToken
		 *        Stops the run.
		 * @return What it answered; blank when its model failed.
		 */
		String run(String agentName, String text, CancellationToken cancellationToken);
	}

	private InfrastructureAgent() {
		// Static utility.
	}

	/**
	 * Whether the acting account knows the agent: a stored agent it may not read is unknown to it,
	 * as in the run itself.
	 */
	static boolean exists(String name) {
		return AgentDefinitionQuery.getInstance()
			.findAgentByName(name, ModelSecurity.forAccount(TLContext.currentUser())) != null;
	}

	/**
	 * The {@link Invocation} whose runs are booked under the given scope: only the feature the agent
	 * works for knows what its requests are made for.
	 *
	 * @see #run(String, String, CancellationToken, UsageScope)
	 */
	static Invocation bookedOn(UsageScope usageScope) {
		return (agentName, text, cancellationToken) -> run(agentName, text, cancellationToken, usageScope);
	}

	/**
	 * Runs the agent on the calling thread, see {@link Invocation#run}.
	 *
	 * @param usageScope
	 *        What the requests of the run are booked on. A conversation it names is one the run works
	 *        for; the run gets no access to it.
	 * @throws com.top_logic.ai.core.security.ToolSecurityException
	 *         If the account may not use what the agent runs with, the model or an MCP server.
	 * @throws com.top_logic.ai.core.limits.RunLimitExceededException
	 *         If the account has reached a limit of the installation.
	 */
	static String run(String agentName, String text, CancellationToken cancellationToken,
			UsageScope usageScope) {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(),
			List.of(new TextContent(text))));

		ConversationLog ephemeralLog = new ConversationLog();
		ConversationLogListener logListener = new ConversationLogListener(ephemeralLog);
		TaskStore taskStore = new TaskStore();
		UserInteractionStore interactionStore = new UserInteractionStore();
		try (TransactionScope transaction = new TransactionScope(cancellationToken);
				AgentEnvironment environment = AgentEnvironment.open(logListener, taskStore,
					interactionStore, Collections.synchronizedSet(new LinkedHashSet<>()),
					cancellationToken)) {
			// withoutAgentChoice: the user did not pick this agent and cannot pick another. The agent
			// allowlist decides which persona answers them, and this agent never answers - it works on
			// a text for them. Gating it would make an administrator grant an agent the picker
			// deliberately hides, and the function would break for every restricted role with nothing
			// on screen to say why. Everything else about this run stays decided.
			ToolContext context = new ToolContext(
				RunSecurity.contextFor(
					new RunPrincipal(TLContext.currentUser(), RunEntryPoint.INTERNAL, false))
					.withoutAgentChoice(),
				ApprovalCallback.AUTO_APPROVE, transaction, cancellationToken).withUsageScope(usageScope);
			return AgentRunner.run(agentName, conversation, null, context, environment.logListener(),
				null, ephemeralLog, null, null).response();
		}
	}

}
