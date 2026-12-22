/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;


import java.util.Map;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;

import com.top_logic.dob.DataObjectException;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.Transaction;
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
	 * Tests that a thread reading the cache does not wait for the lock of the cache.
	 */
	public void testReadWithoutLock() throws InterruptedException {
		assertEquals(0, _allReferencedObjects.getValue().size());

		synchronized (_allReferencedObjects) {
			inParallel(() -> assertEquals(0, _allReferencedObjects.getValue().size())).check(LOCK_TIMEOUT);
		}
	}

	/**
	 * Tests that the cache follows the session revision, when it is read and created while another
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
						int cached = number(cache.get().getValue().get(REFERENCE_MONO_CUR_GLOBAL_NAME));
						int expected = number(_e1.getAttributeValue(REFERENCE_MONO_CUR_GLOBAL_NAME));
						assertTrue("Value " + cached + " is newer than the session: " + expected, cached <= expected);
						// The event updating the cache is sent after the revision was published.
						assertTrue("Value " + cached + " is outdated: " + expected, cached >= expected - 1);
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
				KnowledgeObject target = newD(Integer.toString(n));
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

	private static int number(Object target) throws DataObjectException {
		return target == null ? -1 : Integer.parseInt((String) ((KnowledgeItem) target).getAttributeValue(A1_NAME));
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

