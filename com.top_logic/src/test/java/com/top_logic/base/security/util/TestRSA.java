/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.security.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;

/**
 * Tests loading the key of the {@link RSA} coder.
 */
@SuppressWarnings("javadoc")
public class TestRSA extends TestCase {

	private static final int THREADS = 8;

	private static final String MESSAGE = "secret";

	/** Threads encrypting their first message at the same time use a single key. */
	public void testKeyLoadedOnce() throws Exception {
		AtomicInteger loadCount = new AtomicInteger();
		RSA coder = new RSA() {
			@Override
			protected RSAKeyPair createKeyPair() {
				loadCount.incrementAndGet();
				try {
					// Give the other threads the chance to arrive.
					Thread.sleep(200);
				} catch (InterruptedException ex) {
					throw new AssertionError(ex);
				}
				return super.createKeyPair();
			}
		};
		assertEquals("The key must be loaded with the first message only.", 0, loadCount.get());

		ExecutorService executor = Executors.newFixedThreadPool(THREADS);
		try {
			CountDownLatch start = new CountDownLatch(1);
			List<Future<String>> results = new ArrayList<>();
			for (int n = 0; n < THREADS; n++) {
				results.add(executor.submit(() -> {
					start.await();
					return coder.decodeString(coder.encodeString(MESSAGE));
				}));
			}
			start.countDown();
			for (Future<String> result : results) {
				assertEquals(MESSAGE, result.get());
			}
		} finally {
			executor.shutdownNow();
		}
		assertEquals(1, loadCount.get());
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestRSA.class);
	}

}
