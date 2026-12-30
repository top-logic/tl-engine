/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import junit.framework.TestCase;

import com.top_logic.basic.thread.DryRun.SkippedCall;

/**
 * Test case for {@link DryRun}.
 */
@SuppressWarnings("javadoc")
public class TestDryRun extends TestCase {

	public void testBinding() {
		assertNull(DryRun.current());

		DryRun outer = new DryRun();
		DryRun inner = new DryRun();
		try (ThreadLocalBinding<DryRun>.Handle outerHandle = DryRun.bind(outer)) {
			assertSame(outer, DryRun.current());
			try (ThreadLocalBinding<DryRun>.Handle innerHandle = DryRun.bind(inner)) {
				assertSame(inner, DryRun.current());
			}
			assertSame(outer, DryRun.current());
		}
		assertNull(DryRun.current());
	}

	public void testRecord() {
		DryRun dryRun = new DryRun();
		assertEquals(List.of(), dryRun.getSkippedCalls());

		List<Object> arguments = new ArrayList<>(Arrays.asList("a", null));
		dryRun.skip("first", arguments);
		List<SkippedCall> before = dryRun.getSkippedCalls();
		arguments.clear();
		dryRun.skip("second");

		assertEquals("A result does not change afterwards.", 1, before.size());
		assertEquals(List.of(
			new SkippedCall("first", true, Arrays.asList("a", null)),
			new SkippedCall("second", false, List.of())), dryRun.getSkippedCalls());
	}

	public void testHiddenArguments() {
		DryRun dryRun = new DryRun();
		try (ThreadLocalBinding<Boolean>.Handle handle = DryRun.hideArguments()) {
			dryRun.skip("first", List.of("a"));
		}
		dryRun.skip("second", List.of("b"));

		assertEquals(List.of(
			new SkippedCall("first", false, List.of()),
			new SkippedCall("second", true, List.of("b"))), dryRun.getSkippedCalls());
	}

	/**
	 * A thread that takes over the bindings of the current one belongs to the dry run, any other
	 * thread does not.
	 */
	public void testOtherThreads() throws Exception {
		DryRun dryRun = new DryRun();
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(dryRun)) {
			assertNull(onNewThread(null));
			assertSame(dryRun, onNewThread(BindingSnapshot.capture()));
		}
	}

	private static DryRun onNewThread(BindingSnapshot snapshot) throws Exception {
		CompletableFuture<DryRun> result = new CompletableFuture<>();
		Thread thread = new Thread(() -> {
			if (snapshot == null) {
				result.complete(DryRun.current());
				return;
			}
			try (BindingSnapshot.Established established = snapshot.establish()) {
				result.complete(DryRun.current());
			}
		});
		thread.start();
		thread.join();
		return result.getNow(null);
	}

}
