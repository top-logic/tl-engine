/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import static com.top_logic.element.knowledge.search.ElementExpressionFactory.*;
import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.model.TLProperty;

/**
 * Deletes the sessions of background and script runs whose last activity is older than the configured
 * retention time.
 *
 * <p>
 * A {@link SessionKind#CHAT} belongs to its user and is never deleted here.
 * </p>
 *
 * @see AgentExecutionStore.Config#getRunRetentionDays()
 */
final class SessionRetention {

	/** The kinds of sessions that expire. */
	private static final List<SessionKind> EXPIRING_KINDS = List.of(SessionKind.BACKGROUND, SessionKind.SCRIPT);

	private final AgentExecutionStore _store;

	private final int _retentionDays;

	/**
	 * Creates a {@link SessionRetention}.
	 *
	 * @param store
	 *        The store that deletes the sessions.
	 * @param retentionDays
	 *        See {@link AgentExecutionStore.Config#getRunRetentionDays()}.
	 */
	SessionRetention(AgentExecutionStore store, int retentionDays) {
		_store = store;
		_retentionDays = retentionDays;
	}

	/**
	 * Deletes the expired sessions that are not {@link AgentExecutionStore#isInUse(AgentSession) in
	 * use}.
	 *
	 * <p>
	 * Each session is deleted in a transaction of its own, so that the writes of the runs get between.
	 * A session that cannot be deleted is logged and does not keep the others from being deleted. One
	 * that another node of the cluster deletes at the same time is no error.
	 * </p>
	 *
	 * @param now
	 *        The time the age of a session is measured at.
	 * @return How many sessions were deleted.
	 */
	int deleteExpired(Date now) {
		if (_retentionDays <= 0) {
			return 0;
		}
		Date limit = new Date(now.getTime() - Duration.ofDays(_retentionDays).toMillis());
		int deleted = 0;
		for (AgentSession session : ThreadContext.inSystemContext(SessionRetention.class, () -> findExpired(limit))) {
			if (!_store.isAcceptingWrites()) {
				// The application shuts down. The next cleanup deletes the others.
				break;
			}
			try {
				if (ThreadContext.inSystemContext(SessionRetention.class, () -> deleteIfUnused(session, limit))) {
					deleted++;
				}
			} catch (RuntimeException ex) {
				Logger.warn("Could not delete the expired agent session " + session.tId() + ": " + ex.getMessage(), ex,
					SessionRetention.class);
			}
		}
		return deleted;
	}

	/** Decides anew at the time of the deletion, because the session may have been used since the search. */
	private Boolean deleteIfUnused(AgentSession session, Date limit) {
		return Boolean.valueOf(_store.deleteSession(session,
			current -> lastActivity(current).before(limit) && !_store.isInUse(current)));
	}

	private static Date lastActivity(AgentSession session) {
		Date lastUpdated = session.getLastUpdated();
		return lastUpdated != null ? lastUpdated : session.getCreatedAt();
	}

	/**
	 * The sessions of the {@link #EXPIRING_KINDS} without activity since the given time.
	 *
	 * <p>
	 * The database decides, so no other session is loaded.
	 * </p>
	 */
	static List<AgentSession> findExpired(Date limit) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		List<AgentSession> result = new ArrayList<>();
		AttributeOperations.typesByTableName(TlAiExecutionFactory.getAgentSessionType()).forEach((name, types) -> {
			MOClass table = (MOClass) kb.getMORepository().getType(name);
			result.addAll(kb.search(queryResolved(
				filter(AttributeOperations.tableQuery(table, types), and(hasExpiringKind(), isInactive(table, limit))),
				AgentSession.class)));
		});
		return result;
	}

	private static Expression hasExpiringKind() {
		return hasReferenceTo(TlAiExecutionFactory.getKindAgentSessionAttr(),
			EXPIRING_KINDS.stream().map(kind -> (Wrapper) AgentExecutionStore.kindClassifier(kind)).toList());
	}

	/** {@link #lastActivity(AgentSession)} is before the given time. */
	private static Expression isInactive(MOClass table, Date limit) {
		TLProperty lastUpdated = TlAiExecutionFactory.getLastUpdatedAgentSessionAttr();
		TLProperty createdAt = TlAiExecutionFactory.getCreatedAtAgentSessionAttr();
		return or(
			AttributeOperations.compareStored(table, lastUpdated, ExpressionFactory::lt, limit),
			and(
				isNull(AttributeOperations.storedValue(table, lastUpdated, MOPrimitive.LONG)),
				AttributeOperations.compareStored(table, createdAt, ExpressionFactory::lt, limit)));
	}

	/**
	 * {@link #deleteExpired(Date)} as a periodic task: the number of deleted sessions and a failure are
	 * logged.
	 */
	void deleteExpiredQuietly() {
		try {
			int deleted = deleteExpired(new Date());
			if (deleted > 0) {
				Logger.info("Deleted " + deleted + " sessions of background and script runs older than "
					+ _retentionDays + " days.", SessionRetention.class);
			}
		} catch (RuntimeException ex) {
			Logger.warn("Could not delete the expired agent sessions: " + ex.getMessage(), ex, SessionRetention.class);
		}
	}

}
