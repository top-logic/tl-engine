/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import junit.framework.TestCase;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.metrics.OperationMetrics.Operation;
import com.top_logic.util.metrics.OperationMetrics.Running;

/**
 * Tests {@link OperationMetrics} and {@link OperationResult}.
 */
@SuppressWarnings("javadoc")
public class TestOperationMetrics extends TestCase {

	private static final String NAME = "test.operations";

	private static final String RUNNING = "test.operations.running";

	private final SimpleMeterRegistry _registry = new SimpleMeterRegistry();

	private final OperationMetrics _metrics =
		new OperationMetrics(NAME, "Test.", RUNNING, "Test.", 2, "view", "command");

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		Metrics.addRegistry(_registry);
	}

	@Override
	protected void tearDown() throws Exception {
		Metrics.removeRegistry(_registry);
		super.tearDown();
	}

	public void testResults() {
		assertEquals(OperationResult.SUCCESS, OperationResult.of(null));
		assertEquals(OperationResult.REJECTED, OperationResult.of(new TopLogicException(ResKey.text("Refused."))));
		assertEquals(OperationResult.ERROR, OperationResult.of(new IllegalStateException("Broken.")));
		assertEquals(OperationResult.ERROR,
			OperationResult.of(new TopLogicException(ResKey.text("Broken."), new IllegalStateException())));
		assertEquals(OperationResult.ERROR, OperationResult.REJECTED.and(OperationResult.ERROR));
		assertEquals(OperationResult.ERROR, OperationResult.ERROR.and(OperationResult.SUCCESS));
	}

	public void testRecord() {
		Operation operation = _metrics.operation("a", "x");
		assertSame(operation, _metrics.operation("a", "x"));
		operation.record(TimeUnit.SECONDS.toNanos(2), OperationResult.REJECTED);

		assertEquals(1, count("a", "x", OperationResult.REJECTED));
		assertEquals(0, count("a", "x", OperationResult.SUCCESS));
	}

	public void testRunning() {
		assertEquals(List.of(), _metrics.getRunning());
		Runnable stop = _metrics.operation("run", "y").start();
		Runnable stopOther = _metrics.operation("run", "y").start();

		List<Running> running = _metrics.getRunning();
		assertEquals(1, running.size());
		assertEquals(Map.of("view", "run", "command", "y"), running.get(0).tags());
		assertEquals(2, running.get(0).count());

		stop.run();
		stopOther.run();
		assertEquals(List.of(), _metrics.getRunning());
	}

	/** The number of metrics is limited, but every call is counted. */
	public void testLimit() {
		for (int n = 0; n < 10; n++) {
			_metrics.operation("limit", "c" + n).record(1, OperationResult.SUCCESS);
		}
		assertEquals(1, count("limit", "c1", OperationResult.SUCCESS));
		assertNull(_registry.find(NAME).tags("command", "c2").timer());
		assertEquals(8, count(OperationMetrics.OTHER, OperationMetrics.OTHER, OperationResult.SUCCESS));
	}

	private long count(String view, String command, OperationResult result) {
		return _registry.get(NAME).tags("view", view, "command", command, OperationResult.TAG, result.getTagValue())
			.timer().count();
	}

}
