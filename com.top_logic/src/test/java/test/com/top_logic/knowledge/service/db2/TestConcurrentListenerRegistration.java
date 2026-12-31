/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import junit.framework.Test;

import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.service.event.CommitChecker;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.knowledge.service.event.ModificationListener;
import com.top_logic.knowledge.service.event.PendingChanges;

/**
 * Test case for adding and removing listeners of a {@link KnowledgeBase} in one thread, while
 * another thread commits.
 */
@SuppressWarnings("javadoc")
public class TestConcurrentListenerRegistration extends AbstractDBKnowledgeBaseTest {

	/** Number of transactions committed while another thread adds and removes a listener. */
	private static final int COMMITS = 200;

	/** Number of threads adding the same listener. */
	private static final int THREADS = 4;

	/** Time in seconds after which a test gives up waiting for another thread. */
	private static final int TIMEOUT = 20;

	/** The calls of all {@link Probe}s in their order, all made by the committing test thread. */
	private final List<Call> _calls = new ArrayList<>();

	private final List<Probe> _probes = new ArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		for (Probe probe : _probes) {
			kb().removeCommitChecker(probe);
			kb().removeModificationListener(probe);
			kb().removeUpdateListener(probe);
		}
		_probes.clear();
		_calls.clear();
		super.tearDown();
	}

	public void testToggleCommitChecker() throws Exception {
		doTestToggle(Event.CHECK, kb()::addCommitChecker, kb()::removeCommitChecker);
	}

	public void testToggleModificationListener() throws Exception {
		doTestToggle(Event.CHANGE, kb()::addModificationListener, kb()::removeModificationListener);
	}

	/**
	 * One thread commits, a second one adds and removes a listener all the time.
	 */
	private void doTestToggle(Event event, Consumer<Probe> add, Consumer<Probe> remove) throws Exception {
		AtomicInteger changes = new AtomicInteger();
		Probe permanent = probe("permanent");
		// The list of listeners changes at least once during each iteration.
		permanent._reactions.put(event, () -> awaitChange(changes));
		Probe toggled = probe("toggled");
		add.accept(permanent);

		AtomicBoolean stop = new AtomicBoolean();
		TestFuture toggler = inParallel(() -> {
			while (!stop.get()) {
				add.accept(toggled);
				changes.incrementAndGet();
				remove.accept(toggled);
				changes.incrementAndGet();
			}
		});
		try {
			for (int n = 1; n <= COMMITS; n++) {
				trigger(event);
				assertEquals("Called once in each commit.", n, callsOf(permanent, event));
			}
		} finally {
			stop.set(true);
			toggler.check();
		}

		permanent._reactions.clear();
		_calls.clear();
		trigger(event);
		assertEquals(List.of("permanent"), called(event));
	}

	private static void awaitChange(AtomicInteger changes) {
		int before = changes.get();
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT);
		while (changes.get() == before) {
			if (System.nanoTime() - deadline > 0) {
				fail("The other thread does not change the listeners.");
			}
			Thread.onSpinWait();
		}
	}

	public void testRemoveDuringCheck() throws Exception {
		doTestRemoveDuring(Event.CHECK, kb()::addCommitChecker, kb()::removeCommitChecker);
	}

	public void testRemoveDuringModification() throws Exception {
		doTestRemoveDuring(Event.CHANGE, kb()::addModificationListener, kb()::removeModificationListener);
	}

	public void testRemoveDuringRecordState() throws Exception {
		doTestRemoveDuring(Event.RECORD, kb()::addModificationListener, kb()::removeModificationListener);
	}

	public void testRemoveDuringDeletion() throws Exception {
		doTestRemoveDuring(Event.DELETION, kb()::addModificationListener, kb()::removeModificationListener);
	}

	/**
	 * Another thread removes the first listener exactly while it is called.
	 */
	private void doTestRemoveDuring(Event event, Consumer<Probe> add, Consumer<Probe> remove) throws Exception {
		Probe first = probe("first");
		add.accept(first);
		add.accept(probe("second"));
		add.accept(probe("third"));

		first._reactions.put(event, () -> inOtherThread(() -> remove.accept(first)));
		trigger(event);
		assertEquals(List.of("first", "second", "third"), called(event));

		_calls.clear();
		trigger(event);
		assertEquals(List.of("second", "third"), called(event));
	}

	public void testReplaceDuringCheck() throws Exception {
		doTestReplaceDuring(Event.CHECK, kb()::addCommitChecker, kb()::removeCommitChecker);
	}

	public void testReplaceDuringModification() throws Exception {
		doTestReplaceDuring(Event.CHANGE, kb()::addModificationListener, kb()::removeModificationListener);
	}

	public void testReplaceDuringRecordState() throws Exception {
		doTestReplaceDuring(Event.RECORD, kb()::addModificationListener, kb()::removeModificationListener);
	}

	public void testReplaceDuringDeletion() throws Exception {
		doTestReplaceDuring(Event.DELETION, kb()::addModificationListener, kb()::removeModificationListener);
	}

	/**
	 * Another thread removes the first listener exactly while it is called and adds another one. The
	 * number of listeners stays the same, but the remaining ones move up.
	 */
	private void doTestReplaceDuring(Event event, Consumer<Probe> add, Consumer<Probe> remove) throws Exception {
		Probe first = probe("first");
		Probe late = probe("late");
		add.accept(first);
		add.accept(probe("second"));
		add.accept(probe("third"));

		first._reactions.put(event, () -> inOtherThread(() -> {
			remove.accept(first);
			add.accept(late);
		}));
		trigger(event);
		List<String> called = called(event);
		// A listener added during the commit may be called or not.
		called.remove("late");
		assertEquals(List.of("first", "second", "third"), called);

		_calls.clear();
		trigger(event);
		assertEquals(List.of("second", "third", "late"), called(event));
	}

	private void inOtherThread(Execution job) {
		try {
			inParallel(job).check();
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	public void testSameCommitChecker() throws Exception {
		doTestSameListener(Event.CHECK, kb()::addCommitChecker, kb()::removeCommitChecker);
	}

	public void testSameModificationListener() throws Exception {
		doTestSameListener(Event.CHANGE, kb()::addModificationListener, kb()::removeModificationListener);
	}

	/**
	 * Several threads add the same listener at the same time.
	 */
	private void doTestSameListener(Event event, Consumer<Probe> add, Consumer<Probe> remove) throws Exception {
		Probe other = probe("other");
		add.accept(other);

		// Searching for the listener compares it with the other one. There, the threads wait for each
		// other, so that all of them have searched before the first one adds the listener.
		CountDownLatch searching = new CountDownLatch(THREADS);
		Probe same = register(new Probe("same") {
			@Override
			public boolean equals(Object obj) {
				if (obj == other) {
					searching.countDown();
					try {
						assertTrue("Not all threads search at the same time.",
							searching.await(TIMEOUT, TimeUnit.SECONDS));
					} catch (InterruptedException ex) {
						throw new RuntimeException(ex);
					}
				}
				return super.equals(obj);
			}

			@Override
			public int hashCode() {
				return super.hashCode();
			}
		});
		parallelTest(THREADS, id -> () -> add.accept(same));

		trigger(event);
		assertEquals(List.of("other", "same"), called(event));

		remove.accept(same);
		_calls.clear();
		trigger(event);
		assertEquals(List.of("other"), called(event));
	}

	public void testSameUpdateListener() throws Exception {
		Probe same = probe("same");
		AtomicInteger added = new AtomicInteger();
		parallelTest(THREADS, id -> () -> {
			if (kb().addUpdateListener(same)) {
				added.incrementAndGet();
			}
		});
		assertEquals(1, added.get());

		trigger(Event.UPDATE);
		assertEquals(List.of("same"), called(Event.UPDATE));

		assertTrue(kb().removeUpdateListener(same));
		assertFalse(kb().removeUpdateListener(same));
		_calls.clear();
		trigger(Event.UPDATE);
		assertEquals(List.of(), called(Event.UPDATE));
	}

	/**
	 * Commits a transaction in which the listeners are informed about the given event once.
	 */
	private void trigger(Event event) throws Exception {
		KnowledgeObject deleted = null;
		if (event == Event.DELETION) {
			Transaction setup = begin();
			deleted = newB("deleted");
			commit(setup);
		}

		Transaction tx = begin();
		newB("b");
		if (event == Event.RECORD) {
			kb().runModificationListeners();
		}
		if (deleted != null) {
			deleted.delete();
		}
		commit(tx);
	}

	private Probe probe(String name) {
		return register(new Probe(name));
	}

	private Probe register(Probe probe) {
		_probes.add(probe);
		return probe;
	}

	/** Names of the {@link Probe}s informed about the given event in the order of their calls. */
	private List<String> called(Event event) {
		List<String> result = new ArrayList<>();
		for (Call call : _calls) {
			if (call.event() == event) {
				result.add(call.probe());
			}
		}
		return result;
	}

	private int callsOf(Probe probe, Event event) {
		return (int) called(event).stream().filter(probe._name::equals).count();
	}

	/** The methods of a {@link Probe} called by the {@link KnowledgeBase}. */
	enum Event {
		/** {@link CommitChecker#checkCommit(UpdateEvent)} */
		CHECK,

		/** {@link ModificationListener#createModification(KnowledgeBase, CommitActions, PendingChanges)} */
		CHANGE,

		/** {@link ModificationListener#recordState(KnowledgeBase, PendingChanges)} */
		RECORD,

		/** {@link ModificationListener#notifyUpcomingDeletion(KnowledgeBase, CommitActions, KnowledgeItem)} */
		DELETION,

		/** {@link UpdateListener#notifyUpdate(KnowledgeBase, UpdateEvent)} */
		UPDATE;
	}

	/** A call of a {@link Probe}. */
	record Call(String probe, Event event) {
		// Pure data.
	}

	/**
	 * Listener of all kinds that records its calls, objects to nothing and changes nothing.
	 */
	private class Probe implements CommitChecker, ModificationListener, UpdateListener {

		final String _name;

		/** What to do during a call. */
		final Map<Event, Runnable> _reactions = new EnumMap<>(Event.class);

		Probe(String name) {
			_name = name;
		}

		private void called(Event event) {
			_calls.add(new Call(_name, event));
			Runnable reaction = _reactions.get(event);
			if (reaction != null) {
				reaction.run();
			}
		}

		@Override
		public void checkCommit(UpdateEvent event) {
			called(Event.CHECK);
		}

		@Override
		public Modification createModification(KnowledgeBase kb, CommitActions commitActions, PendingChanges changes) {
			called(Event.CHANGE);
			return Modification.NONE;
		}

		@Override
		public Object recordState(KnowledgeBase kb, PendingChanges changes) {
			called(Event.RECORD);
			return null;
		}

		@Override
		public Modification notifyUpcomingDeletion(KnowledgeBase kb, CommitActions commitActions, KnowledgeItem item) {
			called(Event.DELETION);
			return Modification.NONE;
		}

		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			called(Event.UPDATE);
		}
	}

	/**
	 * The listeners are independent of the database, therefore one database is enough.
	 */
	public static Test suite() {
		return suiteDefaultDB(TestConcurrentListenerRegistration.class);
	}

}
