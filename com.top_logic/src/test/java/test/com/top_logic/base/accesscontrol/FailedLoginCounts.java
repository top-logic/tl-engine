/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.accesscontrol;

import java.util.EnumMap;
import java.util.Map;

import junit.framework.Assert;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import com.top_logic.base.accesscontrol.FailedLoginMetric;

/**
 * Counts the failed logins of a test, see {@link FailedLoginMetric}.
 */
public class FailedLoginCounts implements AutoCloseable {

	private final SimpleMeterRegistry _metrics = new SimpleMeterRegistry();

	private final Map<FailedLoginMetric, Integer> _seen = new EnumMap<>(FailedLoginMetric.class);

	/**
	 * Starts to count.
	 */
	public FailedLoginCounts() {
		Metrics.addRegistry(_metrics);
	}

	/**
	 * Asserts that no login has failed since the start or the last check.
	 */
	public void assertNone() {
		assertCounts(Map.of());
	}

	/**
	 * Asserts that exactly one login has failed since the start or the last check, and that it is of
	 * the given kind.
	 */
	public void assertOne(FailedLoginMetric kind) {
		assertCounts(Map.of(kind, 1));
	}

	/**
	 * Asserts that exactly the given numbers of logins have failed since the start or the last
	 * check.
	 */
	public void assertCounts(Map<FailedLoginMetric, Integer> expected) {
		Map<FailedLoginMetric, Integer> actual = new EnumMap<>(FailedLoginMetric.class);
		for (FailedLoginMetric kind : FailedLoginMetric.values()) {
			int count = (int) _metrics.get(FailedLoginMetric.NAME)
				.tag(FailedLoginMetric.KIND_TAG, kind.getTagValue()).counter().count();
			int increment = count - _seen.getOrDefault(kind, 0);
			_seen.put(kind, count);
			if (increment != 0) {
				actual.put(kind, increment);
			}
		}
		Assert.assertEquals("Failed logins", expected, actual);
	}

	@Override
	public void close() {
		Metrics.removeRegistry(_metrics);
		_metrics.close();
	}

}
