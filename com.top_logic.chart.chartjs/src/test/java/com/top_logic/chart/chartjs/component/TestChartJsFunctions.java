/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.chart.chartjs.component;

import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;

/**
 * Test of the {@link ChartJsComponent.Config#getData() data function} of a
 * {@link ChartJsComponent}: reading scripts, writing them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestChartJsFunctions extends AbstractConfiguredFunctionTest {

	private static final String TAG = "chartjs";

	private static final String DATA_SCRIPT = "model -> {'type': 'bar', 'data': {'labels': [$model]}}";

	/**
	 * {@link ChartJsComponent.Config.ChartData} configured by its class name.
	 */
	public static class NoChart implements ChartJsComponent.Config.ChartData {
		@Override
		public Object getChartData(Object model) {
			return null;
		}
	}

	/**
	 * Class that does not implement {@link ChartJsComponent.Config.ChartData}.
	 */
	public static class NoData {
		// Not a function.
	}

	public void testScript() throws ConfigurationException {
		ChartJsComponent.Config config = readChart(attribute(ChartJsComponent.Config.DATA, DATA_SCRIPT), "");
		Object data = instance(config.getData()).getChartData("x");
		assertTrue(String.valueOf(data), data instanceof Map<?, ?>);
		assertEquals("bar", ((Map<?, ?>) data).get("type"));
	}

	/**
	 * Script forms found in layouts: a constant dictionary without parameter (the default of the
	 * layout templates), and a function as element content.
	 */
	public void testLayoutForms() throws ConfigurationException {
		ChartJsComponent.Config constant = readChart("", "<" + ChartJsComponent.Config.DATA + "><![CDATA[{\n"
			+ "	'type': 'bar',\n"
			+ "	'data': {\n"
			+ "	    'labels': ['Value 1', 'Value 2', 'Value 3'],\n"
			+ "		'datasets': [{'label': 'Category 1', 'data': [10, 50, 30]}]\n"
			+ "	}\n"
			+ "}]]></" + ChartJsComponent.Config.DATA + ">");
		Object constantData = instance(constant.getData()).getChartData(null);
		assertEquals("bar", ((Map<?, ?>) constantData).get("type"));

		ChartJsComponent.Config function = readChart("", "<" + ChartJsComponent.Config.DATA + "><![CDATA[model -> {\n"
			+ "  count = list($model).size();\n"
			+ "  {'type': 'pie', 'data': {'datasets': [{'data': [$count]}]}}\n"
			+ "}]]></" + ChartJsComponent.Config.DATA + ">");
		Object functionData = instance(function.getData()).getChartData(root());
		assertEquals("pie", ((Map<?, ?>) functionData).get("type"));
	}

	public void testRoundTrip() throws Exception {
		ChartJsComponent.Config config = readChart(attribute(ChartJsComponent.Config.DATA, DATA_SCRIPT), "");
		String xml = toXML(TAG, ChartJsComponent.Config.class, config);
		assertAttribute(xml, ChartJsComponent.Config.DATA, DATA_SCRIPT);
		assertEquals(config, read(TAG, ChartJsComponent.Config.class, xml));
	}

	public void testJavaImplementation() throws Exception {
		ChartJsComponent.Config config =
			readChart(attribute(ChartJsComponent.Config.DATA, NoChart.class.getName()), "");
		assertTrue(instance(config.getData()) instanceof NoChart);

		ChartJsComponent.Config copy =
			read(TAG, ChartJsComponent.Config.class, toXML(TAG, ChartJsComponent.Config.class, config));
		assertTrue(instance(copy.getData()) instanceof NoChart);
	}

	public void testNonImplementingClass() {
		String className = NoData.class.getName();
		try {
			readChart(attribute(ChartJsComponent.Config.DATA, className), "");
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readChart(attribute(ChartJsComponent.Config.DATA, "model -> -> 1"), "");
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static ChartJsComponent.Config readChart(String attributes, String content)
			throws ConfigurationException {
		return read(TAG, ChartJsComponent.Config.class,
			"<" + TAG + attribute(ChartJsComponent.Config.NAME, "chart") + attributes + ">" + content + "</" + TAG + ">");
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestChartJsFunctions.class, getModules()));
	}

}
