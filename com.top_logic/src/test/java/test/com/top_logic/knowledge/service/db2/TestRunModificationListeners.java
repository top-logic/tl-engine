/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;

import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.DryRun.SkippedCall;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.knowledge.service.event.ModificationListener;
import com.top_logic.knowledge.service.event.PendingChanges;

/**
 * Test case for {@link KnowledgeBase#runModificationListeners()}.
 */
@SuppressWarnings("javadoc")
public class TestRunModificationListeners extends AbstractDBKnowledgeBaseTest {

	private RecordingListener _listener;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_listener = new RecordingListener();
		kb().addModificationListener(_listener);
	}

	@Override
	protected void tearDown() throws Exception {
		kb().removeModificationListener(_listener);
		_listener = null;
		super.tearDown();
	}

	public void testCommitWithoutEarlyRun() throws Throwable {
		Transaction tx = begin();
		KnowledgeObject b1 = newB("b1");
		commit(tx);

		assertEquals(1, _listener._calls.size());
		assertCall(0, set(b1.tId()), set(), null);
		assertEquals("No state is recorded in the commit.", 0, _listener._recorded);
	}

	public void testNoFurtherCallWithoutFurtherChange() throws Throwable {
		Transaction tx = begin();
		KnowledgeObject b1 = newB("b1");
		assertFalse(kb().isCreationReported(b1));

		kb().runModificationListeners();
		assertEquals(1, _listener._calls.size());
		assertCall(0, set(b1.tId()), set(), null);
		assertTrue(kb().isCreationReported(b1));

		kb().runModificationListeners();
		commit(tx);
		assertEquals(1, _listener._calls.size());
	}

	public void testFurtherChange() throws Throwable {
		Transaction tx = begin();
		KnowledgeObject b1 = newB("b1");
		kb().runModificationListeners();
		KnowledgeObject b2 = newB("b2");
		commit(tx);

		assertEquals(2, _listener._calls.size());
		assertCall(1, set(b1.tId(), b2.tId()), set(b1.tId()), 1);

		// Nothing is left for the next transaction.
		Transaction tx2 = begin();
		KnowledgeObject b3 = newB("b3");
		commit(tx2);
		assertEquals(3, _listener._calls.size());
		assertCall(2, set(b3.tId()), set(), null);
	}

	public void testItemCreatedByReactionIsReported() throws Throwable {
		List<KnowledgeObject> implicit = new ArrayList<>();
		_listener._reaction = actions -> implicit.add(newB("implicit"));

		Transaction tx = begin();
		KnowledgeObject b1 = newB("b1");
		kb().runModificationListeners();
		assertEquals(1, implicit.size());
		_listener._reaction = null;

		setA2(b1, "a2");
		commit(tx);
		assertCall(1, set(b1.tId(), implicit.get(0).tId()), set(b1.tId(), implicit.get(0).tId()), 1);
	}

	/**
	 * After {@link KnowledgeBase#concealReactions()}, the object and the value of a reaction are concealed
	 * until the commit, but neither from the reactions, nor from the listeners of the commit.
	 */
	public void testConcealReactions() throws Throwable {
		List<KnowledgeObject> implicit = new ArrayList<>();
		List<Object> seenByReaction = new ArrayList<>();

		Transaction tx = begin();
		kb().concealReactions();
		KnowledgeObject b1 = newB("b1");
		_listener._reaction = actions -> {
			if (implicit.isEmpty()) {
				implicit.add(newB("implicit"));
				kb().notifyValueChange(b1, "a2", true);
			}
			seenByReaction.add(kb().isConcealed(implicit.get(0)));
			seenByReaction.add(kb().getConcealedValues(b1));
		};
		kb().runModificationListeners();

		assertTrue(kb().isConcealed(implicit.get(0)));
		assertFalse(kb().isConcealed(b1));
		assertEquals(Set.of("a2"), kb().getConcealedValues(b1));

		// Something of the value is left.
		kb().notifyValueChange(b1, "a2", false);
		assertEquals(Set.of("a2"), kb().getConcealedValues(b1));
		kb().notifyValueChange(b1, "a2", true);
		assertEquals(Set.of(), kb().getConcealedValues(b1));

		setA2(b1, "a2");
		commit(tx);
		assertEquals(list(false, Set.of(), false, Set.of()), seenByReaction);
		assertFalse(kb().isConcealed(implicit.get(0)));

		// The next transaction conceals nothing.
		implicit.clear();
		Transaction tx2 = begin();
		newB("b2");
		kb().runModificationListeners();
		assertFalse(kb().isConcealed(implicit.get(0)));
		assertEquals(Set.of(), kb().getConcealedValues(b1));
		rollback(tx2);
	}

	public void testAfterCommitActionExecutedOnce() throws Throwable {
		List<String> executions = new ArrayList<>();
		_listener._reaction = actions -> actions.afterCommit(changes -> executions.add("x"));

		Transaction tx = begin();
		newB("b1");
		kb().runModificationListeners();
		kb().runModificationListeners();
		assertEquals("Action executed before the commit.", 0, executions.size());
		commit(tx);
		assertEquals(1, executions.size());
	}

	public void testAfterCommitActionDroppedOnRollback() throws Throwable {
		List<String> executions = new ArrayList<>();
		_listener._reaction = actions -> actions.afterCommit(changes -> executions.add("x"));

		Transaction tx = begin();
		newB("b1");
		kb().runModificationListeners();
		rollback(tx);
		_listener._reaction = null;

		Transaction tx2 = begin();
		KnowledgeObject b2 = newB("b2");
		commit(tx2);
		assertEquals(0, executions.size());
		assertEquals(2, _listener._calls.size());
		assertCall(1, set(b2.tId()), set(), null);
	}

	/**
	 * What a handler defers to the time after the commit is never executed in a {@link DryRun}, also
	 * if the script under test commits a transaction of its own.
	 */
	public void testAfterCommitActionNotExecutedInDryRun() throws Throwable {
		List<String> executions = new ArrayList<>();
		_listener._reaction = actions -> actions.afterCommit(changes -> executions.add("x"));

		DryRun dryRun = new DryRun();
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(dryRun)) {
			Transaction tx = begin();
			newB("b1");
			Transaction nested = begin();
			newB("b2");
			commit(nested);
			kb().runModificationListeners();
			rollback(tx);
		}
		_listener._reaction = null;

		Transaction tx2 = begin();
		newB("b3");
		commit(tx2);
		assertEquals(List.of(), executions);
	}

	/**
	 * A listener is passed values independent of the rights of the user, therefore a {@link DryRun}
	 * does not tell the arguments of the operations it skips.
	 */
	public void testDryRunHidesArgumentsOfListeners() throws Throwable {
		Transaction setup = begin();
		KnowledgeObject b1 = newB("b1");
		commit(setup);

		DryRun dryRun = new DryRun();
		_listener._reaction = actions -> dryRun.skip("change", List.of("x"));
		_listener._deletionReaction = actions -> dryRun.skip("delete", List.of("x"));

		Transaction tx = begin();
		newB("b2");
		kb().runModificationListeners();
		kb().delete(b1);
		dryRun.skip("user", List.of("x"));
		rollback(tx);

		assertEquals(List.of(
			new SkippedCall("change", false, List.of()),
			new SkippedCall("delete", false, List.of()),
			new SkippedCall("user", true, List.of("x"))), dryRun.getSkippedCalls());
	}

	public void testNestedTransaction() throws Throwable {
		Transaction tx = begin();
		KnowledgeObject b1 = newB("b1");
		Transaction nested = begin();
		KnowledgeObject b2 = newB("b2");
		kb().runModificationListeners();
		assertCall(0, set(b1.tId(), b2.tId()), set(), null);
		commit(nested);

		assertTrue(kb().isCreationReported(b1));
		commit(tx);
		assertEquals(1, _listener._calls.size());
	}

	public void testNestedRollback() throws Throwable {
		Transaction tx = begin();
		newB("b1");
		Transaction nested = begin();
		newB("b2");
		kb().runModificationListeners();
		rollback(nested);

		// The rollback of a nested transaction invalidates the outer one.
		commit(tx, true);
		assertEquals(1, _listener._calls.size());

		Transaction tx2 = begin();
		KnowledgeObject b3 = newB("b3");
		commit(tx2);
		assertCall(1, set(b3.tId()), set(), null);
	}

	/**
	 * The listeners also see that everything they have reacted to has been undone.
	 */
	public void testReportedCreationUndone() throws Throwable {
		Transaction tx = begin();
		KnowledgeObject b1 = newB("b1");
		kb().runModificationListeners();
		b1.delete();
		commit(tx);

		assertEquals(2, _listener._calls.size());
		assertCall(1, set(), set(), 1);
		assertNull("Nothing to store.", tx.getCommitRevision());
	}

	public void testNoReactionToReaction() throws Throwable {
		_listener._reaction = actions -> {
			newB("implicit");
			kb().runModificationListeners();
		};
		Transaction tx = begin();
		newB("b1");
		kb().runModificationListeners();
		commit(tx);
		assertEquals(1, _listener._calls.size());

		Transaction tx2 = begin();
		newB("b2");
		commit(tx2);
		assertEquals(2, _listener._calls.size());
	}

	public void testFailureInvalidatesTransaction() throws Throwable {
		_listener._reaction = actions -> {
			throw new IllegalArgumentException("Expected failure of a reaction.");
		};
		Transaction tx = begin();
		KnowledgeObject b1 = newB("b1");
		try {
			kb().runModificationListeners();
			fail("Failure of the listener must be passed to the caller.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
		_listener._reaction = null;
		commit(tx, true);
		assertFalse(b1.isAlive());
	}

	public void testWithoutTransaction() {
		try {
			kb().runModificationListeners();
			fail("Must not be called without a transaction.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
	}

	public void testWithoutChanges() throws Throwable {
		Transaction tx = begin();
		kb().runModificationListeners();
		commit(tx);
		assertEquals(0, _listener._calls.size());
	}

	private void assertCall(int index, Set<?> created, Set<?> reported, Object state) {
		assertEquals(new Call(created, reported, state), _listener._calls.get(index));
	}

	/**
	 * The {@link PendingChanges} of a call of the {@link RecordingListener}.
	 */
	record Call(Set<?> created, Set<?> reported, Object state) {
		// Pure data.
	}

	/**
	 * Reaction of the {@link RecordingListener}.
	 */
	interface Reaction {
		void execute(CommitActions actions) throws Exception;
	}

	/**
	 * {@link ModificationListener} recording its calls and the number of calls as its state.
	 */
	private static class RecordingListener implements ModificationListener {

		final List<Call> _calls = new ArrayList<>();

		Reaction _reaction;

		Reaction _deletionReaction;

		int _recorded;

		@Override
		public Modification createModification(KnowledgeBase kb, CommitActions commitActions, PendingChanges changes) {
			Set<ObjectKey> created = Set.copyOf(changes.getCreated().keySet());
			_calls.add(new Call(created,
				created.stream().filter(changes::isReported).collect(Collectors.toSet()),
				changes.getReportedState(this)));
			return toModification(_reaction, commitActions);
		}

		private static Modification toModification(Reaction reaction, CommitActions commitActions) {
			if (reaction == null) {
				return Modification.NONE;
			}
			return () -> {
				try {
					reaction.execute(commitActions);
				} catch (RuntimeException ex) {
					throw ex;
				} catch (Exception ex) {
					throw new RuntimeException(ex);
				}
			};
		}

		@Override
		public Object recordState(KnowledgeBase kb, PendingChanges changes) {
			assertTrue(changes.getCreated().keySet().stream().allMatch(changes::isReported));
			return ++_recorded;
		}

		@Override
		public Modification notifyUpcomingDeletion(KnowledgeBase kb, CommitActions commitActions, KnowledgeItem item) {
			return toModification(_deletionReaction, commitActions);
		}
	}

	public static Test suite() {
		return suite(TestRunModificationListeners.class);
	}

}
