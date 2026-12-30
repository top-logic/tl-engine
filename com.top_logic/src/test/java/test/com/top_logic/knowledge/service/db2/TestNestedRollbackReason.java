/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.util.Arrays;
import java.util.function.Consumer;

import junit.framework.Test;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.FailedTransactionException;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.I18NConstants;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.knowledge.service.event.ModificationListener;
import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that the commit of a transaction reports why a transaction nested in it was rolled back.
 */
public class TestNestedRollbackReason extends AbstractDBKnowledgeBaseTest {

	private static final ResKey STEP = I18NConstants.HISTORY_COMPACTED;

	private static final ResKey REASON = com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED;

	/**
	 * The message given to the rollback is the message of the failed commit. The place of the rollback
	 * is its cause, with the same message.
	 */
	public void testReasonOfRollback() {
		KnowledgeBaseException failure = failedCommit(nested -> nested.rollback(REASON, null));

		assertReason(failure);
		assertFalse("A refusal is no internal error.", ErrorReporting.isInternalError(failure));

		TopLogicException place = (TopLogicException) failure.getCause();
		assertEquals(((FailedTransactionException) failure).getErrorKey(), place.getErrorKey());
		assertTrue("The cause shows who rolled back.", Arrays.stream(place.getStackTrace())
			.anyMatch(frame -> frame.getMethodName().contains("testReasonOfRollback")));
	}

	/**
	 * A summary around the failed commit, as a command creates it, is no internal error either.
	 */
	public void testSummaryOfRefusal() {
		KnowledgeBaseException refused = failedCommit(nested -> nested.rollback(REASON, null));
		assertEquals(ErrorSeverity.ERROR, new TopLogicException(STEP, refused).getSeverity());

		KnowledgeBaseException failed =
			failedCommit(nested -> nested.rollback(REASON, new NullPointerException("internal")));
		assertReason(failed);
		assertTrue(ErrorReporting.isInternalError(failed));
		assertEquals(ErrorSeverity.SYSTEM_FAILURE, new TopLogicException(STEP, failed).getSeverity());
	}

	/**
	 * A cause without a message gives the reason.
	 */
	public void testReasonOfCause() {
		assertReason(failedCommit(nested -> nested.rollback(null, new TopLogicException(REASON))));
	}

	/**
	 * Without any reason, the message names the step only, and the failure is an internal error.
	 */
	public void testNoReason() {
		KnowledgeBaseException failure = failedCommit(Transaction::rollback);

		assertEquals(I18NConstants.NESTED_TRANSACTION_ROLLED_BACK__COMMIT.fill(STEP), ExceptionUtil.reasonKey(failure));
		assertTrue(ErrorReporting.isInternalError(failure));
	}

	/**
	 * The reason passes through a transaction that is rolled back only because of the one nested in it.
	 */
	public void testReasonOfInnermostRollback() {
		assertReason(failedCommit(nested -> {
			begin(STEP).rollback(REASON, null);
			nested.rollback();
		}));
	}

	/**
	 * The first reason is kept.
	 */
	public void testFirstReason() {
		assertReason(failedCommit(nested -> {
			begin(STEP).rollback(REASON, null);
			begin(STEP).rollback(I18NConstants.REACTION_TO_CHANGES_FAILED, null);
			nested.rollback();
		}));
	}

	/**
	 * The reason replaces the general message about a failed reaction to the changes.
	 */
	public void testReasonAfterFailedReaction() {
		ModificationListener listener = new ModificationListener() {
			@Override
			public Modification createModification(KnowledgeBase kb, CommitActions commitActions,
					PendingChanges changes) {
				return () -> {
					throw new IllegalStateException("internal");
				};
			}

			@Override
			public Modification notifyUpcomingDeletion(KnowledgeBase kb, CommitActions commitActions,
					KnowledgeItem item) {
				return Modification.NONE;
			}
		};
		kb().addModificationListener(listener);
		try {
			assertReason(failedCommit(nested -> {
				runReactions();
				nested.rollback(REASON, null);
			}));

			KnowledgeBaseException failure = failedCommit(nested -> {
				runReactions();
				nested.rollback();
			});
			assertEquals(I18NConstants.REACTION_TO_CHANGES_FAILED, ExceptionUtil.reasonKey(failure));
			assertTrue(ErrorReporting.isInternalError(failure));
		} finally {
			kb().removeModificationListener(listener);
		}
	}

	private void runReactions() {
		try {
			newB("b");
			kb().runModificationListeners();
			fail("The reaction fails.");
		} catch (Exception expected) {
			// The transaction has failed.
		}
	}

	private static void assertReason(KnowledgeBaseException failure) {
		ResKey expected = I18NConstants.NESTED_TRANSACTION_ROLLED_BACK__COMMIT_REASON.fill(STEP, REASON);
		assertEquals(expected, ExceptionUtil.reasonKey(failure));
	}

	/** The failure of the commit after the given operation on a nested transaction. */
	private KnowledgeBaseException failedCommit(Consumer<Transaction> operation) {
		try (Transaction outer = begin(I18NConstants.HISTORY_COMPACTED)) {
			operation.accept(begin(STEP));
			outer.commit();
		} catch (KnowledgeBaseException ex) {
			return ex;
		}
		fail("The commit must fail after the rollback of a nested transaction.");
		return null;
	}

	/** The suite of tests. */
	public static Test suite() {
		return suite(TestNestedRollbackReason.class);
	}

}
