/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.history;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.model.TLObject;

/**
 * Runs for tests that need a chat with recorded turns: each records one answered turn through the
 * {@link AgentExecutionStore}, as a finished run does.
 */
public final class RecordedChatRuns {

	private RecordedChatRuns() {
		// Static helpers.
	}

	/**
	 * Records a finished run of one turn in the given chat.
	 *
	 * @param chat
	 *        The chat, a {@code tl.ai.execution:AgentSession}.
	 * @param parent
	 *        The run that started this one as its subagent; <code>null</code> for a run of the chat
	 *        itself.
	 * @param question
	 *        What the user asked.
	 * @param answer
	 *        What the agent answered.
	 * @param usage
	 *        What the run spent.
	 * @return The recorded run, visible to the calling thread.
	 */
	public static AgentExecution recordAnswer(TLObject chat, AgentExecution parent, String question, String answer,
			TokenUsage usage) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution run = store.beginExecution((AgentSession) chat, "run-" + UUID.randomUUID(), "Albert",
			"model", null, parent);
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), question)));
		turn.addAssistantPart(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), answer));
		log.completeTurn();
		store.finishExecution(run, ExecutionStatus.COMPLETE, StopReason.COMPLETE, null, usage,
			ConversationLogSerializer.toDtos(log.turns()));
		HistoryUtils.updateSessionRevision();
		return run;
	}
}
