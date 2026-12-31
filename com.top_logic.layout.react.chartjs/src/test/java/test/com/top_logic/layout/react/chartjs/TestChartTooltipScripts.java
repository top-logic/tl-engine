/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.chartjs;

import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PolymorphicConfiguration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.form.values.edit.DefaultValueModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.chartjs.ChartElement;
import com.top_logic.layout.react.chartjs.I18NConstants;
import com.top_logic.layout.react.chartjs.ReactChartJsControl;
import com.top_logic.layout.react.chartjs.TooltipProviderConfig;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.ui.ScriptContextVariablesResolver;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Tests the tooltip scripts of a {@link ChartElement chart}, which see the inputs of the chart and
 * the metadata object of the data point as variables.
 */
public class TestChartTooltipScripts extends BasicTestCase {

	private static final String CHART = "chart";

	/** Name of the state key the control publishes the tooltip under. */
	private static final String TOOLTIP_CONTENT = "tooltipContent";

	/**
	 * Tests the variables of a tooltip script, in the editor and at runtime.
	 */
	public void testTooltipVariables() throws Exception {
		ChartElement.Config chart = parse("<chart inputs='factor as f' data=\"{'type': 'bar', 'data': {"
			+ "'labels': ['a'], 'datasets': [{'data': [1], 'metadata': ['m'], 'tooltip': 'named'},"
			+ " {'data': [2], 'metadata': ['n'], 'tooltip': 'default'}]}}\">"
			+ "<tooltips>"
			+ "<tooltip name='named' as='point' expr=\"$f + ':' + $point\"/>"
			+ "<tooltip name='default' expr=\"$f + '/' + $element\"/>"
			+ "</tooltips></chart>");
		TooltipProviderConfig named = chart.getTooltips().get(0);
		TooltipProviderConfig unnamed = chart.getTooltips().get(1);
		assertScope(List.of("f", "point"), named, TooltipProviderConfig.EXPR);
		assertScope(List.of("f", TooltipProviderConfig.DEFAULT_AS), unnamed, TooltipProviderConfig.EXPR);

		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		DefaultViewChannel factor = new DefaultViewChannel("factor");
		context.registerChannel("factor", factor);
		factor.set("x");

		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestChartTooltipScripts.class);
		ChartElement element = (ChartElement) instantiation.getInstance(chart);
		instantiation.checkErrors();
		ReactChartJsControl control = (ReactChartJsControl) element.createControl(context);

		assertEquals("x:m", tooltip(control, 0));

		factor.set("y");
		assertEquals("The tooltip sees the current value of the input.", "y/n", tooltip(control, 1));
	}

	/**
	 * Tests that a tooltip script sees the values attached to the data point as variables named by
	 * its parameters, in the editor and at runtime.
	 */
	public void testTooltipParameters() throws Exception {
		ChartElement.Config chart = parse("<chart inputs='factor as f' data=\"{'type': 'bar', 'data': {"
			+ "'labels': ['a', 'b'], 'datasets': [{'data': [1, 2], 'metadata': ['m', 'n'],"
			+ " 'arguments': [{'month': 'May'}], 'tooltip': 'named'}]}}\">"
			+ "<tooltips><tooltip name='named' parameters='month' expr=\"$f + ':' + $month + ':' + $element\"/>"
			+ "</tooltips></chart>");
		assertScope(List.of("f", "month", TooltipProviderConfig.DEFAULT_AS), chart.getTooltips().get(0),
			TooltipProviderConfig.EXPR);

		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		DefaultViewChannel factor = new DefaultViewChannel("factor");
		context.registerChannel("factor", factor);
		factor.set("x");
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestChartTooltipScripts.class);
		ChartElement element = (ChartElement) instantiation.getInstance(chart);
		instantiation.checkErrors();

		assertEquals("x:May:m", tooltip((ReactChartJsControl) element.createControl(context), 0));
	}

	/**
	 * Tests that an internationalized text computed by a tooltip script is shown in the language of the
	 * user.
	 */
	public void testInternationalizedTooltip() throws Exception {
		ChartElement.Config chart = parse("<chart inputs='text' data=\"{'type': 'bar', 'data': {"
			+ "'labels': ['a'], 'datasets': [{'data': [1], 'metadata': ['m'], 'tooltip': 'named'}]}}\">"
			+ "<tooltips><tooltip name='named' expr=\"$text\"/></tooltips></chart>");
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		DefaultViewChannel text = new DefaultViewChannel("text");
		context.registerChannel("text", text);
		text.set(I18NConstants.NO_DATA);
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestChartTooltipScripts.class);
		ChartElement element = (ChartElement) instantiation.getInstance(chart);
		instantiation.checkErrors();

		assertEquals(Resources.getInstance().getString(I18NConstants.NO_DATA),
			tooltip((ReactChartJsControl) element.createControl(context), 0));
	}

	/**
	 * Tests that markup in a text is shown as text, also where it is a value filled into an
	 * internationalized text.
	 */
	public void testTextIsNoMarkup() throws Exception {
		assertEquals("Name: &lt;img src=\"x\"&gt;<br />&amp;", tooltipOf("'Name: ' + $value", "<img src=\"x\">\n&"));

		String filled = (String) tooltipOf("$value", I18NConstants.ERROR_UNKNOWN_TOOLTIP__NAME.fill("<img src=x>"));
		assertTrue(filled, filled.contains("&lt;img src=x&gt;"));
		assertFalse(filled, filled.contains("<img"));
	}

	/** Tests that an HTML literal is shown as HTML, a value inserted into it as text. */
	public void testHtmlTooltip() throws Exception {
		assertEquals("<b>&lt;i&gt;</b>", tooltipOf("{{{<b>{$value}</b>}}}", "<i>"));
	}

	/** Tests that the message of the HTML safety check replaces HTML the check refuses. */
	public void testUnsafeHtmlTooltip() throws Exception {
		for (HTMLFragment unsafe : List.of(html("<b>x</b><script>alert(1)</script>"), html("<img src='x' onerror='alert(1)'/>"))) {
			String refused = (String) tooltipOf("$value", unsafe);
			assertFalse(refused, refused.isEmpty());
			assertFalse(refused, refused.contains("<"));
			assertFalse(refused, refused.contains("alert"));
		}
	}

	/** Tests that a script computing no text or an empty one shows no tooltip, also after another one. */
	public void testNoTooltip() throws Exception {
		DefaultViewChannel value = new DefaultViewChannel("value");
		ReactChartJsControl control = chart("$value", value);
		value.set("shown");
		assertEquals("shown", tooltip(control, 0));
		for (String none : Arrays.asList(null, "")) {
			value.set(none);
			control.executeCommand("tooltip", Map.of("datasetIndex", 0, "index", 0));
			assertNull(control.scriptingScalarState().get(TOOLTIP_CONTENT));
			value.set("shown");
			assertEquals("shown", tooltip(control, 0));
		}
	}

	private static HTMLFragment html(String source) {
		return (context, out) -> out.writeContent(source);
	}

	/** The tooltip the given script computes from the variable <code>value</code>. */
	private static Object tooltipOf(String script, Object value) throws Exception {
		DefaultViewChannel channel = new DefaultViewChannel("value");
		channel.set(value);
		return tooltip(chart(script, channel), 0);
	}

	/** A chart with a data point whose tooltip the given script computes from the given channel. */
	private static ReactChartJsControl chart(String script, DefaultViewChannel value) throws Exception {
		ChartElement.Config chart = parse("<chart inputs='value' data=\"{'type': 'bar', 'data': {"
			+ "'labels': ['a'], 'datasets': [{'data': [1], 'tooltip': 'named'}]}}\">"
			+ "<tooltips><tooltip name='named'><expr><![CDATA[" + script + "]]></expr></tooltip></tooltips></chart>");
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		context.registerChannel("value", value);
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestChartTooltipScripts.class);
		ChartElement element = (ChartElement) instantiation.getInstance(chart);
		instantiation.checkErrors();
		return (ReactChartJsControl) element.createControl(context);
	}

	/**
	 * Tests that a parameter named like another variable of the tooltip script is refused.
	 */
	public void testTooltipNameClash() throws Exception {
		assertTooltipError("parameters='f'", "f");
		assertTooltipError("parameters='element'", "element");
		assertTooltipError("as='point' parameters='point'", "point");
		assertTooltipError("parameters='month, month'", "month");
	}

	private static void assertTooltipError(String attributes, String name) throws Exception {
		ChartElement.Config chart = parse("<chart inputs='factor as f' data=\"null\"><tooltips>"
			+ "<tooltip name='named' " + attributes + " expr=\"'x'\"/></tooltips></chart>");
		BufferingProtocol log = new BufferingProtocol();
		try {
			new DefaultInstantiationContext(log).getInstance(chart);
		} catch (ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(name));
			return;
		}
		assertFalse("The name is used twice: " + attributes, log.getErrors().isEmpty());
		assertTrue(log.getErrors().toString(), log.getErrors().get(0).contains(name));
	}

	private static Object tooltip(ReactChartJsControl control, int datasetIndex) {
		control.executeCommand("tooltip", Map.of("datasetIndex", datasetIndex, "index", 0));
		Map<?, ?> content = (Map<?, ?>) control.scriptingScalarState().get(TOOLTIP_CONTENT);
		assertNotNull("A tooltip is published.", content);
		return content.get("html");
	}

	private static void assertScope(List<String> expected, ConfigurationItem config, String property) {
		PolymorphicConfiguration<?> function =
			(PolymorphicConfiguration<?>) config.value(config.descriptor().getProperty(property));
		// The editor edits the script of the implementation.
		for (PropertyDescriptor script : function.descriptor().getProperties()) {
			if (function.value(script) instanceof Expr) {
				assertEquals("Scope of '" + property + "'.", expected,
					ScriptContextVariablesResolver.resolve(new DefaultValueModel(function, script)));
				return;
			}
		}
		fail("No script in '" + property + "'.");
	}

	private static ChartElement.Config parse(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestChartTooltipScripts.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(CHART, TypedConfiguration.getConfigurationDescriptor(ChartElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		ChartElement.Config result = (ChartElement.Config) reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The scripts are compiled and evaluated against the application model, the chart
	 *           control reads its colors from the theme.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestChartTooltipScripts.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE, SafeHTML.Module.INSTANCE));
	}
}
