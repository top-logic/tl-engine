/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.List;

import com.top_logic.ai.core.message.Message;

/**
 * What one run sends as its system prompt and as the context of its turn.
 *
 * @param systemPrompt
 *        The system prompt, without the standing rule the agent loop appends.
 * @param situation
 *        The part of the system prompt that states the situation: the instructions by subject type,
 *        if any, and the {@code <environment>} block.
 * @param turnContext
 *        The {@link TurnContext} block of the turn; empty for none.
 * @param conversation
 *        The prompt of the conversation the run continues; <code>null</code> for a run that is a
 *        conversation of its own.
 * @param changed
 *        Whether {@link #conversation()} has to be stored.
 */
public record RunPrompt(String systemPrompt, String situation, String turnContext,
		ConversationPrompt conversation, boolean changed) {

	/**
	 * Composes the prompt of a run that is a conversation of its own.
	 *
	 * @param composed
	 *        The agent's prompt with everything generated for the run except the environment.
	 * @param instructions
	 *        The instructions by subject type, possibly empty.
	 * @param facts
	 *        Everything the host stated about the run.
	 */
	public static RunPrompt single(RunEnvironment environment, String composed, String instructions,
			List<EnvironmentFact> facts) {
		return new RunPrompt(environment.apply(composed, instructions), environment.situationText(instructions),
			TurnContext.compose(facts, RunFactsBinding.turnNumber()), null, false);
	}

	/**
	 * The prompt of a run that continues a conversation, or starts one that can be continued.
	 *
	 * <p>
	 * Uses the stored prompt of the conversation if it {@link ConversationPrompt#belongsTo belongs}
	 * to the agent and the account of the run. Otherwise the prompt is composed and
	 * {@link ConversationPrompt#replacing replaces} the stored one.
	 * </p>
	 *
	 * @param stored
	 *        The stored prompt of the conversation; <code>null</code> for none.
	 * @param history
	 *        The messages of the conversation.
	 * @param agent
	 *        The name of the agent.
	 * @param account
	 *        The ID of the account the run acts for; empty for none.
	 */
	public static RunPrompt continued(ConversationPrompt stored, List<Message> history, String agent, String account,
			RunEnvironment environment, String composed, String instructions, List<EnvironmentFact> facts) {
		ConversationPrompt prompt = stored != null && stored.belongsTo(agent, account) ? stored
			: ConversationPrompt.create(agent, account, environment.apply(composed, instructions),
				environment.situationText(instructions), environment.placeholders(composed), environment.situation())
				.replacing(stored, history);
		ConversationPrompt noted = prompt.noting(environment.situation());
		return new RunPrompt(noted.systemPrompt(), noted.situation(),
			TurnContext.compose(facts, noted.toState(environment.situation()), RunFactsBinding.turnNumber()),
			noted, noted != stored);
	}
}
