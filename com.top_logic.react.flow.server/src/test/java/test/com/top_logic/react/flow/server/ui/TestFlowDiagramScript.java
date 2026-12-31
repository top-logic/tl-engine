/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.react.flow.server.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.form.values.edit.DefaultValueModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropRequest;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ActionScopes;
import com.top_logic.layout.view.command.ArgumentsViewAction;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.dnd.DeclaredDrop;
import com.top_logic.layout.view.dnd.DropBinding;
import com.top_logic.layout.view.dnd.DropSignature;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.ui.ScriptContextVariablesResolver;
import com.top_logic.react.flow.callback.DiagramHandler;
import com.top_logic.react.flow.data.DropRegion;
import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.server.control.FlowDiagramControl;
import com.top_logic.react.flow.server.ui.FlowDiagramElement;
import com.top_logic.react.flow.server.ui.FlowDropConfig;
import com.top_logic.react.flow.server.ui.FlowDropOperationConfig;
import com.top_logic.react.flow.server.ui.FlowDropTargetMode;
import com.top_logic.react.flow.server.ui.FlowFileDropConfig;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the create chart script of a {@link FlowDiagramElement flow diagram}, which sees the
 * inputs and the handlers of the diagram as variables.
 */
public class TestFlowDiagramScript extends BasicTestCase {

	private static final String FLOW_DIAGRAM = "flow-diagram";

	/**
	 * Tests that the script sees the inputs followed by the handlers, in the editor and at runtime.
	 */
	public void testInputsAndHandlers() throws Exception {
		FlowDiagramElement.Config config = parse("<flow-diagram inputs='selection as product'>"
			+ "<handlers><handler name='onClick' class='" + TestHandler.class.getName() + "'/></handlers>"
			+ "<createChart>reactFlowText($product + ':' + if($onClick == null, 'none', 'handler'))</createChart>"
			+ "</flow-diagram>");
		List<String> expected = List.of("product", "onClick");
		assertEquals("Editor scope.", expected, ScriptContextVariablesResolver.resolve(
			new DefaultValueModel(config, config.descriptor().getProperty(FlowDiagramElement.Config.CREATE_CHART))));
		assertEquals("Runtime scope.", expected, FlowDiagramElement.variables(config));

		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		DefaultViewChannel selection = new DefaultViewChannel("selection");
		context.registerChannel("selection", selection);
		selection.set("p1");

		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestFlowDiagramScript.class);
		FlowDiagramElement element = (FlowDiagramElement) instantiation.getInstance(config);
		instantiation.checkErrors();
		FlowDiagramControl control = (FlowDiagramControl) element.createControl(context);
		assertEquals("p1:handler", ((Text) control.getModel().getRoot()).getValue());

		selection.set("p2");
		assertEquals("The diagram is built anew from the input.", "p2:handler",
			((Text) control.getModel().getRoot()).getValue());
	}

	/**
	 * Tests that a context menu opened on the empty area of the diagram acts on the object the script
	 * of that area computes from the inputs, on nothing where the script computes <code>null</code>,
	 * and leaves the selection as it is.
	 */
	public void testEmptyAreaSelection() throws Exception {
		assertEmptyAreaTarget("selection='selection'");
	}

	/**
	 * Tests that the empty area stands for its object also in a diagram without a selection channel.
	 */
	public void testEmptyAreaWithoutSelectionChannel() throws Exception {
		assertEmptyAreaTarget("");
	}

	private void assertEmptyAreaTarget(String selectionAttribute) throws Exception {
		FlowDiagramElement.Config config = parse("<flow-diagram inputs='shown as product' " + selectionAttribute
			+ " empty-area-selection=\"if($product == 'none', null, $product)\">"
			+ "<createChart>reactFlowText($product)</createChart>"
			+ "</flow-diagram>");
		assertEquals("Editor scope.", List.of("product"), ScriptContextVariablesResolver.resolve(
			new DefaultValueModel(config,
				config.descriptor().getProperty(FlowDiagramElement.Config.EMPTY_AREA_SELECTION))));

		List<ContextMenuTarget> menuTargets = new ArrayList<>();
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withScope(ContextMenuTargetSink.class, menuTargets::add);
		DefaultViewChannel shown = new DefaultViewChannel("shown");
		context.registerChannel("shown", shown);
		DefaultViewChannel selection = new DefaultViewChannel("selection");
		context.registerChannel("selection", selection);
		shown.set("p1");
		selection.set("other");

		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestFlowDiagramScript.class);
		FlowDiagramElement element = (FlowDiagramElement) instantiation.getInstance(config);
		instantiation.checkErrors();
		FlowDiagramControl control = (FlowDiagramControl) element.createControl(context);

		control.executeClientCommand(FlowDiagramControl.CMD_CONTEXT_MENU, Map.of());
		shown.set("p2");
		control.executeClientCommand(FlowDiagramControl.CMD_CONTEXT_MENU, Map.of());
		shown.set("none");
		control.executeClientCommand(FlowDiagramControl.CMD_CONTEXT_MENU, Map.of());

		assertEquals("The object is computed from the current inputs.",
			List.of(new ContextMenuTarget(null, "p1"), new ContextMenuTarget(null, "p2"),
				new ContextMenuTarget(null, null)),
			menuTargets);
		assertEquals("Opening a menu selects nothing.", "other", selection.get());
	}

	/**
	 * Tests that the diagram takes drops of objects and of files in one list, each with a target.
	 */
	public void testDrops() throws Exception {
		FlowDiagramElement.Config config = parse("<flow-diagram>"
			+ "<drop target='node'/><file-drop target='diagram' accept='.pdf'/><file-drop target='node'/>"
			+ "<createChart>reactFlowText('a')</createChart></flow-diagram>");
		List<FlowDropOperationConfig> drops = config.getDrops();
		assertInstanceof(drops.get(0), FlowDropConfig.class);
		assertInstanceof(drops.get(1), FlowFileDropConfig.class);
		assertEquals(List.of(FlowDropTargetMode.NODE, FlowDropTargetMode.DIAGRAM, FlowDropTargetMode.NODE),
			drops.stream().map(FlowDropOperationConfig::getTarget).toList());
		assertEquals(List.of("file", "paths", "target", "x", "y"), ActionScopes.scopeAt(drops.get(1)).names());
		assertEquals(List.of("file", "paths", "target", "x", "y"), ActionScopes.scopeAt(drops.get(2)).names());

		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestFlowDiagramScript.class);
		assertNotNull(instantiation.getInstance(config));
		instantiation.checkErrors();
	}

	/**
	 * Tests that the parameters of a drop follow its inputs, and that the target rules, the refusal
	 * function and the actions see the values of the place the drop is made at.
	 */
	public void testDropParameters() throws Exception {
		FlowDiagramElement.Config config = parse("<flow-diagram>"
			+ "<drop target='node' target-as='node' inputs='shown' parameters='row, column'"
			+ " refuse-if=\"$row == 'full' ? 'Full.' : null\">"
			+ "<target-executability><disabled-if"
			+ " expr=\"$row == 'locked' &amp;&amp; $node == 'n' ? 'Locked.' : null\"/></target-executability>"
			+ "<action class='" + Probe.class.getName() + "'/></drop>"
			+ "<createChart>reactFlowText('a')</createChart></flow-diagram>");
		FlowDropOperationConfig drop = config.getDrops().get(0);
		assertEquals("The editor offers the parameters.",
			List.of("objects", "paths", "node", "x", "y", "shown", "row", "column"),
			ActionScopes.scopeAt(drop).names());
		ActionScope rules = ActionScopes.scopeAt(drop.getTargetExecutability().get(0));
		assertEquals(List.of("shown", "node", "row", "column"), rules.names());
		assertEquals("The target stays the default.", "node", rules.defaultName());

		ViewContext context = context();
		context.registerChannel("shown", new DefaultViewChannel("shown"));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestFlowDiagramScript.class);
		DeclaredDrop declared = DeclaredDrop.compile(instantiation, drop, DropSignature.ONTO);
		instantiation.checkErrors();
		DropBinding binding = DeclaredDrop.bind(context, null, () -> {
			// Nothing to announce.
		}, List.of(declared));

		assertTrue(binding.check(onRow("n", "free")).isAccepted());
		assertFalse("Refused by the refusal function.", binding.check(onRow("n", "full")).isAccepted());
		assertFalse("Refused by the target rule.", binding.check(onRow("n", "locked")).isAccepted());
		assertTrue("The rule still sees the target.", binding.check(onRow("m", "locked")).isAccepted());

		DropRequest request = onRow("n", "free");
		binding.onDrop(request.event(request.location(DropMode.ONTO)));
		assertEquals("free", Probe._seen.get("row"));
		assertTrue(Probe._seen.has("column"));
		assertNull("Missing at the place.", Probe._seen.get("column"));
		assertFalse("A value of another drop.", Probe._seen.has("other"));
	}

	private static DropRequest onRow(String target, String row) {
		return DropRequest.at(null, null, List.of(DraggedObject.withoutTree("a")),
			new DropLocation.Onto(target, null, Map.of("row", row, "other", "o")));
	}

	/** Tests that a parameter named like another argument of the drop is a configuration error. */
	public void testDuplicateDropParameter() throws Exception {
		for (String option : List.of("parameters='row, row'", "parameters='target'", "inputs='row' parameters='row'",
			"as='row' parameters='row'")) {
			assertRejected("<flow-diagram><drop target='node' " + option + "/>"
				+ "<createChart>reactFlowText('a')</createChart></flow-diagram>");
		}
	}

	/**
	 * Tests that the arguments of a drop region are checked against the parameters of all drops of the
	 * diagram.
	 */
	public void testDropRegionArguments() throws Exception {
		String drops = "<drop target='node' parameters='row'/><file-drop target='diagram' parameters='column'/>";
		DropRegion region = (DropRegion) display(drops, "{'row': 'r', 'column': 'c'}").getModel().getRoot();
		assertEquals(Map.of("row", "r", "column", "c"), region.getArguments());
		assertNull(((DropRegion) display(drops, "null").getModel().getRoot()).getArguments());

		assertFailure(drops, "{'rwo': 'r'}", "rwo");
		assertFailure("", "{'row': 'r'}", "row");
		assertFailure(drops, "'r'", "r");
	}

	private static void assertFailure(String drops, String arguments, String expected) throws Exception {
		try {
			display(drops, arguments);
		} catch (TopLogicException ex) {
			assertTrue(String.valueOf(ex.getErrorKey()), String.valueOf(ex.getErrorKey()).contains(expected));
			return;
		}
		fail("Accepted: " + arguments);
	}

	private static FlowDiagramControl display(String drops, String arguments) throws ConfigurationException {
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestFlowDiagramScript.class);
		FlowDiagramElement element = (FlowDiagramElement) instantiation.getInstance(parse("<flow-diagram>" + drops
			+ "<createChart>reactFlowDropRegion(content: reactFlowText('a'), arguments: " + arguments
			+ ")</createChart></flow-diagram>"));
		instantiation.checkErrors();
		return (FlowDiagramControl) element.createControl(context());
	}

	private static ViewContext context() {
		return new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
	}

	/** Action remembering the arguments it was run with. */
	public static class Probe extends ArgumentsViewAction {

		static ActionArguments _seen;

		@Override
		public void execute(ReactContext context, ActionArguments arguments, Continuation continuation) {
			_seen = arguments;
			continuation.resume(arguments.value());
		}
	}

	/**
	 * Tests that a script declaring a parameter, and an input named like a handler, are rejected.
	 */
	public void testRejected() throws Exception {
		assertRejected("<flow-diagram inputs='selection'><createChart>s -> $s</createChart></flow-diagram>");
		assertRejected("<flow-diagram inputs='selection as onClick'>"
			+ "<handlers><handler name='onClick' class='" + TestHandler.class.getName() + "'/></handlers>"
			+ "<createChart>$onClick</createChart></flow-diagram>");
	}

	private static void assertRejected(String xml) throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(log);
		try {
			instantiation.getInstance(parse(xml));
		} catch (RuntimeException ex) {
			return;
		}
		assertTrue("The configuration must be rejected: " + xml, log.hasErrors());
	}

	private static FlowDiagramElement.Config parse(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFlowDiagramScript.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(FLOW_DIAGRAM,
			TypedConfiguration.getConfigurationDescriptor(FlowDiagramElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FlowDiagramElement.Config result = (FlowDiagramElement.Config) reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * {@link DiagramHandler} without behavior, standing for a configured handler.
	 */
	public static class TestHandler implements DiagramHandler {

		/**
		 * Configuration of a {@link TestHandler}.
		 */
		public interface Config<I extends TestHandler> extends FlowDiagramElement.Config.HandlerDefinition<I> {

			@Override
			@ClassDefault(TestHandler.class)
			Class<? extends I> getImplementationClass();
		}

		/**
		 * Creates a {@link TestHandler} from configuration.
		 */
		public TestHandler(InstantiationContext context, Config<?> config) {
			// No state.
		}
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The script is compiled and evaluated against the application model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestFlowDiagramScript.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE));
	}
}
