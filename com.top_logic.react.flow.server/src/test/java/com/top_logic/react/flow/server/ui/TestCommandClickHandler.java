/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.server.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.command.CommandReference;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.react.flow.callback.ClickHandler;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.MouseButton;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.react.flow.server.control.FlowDiagramControl;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.command.CommandCliqueService;

/**
 * Tests the {@link CommandClickHandler handlers} of a {@code <flow-diagram>} running a command.
 */
public class TestCommandClickHandler extends BasicTestCase {

	/** Channel the commands write what they saw to. */
	private static final String CLICKED = "clicked";

	/** Channel read by the commands. */
	private static final String STATE = "state";

	private DefaultViewContext _context;

	private DefaultViewChannel _clicked;

	private DefaultViewChannel _state;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_clicked = register(CLICKED);
		_state = register(STATE);
	}

	private DefaultViewChannel register(String name) {
		DefaultViewChannel result = new DefaultViewChannel(name);
		_context.registerChannel(name, result);
		return result;
	}

	/** The command sees the object of the element, its arguments, and the current value of an input. */
	public void testArguments() throws Exception {
		_state.set("s1");
		FlowDiagramControl control = diagram(
			handler("as='part' parameters='line, column'", "inputs='" + STATE + "'", "",
				write("[$part, $line, $column, $" + STATE + "]")),
			target("'p'", "{'line': 3}"), target("'q'", "null"));
		_state.set("s2");
		click(control, 0);
		assertEquals("A missing value is null.", Arrays.asList("p", 3.0, null, "s2"), _clicked.get());
		click(control, 1);
		assertEquals(Arrays.asList("q", null, null, "s2"), _clicked.get());
	}

	/** An element is active as long as the rules accept its object, its arguments and the inputs. */
	public void testActive() throws Exception {
		FlowDiagramControl control = diagram(
			handler("parameters='line'", "inputs='" + STATE + "'",
				"<executability><disabled-if expr=\"$element == 'locked' or $line == 3 or $" + STATE + " == $element\"/>"
					+ "</executability>",
				write("$element")),
			target("'a'", "{'line': 1}"), target("'locked'", "{'line': 1}"), target("'c'", "{'line': 3}"),
			target("'d'", "null"));
		display(control);
		assertEquals(List.of(true, false, false, true), active(control));

		_state.set("d");
		assertEquals("Follows the input.", List.of(true, false, false, false), active(control));
		_state.set("a");
		assertEquals(List.of(false, false, false, true), active(control));

		control.detach();
		_state.set("d");
		assertEquals("Not followed while not displayed.", List.of(false, false, false, true), active(control));
	}

	/** A click on an element that is no longer active does not run the command, and tells so. */
	public void testClickOnInactive() throws Exception {
		FlowDiagramControl control = diagram(
			handler("", "", "<executability><disabled-if expr=\"$element == 'locked'\"/></executability>",
				write("$element")),
			target("'a'", "null"));
		ClickTarget target = targets(control).get(0);
		target.setUserObject("locked");
		try {
			click(control, 0);
			fail("The rule rejects the object.");
		} catch (TopLogicException ex) {
			assertNull(_clicked.get());
		}

		target.setUserObject("open");
		click(control, 0);
		assertEquals("open", _clicked.get());
	}

	/** Arguments the handler does not declare are errors naming the handler and the value. */
	public void testUnknownArgument() throws Exception {
		assertError(ConfigurationErrorKind.SCRIPT, handler("parameters='line'", "", "", ""),
			target("'a'", "{'row': 1}"), "open", "row");
		assertError(ConfigurationErrorKind.SCRIPT, handler("", "", "", ""), target("'a'", "[1]"), "open");
	}

	/** Two handlers, or two values of a command, with the same name are configuration errors. */
	public void testDuplicateNames() throws Exception {
		String handler = handler("", "", "", "");
		String target = target("'a'", "null");
		diagram(handler, target);
		assertError(ConfigurationErrorKind.CONFIGURATION, handler + handler, target, "open");
		assertError(ConfigurationErrorKind.CONFIGURATION,
			handler("parameters='" + STATE + "'", "inputs='" + STATE + "'", "", ""), target, STATE);
		assertError(ConfigurationErrorKind.CONFIGURATION, handler("parameters='element'", "", "", ""), target,
			"element");
	}

	/** A handler can run the command of an enclosing element. */
	public void testReference() throws Exception {
		ReactControl view = view("<panel><commands><generic-command name='show' placement='NONE' inputs='" + STATE
			+ " as part, " + CLICKED + " as line'>" + write("[$part, $line]") + "</generic-command></commands>"
			+ diagramXml("<handler name='open' parameters='line'><action class='" + CommandReference.class.getName()
				+ "' name='show'/></handler>", target("'a'", "{'line': 3}"))
			+ "</panel>");
		click(find(view), 0);
		assertEquals(Arrays.asList("a", 3.0), _clicked.get());
	}

	/**
	 * A click changing two channels a form with unsaved input depends on asks once, before the first
	 * change, if the command checks for unsaved changes. After the answer it changes both.
	 */
	public void testUnsavedInput() throws Exception {
		VetoFixture window = new VetoFixture();
		_context = (DefaultViewContext) window.context;
		_clicked = register(CLICKED);
		_state = register(STATE);
		window.dependOn(_clicked);
		window.dependOn(_state);
		_context.getDirtyChannel().updateState(window.form, true);
		FlowDiagramControl control = diagram(handler("parameters='line'", "check-dirty='VIEW'", "",
			"<write-channel name='" + STATE + "'/>" + write("$line")), target("'a'", "{'line': 3}"));

		try {
			click(control, 0);
		} catch (ChannelVetoException ex) {
			assertEquals(List.of(window.form), ex.getDirtyHandlers());
			assertNull(_state.get());
			assertNull(_clicked.get());

			window.form.executeDiscard();
			_context.getDirtyChannel().updateState(window.form, false);
			ex.getContinuation().run();
			assertEquals("a", _state.get());
			assertEquals(3.0, _clicked.get());
			return;
		}
		fail("There is unsaved input.");
	}

	/** Each display runs the command in its own context. */
	public void testBoundPerDisplay() throws Exception {
		var element = ViewLoader.instantiateView(ViewLoader.parseConfig(List.of(CharacterContents.newContent("<view>"
			+ diagramXml(handler("", "", "", write("$element")), target("'a'", "null")) + "</view>",
			"test-diagram.view.xml"))));
		FlowDiagramControl first = find((ReactControl) element.createControl(_context));
		DefaultViewChannel firstClicked = _clicked;
		setUp();
		FlowDiagramControl second = find((ReactControl) element.createControl(_context));

		click(second, 0);
		assertEquals("a", _clicked.get());
		assertNull("Not the other display.", firstClicked.get());

		_clicked.set(null);
		click(first, 0);
		assertEquals("a", firstClicked.get());
		assertNull(_clicked.get());
	}

	/** A handler implemented in Java stays possible, is always active and receives the arguments. */
	public void testJavaHandler() throws Exception {
		JavaHandler.SEEN.clear();
		FlowDiagramControl control = diagram("<handler name='open' class='" + JavaHandler.class.getName() + "'/>",
			target("'a'", "{'any': 1}"));
		display(control);
		assertEquals(List.of(true), active(control));
		click(control, 0);
		assertEquals(List.of(Map.of("any", 1.0)), JavaHandler.SEEN);
	}

	/** A click target without handler has nothing to react with. */
	public void testNoHandler() throws Exception {
		FlowDiagramControl control = diagram("", "reactFlowClickTarget(reactFlowText('x'), null)");
		display(control);
		assertEquals(List.of(false), active(control));
	}

	/** When an error is expected. */
	private enum ConfigurationErrorKind {
		CONFIGURATION, SCRIPT
	}

	private void assertError(ConfigurationErrorKind kind, String handlers, String target, String... parts)
			throws Exception {
		Exception error = null;
		try {
			diagram(handlers, target);
		} catch (ConfigurationException | ConfigurationError ex) {
			assertEquals(ex.getMessage(), kind, ConfigurationErrorKind.CONFIGURATION);
			return;
		} catch (RuntimeException ex) {
			error = ex;
		}
		assertNotNull("An error is expected: " + handlers + target, error);
		assertEquals(error.getMessage(), kind, ConfigurationErrorKind.SCRIPT);
		String message = "";
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			message += cause instanceof TopLogicException problem ? problem.getErrorKey() : cause.getMessage();
		}
		for (String part : parts) {
			assertTrue(message, message.contains(part));
		}
	}

	private static String handler(String attributes, String actionAttributes, String rules, String actions) {
		return "<handler name='open' " + attributes + "><action class='" + GenericViewCommand.class.getName() + "' "
			+ actionAttributes + ">" + rules + actions + "</action></handler>";
	}

	private static String write(String script) {
		return "<execute-script function=\"" + script + "\"><with-result><write-channel name='" + CLICKED
			+ "'/></with-result></execute-script>";
	}

	private static String target(String userObject, String arguments) {
		return "reactFlowClickTarget(content: reactFlowText('x'), clickHandler: $open, userObject: " + userObject
			+ ", arguments: " + arguments + ")";
	}

	private FlowDiagramControl diagram(String handlers, String... targets) throws Exception {
		return find(view(diagramXml(handlers, targets)));
	}

	private static String diagramXml(String handlers, String... targets) {
		return "<flow-diagram><handlers>" + handlers + "</handlers><createChart>reactFlowVertical(["
			+ String.join(", ", targets) + "])</createChart></flow-diagram>";
	}

	private ReactControl view(String content) throws Exception {
		return (ReactControl) ViewLoader.instantiateView(ViewLoader.parseConfig(List.of(
			CharacterContents.newContent("<view>" + content + "</view>", "test-diagram.view.xml"))))
			.createControl(_context);
	}

	private static FlowDiagramControl find(ReactControl control) {
		List<FlowDiagramControl> result = new ArrayList<>();
		collect(control, result);
		assertEquals("The view displays a diagram.", 1, result.size());
		return result.get(0);
	}

	private static void collect(ReactControl control, List<FlowDiagramControl> result) {
		if (control instanceof FlowDiagramControl diagram) {
			result.add(diagram);
			return;
		}
		control.displayedChildren().forEach(child -> collect(child, result));
	}

	private static void display(FlowDiagramControl control) throws Exception {
		control.attach();
		control.write(new TagWriter());
	}

	private static void click(FlowDiagramControl control, int index) throws Exception {
		ClickTarget target = targets(control).get(index);
		target.getClickHandler().onClick(target, Set.of(MouseButton.LEFT));
	}

	private static List<Boolean> active(FlowDiagramControl control) {
		return targets(control).stream().map(ClickTarget::isActive).toList();
	}

	private static List<ClickTarget> targets(FlowDiagramControl control) {
		List<ClickTarget> result = new ArrayList<>();
		WidgetTraversal.visitAll(control.getModel(), widget -> {
			if (widget instanceof ClickTarget target) {
				result.add(target);
			}
		});
		return result;
	}

	/** Handler implemented in Java. */
	public static class JavaHandler implements ClickHandler {

		static final List<Object> SEEN = new ArrayList<>();

		/** Configuration of a {@link JavaHandler}. */
		public interface Config extends FlowDiagramElement.Config.HandlerDefinition<JavaHandler> {

			@Override
			@ClassDefault(JavaHandler.class)
			Class<? extends JavaHandler> getImplementationClass();
		}

		/** Creates a {@link JavaHandler} from configuration. */
		public JavaHandler(InstantiationContext context, Config config) {
			// No state.
		}

		@Override
		public void onClick(ClickTarget target, Set<MouseButton> buttons) {
			SEEN.add(target.getArguments());
		}
	}

	/** The suite of tests. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestCommandClickHandler.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, CommandCliqueService.Module.INSTANCE));
	}

}
