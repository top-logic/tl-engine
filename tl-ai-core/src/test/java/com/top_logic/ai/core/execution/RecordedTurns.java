/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.time.Instant;
import java.util.List;

import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;

/**
 * Turns for tests that record a run through the {@link AgentExecutionStore}, and the turns a
 * recorded run holds.
 */
public final class RecordedTurns {

	/** When the turns of {@link #answering(String, String)} start. */
	public static final Instant START = Instant.parse("2026-09-30T08:00:00Z");

	private RecordedTurns() {
		// Static helpers.
	}

	/**
	 * The turns of a run of one turn that answered the given question with the given text.
	 */
	public static List<PersistedTurn> answering(String question, String answer) {
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn("turn-1", START);
		turn.setUserParts(List.of(new Part.TextPart("question", START, question)));
		turn.addAssistantPart(new Part.TextPart("answer", START.plusSeconds(1), answer));
		return ConversationLogSerializer.toDtos(log.turns());
	}

	/**
	 * The recorded turns of the given run, as a reopened chat reads them.
	 */
	public static List<Turn> of(AgentExecution execution) {
		return ConversationLogSerializer.fromDtos(AgentExecutionStore.getInstance().readTurns(execution)).turns();
	}
}
