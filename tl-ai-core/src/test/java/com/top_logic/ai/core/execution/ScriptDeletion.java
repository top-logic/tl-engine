/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;

/**
 * Deletes a session past the {@link AgentExecutionStore}, as an application does with TL-Script.
 */
public class ScriptDeletion {

	private static final int MAX_ATTEMPTS = 10;

	/**
	 * Deletes the given session with TL-Script and commits.
	 *
	 * <p>
	 * A deletion that conflicts with what a live run records at the same moment is tried again.
	 * </p>
	 */
	public static void delete(AgentSession session) {
		ThreadContext.inSystemContext(ScriptDeletion.class, () -> tryDelete(session));
	}

	private static void tryDelete(AgentSession session) {
		HistoryUtils.updateSessionRevision();
		for (int attempt = 1; session.tValid(); attempt++) {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				TLScriptExecutor.compile("x -> $x.delete()").execute(session);
				tx.commit();
			} catch (KnowledgeBaseException ex) {
				if (attempt == MAX_ATTEMPTS) {
					throw ex;
				}
			}
			HistoryUtils.updateSessionRevision();
		}
	}
}
