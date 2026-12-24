/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import junit.framework.Test;
import junit.textui.TestRunner;

import com.top_logic.basic.Logger;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.dob.DataObject;
import com.top_logic.dob.DataObjectException;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.RefetchTimeout;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;

/**
 * Test case for parallel access to {@link DBKnowledgeBase}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TestDBKnowledgeBaseConcurrent extends AbstractDBKnowledgeBaseClusterTest {
		
	private   static final int PARALLEL_THREADS = 20;
	protected static final int SEQUENTIAL_CHANGES = 50;
	protected static final int SEQUENTIAL_LOOKUPS = 500;
	
	private static final int CONCURRENT_COMMITS = 300;

	private static final long TIMEOUT = 10 * 60 * 1000;

	private static final long LOCK_TIMEOUT = 10_000;

	private static final String FLEX_ATTRIBUTE = "flexAttribute";

	/**
	 * Create a random mix of new,commit/  new, failed commit()/  
	 */
	public void testConcurrentRefetchRollback() throws Throwable {
		parallelTest(PARALLEL_THREADS, TIMEOUT, new ExecutionFactory() {
			@Override
			public Execution createExecution(final int threadId) {
				return new Execution() {
					@Override
					public void run() throws DataObjectException, RefetchTimeout {
						Random rnd = new Random(threadId);
						for (int objectId = 0; objectId < SEQUENTIAL_CHANGES; objectId++) {
							int type = Math.abs(rnd.nextInt()) % 8;
							switch (type) {
							case 0: {
								{
									Transaction tx = begin();
									newB("b" + threadId + "-" + objectId);
									commit(tx);
								}
								break;
							}
							case 1: {
								{
									Transaction tx = begin();
									newB("b" + threadId + "-" + objectId);
									kb().addCommittable(COMMIT_FAILURE);
									commit(tx, true);
								}
								break;
							}
							case 2: {
								{
									Transaction tx = begin();
									newC("c" + threadId + "-" + objectId);
									commit(tx);
								}
								break;
							}
							case 3: {
								{
									Transaction tx = beginNode2();
									newBNode2("b" + threadId + "-" + objectId);
									commitNode2(tx);
								}
								break;
							}
							case 4: {
								{
									Transaction tx = beginNode2();
									newBNode2("b" + threadId + "-" + objectId);
									kbNode2().addCommittable(COMMIT_FAILURE);
									commitNode2Fail(tx);
								}
								break;
							}
							case 5: {
								{
									Transaction tx = beginNode2();
									newCNode2("c" + threadId + "-" + objectId);
									commitNode2(tx);
								}
								break;
							}
							case 6: {
								kb().refetch();
								break;
							}
							case 7: {
								kbNode2().refetch();
								break;
							}
							default: 
								fail("No such job." + type);
							}
						}
					}
				};
			}
		});
	}
	
	public void testConcurrentCreates() throws Throwable {
		parallelTest(PARALLEL_THREADS, TIMEOUT, new ExecutionFactory() {
			@Override
			public Execution createExecution(final int threadId) {
				return new Execution() {
					@Override
					public void run() throws DataObjectException {
						int type = threadId % 6;
						for (int objectId = 0; objectId < SEQUENTIAL_CHANGES; objectId++) {
							switch (type) {
							case 0: {
								{
									Transaction tx = begin();
									newB("b" + threadId + "-" + objectId);
									commit(tx);
								}
								break;
							}
							case 1: {
								{
									Transaction tx = begin();
									newC("c" + threadId + "-" + objectId);
									commit(tx);
								}
								break;
							}
							case 2: {
								{
									Transaction tx = begin();
									newD("d" + threadId + "-" + objectId);
									commit(tx);
								}
								break;
							}
							case 3: {
								{
									Transaction tx = beginNode2();
									newBNode2("b" + threadId + "-" + objectId);
									commitNode2(tx);
								}
								break;
							}
							case 4: {
								{
									Transaction tx = beginNode2();
									newCNode2("c" + threadId + "-" + objectId);
									commitNode2(tx);
								}
								break;
							}
							case 5: {
								{
									Transaction tx = beginNode2();
									newDNode2("d" + threadId + "-" + objectId);
									commitNode2(tx);
								}
								break;
							}
							}
						}
					}
				};
			}
		});
	}
	
	public void testConcurrentLookup() throws Throwable {
		{
			// Create objects in first node. 
			Transaction tx = begin();
			for (int objectId = 0; objectId < SEQUENTIAL_LOOKUPS; objectId++) {
				newB("b" + objectId);
				newC("c" + objectId);
				newD("d" + objectId);
			}
			commit(tx);
		}

		// Lookup created objects in second node (requiring fetching them from DB). 
		refetchNode2();
		parallelTest(PARALLEL_THREADS, TIMEOUT, new ExecutionFactory() {
			@Override
			public Execution createExecution(final int threadId) {
				return new Execution() {
					@Override
					public void run() throws DataObjectException {
						DBKnowledgeBase kbNode2 = kbNode2();
						String type;
						String name;
						switch ((threadId % 3)) {
						case 0: {
								type = B_NAME;
							name = "b";
							break;
						}
						case 1: {
								type = C_NAME;
							name = "c";
							break;
						}
						case 2: {
								type = D_NAME;
							name = "d";
							break;
						}
						default: {
							throw new UnreachableAssertion("See switch statement.");
						}
						}

						for (int objectId = 0; objectId < SEQUENTIAL_LOOKUPS; objectId++) {
							DataObject b = kbNode2.getObjectByAttribute(type, A1_NAME, name + objectId);
							assertNotNull(b);
						}
					}
				};
			}
		});
	}
	
	/**
	 * Tests that a thread reading an object does not wait for the lock of the object.
	 */
	public void testReadWithoutLock() throws Exception {
		Transaction tx = begin();
		KnowledgeObject b = newB("b");
		b.setAttributeValue(FLEX_ATTRIBUTE, "flex");
		commit(tx);
		assertEquals("flex", b.getAttributeValue(FLEX_ATTRIBUTE));

		synchronized (b) {
			inParallel(() -> {
				assertTrue(b.isAlive());
				assertEquals("b", b.getAttributeValue(A1_NAME));
				assertEquals("flex", b.getAttributeValue(FLEX_ATTRIBUTE));
			}).check(LOCK_TIMEOUT);
		}
	}

	/**
	 * Tests that a session, in which the revision was not requested before, can load newer values of
	 * an object that is already in the cache.
	 */
	public void testUpdateCachedObjectWithoutSessionRevision() throws Exception {
		Transaction createTx = begin();
		KnowledgeObject b = newB("0");
		commit(createTx);
		refetchNode2();
		KnowledgeItem b2 = node2Item(b);
		assertEquals("0", b2.getAttributeValue(A1_NAME));

		Transaction tx = begin();
		setA1(b, "1");
		commit(tx);
		Transaction secondTx = begin();
		setA1(b, "2");
		commit(secondTx);

		inThread(() -> kbNode2().refetch());

		updateSessionRevisionNode2();
		assertEquals("2", b2.getAttributeValue(A1_NAME));
	}

	/**
	 * Tests that readers on both nodes only see complete states of an object that is modified
	 * concurrently.
	 */
	public void testReadDuringCommits() throws Exception {
		Transaction createTx = begin();
		KnowledgeObject b = newB("0");
		setA2(b, "0");
		commit(createTx);
		refetchNode2();
		KnowledgeItem b2 = node2Item(b);

		AtomicBoolean stop = new AtomicBoolean();
		TestFuture[] readers = new TestFuture[PARALLEL_THREADS];
		for (int n = 0; n < PARALLEL_THREADS; n++) {
			boolean onNode2 = n % 2 == 0;
			readers[n] = inParallel(() -> {
				int last = 0;
				while (!stop.get()) {
					if (onNode2) {
						kbNode2().refetch();
						updateSessionRevisionNode2();
						// Updates the cached object from the search result.
						assertTrue(kbNode2().getAllKnowledgeObjects(B_NAME).contains(b2));
					} else {
						updateSessionRevision();
					}
					KnowledgeItem item = onNode2 ? b2 : b;
					String a1 = (String) item.getAttributeValue(A1_NAME);
					assertEquals("Mixture of states.", a1, item.getAttributeValue(A2_NAME));
					int current = Integer.parseInt(a1);
					assertTrue("State " + current + " seen after " + last + ".", current >= last);
					last = current;
				}
			});
		}

		try {
			for (int n = 1; n <= CONCURRENT_COMMITS; n++) {
				Transaction tx = begin();
				setA1(b, Integer.toString(n));
				setA2(b, Integer.toString(n));
				commit(tx);
			}
		} finally {
			stop.set(true);
		}
		for (TestFuture reader : readers) {
			reader.check();
		}
	}

    public static Test suite() {
		// Switch to true to activate single test.
		if (false) {
			return runOneTest(TestDBKnowledgeBaseConcurrent.class, "testConcurrentCreates");
		}

        return suite(TestDBKnowledgeBaseConcurrent.class);
    }
    

    /** 
     * Main function for direct testing.
     */
    public static void main (String[] args) {

        Logger.configureStdout("WARN");
        TestRunner.run (suite ());
    }

}
