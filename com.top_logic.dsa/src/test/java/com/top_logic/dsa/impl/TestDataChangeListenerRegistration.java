/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dsa.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.dsa.DSATestSetup;

import com.top_logic.dsa.DataSourceAdaptor;
import com.top_logic.dsa.evt.DataChangeEvent;
import com.top_logic.dsa.evt.DataChangeListener;
import com.top_logic.dsa.ex.DataChangeException;

/**
 * Test case for adding and removing {@link DataChangeListener}s of an
 * {@link AbstractDataSourceAdaptor} in one thread, while another thread informs them.
 */
@SuppressWarnings("javadoc")
public class TestDataChangeListenerRegistration extends BasicTestCase {

	/** Number of threads adding the same listener. */
	private static final int THREADS = 4;

	/** Time in seconds after which a test gives up waiting for another thread. */
	private static final int TIMEOUT = 20;

	/** Number of reported failures of a listener after which a notification is given up. */
	private static final int MAX_FAILURES = 10;

	private final DataSourceAdaptor _dsa = new AbstractDataSourceAdaptor() {
		// No additional functionality.
	};

	private final DataChangeEvent _event = new DataChangeEvent(_dsa, DataChangeEvent.ENTRY_CREATED, "entry");

	/** Names of the called listeners in the order of their calls. */
	private final List<String> _calls = new ArrayList<>();

	public void testRemoveFirstDuringCheck() throws Exception {
		doTestRemoveFirst(this::check);
	}

	public void testRemoveFirstDuringChange() throws Exception {
		doTestRemoveFirst(this::change);
	}

	/** Another thread removes the first listener exactly while it is called. */
	private void doTestRemoveFirst(Execution fire) throws Exception {
		Probe first = add("first");
		add("second");
		first._reaction = () -> assertTrue(_dsa.removeDataChangeListener(first));

		assertCalls(fire, "first", "second");
		assertCalls(fire, "second");
	}

	public void testReplaceDuringCheck() throws Exception {
		doTestReplace(this::check);
	}

	public void testReplaceDuringChange() throws Exception {
		doTestReplace(this::change);
	}

	/**
	 * Another thread removes the first listener exactly while it is called and adds another one, so
	 * that the number of listeners stays the same.
	 */
	private void doTestReplace(Execution fire) throws Exception {
		Probe first = add("first");
		add("second");
		first._reaction = () -> {
			assertTrue(_dsa.removeDataChangeListener(first));
			add("late");
		};

		fire.run();
		// A listener added during the notification may be called or not.
		_calls.remove("late");
		assertEquals(List.of("first", "second"), _calls);
		assertCalls(fire, "second", "late");
	}

	public void testRemoveOnlyDuringCheck() throws Exception {
		doTestRemoveOnly(this::check);
	}

	public void testRemoveOnlyDuringChange() throws Exception {
		doTestRemoveOnly(this::change);
	}

	/** Another thread removes the last remaining listener exactly while it is called. */
	private void doTestRemoveOnly(Execution fire) throws Exception {
		Probe only = add("only");
		only._reaction = () -> assertTrue(_dsa.removeDataChangeListener(only));

		assertCalls(fire, "only");
		assertCalls(fire);

		// A listener can be added again.
		add("next");
		assertCalls(fire, "next");
	}

	/** Several threads add the same listener at the same time. */
	public void testSameListener() throws Exception {
		Probe other = add("other");

		// Searching for the listener compares it with the other one. There, the threads wait for each
		// other, so that all of them have searched before the first one adds the listener.
		CountDownLatch searching = new CountDownLatch(THREADS);
		Probe same = new Probe("same") {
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
		};
		AtomicInteger added = new AtomicInteger();
		parallelTest(THREADS, id -> () -> {
			if (_dsa.addDataChangeListener(same)) {
				added.incrementAndGet();
			}
		});
		assertEquals(1, added.get());
		assertCalls(this::change, "other", "same");

		assertTrue(_dsa.removeDataChangeListener(same));
		assertFalse(_dsa.removeDataChangeListener(same));
		assertCalls(this::change, "other");
	}

	/** Without a listener, there is nobody to reject even a missing event. */
	public void testMissingEvent() throws Exception {
		assertTrue(_dsa.fireCheckAllow(null));
		Probe listener = add("listener");
		assertFalse(_dsa.fireCheckAllow(null));
		_dsa.fireDataChanged(null);
		assertEquals(List.of(), _calls);

		assertTrue(_dsa.removeDataChangeListener(listener));
		assertTrue(_dsa.fireCheckAllow(null));
	}

	private void check() throws DataChangeException {
		assertTrue(_dsa.fireCheckAllow(_event));
	}

	private void change() {
		_dsa.fireDataChanged(_event);
	}

	private void assertCalls(Execution fire, String... expected) throws Exception {
		_calls.clear();
		fire.run();
		assertEquals(List.of(expected), _calls);
	}

	private Probe add(String name) {
		Probe result = new Probe(name);
		assertTrue(_dsa.addDataChangeListener(result));
		return result;
	}

	/** Listener that records its calls and rejects nothing. */
	private class Probe implements DataChangeListener {

		private final String _name;

		/** What another thread does during the next call. */
		Execution _reaction;

		private int _failures;

		Probe(String name) {
			_name = name;
		}

		private void called() {
			_calls.add(_name);
			Execution reaction = _reaction;
			if (reaction != null) {
				_reaction = null;
				try {
					inParallel(reaction).check();
				} catch (InterruptedException ex) {
					throw new RuntimeException(ex);
				}
			}
		}

		@Override
		public void checkChangeAllow(DataChangeEvent anEvent) {
			called();
		}

		@Override
		public void dataChanged(DataChangeEvent anEvent) {
			called();
		}

		/**
		 * The adaptor logs the listener when a notification fails. Failing here ends a notification
		 * that reports failures without end.
		 */
		@Override
		public String toString() {
			if (++_failures > MAX_FAILURES) {
				fail("The notification does not end.");
			}
			return _name;
		}
	}

	public static Test suite() {
		return DSATestSetup.createDSATestSetup(new TestSuite(TestDataChangeListenerRegistration.class));
	}

}
