/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.metrics.MetricAction;
import com.top_logic.util.metrics.MetricAlert;
import com.top_logic.util.metrics.MetricDisplay;
import com.top_logic.util.metrics.MetricInfo;
import com.top_logic.util.metrics.MetricState;
import com.top_logic.util.metrics.MetricsService;
import com.top_logic.util.metrics.MetricTimeline;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link ScriptMetric} and {@link ScriptMetricAction}.
 */
@SuppressWarnings("javadoc")
public class TestScriptMetric extends BasicTestCase {

	/** A failing metric and one without a result have no value, but do not affect the others. */
	public void testMetrics() throws Exception {
		String metric = "<metric class='" + ScriptMetric.class.getName() + "' name='";
		MetricsService.Config config = TypedConfiguration.parse("instance", MetricsService.Config.class,
			CharacterContents.newContent(
				"<instance class='" + MetricsService.class.getName() + "' interval='1s'><metrics>"
					+ metric + "test.script.failing'><expr>1 / 0</expr></metric>"
					+ metric + "test.script.text'><expr>\"no number\"</expr></metric>"
					+ metric + "test.script.none'><expr>null</expr></metric>"
					+ metric + "test.script.number' unit='km'><expr>[1, 2, 3].size() * 0.5</expr></metric>"
					+ "</metrics></instance>"));

		long before = System.currentTimeMillis();
		TestingService service = new TestingService(config);
		service.startUp();
		try {
			long timeout = before + 30000;
			while (query(service, "test.script.number", before).isEmpty()) {
				assertTrue("Value not recorded in time.", System.currentTimeMillis() < timeout);
				Thread.sleep(50);
			}
			MetricTimeline number = query(service, "test.script.number", before).get(0);
			assertEquals(1.5, number.points().get(0).mean());
			for (String name : new String[] { "failing", "text", "none" }) {
				assertTrue(query(service, "test.script." + name, before).isEmpty());
			}
		} finally {
			service.shutDown();
		}
	}

	private static List<MetricTimeline> query(MetricsService service, String metric, long from) throws Exception {
		return service.query(metric, null, from, from + TimeUnit.HOURS.toMillis(1));
	}

	public void testAction() throws Exception {
		MetricAlert alert = new MetricAlert(
			new MetricInfo("orders.open", ResKey.text("Open orders"), MetricDisplay.NUMBER, null, true, true), Map.of(),
			1200, 1000.0, MetricState.ERROR, MetricState.OK, "node1");

		assertTrue(message(alert, "$metric + '|' + $value.toString() + '|' + $state + '|' + $node")
			.contains("orders.open|1200"));
		assertTrue(message(alert, "$metric + '|' + $state + '|' + $node").contains("orders.open|error|node1"));
		assertTrue(message(alert, "$message.toString()").contains("Open orders"));
	}

	/** Executes an action that fails with the given text and returns the message. */
	private static String message(MetricAlert alert, String text) throws Exception {
		ScriptMetricAction.Config config = TypedConfiguration.parse("action", ScriptMetricAction.Config.class,
			CharacterContents.newContent("<action class='" + ScriptMetricAction.class.getName() + "'><expr><![CDATA[throw("
				+ text + ")]]></expr></action>"));
		MetricAction action = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		try {
			ThreadContext.inSystemContext(TestScriptMetric.class, () -> {
				action.execute(alert);
				return null;
			});
		} catch (Exception ex) {
			return ex.getMessage();
		}
		throw new AssertionError("Action was not executed.");
	}

	/** Service that can be started besides the one of the application. */
	private static class TestingService extends MetricsService {

		TestingService(Config config) {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		}

		@Override
		protected void startUp() {
			super.startUp();
		}

		@Override
		protected void shutDown() {
			super.shutDown();
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestScriptMetric.class,
			SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE));
	}

}
