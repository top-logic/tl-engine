/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import test.com.top_logic.basic.ReflectionUtils;

import com.top_logic.dob.DataObjectException;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.db2.AbstractKBCache;
import com.top_logic.knowledge.service.db2.AbstractQueryCache;
import com.top_logic.knowledge.service.db2.QueryCache;
import com.top_logic.knowledge.service.db2.SimpleQuery;
import com.top_logic.knowledge.service.db2.SimpleQueryCache;
import com.top_logic.knowledge.service.db2.ValueQueryCache;
import com.top_logic.knowledge.service.merge.MergeConflictException;

/**
 * The class {@link TestSimpleQueryCache} tests {@link SimpleQueryCache}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@SuppressWarnings("javadoc")
public abstract class TestSimpleQueryCache extends AbstractDBKnowledgeBaseTest {

	private static final long LOCK_TIMEOUT = 10_000;

	KnowledgeObject _b1;

	KnowledgeObject _b2;

	KnowledgeObject _b3;

	SimpleQuery<KnowledgeObject> _simpleQuery;

	private final List<QueryCache<?>> _installedCaches = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		Transaction tx = begin();
		_b1 = newB("b1");
		_b1.setAttributeValue(A2_NAME, "match");
		_b2 = newB("b2");
		_b2.setAttributeValue(A2_NAME, "match");
		_b3 = newB("b3");
		_b3.setAttributeValue(A2_NAME, "No match");
		commit(tx);

		_simpleQuery =
			SimpleQuery.queryUnresolved(type(B_NAME), eqBinary(attribute(B_NAME, A2_NAME), literal("match")));
	}

	@Override
	protected void tearDown() throws Exception {
		for (QueryCache<?> cache : _installedCaches) {
			cache.invalidate();
		}
		super.tearDown();
	}

	public void testSimpleSearch() {
		SimpleQueryCache<KnowledgeObject> newQueryCache = newSimpleQueryCache();
		List<KnowledgeObject> searchResult = newQueryCache.getValue();
		assertEquals(set(_b1, _b2), toSet(searchResult));
	}

	SimpleQueryCache<KnowledgeObject> newSimpleQueryCache() {
		SimpleQueryCache<KnowledgeObject> cache = newQueryCache(_simpleQuery);
		_installedCaches.add(cache);
		return cache;
	}

	protected abstract SimpleQueryCache<KnowledgeObject> newQueryCache(SimpleQuery<KnowledgeObject> simpleQuery);

	public void testSearchInTransaction() throws InterruptedException, MergeConflictException, BrokenBarrierException,
			TimeoutException {
		final SimpleQueryCache<KnowledgeObject> cache = newSimpleQueryCache();
		assertEquals(set(_b1, _b2), toSet(cache.getValue()));
		final CyclicBarrier barrier1 = new CyclicBarrier(2);
		final CyclicBarrier barrier2 = new CyclicBarrier(2);
		TestFuture result = inParallel(new Execution() {

			@Override
			public void run() throws Exception {
				Transaction modTX = begin();
				_b2.setAttributeValue(A2_NAME, "no match");
				assertEquals(set(_b1), toSet(cache.getValue()));
				await(barrier1);
				await(barrier2);
				modTX.commit();
				await(barrier1);
			}
		});
		try {
			await(barrier1);
			assertEquals("Must not see values of foreign transaction.", set(_b1, _b2), toSet(cache.getValue()));
			await(barrier2);
			await(barrier1);
			assertEquals("Must not see values of commit until update of session revision.", set(_b1, _b2),
				toSet(cache.getValue()));

			updateSessionRevision();

			assertEquals("cache is not up to date.", set(_b1), toSet(cache.getValue()));
			result.check();
		} catch (TimeoutException ex) {
			result.check();
			throw ex;
		}

	}

	public void testSearchInRevisionBeforeCreation() throws DataObjectException, InterruptedException,
			BrokenBarrierException, TimeoutException {
		final AtomicReference<SimpleQueryCache<KnowledgeObject>> cache =
			new AtomicReference<>();

		final CyclicBarrier barrier1 = new CyclicBarrier(2);
		final CyclicBarrier barrier2 = new CyclicBarrier(2);
		TestFuture result = inParallel(new Execution() {

			@Override
			public void run() throws Exception {
				// initialise session revision
				_b1.getAttributeValue(A2_NAME);
				await(barrier1);
				await(barrier2);
				assertEquals("Session was started before change. Expected old value.", set(_b1, _b2), toSet(cache.get()
					.getValue()));
			}
		});
		try {

			await(barrier1);
			Transaction modTX = begin();
			_b2.setAttributeValue(A2_NAME, "no match");
			modTX.commit();
			cache.set(newSimpleQueryCache());

			assertEquals(set(_b1), toSet(cache.get().getValue()));
			await(barrier2);
			result.check();
		} catch (TimeoutException ex) {
			result.check();
			throw ex;
		}
	}

	public void testCreateCacheInOldRevision() throws InterruptedException, BrokenBarrierException,
			DataObjectException, TimeoutException {
		final AtomicReference<SimpleQueryCache<KnowledgeObject>> cache =
			new AtomicReference<>();

		final CyclicBarrier barrier1 = new CyclicBarrier(2);
		final CyclicBarrier barrier2 = new CyclicBarrier(2);
		TestFuture result = inParallel(new Execution() {

			@Override
			public void run() throws Exception {
				// initialise session revision
				_b1.getAttributeValue(A2_NAME);
				await(barrier1);
				await(barrier2);
				cache.set(newSimpleQueryCache());
				assertEquals("Session was started before change. Expected old value.", set(_b1, _b2), toSet(cache.get()
					.getValue()));
				await(barrier1);
			}
		});
		try {
			await(barrier1);
			Transaction modTX = begin();
			_b2.setAttributeValue(A2_NAME, "no match");
			modTX.commit();
			await(barrier2);
			await(barrier1);

			assertEquals(set(_b1), toSet(cache.get().getValue()));
			result.check();
		} catch (TimeoutException ex) {
			result.check();
			throw ex;
		}

	}

	void await(CyclicBarrier barrier) throws InterruptedException, BrokenBarrierException, TimeoutException {
		barrier.await(1, TimeUnit.SECONDS);
	}

	public void testUpdateCache() throws DataObjectException {
		SimpleQueryCache<KnowledgeObject> cache = newSimpleQueryCache();

		assertEquals(set(_b1, _b2), toSet(cache.getValue()));

		Transaction irrelevantChange = begin();
		newD("d1");
		irrelevantChange.commit();

		assertEquals(set(_b1, _b2), toSet(cache.getValue()));

		Transaction modTX = begin();
		_b2.setAttributeValue(A2_NAME, "no match");
		modTX.commit();

		assertEquals(set(_b1), toSet(cache.getValue()));
	}

	public void testSearchWithCacheReset() throws DataObjectException {
		SimpleQueryCache<KnowledgeObject> cache = newSimpleQueryCache();
		assertEquals(set(_b1, _b2), toSet(cache.getValue()));

		Transaction tx = begin();
		_b1.delete();
		commit(tx);
		assertEquals(set(_b2), toSet(cache.getValue()));

		resetCache(cache);

		Transaction tx2 = begin();
		_b3.setAttributeValue(A2_NAME, "match");
		commit(tx2);

		assertEquals(set(_b2, _b3), toSet(cache.getValue()));
	}

	/**
	 * Tests that a session older than the cache gets the value for the arguments of the cache.
	 */
	public void testArgumentsInRevisionBeforeCreation() throws Exception {
		SimpleQuery<KnowledgeObject> query =
			SimpleQuery.queryUnresolved(type(B_NAME), eqBinary(attribute(B_NAME, A2_NAME), param("value")))
				.setQueryParameters(params(paramDecl(MOPrimitive.STRING, "value")));
		SimpleQueryCache<KnowledgeObject> cache =
			AbstractQueryCache.newQueryCache(kb(), query, revisionArgs().setArguments("match"));
		_installedCaches.add(cache);

		// Initialize session revision.
		assertEquals("match", _b2.getAttributeValue(A2_NAME));
		inParallel(() -> {
			Transaction tx = begin();
			_b2.setAttributeValue(A2_NAME, "no match");
			tx.commit();
			assertEquals(set(_b1), toSet(cache.getValue()));
		}).check();

		assertEquals("Session was started before change. Expected old value.", set(_b1, _b2),
			toSet(cache.getValue()));
		updateSessionRevision();
		assertEquals(set(_b1), toSet(cache.getValue()));
	}

	/**
	 * Tests that a cached value can be adapted to a commit, while another session, that already sees
	 * that commit, computes its value from the database.
	 * 
	 * <p>
	 * If the session analyzes a query to compute the value, it is stopped at the first access to the
	 * type system, until the cache has processed the commit.
	 * </p>
	 */
	public void testUpdateDuringComputationOfValue() throws Exception {
		CountDownLatch updating = new CountDownLatch(1);
		CountDownLatch reading = new CountDownLatch(1);
		CountDownLatch updated = new CountDownLatch(1);
		AtomicReference<Thread> reader = new AtomicReference<>();

		// Registered first, therefore updated before the cache under test.
		ValueQueryCache<KnowledgeObject> blocker = new ValueQueryCache<>(kb(), _simpleQuery, revisionArgs()) {
			@Override
			protected List<KnowledgeObject> newGlobalCacheValue(List<KnowledgeObject> globalCacheValue,
					UpdateEvent event) {
				updating.countDown();
				awaitLatch(reading);
				return super.newGlobalCacheValue(globalCacheValue, event);
			}
		};
		_installedCaches.add(blocker);
		assertEquals(set(_b1, _b2), toSet(blocker.getValue()));
		SimpleQueryCache<KnowledgeObject> cache = newSimpleQueryCache();
		assertEquals(set(_b1, _b2), toSet(cache.getValue()));

		Object typeRepository = kb().getMORepository();
		@SuppressWarnings("unchecked")
		Map<String, MetaObject> types = ReflectionUtils.getValue(typeRepository, "metaMap", Map.class);
		ReflectionUtils.setValue(typeRepository, "metaMap", new HashMap<>(types) {
			@Override
			public MetaObject get(Object typeName) {
				if (Thread.currentThread() == reader.get()) {
					reading.countDown();
					awaitLatch(updated);
				}
				return super.get(typeName);
			}
		});
		try {
			TestFuture commit = inParallel(() -> {
				Transaction tx = begin();
				_b3.setAttributeValue(A2_NAME, "match");
				tx.commit();
			});
			TestFuture read;
			try {
				awaitLatch(updating);
				read = inParallel(() -> {
					reader.set(Thread.currentThread());
					try {
						assertEquals(set(_b1, _b2, _b3), toSet(cache.getValue()));
					} finally {
						reading.countDown();
					}
				});
				commit.check(LOCK_TIMEOUT);
			} finally {
				reading.countDown();
				updated.countDown();
			}
			read.check(LOCK_TIMEOUT);
		} finally {
			ReflectionUtils.setValue(typeRepository, "metaMap", types);
		}

		updateSessionRevision();
		assertEquals(set(_b1, _b2, _b3), toSet(cache.getValue()));
	}

	static void awaitLatch(CountDownLatch latch) {
		try {
			assertTrue("Timeout.", latch.await(LOCK_TIMEOUT, TimeUnit.MILLISECONDS));
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	private void resetCache(AbstractKBCache<?> cache) {
		SoftReference<?> cacheHolder = ReflectionUtils.getValue(cache, "_cacheReference", SoftReference.class);
		cacheHolder.clear();
	}

}
