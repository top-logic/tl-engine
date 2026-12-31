/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.LocalTestSetup;
import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.DefaultTestFactory;
import test.com.top_logic.basic.db.schema.properties.DBPropertiesTableSetup;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseClusterTest;
import test.com.top_logic.knowledge.service.db2.DBKnowledgeBaseClusterTestSetup;
import test.com.top_logic.knowledge.service.db2.KnowledgeBaseTestScenarioImpl;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.db.schema.setup.config.TypeProvider;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.attr.MOAttributeImpl;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.DeferredMetaObject;
import com.top_logic.knowledge.service.BasicTypes;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.CommittableAdapter;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.MOKnowledgeItemImpl;
import com.top_logic.mig.html.layout.AssociationEndRelevance;
import com.top_logic.mig.html.layout.MapBasedAssociationEndRelevance;
import com.top_logic.model.duedate.DueDatePosition;
import com.top_logic.model.duedate.DueDateSource;
import com.top_logic.model.listen.ObjectObserver;
import com.top_logic.model.listen.impl.ModelEventSettings;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for {@link DueDateProcessor}, also on two cluster nodes, i.e. with two {@link KnowledgeBase}s.
 */
public class TestDueDateProcessor extends AbstractDBKnowledgeBaseClusterTest {

	private static final long RETRY = 1000;

	private static final long NONE = DueDateProcessor.NO_DATE;

	private static final BooleanSupplier NO_STOP = () -> false;

	/** Error that stands for a crash of the application. */
	private static class Crash extends Error {
		// Marker.
	}

	/** One cluster node with the task. */
	private class Node implements DueDateSource<DueTestObject> {

		final KnowledgeBase _kb;

		final DueDateStore _store;

		final ObjectObserver _observer;

		final DueDateProcessor<DueTestObject> _processor;

		String _table = DueTestObject.TABLE;

		Node(KnowledgeBase kb, boolean rememberPosition) {
			_kb = kb;
			_store = new DueDateStore(KBUtils.getConnectionPool(kb), TestDueDateProcessor.class.getName() + getName());
			_observer = ObjectObserver.observe(
				ModelEventSettings.forKnowledgeBase(kb, relevance(kb)),
				List.of(DueTestObject.TYPE), () -> {
					// Polled.
				});
			_processor = new DueDateProcessor<>(getName(), kb, _store, this, this::process, this::onFailure,
				rememberPosition, RETRY, () -> _now);
			_nodes.add(this);
		}

		@Override
		public Collection<? extends DueTestObject> getObjects() {
			_objectQueries++;
			return DueTestObject.all(_kb, _table).stream().filter(object -> !object.name().startsWith("other")).toList();
		}

		@Override
		public Date getDueDate(DueTestObject object) {
			return object.getDue();
		}

		private void process(DueTestObject object) {
			String name = object.name();
			_log.add(name);
			if (_failing.contains(name)) {
				object.setNote("lost");
				throw new IllegalStateException("Expected in test.");
			}
			if (_failingCommit.contains(name)) {
				object.setNote("lost");
				((CommitHandler) _kb).addCommittable(new CommittableAdapter() {
					@Override
					public boolean prepare(CommitContext context) {
						return false;
					}
				});
				return;
			}
			_action.run(object);
		}

		private void onFailure(com.top_logic.model.TLObject object, Object message, Object value, Throwable failure) {
			String name = ((DueTestObject) object).name();
			_log.add("error:" + name);
			assertEquals(failure.getMessage(), message);
			assertNull(value);
			_beforeError.run();
			if (_failingError.contains(name)) {
				throw new IllegalStateException("Expected in test, too.");
			}
			((DueTestObject) object).setNote("failed");
		}

		<T> T in(Supplier<T> action) {
			Branch before = HistoryUtils.setContextBranch(_kb.getHistoryManager().getTrunk());
			try {
				return action.get();
			} finally {
				HistoryUtils.setContextBranch(before);
			}
		}

		long next() {
			return in(() -> _processor.getNext(changes()));
		}

		long nextAfterChange() {
			return in(() -> {
				_kb.getHistoryManager().updateSessionRevision();
				return _processor.getNextAfterChange(changes());
			});
		}

		@SuppressWarnings({ "unchecked", "rawtypes" })
		private Map<DueTestObject, Long> changes() {
			_kb.getHistoryManager().updateSessionRevision();
			return (Map) _observer.takeChanges().commitNumbers();
		}

		DueDateRun run(BooleanSupplier stop) {
			return in(() -> _processor.run(stop));
		}

	}

	private interface Action {
		void run(DueTestObject object);
	}

	private final List<Node> _nodes = new ArrayList<>();

	private final List<String> _log = new ArrayList<>();

	private final Set<String> _failing = new HashSet<>();

	private final Set<String> _failingCommit = new HashSet<>();

	private final Set<String> _failingError = new HashSet<>();

	private Action _action;

	private Runnable _beforeError = () -> {
		// Nothing to do.
	};

	private int _objectQueries;

	private volatile long _now;

	@Override
	protected LocalTestSetup createSetup(Test self) {
		DBKnowledgeBaseClusterTestSetup result = new DBKnowledgeBaseClusterTestSetup(self);
		result.addAdditionalTypes(tableProvider(DueTestObject.TABLE, true));
		result.addAdditionalTypes(tableProvider(DueTestObject.UNVERSIONED_TABLE, false));
		return result;
	}

	private static TypeProvider tableProvider(String name, boolean versioned) {
		return (log, typeFactory, typeRepository) -> {
			MOKnowledgeItemImpl table = new MOKnowledgeItemImpl(name);
			table.setSuperclass(new DeferredMetaObject(BasicTypes.KNOWLEDGE_OBJECT_TYPE_NAME));
			table.setVersioned(versioned);
			KnowledgeBaseTestScenarioImpl.setApplicationType(table, DueTestObject.class);
			try {
				for (String column : List.of(DueTestObject.NAME, DueTestObject.DUE, DueTestObject.NOTE)) {
					table.addAttribute(new MOAttributeImpl(column, MOPrimitive.STRING, !MOAttribute.MANDATORY));
				}
				typeRepository.addMetaObject(table);
			} catch (DataObjectException ex) {
				throw new UnreachableAssertion(ex);
			}
		};
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_now = 1000;
		_action = object -> object.setDue(null);
	}

	@Override
	protected void tearDown() throws Exception {
		_nodes.forEach(node -> node._observer.close());
		super.tearDown();
	}

	/** An earlier date is taken over from the changed object, a later one does not move the start. */
	public void testChangedDates() {
		Node node = node(false);
		assertEquals(NONE, node.next());

		DueTestObject a = create("a", 5000);
		assertEquals(5000, node.nextAfterChange());
		DueTestObject b = create("b", 7000);
		assertEquals(5000, node.nextAfterChange());
		set(b, 3000);
		assertEquals(3000, node.nextAfterChange());

		// Postponed, and dropped: The run finds nothing to do and determines the next date.
		set(b, null);
		set(a, 6000);
		assertEquals(3000, node.nextAfterChange());
		_now = 3000;
		assertRun(node, 0, 0);
		assertEquals(6000, node.next());
	}

	/** The start is moved forward only by objects that are among the objects of the source. */
	public void testChangeOutsideOfSource() {
		Node node = node(false);
		create("a", 5000);
		assertEquals(5000, node.next());

		_objectQueries = 0;
		create("other", 2000);
		assertEquals(5000, node.nextAfterChange());
		assertEquals("The source was asked before moving the start.", 1, _objectQueries);

		create("late", 9000);
		assertEquals(5000, node.nextAfterChange());
		assertEquals("Not required for a later date.", 1, _objectQueries);
	}

	/** A failing object does not stop the others, and none of its changes is saved. */
	public void testFailingObject() {
		Node node = node(false);
		DueTestObject a = create("a", 100);
		DueTestObject b = create("b", 100);
		DueTestObject c = create("c", 100);
		DueTestObject broken = create("broken", DueTestObject.BROKEN);
		_failing.add("b");

		DueDateRun result = assertRun(node, 2, 2);
		assertNotNull(result.firstFailure());
		updateSession();
		assertNull(a.getDue());
		assertNull(c.getDue());
		assertEquals(new Date(100), b.getDue());
		assertEquals("failed", b.getNote());
		assertEquals("failed", broken.getNote());
	}

	/** A failure of the commit is a failure of the object. */
	public void testFailingCommit() {
		Node node = node(false);
		create("a", 100);
		DueTestObject b = create("b", 100);
		create("c", 100);
		_failingCommit.add("b");

		assertRun(node, 2, 1);
		updateSession();
		assertEquals("failed", b.getNote());
		assertTrue(_log.contains("error:b"));
	}

	/** If the failure action fails, too, the other objects are still processed. */
	public void testFailingErrorAction() {
		for (boolean position : new boolean[] { false, true }) {
			Node node = node(position);
			_now = 1000;
			node._processor.initPosition();
			_log.clear();
			create("a", 2000);
			DueTestObject b = create("b", 2000);
			create("c", 2000);
			_failing.add("b");
			_failingError.add("b");
			_now = 2000;
			assertRun(node, 2, 1);
			updateSession();
			assertNull(b.getNote());
			assertEquals(4, _log.size());

			if (position) {
				assertEquals(new DueDateRun(0, 0, null), node.run(NO_STOP));
			}
			node._processor.resetPosition(new Date(0));
			commit(() -> DueTestObject.all(kb(), DueTestObject.TABLE).forEach(DueTestObject::tDelete));
		}
	}

	/**
	 * Without a position, the failure action is not executed again for each repetition, but after the
	 * object has been processed successfully in between.
	 */
	public void testErrorActionNotRepeated() {
		Node node = node(false);
		DueTestObject a = create("a", 100);
		_failing.add("a");
		assertRun(node, 0, 1);
		assertEquals(List.of("a", "error:a"), takeLog());
		assertEquals("Repeated in the safety interval.", 1000 + RETRY, node.next());

		_now += RETRY;
		assertRun(node, 0, 1);
		assertEquals(List.of("a"), takeLog());

		_failing.clear();
		_now += RETRY;
		assertRun(node, 1, 0);
		assertEquals(List.of("a"), takeLog());
		assertEquals(NONE, node.next());

		_failing.add("a");
		set(a, 200);
		assertRun(node, 0, 1);
		assertEquals(List.of("a", "error:a"), takeLog());
	}

	/** An object that stays due does not lead to an endless loop. */
	public void testStaysDue() {
		_action = object -> object.setNote("run" + _now);
		Node node = node(false);
		DueTestObject a = create("a", 100);
		DueTestObject b = create("b", 100);
		assertEquals(100, node.next());
		assertRun(node, 2, 0);

		// The observer reports the changes of the run itself.
		assertEquals(1000 + RETRY, node.nextAfterChange());
		assertEquals(1000 + RETRY, node.next());
		assertEquals(1000 + RETRY, node.nextAfterChange());

		// A change after the run.
		_now = 1200;
		commit(() -> a.setNote("changed"));
		assertEquals("Processed at once.", 100, node.nextAfterChange());
		assertEquals("The change is kept until the next run.", 100, node.next());
		assertRun(node, 2, 0);
		assertEquals(1200 + RETRY, node.next());

		commit(() -> b.setDue(1300));
		assertEquals("A date after the run.", 1300, node.nextAfterChange());
	}

	/**
	 * Another node neither repeats what the run has left, nor reacts to the changes made by the run,
	 * no matter when it gets to know them.
	 */
	public void testTwoNodesWithoutPosition() {
		_action = object -> object.setNote("run" + _now);
		Node node1 = node(false);
		Node node2 = new Node(kbNode2(), false);
		DueTestObject a = create("a", 100);
		refetchNode2();
		assertEquals(100, node1.next());
		assertEquals(100, node2.next());
		assertFalse(node2._processor.isOutdated());

		assertRun(node1, 1, 0);
		assertTrue("The run on the other node is noticed.", node2._processor.isOutdated());
		assertEquals("The changes of the run are fetched on demand.", 1000 + RETRY, node2.next());
		assertEquals(1000 + RETRY, node2.nextAfterChange());
		assertFalse(node2._processor.isOutdated());

		// A change after the run is noticed on both nodes, whatever the clocks say.
		commit(() -> a.setNote("changed"));
		refetchNode2();
		assertEquals(100, node2.nextAfterChange());
		assertEquals(100, node1.nextAfterChange());
		assertRun(node2, 1, 0);
		refetchNode1();
		assertTrue(node1._processor.isOutdated());
		assertEquals(1000 + RETRY, node1.nextAfterChange());
	}

	/** A run works on the data that the last run on another node has left. */
	public void testRunAfterOtherNode() {
		Node node1 = node(false);
		Node node2 = new Node(kbNode2(), false);
		create("a", 100);
		refetchNode2();
		assertRun(node1, 1, 0);
		assertRun(node2, 0, 0);
		assertEquals(List.of("a"), takeLog());
	}

	/** A run on one node also counts on the other one. An aborted run is continued there. */
	public void testTwoNodesWithPosition() {
		_action = object -> object.setNote("reminded");
		Node node1 = node(true);
		Node node2 = new Node(kbNode2(), true);
		assertEquals(NONE, node1.next());
		create("a", 2000);
		create("b", 2000);
		create("c", 2000);
		refetchNode2();
		assertEquals(2000, node1.next());
		assertEquals(2000, node2.next());

		_now = 2000;
		int[] calls = { 0 };
		assertEquals(1, node1.run(() -> calls[0]++ > 0).processed());
		assertEquals(1, _log.size());
		assertTrue(node2._processor.isOutdated());
		assertEquals("The stopped run is continued.", 2000 + RETRY, node2.next());

		_now = 2000 + RETRY;
		assertRun(node2, 2, 0);
		assertEquals("Each object once.", 3, new HashSet<>(_log).size());
		assertEquals(3, _log.size());
		assertEquals(NONE, node1.next());
		assertRun(node1, 0, 0);
	}

	/** The first start does not process dates of the past. Afterwards, each date counts once. */
	public void testPosition() {
		_action = object -> object.setNote("reminded");
		Node node = node(true);
		create("past", 500);
		DueTestObject future = create("future", 1500);
		assertEquals(1500, node.next());

		_now = 1600;
		assertRun(node, 1, 0);
		assertEquals(List.of("future"), takeLog());
		assertEquals(NONE, node.next());
		assertEquals(NONE, node.nextAfterChange());

		set(future, 1700);
		assertEquals(1700, node.nextAfterChange());
		_now = 1700;
		assertRun(node, 1, 0);
	}

	/** A failed object is not processed again. */
	public void testFailureWithPosition() {
		Node node = node(true);
		node.next();
		create("a", 1500);
		create("b", DueTestObject.BROKEN);
		_failing.add("a");
		assertEquals("The failure is processed at once.", 1000, node.next());
		_now = 1500;
		assertRun(node, 0, 2);
		assertEquals(Set.of("a", "error:a", "error:b"), new HashSet<>(takeLog()));
		assertEquals(NONE, node.next());
		assertRun(node, 0, 0);
	}

	/** After a crash, the run is continued at once after the object processed last. */
	public void testCrash() {
		// An action without a change of the data, e.g. sending a mail.
		_action = object -> {
			// Nothing to do.
		};
		Node node = node(true);
		node.next();
		create("a", 1500);
		create("b", 1500);
		create("c", 1500);
		_now = 1500;
		DueDateState[] state = new DueDateState[1];
		node.run(() -> {
			if (_log.size() == 1) {
				state[0] = node._store.load();
				return true;
			}
			return false;
		});
		assertNotNull("The progress is stored with each object.", state[0].last());
		assertEquals(0, state[0].end());

		// Without the end that is stored for an ordinary stop.
		node._store.update(current -> state[0]);
		Node restarted = new Node(kb(), true);
		_now = 1600;
		create("later", 1550);
		assertTrue("Continued at once.", restarted.next() <= _now);
		assertRun(restarted, 2, 0);
		assertEquals(Set.of("a", "b", "c"), new HashSet<>(_log));
		assertEquals(3, takeLog().size());

		assertEquals("Belongs to the next run.", 1550, restarted.next());
		assertRun(restarted, 1, 0);
		assertEquals(List.of("later"), takeLog());
	}

	/** An abort by the stop signal is no failure of the object being processed. */
	public void testStopWhileProcessing() {
		boolean[] stopped = { false };
		_action = object -> {
			stopped[0] = true;
			CancelScope.current().cancel();
			CancelScope.current().checkCancelled();
		};
		Node node = node(true);
		node.next();
		create("a", 1500);
		_now = 1500;
		assertEquals(new DueDateRun(0, 0, null), runInScope(node, () -> stopped[0]));
		assertEquals(List.of("a"), takeLog());

		_action = object -> object.setNote("reminded");
		assertRun(node, 1, 0);
	}

	/**
	 * A failure that is not the consequence of the stop is handled, although the scope of the run is
	 * cancelled. The other objects are left to the next run.
	 */
	public void testFailureWhileStopping() {
		for (boolean position : new boolean[] { false, true }) {
			boolean[] stopped = { false };
			_action = object -> {
				object.setNote("lost");
				stopped[0] = true;
				CancelScope.current().cancel();
				throw new IllegalStateException("Expected in test.");
			};
			Node node = node(position);
			_now = 1000;
			node._processor.initPosition();
			create("a", 2000);
			create("b", 2000);
			_now = 2000;
			DueDateRun result = runInScope(node, () -> stopped[0]);
			assertEquals(0, result.processed());
			assertEquals(1, result.failed());
			assertEquals("Expected in test.", result.firstFailure().getMessage());
			List<String> log = takeLog();
			assertEquals("The run ends after the failure: " + log, 2, log.size());
			String failed = log.get(0);
			assertEquals("error:" + failed, log.get(1));
			updateSession();
			for (DueTestObject object : DueTestObject.all(kb(), DueTestObject.TABLE)) {
				assertEquals(object.name().equals(failed) ? "failed" : null, object.getNote());
			}

			_action = object -> object.setDue(null);
			assertRun(node, position ? 1 : 2, 0);
			assertEquals("With a position, a failure is not repeated.", !position, takeLog().contains(failed));
			commit(() -> DueTestObject.all(kb(), DueTestObject.TABLE).forEach(DueTestObject::tDelete));
			node._processor.resetPosition(new Date(0));
		}
	}

	/** A stop during the failure action does not abort it, it could not be repeated. */
	public void testStopWhileHandlingFailure() {
		CancelScope scope = new CancelScope();
		_beforeError = () -> {
			scope.cancel();
			CancelScope.current().checkCancelled();
		};
		Node node = node(true);
		node.next();
		DueTestObject a = create("a", 1500);
		_failing.add("a");
		_now = 1500;
		try (ThreadLocalBinding<CancelScope>.Handle binding = CancelScope.bind(scope)) {
			assertEquals(1, node.run(scope::isCancelled).failed());
		}
		updateSession();
		assertEquals("failed", a.getNote());
	}

	private static DueDateRun runInScope(Node node, BooleanSupplier stop) {
		try (ThreadLocalBinding<CancelScope>.Handle binding = CancelScope.bind(new CancelScope())) {
			return node.run(stop);
		}
	}

	/** After moving the position back, everything since then is processed again. */
	public void testResetPosition() throws Exception {
		_action = object -> object.setNote("reminded");
		Node node = node(true);
		create("old", 500);
		long reset = afterLastCommit();
		create("a", reset + 1);
		_now = reset + 10;
		node.next();
		assertRun(node, 0, 0);

		node._processor.resetPosition(new Date(reset));
		assertEquals(new DueDatePosition(reset, node._processor.getPosition().revision()),
			node._processor.getPosition());
		assertTrue(node._processor.isOutdated());
		assertEquals(reset + 1, node.nextAfterChange());
		assertRun(node, 1, 0);
		assertEquals(List.of("a"), takeLog());
	}

	/** Skipping drops the dates passed and an aborted run. A concurrent activation prevents it. */
	public void testSkip() {
		_action = object -> object.setNote("reminded");
		Node node = node(true);
		node.next();
		create("a", 1500);
		create("b", 1500);
		_now = 1500;
		int[] calls = { 0 };
		node.run(() -> calls[0]++ > 0);

		DueDateState stopped = node._store.load();
		_now = 1600;
		node._processor.skipToNowIf(() -> false);
		assertEquals(stopped, node._store.load());

		// The position is reset between the check and the change.
		node._processor.skipToNowIf(() -> {
			node._processor.resetPosition(new Date(1100));
			return true;
		});
		assertEquals(1100, node._processor.getPosition().time());

		node._store.update(current -> stopped);
		node._processor.skipToNowIf(() -> true);
		assertEquals(1600, node._processor.getPosition().time());
		assertEquals(NONE, node.next());
		assertRun(node, 0, 0);
	}

	/** Without a position, skipping has no effect. */
	public void testSkipWithoutPosition() {
		Node node = node(false);
		create("a", 500);
		node._processor.skipToNow();
		node._processor.skipToNowIf(() -> true);
		assertEquals(500, node.next());
		assertRun(node, 1, 0);
	}

	/**
	 * A calculation that has never worked is logged once, and again, when it fails after it has
	 * worked in between.
	 */
	public void testFailureCountingAsProcessedIsLogged() {
		DueTestObject a = create("a", DueTestObject.BROKEN);
		Node node = node(true);
		assertEquals(1, errors(() -> assertEquals(NONE, node.next())));
		assertEquals(0, errors(() -> assertEquals(NONE, node.next())));

		set(a, 5000);
		assertEquals(0, errors(() -> assertEquals(5000, node.next())));
		set(a, DueTestObject.BROKEN);
		assertEquals(1, errors(() -> assertEquals(NONE, node.next())));
		assertEquals("No run, and no failure action.", List.of(), takeLog());
	}

	/** An object deleted or changed during the run is not processed. */
	public void testChangedDuringRun() {
		Node node = node(false);
		DueTestObject a = create("a", 100);
		DueTestObject b = create("b", 100);
		DueTestObject c = create("c", 100);
		Set<DueTestObject> open = new HashSet<>(Set.of(a, b, c));
		_action = object -> {
			open.remove(object);
			object.setDue(null);
			List<DueTestObject> others = new ArrayList<>(open);
			others.get(0).tDelete();
			others.get(1).setDue(5000);
		};
		assertRun(node, 1, 0);
		assertEquals(1, _log.size());
		assertEquals(5000, node.next());
	}

	/** A position requires the history of the objects. */
	public void testUnversionedWithPosition() {
		Node node = node(true);
		node._processor.initPosition();
		node._table = DueTestObject.UNVERSIONED_TABLE;
		commit(() -> DueTestObject.create(kb(), DueTestObject.UNVERSIONED_TABLE, "a", 1500));
		_now = 1500;
		try {
			node.run(NO_STOP);
			fail("Must be reported.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertEquals(List.of(), takeLog());
	}

	/** Remembering a position can be switched on and off for an existing task. */
	public void testOptionChanged() {
		_action = object -> object.setNote("done");
		create("a", 500);
		Node without = node(false);
		assertRun(without, 1, 0);

		_now = 1200;
		Node with = node(true);
		assertEquals("Starts with the current time.", NONE, with.next());

		assertEquals("Everything still due.", 500, node(false).next());
	}

	private static AssociationEndRelevance relevance(KnowledgeBase kb) {
		Protocol log = new AssertProtocol(TestDueDateProcessor.class.getName());
		AssociationEndRelevance result =
			MapBasedAssociationEndRelevance.newAssociationEndRelevance(log, Map.of(), kb.getMORepository());
		log.checkErrors();
		return result;
	}

	private DueDateRun assertRun(Node node, int processed, int failed) {
		DueDateRun result = node.run(NO_STOP);
		assertEquals("Processed objects.", processed, result.processed());
		assertEquals("Failed objects.", failed, result.failed());
		return result;
	}

	private static int errors(Runnable action) {
		CollectingLogListener errors = new CollectingLogListener(AssertNoErrorLogListener.ERROR_AND_ABOVE, true);
		try {
			action.run();
		} finally {
			errors.deactivate();
		}
		List<LogEntry> entries = errors.getLogEntries();
		return entries.size();
	}

	private List<String> takeLog() {
		List<String> result = new ArrayList<>(_log);
		_log.clear();
		return result;
	}

	/** A time after the last commit, and before the next one. */
	private long afterLastCommit() throws InterruptedException {
		long last = kb().getHistoryManager().getRevision(kb().getHistoryManager().getLastRevision()).getDate();
		while (System.currentTimeMillis() <= last + 1) {
			Thread.sleep(1);
		}
		long result = System.currentTimeMillis();
		while (System.currentTimeMillis() <= result + 1) {
			Thread.sleep(1);
		}
		return result;
	}

	private Node node(boolean rememberPosition) {
		return new Node(kb(), rememberPosition);
	}

	private DueTestObject create(String name, Object due) {
		DueTestObject[] result = { null };
		commit(() -> result[0] = DueTestObject.create(kb(), DueTestObject.TABLE, name, due));
		return result[0];
	}

	private void set(DueTestObject object, Object due) {
		commit(() -> object.setDue(due));
	}

	private void commit(Runnable change) {
		updateSession();
		try (Transaction tx = kb().beginTransaction()) {
			change.run();
			tx.commit();
		}
	}

	private void updateSession() {
		kb().getHistoryManager().updateSessionRevision();
	}

	private void refetchNode1() {
		try {
			kb().refetch();
		} catch (com.top_logic.knowledge.service.RefetchTimeout ex) {
			throw new AssertionError(ex);
		}
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestDueDateProcessor.class, DatabaseTestSetup.DEFAULT_DB, (testCase, suiteName) -> DBPropertiesTableSetup
			.setup(DefaultTestFactory.INSTANCE.createSuite(testCase, suiteName)));
	}

}
