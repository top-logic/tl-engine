/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.junit;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import junit.framework.AssertionFailedError;

/**
 * The live threads of a kind, to check that a component ends the threads it has started.
 *
 * <p>
 * A test takes the threads {@link #live() living} before it uses the component, and after shutting
 * the component down calls {@link #assertNoneStartedSince(String, Set)}: the threads of other tests
 * running in the same JVM were there before and do not count.
 * </p>
 */
public final class LiveThreads {

	/**
	 * How long a thread may take to end after its owner was shut down.
	 */
	private static final long PATIENCE_NANOS = TimeUnit.SECONDS.toNanos(20);

	private static final long POLL_MILLIS = 20;

	private static final Pattern HTTP_CLIENT_SELECTOR = Pattern.compile("HttpClient-\\d+-SelectorManager");

	private final String _description;

	private final Predicate<String> _name;

	private LiveThreads(String description, Predicate<String> name) {
		_description = description;
		_name = name;
	}

	/**
	 * The selector threads of the <code>java.net.http</code> clients: each client has one from its
	 * creation until it is closed.
	 */
	public static LiveThreads httpClientSelectors() {
		return new LiveThreads("selector thread of an HTTP client",
			name -> HTTP_CLIENT_SELECTOR.matcher(name).matches());
	}

	/**
	 * The threads with exactly the given name.
	 */
	public static LiveThreads named(String name) {
		return new LiveThreads("thread '" + name + "'", name::equals);
	}

	/**
	 * The threads whose name starts with the given prefix.
	 */
	public static LiveThreads withPrefix(String prefix) {
		return new LiveThreads("thread '" + prefix + "*'", name -> name.startsWith(prefix));
	}

	/**
	 * The threads of this kind that are alive now.
	 */
	public Set<Thread> live() {
		Set<Thread> result = new HashSet<>();
		for (Thread thread : Thread.getAllStackTraces().keySet()) {
			if (thread.isAlive() && _name.test(thread.getName())) {
				result.add(thread);
			}
		}
		return result;
	}

	/**
	 * The threads of this kind that are alive now and were not in the given set.
	 */
	public Set<Thread> startedSince(Set<Thread> before) {
		Set<Thread> result = live();
		result.removeAll(before);
		return result;
	}

	/**
	 * Waits a bounded time for a thread of this kind that was not in the given set, and fails if
	 * there is none.
	 *
	 * @param message
	 *        What the test expects.
	 * @param before
	 *        The threads {@link #live() living} before the tested component was used.
	 * @return The threads found.
	 */
	public Set<Thread> assertSomeStartedSince(String message, Set<Thread> before) throws InterruptedException {
		long deadline = System.nanoTime() + PATIENCE_NANOS;
		Set<Thread> started = startedSince(before);
		while (started.isEmpty() && System.nanoTime() - deadline < 0) {
			Thread.sleep(POLL_MILLIS);
			started = startedSince(before);
		}
		if (started.isEmpty()) {
			throw new AssertionFailedError(message + ": no " + _description + " was started.");
		}
		return started;
	}

	/**
	 * Fails, if a thread of this kind that was not in the given set is still alive after a bounded
	 * wait.
	 *
	 * @param message
	 *        What the test expects.
	 * @param before
	 *        The threads {@link #live() living} before the tested component was used.
	 */
	public void assertNoneStartedSince(String message, Set<Thread> before) throws InterruptedException {
		long deadline = System.nanoTime() + PATIENCE_NANOS;
		Set<Thread> left = startedSince(before);
		while (!left.isEmpty() && System.nanoTime() - deadline < 0) {
			for (Thread thread : left) {
				thread.join(POLL_MILLIS);
			}
			left = startedSince(before);
		}
		if (!left.isEmpty()) {
			throw new AssertionFailedError(message + ": still alive " + _description + ": "
				+ left.stream().map(Thread::getName).sorted().collect(Collectors.joining(", ")));
		}
	}

}
