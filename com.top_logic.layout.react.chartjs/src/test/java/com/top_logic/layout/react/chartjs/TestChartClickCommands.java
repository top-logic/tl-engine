/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.chartjs;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CommandReference;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests that a click on an element of a {@link ChartElement chart} runs its command as every other
 * place running a command does: under the rules, the check for unsaved changes and the inputs of the
 * command, and for a reference with the command it names.
 */
public class TestChartClickCommands extends BasicTestCase {

	private static final String CLICKED = "clicked";

	private static final String FACTOR = "factor";

	/** The metadata object of the only data point. */
	private static final String POINT = "January";

	private ViewContext _context;

	private ViewChannel _clicked;

	private ViewChannel _factor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_clicked = register(CLICKED);
		_factor = register(FACTOR);
	}

	private ViewChannel register(String name) {
		ViewChannel result = new DefaultViewChannel(name);
		_context.registerChannel(name, result);
		return result;
	}

	/** The command sees the clicked object and the values of its inputs. */
	public void testArguments() throws Exception {
		_factor.set("x");
		click(chart(chartWith(action("inputs='" + FACTOR + "'", "",
			write("$" + FACTOR + " + ':' + $element")))));

		assertEquals("x:" + POINT, _clicked.get());
	}

	/** A click runs the command of an enclosing element with the clicked object as its main argument. */
	public void testReference() throws Exception {
		click(chart("<panel><commands><generic-command name='open' placement='NONE' inputs='" + FACTOR + " as month'>"
			+ write("'opened ' + $month") + "</generic-command></commands>"
			+ chartWith("<action class='" + CommandReference.class.getName() + "' name='open'/>") + "</panel>"));

		assertEquals("opened " + POINT, _clicked.get());
	}

	/** A rule rejecting the clicked object keeps the command from running, and tells the reason. */
	public void testRefusingRule() throws Exception {
		ReactChartJsControl chart = chart(chartWith(action("",
			"<executability><disabled-if expr=\"if($element == '" + POINT + "', 'Closed month', null)\"/></executability>",
			"<write-channel name='" + CLICKED + "'/>")));
		try {
			click(chart);
			fail("The rule rejects the clicked object.");
		} catch (TopLogicException ex) {
			assertNull(_clicked.get());
		}
	}

	/** A command checking for unsaved changes does not run over them, but once they are discarded. */
	public void testUnsavedChanges() throws Exception {
		Unsaved form = new Unsaved();
		_context.getDirtyChannel().updateState(form, true);
		ReactChartJsControl chart = chart(chartWith(action("check-dirty='SELF'", "",
			"<write-channel name='" + CLICKED + "'/>")));
		try {
			click(chart);
			fail("There are unsaved changes.");
		} catch (ChannelVetoException ex) {
			assertEquals(List.of(form), ex.getDirtyHandlers());
			assertNull(_clicked.get());

			_context.getDirtyChannel().updateState(form, false);
			ex.getContinuation().run();
			assertEquals(POINT, _clicked.get());
		}
	}

	private static void click(ReactChartJsControl chart) {
		chart.handleElementClick(Map.of("datasetIndex", 0, "index", 0, "zone", "datapoint"));
	}

	/** The action writing the result of the given script to the channel {@link #CLICKED}. */
	private static String write(String script) {
		return "<execute-script function=\"" + script + "\"><with-result><write-channel name='" + CLICKED
			+ "'/></with-result></execute-script>";
	}

	private static String action(String attributes, String rules, String actions) {
		return "<action class='" + GenericViewCommand.class.getName() + "' " + attributes + ">" + rules + actions
			+ "</action>";
	}

	private static String chartWith(String action) {
		return "<chart data=\"{'type': 'bar', 'data': {'labels': ['a'], 'datasets': [{'data': [1], 'metadata': ['"
			+ POINT + "'], 'onClick': 'click'}]}}\"><handlers><handler name='click'>" + action
			+ "</handler></handlers></chart>";
	}

	private ReactChartJsControl chart(String content) throws Exception {
		ReactControl view = (ReactControl) ViewLoader.instantiateView(ViewLoader.parseConfig(List.of(
			CharacterContents.newContent("<view>" + content + "</view>", "test-chart.view.xml"))))
			.createControl(_context);
		ReactChartJsControl result = find(view);
		assertNotNull("The view displays a chart.", result);
		return result;
	}

	private static ReactChartJsControl find(ReactControl control) {
		if (control instanceof ReactChartJsControl chart) {
			return chart;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactChartJsControl result = find(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** A form holding unsaved changes. */
	private static class Unsaved implements StateHandler {

		Unsaved() {
			super();
		}

		@Override
		public boolean isDirty() {
			return true;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			throw new UnsupportedOperationException();
		}

		@Override
		public void executeDiscard() {
			throw new UnsupportedOperationException();
		}

		@Override
		public String getDescription() {
			return "form";
		}
	}

	/** The suite of tests. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestChartClickCommands.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, CommandCliqueService.Module.INSTANCE));
	}
}
