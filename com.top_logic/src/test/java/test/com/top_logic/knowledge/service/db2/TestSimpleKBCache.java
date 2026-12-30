/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;

import test.com.top_logic.basic.ReflectionUtils;

import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.db2.DeletedObjectAccess;
import com.top_logic.knowledge.service.db2.SimpleKBCache;


/**
 * Test for {@link SimpleKBCache}.
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@SuppressWarnings("javadoc")
public class TestSimpleKBCache extends AbstractDBKnowledgeBaseTest {
	
	private static final String FLEX_ATTRIBUTE = "flex";

	private static final long LOCK_TIMEOUT = 10_000;

	private static final int READERS = 8;

	private static final int COMMITS = 300;

	KnowledgeObject _e1;

	SimpleKBCache<Map<String, KnowledgeItem>> _allReferencedObjects;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		Transaction tx = begin();
		_e1 = newE("e1");
		_allReferencedObjects = new AllReferencedObjects(_e1);
		commit(tx);
	}

	public void testUpdateValue() throws DataObjectException {
		Transaction tx = begin();
		assertEquals(0, _allReferencedObjects.getValue().size());
		KnowledgeObject d1 = newD("d1");
		_e1.setAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME, d1);
		assertEquals(d1, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
		commit(tx);
		assertEquals(d1, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
	}

	/**
	 * Tests that the local value of the cache follows the changes of a flexible attribute, also if
	 * the transaction has other changes already.
	 */
	public void testUpdateFlexValue() throws DataObjectException {
		List<String> notifications = new ArrayList<>();
		PredicateBasedKBCache cache = new PredicateBasedKBCache(kb(), E_NAME,
			item -> "match".equals(item.getAttributeValue(FLEX_ATTRIBUTE))) {
			@Override
			protected void handleChange(Map<ObjectKey, KnowledgeItem> cacheValue, KnowledgeItem item,
					String attributeName, Object oldValue, Object newValue) throws InvalidCacheException {
				notifications.add(attributeName + ": " + oldValue + " -> " + newValue);
				super.handleChange(cacheValue, item, attributeName, oldValue, newValue);
			}
		};
		assertEquals(Set.of(), cache.getValue().keySet());

		Transaction tx = begin();
		// Creates the changes of the transaction and with them the local value of the cache.
		_e1.setAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME, newD("d1"));
		assertEquals(Set.of(), cache.getValue().keySet());

		_e1.setAttributeValue(FLEX_ATTRIBUTE, "match");
		assertEquals(Set.of(_e1.tId()), cache.getValue().keySet());

		_e1.setAttributeValue(FLEX_ATTRIBUTE, "other");
		assertEquals(Set.of(), cache.getValue().keySet());

		_e1.setAttributeValue(FLEX_ATTRIBUTE, "match");
		assertEquals(List.of(
			FLEX_ATTRIBUTE + ": null -> match",
			FLEX_ATTRIBUTE + ": match -> other",
			FLEX_ATTRIBUTE + ": other -> match"), notifications);

		// The initial values belong to the creation, they are no change.
		KnowledgeItem created = kb().createKnowledgeItem(E_NAME,
			Map.<String, Object> of(A1_NAME, "e2", FLEX_ATTRIBUTE, "match").entrySet(), KnowledgeItem.class);
		assertEquals(3, notifications.size());
		assertEquals(Set.of(_e1.tId(), created.tId()), cache.getValue().keySet());
		commit(tx);

		assertEquals(Set.of(_e1.tId(), created.tId()), cache.getValue().keySet());
	}

	public void testAccessDeletedInOldRevision() throws InterruptedException, DataObjectException, TimeoutException,
			BrokenBarrierException {
		final CyclicBarrier barrier1 = new CyclicBarrier(3);
		final CyclicBarrier barrier2 = new CyclicBarrier(3);
		TestFuture result = inParallel(new Execution() {

			@Override
			public void run() throws Exception {
				assertEquals("No reference yet.", null,
					_allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
				await(barrier1);
				await(barrier2);
				await(barrier1);
				await(barrier2);
				assertEquals("Foreign commit is not seen yet.", null,
					_allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
			}
		});
		TestFuture result2 = inParallel(new Execution() {

			@Override
			public void run() throws Exception {
				Transaction tx = begin();
				KnowledgeObject d1 = newD("d1");
				_e1.setAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME, d1);
				assertEquals(d1, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
				await(barrier1);
				await(barrier2);
				assertEquals("Foreign transaction is not seen.", d1,
					_allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
				await(barrier1);
				await(barrier2);
				assertEquals("Foreign commit is not seen yet.", d1,
					_allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
				commit(tx, "Merge must not be successful.", true);
			}
		});
		try {
			await(barrier1);
			Transaction tx = begin();
			assertTrue(_allReferencedObjects.getValue().isEmpty());
			_e1.delete();
			try {
				_allReferencedObjects.getValue();
				fail(_e1 + " was deleted.");
			} catch (DeletedObjectAccess ex) {
				// expected;
			}

			await(barrier2);
			await(barrier1);
			commit(tx);
			await(barrier2);
			result.check();
			result2.check();
		} catch (TimeoutException ex) {
			result2.check();
			result.check();
			throw ex;
		}
	}

	/**
	 * Tests that a cache that became invalid by the deletion of its object stays invalid, and that its
	 * invalid value is not handed over to be adapted to a later commit.
	 */
	public void testCommitAfterInvalidation() {
		RecordingCache cache = new RecordingCache();
		assertSame(RecordingCache.VALUE, cache.getValue());

		Transaction deletion = begin();
		_e1.delete();
		commit(deletion);
		assertEquals(List.of(RecordingCache.VALUE), cache._adapted);

		Transaction other = begin();
		newD("d1");
		commit(other);
		assertEquals(List.of(RecordingCache.VALUE), cache._adapted);

		try {
			cache.getValue();
			fail(_e1 + " was deleted.");
		} catch (DeletedObjectAccess ex) {
			// expected;
		}
	}

	/**
	 * Cache of a constant that becomes invalid with the deletion of {@link TestSimpleKBCache#_e1} and
	 * records the values it is asked to adapt to a commit.
	 */
	private class RecordingCache extends SimpleKBCache<Object> {

		static final String VALUE = "value";

		final List<Object> _adapted = new ArrayList<>();

		@Override
		protected DBKnowledgeBase kb() {
			return TestSimpleKBCache.this.kb();
		}

		@Override
		protected Object newLocalCacheValue() {
			return VALUE;
		}

		@Override
		protected Object copy(Object cacheValue) {
			return cacheValue;
		}

		@Override
		protected Object handleEvent(Object cacheValue, UpdateEvent event, boolean copyOnChange)
				throws InvalidCacheException {
			_adapted.add(cacheValue);
			if (event.getDeletedObjectKeys().contains(_e1.tId())) {
				throw new InvalidCacheException();
			}
			return null;
		}

		@Override
		protected void handleChanges(Object cacheValue, Collection<? extends KnowledgeItem> changedObjects) {
			// Constant value.
		}

		@Override
		protected void handleCreation(Object localCacheValue, KnowledgeItem item) {
			// Constant value.
		}

		@Override
		protected void handleDeletion(Object localCacheValue, KnowledgeItem item) {
			// Constant value.
		}
	}

	/**
	 * Tests that a thread reading the cache does not wait for the lock of the cache.
	 */
	public void testReadWithoutLock() throws InterruptedException {
		assertEquals(0, _allReferencedObjects.getValue().size());

		synchronized (_allReferencedObjects) {
			inParallel(() -> assertEquals(0, _allReferencedObjects.getValue().size())).check(LOCK_TIMEOUT);
		}
	}

	/**
	 * Tests that the cache matches the session revision, when it is read and created while another
	 * thread commits changes.
	 */
	public void testReadDuringCommits() throws InterruptedException {
		AtomicReference<AllReferencedObjects> cache = new AtomicReference<>(new AllReferencedObjects(_e1));
		AtomicBoolean stop = new AtomicBoolean();

		TestFuture[] readers = new TestFuture[READERS];
		for (int n = 0; n < READERS; n++) {
			readers[n] = inParallel(() -> {
				while (!stop.get()) {
					updateSessionRevision();
					for (int read = 0; read < 10; read++) {
						assertEquals("The cache does not match the session revision.",
							_e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME),
							cache.get().getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
					}
				}
			});
		}

		try {
			for (int n = 0; n < COMMITS; n++) {
				if (n % 3 == 0) {
					// Let the readers create the cache during the commit.
					cache.set(new AllReferencedObjects(_e1));
				}
				Transaction tx = begin();
				KnowledgeObject target = newD("d" + n);
				_e1.setAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME, target);
				commit(tx);
				assertEquals("Own commit is not seen.", target,
					cache.get().getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
			}
		} finally {
			stop.set(true);
		}
		for (TestFuture reader : readers) {
			reader.check();
		}
	}

	/**
	 * Tests that a session at the revision of a commit does not see the cache value from before that
	 * commit, while the caches are being updated.
	 */
	public void testReadBeforeCacheUpdate() throws Exception {
		CountDownLatch updating = new CountDownLatch(1);
		CountDownLatch checked = new CountDownLatch(1);

		// Registered first, therefore updated before the cache under test.
		AllReferencedObjects blocker = new AllReferencedObjects(_e1) {
			@Override
			protected Map<String, KnowledgeItem> handleEvent(Map<String, KnowledgeItem> cacheValue,
					UpdateEvent event, boolean copyOnChange) throws InvalidCacheException {
				if (copyOnChange) {
					updating.countDown();
					awaitLatch(checked);
				}
				return super.handleEvent(cacheValue, event, copyOnChange);
			}
		};
		assertTrue(blocker.getValue().isEmpty());
		assertTrue(_allReferencedObjects.getValue().isEmpty());

		TestFuture commit = inParallel(() -> setReference("d1"));
		try {
			awaitLatch(updating);
			assertNull(_e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME));
			assertTrue("Old session must see the old value.", _allReferencedObjects.getValue().isEmpty());

			updateSessionRevision();
			Object target = _e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME);
			assertNotNull("Commit is not published.", target);
			Map<String, KnowledgeItem> value = _allReferencedObjects.getValue();
			assertEquals(target, value.get(REFERENCE_MONO_CUR_GLOBAL_NAME));
			assertSame("The value is computed for each access.", value, _allReferencedObjects.getValue());
			assertSame("The value is not shared with other sessions.", value, valueInOtherSession());

			Transaction tx = begin();
			KnowledgeItem uncommitted = newD("d2");
			_e1.setAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME, uncommitted);
			assertEquals(uncommitted, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
			assertSame("Uncommitted change is visible to others.", value, valueInOtherSession());
			tx.rollback();
			assertSame(value, _allReferencedObjects.getValue());
		} finally {
			checked.countDown();
		}
		commit.check();

		assertEquals(_e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME),
			_allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
		assertSame("The shared value is not used.", _allReferencedObjects.getValue(), _allReferencedObjects.getValue());
	}

	/**
	 * Tests that the caches are updated, while a listener is still processing the previous commit.
	 */
	public void testCacheUpdateIndependentOfListeners() throws Exception {
		assertTrue(_allReferencedObjects.getValue().isEmpty());

		CountDownLatch listening = new CountDownLatch(1);
		CountDownLatch checked = new CountDownLatch(1);
		CountDownLatch updated = new CountDownLatch(2);
		AllReferencedObjects observer = new AllReferencedObjects(_e1) {
			@Override
			protected Map<String, KnowledgeItem> handleEvent(Map<String, KnowledgeItem> cacheValue,
					UpdateEvent event, boolean copyOnChange) throws InvalidCacheException {
				Map<String, KnowledgeItem> result = super.handleEvent(cacheValue, event, copyOnChange);
				if (copyOnChange) {
					updated.countDown();
				}
				return result;
			}
		};
		assertTrue(observer.getValue().isEmpty());

		UpdateListener slowListener = (sender, event) -> {
			listening.countDown();
			awaitLatch(checked);
		};
		kb().addUpdateListener(slowListener);
		try {
			TestFuture commit1 = inParallel(() -> setReference("d1"));
			awaitLatch(listening);
			TestFuture commit2 = inParallel(() -> setReference("d2"));
			try {
				awaitLatch(updated);
			} finally {
				checked.countDown();
			}
			commit1.check();
			commit2.check();
		} finally {
			kb().removeUpdateListener(slowListener);
		}

		updateSessionRevision();
		assertEquals(_e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME),
			_allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
	}

	/**
	 * Tests that a cache that fails to process a commit does not keep its outdated value, and that
	 * the other caches process the commit nevertheless.
	 */
	public void testFailingCacheUpdate() throws Exception {
		AtomicBoolean failOnce = new AtomicBoolean(true);

		// Registered first, therefore updated before the other cache.
		AllReferencedObjects failing = new AllReferencedObjects(_e1) {
			@Override
			protected Map<String, KnowledgeItem> handleEvent(Map<String, KnowledgeItem> cacheValue,
					UpdateEvent event, boolean copyOnChange) throws InvalidCacheException {
				if (copyOnChange && failOnce.getAndSet(false)) {
					throw new IllegalStateException("Expected failure.");
				}
				return super.handleEvent(cacheValue, event, copyOnChange);
			}
		};
		assertTrue(failing.getValue().isEmpty());
		assertTrue(_allReferencedObjects.getValue().isEmpty());

		inParallel(() -> setReference("d1")).check();
		assertFalse("The update did not fail.", failOnce.get());

		assertTrue("Old session must see the old value.", failing.getValue().isEmpty());
		assertTrue("Old session must see the old value.", _allReferencedObjects.getValue().isEmpty());

		updateSessionRevision();
		Object target = _e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME);
		assertNotNull(target);
		assertEquals(target, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
		assertEquals(target, failing.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));

		setReference("d2");
		target = _e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME);
		assertEquals(target, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
		assertEquals(target, failing.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
	}

	/**
	 * Tests that the value a transaction has computed for its own changes is not used for a later
	 * commit, when the cache had no global value during the first commit.
	 */
	public void testLocalValueOfFormerCommit() throws Exception {
		assertTrue(_allReferencedObjects.getValue().isEmpty());

		Transaction tx = begin();
		KnowledgeObject d1 = newD("d1");
		_e1.setAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME, d1);
		assertEquals(d1, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
		ReflectionUtils.getValue(_allReferencedObjects, "_cacheReference", SoftReference.class).clear();
		commit(tx);
		assertEquals(d1, _allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));

		setReference("d2");
		assertEquals(_e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME),
			_allReferencedObjects.getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
	}

	private Map<String, KnowledgeItem> valueInOtherSession() throws Exception {
		AtomicReference<Map<String, KnowledgeItem>> result = new AtomicReference<>();
		inParallel(() -> result.set(_allReferencedObjects.getValue())).check();
		return result.get();
	}

	private void setReference(String targetName) throws DataObjectException {
		Transaction tx = begin();
		_e1.setAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME, newD(targetName));
		commit(tx);
	}

	static void awaitLatch(CountDownLatch latch) {
		try {
			assertTrue("Timeout.", latch.await(LOCK_TIMEOUT, TimeUnit.MILLISECONDS));
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	void await(CyclicBarrier barrier) throws InterruptedException, BrokenBarrierException, TimeoutException {
		barrier.await(5, TimeUnit.SECONDS);
	}

	/**
	 * a cumulative {@link Test} for all Tests in {@link TestSimpleKBCache}.
	 */
	public static Test suite() {
		return suite(TestSimpleKBCache.class);
	}

}

