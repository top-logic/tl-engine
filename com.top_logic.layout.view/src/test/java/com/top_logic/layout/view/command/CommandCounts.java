/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import com.top_logic.util.metrics.OperationResult;

/**
 * Counts the commands of all views since its creation, for tests of {@link CommandMetrics}.
 */
public class CommandCounts implements AutoCloseable {

	private final SimpleMeterRegistry _registry = new SimpleMeterRegistry();

	/** Creates {@link CommandCounts}. */
	public CommandCounts() {
		Metrics.addRegistry(_registry);
	}

	/** The number of commands with the given result. */
	public long count(OperationResult result) {
		return _registry.find(CommandMetrics.COMMANDS).tag(OperationResult.TAG, result.getTagValue()).timers().stream()
			.mapToLong(Timer::count).sum();
	}

	/** Successful, rejected and failed commands. */
	public String counts() {
		return count(OperationResult.SUCCESS) + ", " + count(OperationResult.REJECTED) + ", "
			+ count(OperationResult.ERROR);
	}

	/** Computing time of all commands. */
	public double seconds() {
		return _registry.find(CommandMetrics.COMMANDS).timers().stream()
			.mapToDouble(timer -> timer.totalTime(TimeUnit.SECONDS)).sum();
	}

	@Override
	public void close() {
		Metrics.removeRegistry(_registry);
	}

}
