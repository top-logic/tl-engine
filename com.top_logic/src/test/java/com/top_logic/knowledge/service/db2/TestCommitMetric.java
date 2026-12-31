/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import test.com.top_logic.basic.ExpectedFailure;
import test.com.top_logic.basic.ReflectionUtils;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.Committable;
import com.top_logic.knowledge.service.CommittableAdapter;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseUIException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.merge.MergeConflictException;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that the commits of a {@link DBKnowledgeBase} are measured, see {@link CommitMetric}.
 */
@SuppressWarnings("javadoc")
public class TestCommitMetric extends AbstractDBKnowledgeBaseTest {

	private static final String COMMIT_WARN_TIME = "commitWarnTime";

	private static final String CONTEXT_FACTORY = "_dbContextFactory";

	private SimpleMeterRegistry _metrics;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_metrics = new SimpleMeterRegistry();
		Metrics.addRegistry(_metrics);
	}

	@Override
	protected void tearDown() throws Exception {
		Metrics.removeRegistry(_metrics);
		_metrics.close();
		super.tearDown();
	}

	public void testSuccess() throws Exception {
		Transaction tx = begin();
		newB("b1");
		// A nested transaction is no commit of its own.
		Transaction nested = begin();
		newB("b2");
		nested.commit();
		tx.commit();
		assertCounts(1, 0, 0, 0);

		// Without changes.
		begin().commit();
		assertCounts(1, 0, 0, 0);

		// Without commit.
		Transaction rolledBack = begin();
		newB("b3");
		rolledBack.rollback();
		assertCounts(1, 0, 0, 0);
	}

	public void testError() throws Exception {
		Transaction tx = begin();
		newB("b1");
		kb().addCommittable(failingCommittable());
		try {
			tx.commit();
			fail("Commit must fail.");
		} catch (KnowledgeBaseException ex) {
			// Expected.
		}
		assertCounts(0, 0, 0, 1);
	}

	/** A commit refused with a message to the user is no failure of the database. */
	public void testRejected() throws Exception {
		Transaction tx = begin();
		newB("b1");
		kb().addCommittable(new CommittableAdapter() {
			@Override
			public boolean prepare(CommitContext context) {
				throw new TopLogicException(ResKey.text("Constraint violated."));
			}
		});
		try {
			tx.commit();
			fail("Commit must fail.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertCounts(0, 0, 1, 0);
	}

	/** A message to the user about an internal problem is an error. */
	public void testMessageWithTechnicalCause() throws Exception {
		Transaction tx = begin();
		newB("b1");
		kb().addCommittable(new CommittableAdapter() {
			@Override
			public boolean prepare(CommitContext context) {
				throw new TopLogicException(ResKey.text("Storing failed."), new ExpectedFailure("Disk full."));
			}
		});
		try {
			tx.commit();
			fail("Commit must fail.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertCounts(0, 0, 0, 1);
	}

	/** Deleting an object that is still in use is refused. */
	public void testVeto() throws Exception {
		Transaction creation = begin();
		KnowledgeObject target = newD("d1");
		KnowledgeObject source = kb().createKnowledgeObject(E_NAME);
		setA1(source, "e1");
		source.setAttributeValue(REFERENCE_VETO_POLICY_NAME, target);
		creation.commit();
		assertCounts(1, 0, 0, 0);

		Transaction tx = begin();
		target.delete();
		try {
			tx.commit();
			fail("Commit must fail.");
		} catch (KnowledgeBaseUIException ex) {
			// Expected.
		}
		assertCounts(1, 0, 1, 0);
	}

	/** A failure after the changes are stored does not count the commit a second time. */
	public void testFailureAfterCommit() throws Exception {
		Object formerFactory = ReflectionUtils.getValue(kb(), CONTEXT_FACTORY);
		ReflectionUtils.setValue(kb(), CONTEXT_FACTORY, new DBContextFactory() {
			@Override
			public DBContext createContext(DBKnowledgeBase kb, String updater) {
				return new DefaultDBContext(kb, updater) {
					private boolean _failed;

					@Override
					protected void cleanup() {
						super.cleanup();
						if (!_failed) {
							_failed = true;
							throw new ExpectedFailure("Failing cleanup.");
						}
					}
				};
			}
		});
		try {
			Transaction tx = begin();
			newB("b1");
			try {
				tx.commit();
				fail("Commit must fail.");
			} catch (KnowledgeBaseException ex) {
				// Expected.
			}
		} finally {
			ReflectionUtils.setValue(kb(), CONTEXT_FACTORY, formerFactory);
		}
		assertCounts(1, 0, 0, 0);
	}

	public void testConflict() throws Throwable {
		Transaction creation = begin();
		KnowledgeObject b1 = newB("b1");
		creation.commit();
		assertCounts(1, 0, 0, 0);

		Transaction tx = begin();
		b1.setAttributeValue(A1_NAME, "change");
		inParallel(() -> {
			Transaction other = begin();
			b1.setAttributeValue(A1_NAME, "concurrent change");
			other.commit();
		}).check();
		try {
			tx.commit();
			fail("Commit must fail.");
		} catch (KnowledgeBaseException ex) {
			// Expected.
		}
		assertCounts(2, 1, 0, 0);
		tx.rollback();
	}

	/** A conflict is counted once, also if the commit is tried again without a rollback. */
	@SuppressWarnings("deprecation")
	public void testRepeatedConflict() throws Throwable {
		Transaction creation = begin();
		KnowledgeObject b1 = newB("b1");
		creation.commit();

		kb().begin();
		b1.setAttributeValue(A1_NAME, "change");
		inParallel(() -> {
			Transaction other = begin();
			b1.setAttributeValue(A1_NAME, "concurrent change");
			other.commit();
		}).check();
		// The conflict is already known before the commit, which leaves the transaction open.
		try {
			HistoryUtils.updateSessionRevision();
			fail("Conflict expected.");
		} catch (MergeConflictException ex) {
			// Expected.
		}
		assertFalse(kb().commit());
		assertCounts(2, 1, 0, 0);
		assertFalse(kb().commit());
		assertCounts(2, 1, 0, 0);
		kb().rollback();
	}

	/** A failed commit that took too long is logged. */
	public void testLongRunningFailedCommitIsLogged() throws Exception {
		CollectingLogListener warnings = new CollectingLogListener(EnumSet.of(Level.WARN), false);
		Object formerTime = ReflectionUtils.getValue(kb(), COMMIT_WARN_TIME);
		ReflectionUtils.setValue(kb(), COMMIT_WARN_TIME, -1L);
		warnings.activate();
		try {
			testError();
		} finally {
			warnings.deactivate();
			ReflectionUtils.setValue(kb(), COMMIT_WARN_TIME, formerTime);
		}
		List<LogEntry> entries = warnings.getLogEntries();
		assertTrue("Not logged: " + entries, entries.stream()
			.anyMatch(entry -> entry.getMessage().startsWith("Long running failed commit")));
	}

	private static Committable failingCommittable() {
		return new CommittableAdapter() {
			@Override
			public boolean prepare(CommitContext context) {
				throw new ExpectedFailure("Failing commit.");
			}
		};
	}

	private void assertCounts(int success, int conflict, int rejected, int error) {
		assertEquals("Success", success, count(CommitMetric.SUCCESS));
		assertEquals("Conflict", conflict, count(CommitMetric.CONFLICT));
		assertEquals("Rejected", rejected, count(CommitMetric.REJECTED));
		assertEquals("Error", error, count(CommitMetric.ERROR));
	}

	private long count(CommitMetric result) {
		return _metrics.find(CommitMetric.NAME).tag(CommitMetric.RESULT_TAG, result.name().toLowerCase(Locale.ROOT))
			.timers().stream().mapToLong(timer -> timer.count()).sum();
	}

	public static Test suite() {
		return suite(TestCommitMetric.class);
	}

}
