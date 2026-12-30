/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.duedate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CancellationException;

import junit.framework.Test;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.LocalTestSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.DBKnowledgeBaseTestSetup;
import test.com.top_logic.knowledge.service.db2.KnowledgeBaseTestScenarioImpl;
import test.com.top_logic.knowledge.wrap.SimpleWrapperFactoryTestScenario.BObj;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.DeferredMetaObject;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.HistoryCompaction;
import com.top_logic.knowledge.service.db2.MOKnowledgeItemImpl;
import com.top_logic.model.TLObject;
import com.top_logic.model.TransientObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for {@link DueDates}.
 */
public class TestDueDates extends AbstractDBKnowledgeBaseTest {

	/** Value of the date attribute that lets the calculation fail. */
	private static final String BROKEN = "broken";

	/**
	 * All objects with the date in {@link BObj#getA2()}.
	 */
	private class Source implements DueDateSource<BObj> {

		@Override
		public Collection<? extends BObj> getObjects() {
			return _objects.stream().filter(TLObject::tValid).toList();
		}

		@Override
		public Date getDueDate(BObj object) {
			_calculations++;
			String date = object.getA2();
			if (BROKEN.equals(date)) {
				throw new IllegalStateException("Expected in test.");
			}
			return date == null ? null : new Date(Long.parseLong(date));
		}

	}

	private static final String UNVERSIONED_TABLE = "DueUnversioned";

	private final List<BObj> _objects = new ArrayList<>();

	private int _calculations;

	private DueDates<BObj> _dates;

	@Override
	protected LocalTestSetup createSetup(Test self) {
		DBKnowledgeBaseTestSetup result = new DBKnowledgeBaseTestSetup(self);
		result.addAdditionalTypes((log, typeFactory, typeRepository) -> {
			MOKnowledgeItemImpl table = new MOKnowledgeItemImpl(UNVERSIONED_TABLE);
			table.setSuperclass(new DeferredMetaObject(B_NAME));
			table.setVersioned(false);
			KnowledgeBaseTestScenarioImpl.setApplicationType(table, BObj.class);
			try {
				typeRepository.addMetaObject(table);
			} catch (DataObjectException ex) {
				throw new UnreachableAssertion(ex);
			}
		});
		return result;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dates = new DueDates<>(new Source());
	}

	@Override
	protected void tearDown() throws Exception {
		_objects.clear();
		super.tearDown();
	}

	/** Without a position, the first date counts, also if it is in the past. */
	public void testNext() {
		assertNext(null, null);

		BObj late = create(300);
		assertNext(300, null);
		BObj early = create(100);
		create(null);
		assertNext(100, null);

		NextDueDate<BObj> nextOfChanged = _dates.getNext(List.of(late), null);
		assertEquals("Only the given objects count.", new Date(300), nextOfChanged.date());

		set(early, 400);
		assertNext(300, null);
		commit(() -> late.tDelete());
		assertNext(400, null);
	}

	/** Without a position, all reached dates are due, until the data show that they are done. */
	public void testDueWithoutPosition() {
		BObj first = create(100);
		BObj second = create(200);
		create(201);
		create(null);

		assertDue(at(200), null, first, second);
		assertDue(at(200), null, first, second);
		set(first, null);
		assertDue(at(200), null, second);
	}

	/** With a position, each date is processed only once. */
	public void testDueWithPosition() {
		create(100);
		BObj future = create(200);

		DueDatePosition start = at(150);
		assertNext(200, start);
		assertDue(at(199), start);
		assertDue(at(200), start, future);

		DueDatePosition done = at(200);
		assertNext(null, done);
		assertDue(at(1000), done);

	}

	/** A date that is moved to the past after the last run is processed. */
	public void testMovedToPast() {
		BObj object = create(1000);
		DueDatePosition done = at(500);
		set(object, 100);
		assertNext(100, done);
		assertDue(at(501), done, object);
		assertDue(at(502), at(501));
	}

	/** A processed object is processed again at a later date, without a run in between. */
	public void testProcessedMovedToFuture() {
		BObj object = create(100);
		DueDatePosition done = at(500);
		assertDue(at(501), done);
		set(object, 800);
		assertNext(800, done);
		assertDue(at(799), done);
		assertDue(at(800), done, object);
	}

	/** A processed object that is changed, but keeps a reached date, is not processed again. */
	public void testProcessedStaysInPast() {
		BObj object = create(100);
		DueDatePosition done = at(500);
		set(object, 300);
		assertNext(null, done);
		assertDue(at(501), done);
	}

	/** An object that had no date, or did not exist, is processed, even if its date is in the past. */
	public void testDateAppearsInPast() {
		BObj object = create(null);
		DueDatePosition done = at(500);
		assertNext(null, done);
		set(object, 100);
		BObj created = create(50);
		assertNext(50, done);
		assertDue(at(501), done, object, created);
	}

	/** An aborted run is continued with the same objects after the last processed one. */
	public void testContinue() {
		DueDatePosition done = at(0);
		BObj a = create(100);
		BObj b = create(100);
		BObj c = create(100);
		BObj notDue = create(1000);
		List<BObj> sorted = sorted(a, b, c);

		DueDatePosition run = at(100);
		assertEquals(sorted, objects(_dates.getDue(run, done, null)));

		// The last processed object may be deleted meanwhile.
		ObjectKey last = sorted.get(0).tId();
		commit(() -> sorted.get(0).tDelete());
		assertEquals(sorted.subList(1, 3), objects(_dates.getDue(run, done, last)));
		assertEquals(List.of(), objects(_dates.getDue(run, done, sorted.get(2).tId())));

		// What becomes due during the run belongs to the next run, and is processed only once.
		set(notDue, 50);
		BObj created = create(50);
		assertEquals(sorted.subList(1, 3), objects(_dates.getDue(run, done, last)));
		assertDue(at(101), run, notDue, created);
		assertDue(at(103), at(102));
	}

	/** A failing calculation only affects its object. */
	public void testFailure() {
		BObj broken = create(BROKEN);
		BObj good = create(100);

		NextDueDate<BObj> next = _dates.getNext(null);
		assertEquals(new Date(100), next.date());
		assertEquals(List.of(broken), objects(next.failures()));
		assertEquals(List.of(), next.processedFailures());

		List<DueObject<BObj>> due = _dates.getDue(at(100), null, null);
		assertEquals(sorted(broken, good), objects(due));
		for (DueObject<BObj> object : due) {
			assertEquals(object.object() == broken, object.isFailed());
			assertEquals(object.object() == broken, object.date() == null);
		}
	}

	/** With a position, a failure is processed once, but stays visible. */
	public void testFailureWithPosition() {
		BObj object = create(1000);
		DueDatePosition done = at(500);
		set(object, BROKEN);
		assertEquals(List.of(object), objects(_dates.getNext(done).failures()));
		assertDue(at(501), done, object);

		DueDatePosition failed = at(501);
		NextDueDate<BObj> next = _dates.getNext(failed);
		assertEquals(List.of(), next.failures());
		assertEquals(List.of(object), objects(next.processedFailures()));
		assertDue(at(502), failed);

		// Corrected: Only a date after the failure is still to be processed.
		set(object, 400);
		assertDue(at(502), failed);
		set(object, 502);
		assertDue(at(502), failed, object);
	}

	/** Cancelling the calculation is not a failure of an object. */
	public void testCancel() {
		create(100);
		CancelScope scope = new CancelScope();
		DueDates<BObj> cancelled = new DueDates<>(new Source() {
			@Override
			public Date getDueDate(BObj object) {
				scope.cancel();
				throw new CancellationException("Expected in test.");
			}
		});
		try (var handle = CancelScope.bind(scope)) {
			cancelled.getNext(null);
			fail("Expected the cancellation.");
		} catch (CancellationException ex) {
			// Expected.
		}
	}

	/** Two owners with different positions do not influence each other. */
	public void testTwoPositions() {
		BObj object = create(100);
		DueDates<BObj> other = new DueDates<>(new Source());
		DueDatePosition before = at(50);
		DueDatePosition after = at(150);

		assertDue(at(200), before, object);
		assertEquals(List.of(), other.getDue(at(200), after, null));
		assertDue(at(200), before, object);
	}

	/** Without changes since the start of the run, each date is calculated only once. */
	public void testNoSuperfluousCalculation() {
		DueDatePosition done = at(50);
		create(100);
		create(1000);
		_calculations = 0;
		assertEquals(1, _dates.getDue(at(100), done, null).size());
		assertEquals(2, _calculations);
	}

	/** When the revision of the position is compacted, processed objects stay processed. */
	public void testCompactedHistory() throws Exception {
		BObj processed = create(100);
		DueDatePosition done = at(500);
		set(processed, 200);
		BObj later = create(1000);
		set(later, 1100);
		long cut = kb().getHistoryManager().getSessionRevision();
		set(later, 300);
		assertTrue(done.revision() < cut);

		ConnectionPool pool = kb().getConnectionPool();
		new HistoryCompaction(pool.getSQLDialect(), pool, kb().getMORepository())
			.compactRevisions(0, cut, new AssertProtocol(getName()));
		reload();

		assertEquals(cut, kb().getFirstRevision());
		assertDue(at(501), done, _objects.get(1));
	}

	/** A position requires that the objects have a history. */
	public void testWithoutHistory() {
		BObj[] object = new BObj[1];
		commit(() -> object[0] = newObject(UNVERSIONED_TABLE, "100"));
		_objects.add(object[0]);

		assertDue(at(100), null, object[0]);
		assertNext(100, null);
		try {
			_dates.getDue(at(100), at(50), null);
			fail("Expected a failure.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_NO_HISTORY__TABLE.fill(UNVERSIONED_TABLE), ex.getErrorKey());
		}
		try {
			_dates.getNext(at(50));
			fail("Expected a failure.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_NO_HISTORY__TABLE.fill(UNVERSIONED_TABLE), ex.getErrorKey());
		}
	}

	/** Only stored objects can be processed. */
	public void testTransient() {
		DueDateSource<TLObject> source = new DueDateSource<>() {
			@Override
			public Collection<? extends TLObject> getObjects() {
				return List.of(new TransientObject() {
					// No properties.
				});
			}

			@Override
			public Date getDueDate(TLObject object) {
				return new Date(0);
			}
		};
		try {
			new DueDates<>(source).getNext(null);
			fail("Expected a failure.");
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	private void reload() {
		List<ObjectKey> keys = _objects.stream().map(TLObject::tId).toList();
		KBTestUtils.clearCache(kb());
		_objects.clear();
		for (ObjectKey key : keys) {
			_objects.add(kb().resolveObjectKey(key).getWrapper());
		}
	}

	/** The position at the given time with the current data. */
	private DueDatePosition at(long time) {
		return new DueDatePosition(time, kb().getHistoryManager().getSessionRevision());
	}

	private void assertNext(Integer expected, DueDatePosition done) {
		assertEquals(expected == null ? null : new Date(expected), _dates.getNext(done).date());
	}

	private void assertDue(DueDatePosition run, DueDatePosition done, BObj... expected) {
		assertEquals(sorted(expected), objects(_dates.getDue(run, done, null)));
	}

	private static List<BObj> objects(List<DueObject<BObj>> dueObjects) {
		return dueObjects.stream().map(DueObject::object).toList();
	}

	private static List<BObj> sorted(BObj... objects) {
		return List.of(objects).stream().sorted(Comparator.comparing(TLObject::tId, KBUtils::compareKey)).toList();
	}

	private BObj create(Object date) {
		BObj[] result = new BObj[1];
		commit(() -> result[0] = newObject(B_NAME, date == null ? null : date.toString()));
		_objects.add(result[0]);
		return result[0];
	}

	private BObj newObject(String table, String date) {
		BObj result = kb().createKnowledgeObject(table).getWrapper();
		result.setA1("object");
		result.setA2(date);
		return result;
	}

	private void set(BObj object, Object date) {
		commit(() -> object.setA2(date == null ? null : date.toString()));
	}

	private void commit(Runnable change) {
		try (Transaction tx = kb().beginTransaction()) {
			change.run();
			tx.commit();
		}
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		return suiteDefaultDB(TestDueDates.class);
	}

}
