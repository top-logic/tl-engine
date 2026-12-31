/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.view;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.monitoring.view.TestMonitorFunctions;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelConfig;
import com.top_logic.layout.view.channel.DerivedChannelConfig;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.metrics.MetricsService;

/**
 * Computes the charts of the view <code>admin/monitoring/dashboard.view.xml</code> the way its tiles do.
 */
@SuppressWarnings("javadoc")
public class TestDashboardView extends TestCase {

	private static final String VIEW = "admin/monitoring/dashboard.view.xml";

	private static final String TILE = "admin/monitoring/metric-tile.view.xml";

	private static final String CUSTOM_TILE = "admin/monitoring/custom-metric-tile.view.xml";

	/** Suffix of the names of the channels describing a chart. */
	private static final String CHART_SUFFIX = "Chart";

	/** Each chart uses known metrics of the same unit. */
	public void testCharts() throws Exception {
		TestMonitorFunctions.awaitRecording();

		ThreadContext.inSystemContext(TestDashboardView.class, () -> {
			Set<Object> titles = new HashSet<>();
			boolean values = false;
			int count = 0;
			for (ChannelConfig channel : view(VIEW).getChannels()) {
				if (!channel.getName().endsWith(CHART_SUFFIX)) {
					continue;
				}
				count++;
				Map<?, ?> description = (Map<?, ?>) compute((DerivedChannelConfig) channel, Map.of());
				assertTrue(channel.getName(), titles.add(description.get("title")));

				Map<?, ?> result = result(description);
				Map<?, ?> data = (Map<?, ?>) ((Map<?, ?>) result.get(MetricChart.CHART)).get("data");
				values |= !((List<?>) data.get("datasets")).isEmpty();

				Set<Object> units = new HashSet<>();
				for (Object metric : (List<?>) description.get("metrics")) {
					units.add(MetricsService.getInstance().getMetric((String) metric).display());
				}
				assertEquals(channel.getName(), 1, units.size());
			}
			assertEquals(19, count);
			assertTrue("At least the metrics of the virtual machine have values.", values);
			return null;
		});
	}

	public void testCustomTile() throws Exception {
		ThreadContext.inSystemContext(TestDashboardView.class, () -> {
			Map<?, ?> description =
				(Map<?, ?>) compute(channel(CUSTOM_TILE, "chart"), Map.of("metric", "jvm.memory.used"));
			assertNotNull(description.get("title"));
			assertNotNull(result(description).get(MetricChart.VALUE));
			return null;
		});
	}

	private static Map<?, ?> result(Map<?, ?> description) {
		Map<String, Object> inputs = new HashMap<>();
		inputs.put("chart", description);
		inputs.put("period", "hour");
		return (Map<?, ?>) compute(channel(TILE, "result"), inputs);
	}

	private static DerivedChannelConfig channel(String view, String name) {
		return (DerivedChannelConfig) view(view).getChannels().stream()
			.filter(channel -> name.equals(channel.getName())).findFirst().get();
	}

	private static Object compute(DerivedChannelConfig channel, Map<String, Object> values) {
		InputFunction function =
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(channel.getExpr());
		List<String> names = InputRef.names(channel.getInputs());
		return function.compute(InputValues.of(names, names.stream().map(values::get).toArray()));
	}

	private static ViewElement.Config view(String name) {
		try {
			return ViewLoader.loadConfig(ViewLoader.fullPath(name));
		} catch (Exception ex) {
			throw new AssertionError(name, ex);
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestDashboardView.class,
			TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE, MetricsService.Module.INSTANCE));
	}

}
