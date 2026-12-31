/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.view.command.ArgumentsProbe;
import test.com.top_logic.layout.view.command.TestExecutabilityArguments;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.layout.ToolbarGroupDisplay;
import com.top_logic.layout.react.control.nav.ReactAppBarControl;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.ButtonElement;
import com.top_logic.layout.view.element.CommandItemElement;
import com.top_logic.layout.view.element.SidebarElement;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link CommandReference}: a {@code <command-ref>} offers a command of an enclosing element
 * a second time, with the appearance, the executability and the effect of the original.
 */
public class TestCommandReference extends TestCase {

	/** The channel the commands of the test views take as input. */
	private static final String FLAG = "flag";

	/** The channel deciding whether an optional part of a test view is displayed. */
	private static final String SHOWN = "shown";

	/** The name the configurations of the test views are reported with. */
	private static final String VIEW_FILE = "test-command-ref.view.xml";

	private static final String PROBE = "<action class='" + ArgumentsProbe.class.getName() + "'/>";

	private ViewContext _context;

	private ViewChannel _flag;

	private ViewChannel _shown;

	/** The entries of the menu opened last. */
	private final List<MenuEntry> _menu = new ArrayList<>();

	/** The scripts of a command are compiled and evaluated in an interaction. */
	@Override
	public void runBare() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> inSystemContext(TestCommandReference.class, () -> {
			super.runBare();
			return null;
		});
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ArgumentsProbe.reset();
		_menu.clear();
		_flag = new DefaultViewChannel(FLAG);
		_shown = new DefaultViewChannel(SHOWN);
		_context = new DefaultViewContext(new PageContext()).withContextMenuOpener(new ContextMenuOpener(new Menu()));
		_context.registerChannel(FLAG, _flag);
		_context.registerChannel(SHOWN, _shown);
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		_context = null;
		super.tearDown();
	}

	/** The second button looks like the one of the toolbar and runs the same actions. */
	public void testToolbarCommand() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("create", "Create", "image='css:bi bi-plus'", ""),
			button("<command-ref name='create'/>"))));

		assertEquals(List.of("Create", "Create"), labels(buttons));
		assertEquals(state(buttons.get(0)).get(ButtonState.IMAGE__PROP), state(buttons.get(1)).get(ButtonState.IMAGE__PROP));

		for (ReactButtonControl button : buttons) {
			click(button);
		}
		assertEquals("Each of the buttons runs the command.", 2, ArgumentsProbe.SEEN.size());
	}

	/** Both buttons follow the input of the command, and run it with the same arguments. */
	public void testCommandBecomingExecutable() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("edit", "Edit", "inputs='" + FLAG + "'", "<executability><null-input-disabled/></executability>"),
			button("<command-ref name='edit'/>"))));

		assertEquals(List.of(true, true), disabled(buttons));
		_flag.set("on");
		assertEquals(List.of(false, false), disabled(buttons));

		buttons.forEach(TestCommandReference::click);
		assertEquals(2, ArgumentsProbe.SEEN.size());
		for (ActionArguments seen : ArgumentsProbe.SEEN) {
			assertEquals(List.of(FLAG), seen.names());
			assertEquals("on", seen.value());
		}

		_flag.set(null);
		assertEquals(List.of(true, true), disabled(buttons));
	}

	/** The second button of an upload command takes files. */
	public void testUploadCommand() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			"<upload-command name='attach' inputs='" + FLAG + "' accept='.txt' multiple='false'>" + PROBE
				+ "</upload-command>",
			button("<command-ref name='attach'/>"))));
		assertEquals(2, buttons.size());

		_flag.set("target");
		for (ReactButtonControl button : buttons) {
			assertTrue("Takes files: " + button, button instanceof UploadHandler);
			((UploadHandler) button).handleUpload(new DummyDisplayContext(),
				List.of(new TextPart(UploadSupport.FILE_PART, "report.txt", "content")));
		}

		assertEquals(2, ArgumentsProbe.SEEN.size());
		for (ActionArguments seen : ArgumentsProbe.SEEN) {
			assertEquals("report.txt", ((BinaryData) seen.value()).getName());
			assertEquals("target", seen.get(FLAG));
		}
	}

	/** A command without a button of its own is offered by its reference, which follows its state. */
	public void testHiddenOriginal() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("reset", "Reset", "inputs='" + FLAG + "' placement='NONE' label-expr=\"if($" + FLAG
				+ " == null, null, 'Reset ' + $" + FLAG + ")\"",
				"<executability><null-input-disabled/></executability>"),
			button("<command-ref name='reset'/>"))));

		assertEquals("The toolbar does not show the original.", List.of("Reset"), labels(buttons));
		assertEquals(List.of(true), disabled(buttons));

		_flag.set("all");
		assertEquals(List.of("Reset all"), labels(buttons));
		assertEquals(List.of(false), disabled(buttons));
	}

	/** The appearance written at the reference replaces the one of the original, a computed one as well. */
	public void testOwnAppearance() throws Exception {
		_flag.set("on");
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("create", "Create", "inputs='" + FLAG + "' image='css:bi bi-plus' label-expr=\"'Computed'\""
				+ " image-expr=\"'css:bi bi-star'\" tooltip-expr=\"'Computed tooltip'\" display='icon-only'", ""),
			button("<command-ref name='create' image='css:bi bi-flag' display='icon-label'>"
				+ "<label><en>Create the first one</en></label>"
				+ "<tooltip><en>Starts the list</en></tooltip>"
				+ "</command-ref>")
				+ button("<command-ref name='create'><label><en>Only the label</en></label></command-ref>"))));

		assertEquals(List.of("Computed", "Create the first one", "Only the label"), labels(buttons));
		assertEquals(List.of("Computed tooltip", "Starts the list", "Computed tooltip"),
			states(buttons, ButtonState.TOOLTIP__PROP));
		assertEquals(List.of("css:bi bi-star", "css:bi bi-flag", "css:bi bi-star"),
			states(buttons, ButtonState.IMAGE__PROP));
		assertEquals(
			List.of(ButtonDisplayMode.ICON_ONLY.getExternalName(), ButtonDisplayMode.ICON_LABEL.getExternalName(),
				ButtonDisplayMode.ICON_ONLY.getExternalName()),
			states(buttons, ButtonState.DISPLAY_MODE__PROP));
	}

	/** The key of the original stays with the original. */
	public void testKeyIsNotBoundTwice() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("create", "Create", "key='F4'", ""),
			button("<command-ref name='create'/>"))));

		assertEquals(2, buttons.size());
		assertEquals("F4", state(buttons.get(0)).get(ButtonState.KEY_GESTURE__PROP));
		assertNull(state(buttons.get(1)).get(ButtonState.KEY_GESTURE__PROP));
	}

	/** In a panel within a panel, the commands of both are found, the nearest one of a name. */
	public void testNestedPanels() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("both", "Outer both", "placement='NONE'", "")
				+ command("outer", "Outer", "placement='NONE'", ""),
			panel(command("both", "Inner both", "placement='NONE'", ""),
				button("<command-ref name='both'/>") + button("<command-ref name='outer'/>")))));

		assertEquals(List.of("Inner both", "Outer"), labels(buttons));
	}

	/** A reference can itself be referenced, both appearances apply. */
	public void testReferenceToReference() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("create", "Create", "placement='NONE' image='css:bi bi-plus'", ""),
			panel("<command-ref name='create'><label><en>Renamed</en></label></command-ref>",
				button("<command-ref name='create' image='css:bi bi-flag'/>")))));

		assertEquals(List.of("Renamed"), labels(buttons));
		assertEquals(List.of("css:bi bi-flag"), states(buttons, ButtonState.IMAGE__PROP));
		click(buttons.get(0));
		assertEquals(1, ArgumentsProbe.SEEN.size());
	}

	/** An unknown name is reported with the name and the place it is written at. */
	public void testUnknownName() throws Exception {
		ViewElement view = view(panel(command("create", "Create", "", ""), button("<command-ref name='craete'/>")));
		try {
			view.createControl(_context);
			fail("The name is unknown.");
		} catch (ConfigurationError ex) {
			String message = ex.getMessage();
			assertTrue("Names the command: " + message, message.contains("craete"));
			assertTrue("Names the place: " + message, message.contains(VIEW_FILE));
			assertTrue("Names what is available: " + message, message.contains("create"));
		}
	}

	/** Outside of any element with commands, every name is unknown. */
	public void testNoEnclosingScope() throws Exception {
		ViewElement view = view(button("<command-ref name='create'/>"));
		try {
			view.createControl(_context);
			fail("There is no command.");
		} catch (ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("create"));
		}
	}

	/** A property that cannot be changed at the reference is a configuration error. */
	public void testUnsupportedProperty() throws Exception {
		assertUnsupported("inputs='" + FLAG + "'", "", ViewCommand.Config.INPUTS);
		assertUnsupported("key='F4'", "", ViewCommand.Config.KEY);
		assertUnsupported("label-expr=\"'x'\"", "", ViewCommand.Config.LABEL_EXPR);
		assertUnsupported("", "<executability><null-input-disabled/></executability>",
			ExecutabilityConfig.EXECUTABILITY);
	}

	private void assertUnsupported(String attributes, String content, String property) throws Exception {
		try {
			view(panel(command("create", "Create", "", ""),
				button("<command-ref name='create' " + attributes + ">" + content + "</command-ref>")));
			fail("Not supported at a reference: " + property);
		} catch (ConfigurationException ex) {
			String message = String.valueOf(ex.getMessage()) + ex.getCause();
			assertTrue("Names the property: " + message, message.contains(property));
			assertTrue("Names the place: " + message, message.contains(VIEW_FILE));
		}
	}

	/** The button of the toolbar keeps following its command after the second one is gone. */
	public void testOriginalOutlivesReference() throws Exception {
		_shown.set(true);
		ReactControl view = display(panel(
			command("edit", "Edit", "inputs='" + FLAG + "'", "<executability><null-input-disabled/></executability>"),
			"<visible-if input='" + SHOWN + "' expr='$" + SHOWN + " == true'>"
				+ button("<command-ref name='edit'/>") + "</visible-if>"));
		assertEquals(List.of(true, true), disabled(buttons(view)));

		_shown.set(false);
		assertEquals(List.of(true), disabled(buttons(view)));
		_flag.set("on");
		assertEquals(List.of(false), disabled(buttons(view)));

		_shown.set(true);
		assertEquals("Displayed again, the reference shows the current state.", List.of(false, false),
			disabled(buttons(view)));
	}

	/** A command of the toolbar is offered in a context menu with a placement of its own. */
	public void testPlacementInContextMenu() throws Exception {
		ReactControl view = display(panel(
			command("create", "Create", "", ""),
			"<context-menu><commands>"
				+ "<command-ref name='create' placement='" + CommandPlacement.CONTEXT_MENU.name() + "'/>"
				+ "</commands><text/></context-menu>"));

		MenuRegionControl region = find(view, MenuRegionControl.class).get(0);
		region.executeClientCommand(MenuRegionControl.CMD_OPEN_MENU, Map.of());
		assertEquals(List.of("Create"), _menu.stream().map(MenuEntry::label).toList());
		assertEquals("The original stays in its toolbar.", List.of("Create"), labels(buttons(view)));
	}

	/**
	 * The client recognizes the command at every place offering it, so that it runs once when it is
	 * activated at two of them.
	 */
	public void testPlacesAreOneCommand() throws Exception {
		ReactControl view = display(panel(
			command("create", "Create", "", "") + command("reset", "Reset", "", ""),
			button("<command-ref name='create'/>")
				+ "<context-menu><commands>"
				+ "<command-ref name='create' placement='" + CommandPlacement.CONTEXT_MENU.name() + "'/>"
				+ "</commands><text/></context-menu>"));

		Map<Object, Object> ids = new HashMap<>();
		for (ReactButtonControl button : buttons(view)) {
			Object id = state(button).get(ButtonState.COMMAND_ID__PROP);
			assertNotNull(id);
			Object other = ids.put(state(button).get(ButtonState.LABEL__PROP), id);
			assertTrue("One command, one ID.", other == null || other.equals(id));
		}
		assertEquals(Set.of("Create", "Reset"), ids.keySet());
		assertFalse("Another command has another ID.", ids.get("Create").equals(ids.get("Reset")));

		find(view, MenuRegionControl.class).get(0).executeClientCommand(MenuRegionControl.CMD_OPEN_MENU, Map.of());
		assertEquals(List.of(ids.get("Create")), _menu.stream().map(MenuEntry::commandId).toList());
	}

	/** Each user and window has a command of its own: the views are built for each of them. */
	public void testViewsHaveCommandsOfTheirOwn() throws Exception {
		String content = panel(command("create", "Create", "", ""), "<text/>");
		Object first = state(buttons(display(content)).get(0)).get(ButtonState.COMMAND_ID__PROP);
		Object second = state(buttons(display(content)).get(0)).get(ButtonState.COMMAND_ID__PROP);
		assertFalse(first.equals(second));
	}

	/** A command without a button of its own is offered in the toolbar of a panel. */
	public void testPlacementOfHiddenOriginal() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("reset", "Reset", "placement='NONE'", ""),
			panel("<command-ref name='reset' placement='TOOLBAR'/>", "<text/>"))));

		assertEquals(List.of("Reset"), labels(buttons));
	}

	/** Without a placement at the reference, the one of the original applies. */
	public void testInheritedPlacement() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("reset", "Reset", "placement='NONE'", "") + command("create", "Create", "", ""),
			panel("<command-ref name='reset'/><command-ref name='create'/>", "<text/>"))));

		assertEquals("The command of the toolbar is in both toolbars, the hidden one in none.",
			List.of("Create", "Create"), labels(buttons));
	}

	/** A command folded into a menu by its clique is a button of its own in the clique of the reference. */
	public void testCliqueOfReference() throws Exception {
		ReactControl view = display(panel(
			command("recalculate", "Recalculate", "placement='NONE' clique='" + CommandCliques.MORE + "'", ""),
			panel("<command-ref name='recalculate' placement='TOOLBAR' clique='" + CommandCliques.CREATE + "'/>",
				"<text/>")
				+ panel("<command-ref name='recalculate' placement='TOOLBAR'/>", "<text/>")));

		assertEquals("Without a clique at the reference, the one of the original applies.",
			List.of(ToolbarGroupDisplay.INLINE.getExternalName(), ToolbarGroupDisplay.MENU.getExternalName()),
			groupDisplays(view));
	}

	/** The clique of the reference does not change the tone the command has by the one of the original. */
	public void testCliqueKeepsTone() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("delete", "Delete", "clique='" + CommandCliques.DELETE + "'", "")
				+ command("harmless", "Harmless", "", "")
				+ command("defused", "Defused", "tone='default' clique='" + CommandCliques.DELETE + "'", ""),
			button("<command-ref name='delete' clique='" + CommandCliques.CREATE + "'/>")
				+ button("<command-ref name='harmless' clique='" + CommandCliques.DELETE + "'/>")
				+ button("<command-ref name='defused' clique='" + CommandCliques.CREATE + "'/>"))));

		Map<Object, Object> toneOfOriginal = new HashMap<>();
		for (ReactButtonControl original : buttons.subList(0, 3)) {
			toneOfOriginal.put(state(original).get(ButtonState.LABEL__PROP), state(original).get(ButtonState.TONE__PROP));
		}
		assertEquals(ButtonTone.DANGER.getExternalName(), toneOfOriginal.get("Delete"));
		assertFalse(toneOfOriginal.get("Delete").equals(toneOfOriginal.get("Harmless")));
		for (ReactButtonControl second : buttons.subList(3, 6)) {
			Object label = state(second).get(ButtonState.LABEL__PROP);
			assertEquals("Tone of " + label, toneOfOriginal.get(label), state(second).get(ButtonState.TONE__PROP));
		}
	}

	/** How the groups of the filled toolbars below the given control are displayed. */
	private static List<Object> groupDisplays(ReactControl view) {
		List<Object> result = new ArrayList<>();
		for (ReactToolbarControl toolbar : find(view, ReactToolbarControl.class)) {
			for (Object group : (List<?>) state(toolbar).get(ReactToolbarControl.GROUPS)) {
				result.add(((Map<?, ?>) group).get(ReactToolbarControl.GROUP_DISPLAY));
			}
		}
		return result;
	}

	/** The value of a trigger is the main argument of the command, under the name the command gives it. */
	public void testValueOfTrigger() throws Exception {
		CommandScope scope = new CommandScope(List.of(
			model(_context, command("open", "Open", "inputs='" + FLAG + " as ticket'",
				"<executability><disabled-if expr='$ticket == null'/></executability>"), null),
			model(_context, command("plain", "Plain", "", ""), null)));
		ViewContext content = _context.withScope(CommandScope.class, scope);

		ViewCommandModel open = model(content, "<command-ref name='open'/>", "row");
		assertFalse("No value.", open.executability(null).isExecutable());
		assertTrue("Decides over the value of the trigger.", open.executability("r1").isExecutable());
		open.execute("r1");
		assertEquals("r1", ArgumentsProbe.SEEN.get(0).value());
		assertEquals("r1", ArgumentsProbe.SEEN.get(0).get("ticket"));

		model(content, "<command-ref name='plain'/>", "row").execute("r2");
		assertEquals("r2", ArgumentsProbe.SEEN.get(1).value());
	}

	/**
	 * The parameters of a click handler take the place of the inputs of the referenced command with
	 * the same name, for its rules and its actions; a missing value is {@code null}.
	 */
	public void testParametersOfClickHandler() throws Exception {
		_flag.set("channel");
		_shown.set("shown");
		ViewCommandModel show = clickHandler("parameters='month'",
			command("show", "Show", "inputs='" + FLAG + " as ticket, " + SHOWN + " as month'",
				"<executability><disabled-if expr=\"$month == 'locked'\"/></executability>"));

		assertFalse(show.executability("r1", Map.of("month", "locked")).isExecutable());
		show.execute("r1", Map.of("month", "May"));
		ActionArguments seen = ArgumentsProbe.SEEN.get(0);
		assertEquals("r1", seen.value());
		assertEquals("r1", seen.get("ticket"));
		assertEquals("May", seen.get("month"));

		show.execute("r1", Map.of());
		assertNull("Not the value of the input.", ArgumentsProbe.SEEN.get(1).get("month"));
	}

	/** A parameter named like the main argument of the referenced command is that argument. */
	public void testParameterForMainArgument() throws Exception {
		_flag.set("channel");
		ViewCommandModel show = clickHandler("parameters='month'",
			command("show", "Show", "inputs='" + FLAG + " as month'",
				"<executability><disabled-if expr='$month == null'/></executability>"));

		assertFalse("Not the clicked object.", show.executability("r1", Map.of()).isExecutable());
		show.execute("r1", Map.of("month", "May"));
		assertEquals("May", ArgumentsProbe.SEEN.get(0).value());
		assertEquals(List.of("month"), ArgumentsProbe.SEEN.get(0).names());
	}

	/** The parameters of a click handler are passed to the parameters of the referenced command, too. */
	public void testParameterOfReferencedCommand() throws Exception {
		String parameter = TestExecutabilityArguments.ParameterizedCommand.PARAMETER;
		ViewCommandModel show = clickHandler("parameters='" + parameter + "'",
			"<action class='" + TestExecutabilityArguments.ParameterizedCommand.class.getName() + "' name='show'>" + PROBE
				+ "</action>");

		show.execute("r1", Map.of(parameter, "t"));
		assertEquals("r1", ArgumentsProbe.SEEN.get(0).value());
		assertEquals("t", ArgumentsProbe.SEEN.get(0).get(parameter));
	}

	/** An upload command run by a click handler decides over the values of the parameters. */
	public void testParametersForUpload() throws Exception {
		String rule = "<executability><disabled-if expr=\"$month == 'locked'\"/></executability>";
		ViewCommandModel other = clickHandler("parameters='month'", "<upload-command name='show' inputs='" + FLAG
			+ " as ticket, " + SHOWN + " as month'>" + rule + PROBE + "</upload-command>");
		assertFalse(other.executability("r1", Map.of("month", "locked")).isExecutable());
		assertTrue(other.executability("r1", Map.of("month", "May")).isExecutable());

		ViewCommandModel main = clickHandler("parameters='month, ticket'", "<upload-command name='show' inputs='" + FLAG
			+ " as ticket, " + SHOWN + " as month'>" + rule + PROBE + "</upload-command>");
		assertFalse(main.executability("r1", Map.of("month", "locked")).isExecutable());
		assertTrue(main.executability("r1", Map.of("month", "May")).isExecutable());
	}

	/** A parameter the referenced command has no use for is an error naming handler, parameter and command. */
	public void testUnknownParameterOfClickHandler() throws Exception {
		try {
			clickHandler("parameters='month'", command("show", "Show", "inputs='" + FLAG + "'", ""));
			fail("The command has no input 'month'.");
		} catch (ConfigurationError ex) {
			String message = ex.getMessage();
			for (String part : List.of("'click'", "'month'", "'show'", FLAG)) {
				String name = part.replace("'", "");
				assertTrue(message, message.contains(name));
			}
		}
	}

	/** The model of a click handler with the given attributes running the given command by reference. */
	private ViewCommandModel clickHandler(String attributes, String command) throws Exception {
		CommandScope scope = new CommandScope(List.of(model(_context, command, null)));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestCommandReference.class);
		ConfigurationReader reader = new ConfigurationReader(instantiation,
			Collections.singletonMap("handler", TypedConfiguration.getConfigurationDescriptor(ClickHandlerConfig.class)));
		reader.setSource(CharacterContents.newContent("<handler name='click' " + attributes + "><action class='"
			+ CommandReference.class.getName() + "' name='show'/></handler>"));
		DeclaredClickHandler handler =
			DeclaredClickHandler.compile(instantiation, (ClickHandlerConfig) reader.read());
		instantiation.checkErrors();
		return handler.createModel(_context.withScope(CommandScope.class, scope));
	}

	/** An upload command run by a trigger asks for the files of the value of the trigger. */
	public void testUploadForValueOfTrigger() throws Exception {
		CommandScope scope = new CommandScope(List.of(
			model(_context, "<upload-command name='attach' inputs='" + FLAG + " as ticket'>"
				+ "<executability><null-input-disabled/></executability>" + PROBE + "</upload-command>", null)));

		ViewCommandModel attach =
			model(_context.withScope(CommandScope.class, scope), "<command-ref name='attach'/>", "row");
		assertTrue(attach instanceof ViewUploadCommandModel);
		assertFalse(attach.executability(null).isExecutable());
		assertTrue(attach.executability("r1").isExecutable());
		ActionArguments arguments = attach.arguments("r1", Map.of(UploadCommand.FILE_ARGUMENT, "f"));
		assertEquals("r1", arguments.get("ticket"));
		assertEquals("f", arguments.value());
	}

	/** The commands of an app bar are found from the content of the shell. */
	public void testAppBarCommand() throws Exception {
		ReactControl view = display("<app-shell><header><app-bar><commands>"
			+ command("create", "Create", "", "")
			+ "</commands></app-bar></header><content>"
			+ button("<command-ref name='create'/>") + "</content></app-shell>");

		assertEquals(List.of("Create", "Create"), labels(buttons(view)));
	}

	/** The commands of the section and of the panel around it are found from the content of a section. */
	public void testAccordionSection() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("outer", "Outer", "placement='NONE'", ""),
			"<accordion><section id='s' expanded='true'><label><en>Section</en></label><commands>"
				+ command("own", "Own", "placement='NONE'", "") + "</commands>"
				+ button("<command-ref name='own'/>") + button("<command-ref name='outer'/>")
				+ "</section></accordion>")));

		assertEquals(List.of("Own", "Outer"), labels(buttons));
	}

	/** A form lists a command of the panel around it, which the toolbar shows while the form is displayed. */
	public void testReferenceInForm() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("reset", "Reset", "placement='NONE'", ""),
			"<form input='" + FLAG + "'><commands><command-ref name='reset' placement='TOOLBAR'/></commands></form>")));

		int reset = labels(buttons).indexOf("Reset");
		assertTrue("Beside the commands of the form itself: " + labels(buttons), reset >= 0);
		click(buttons.get(reset));
		assertEquals(1, ArgumentsProbe.SEEN.size());
		assertNull("Runs in the context of the panel, not in the form.",
			((ViewContext) ArgumentsProbe.CONTEXTS.get(0)).getFormModel());
	}

	/**
	 * A page offering a command of the app bar takes the changed command when the view of the bar
	 * changes, also if the time stamp of the file does not tell the change.
	 */
	public void testReloadOfViewDeclaringCommand() throws Exception {
		File webapp = Files.createTempDirectory("tl-command-reference").toFile();
		FileManager fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(webapp));
		try {
			File bar = write(webapp, "bar.view.xml", appBar("Create"));
			long modified = bar.lastModified();
			write(webapp, "page.view.xml", panel("", button("<command-ref name='create'/>")));
			write(webapp, "other.view.xml", button(command("other", "Other", "", "")));
			write(webapp, "shell.view.xml", "<app-shell><header><view-ref view='bar.view.xml'/></header>"
				+ "<content><stack><view-ref view='page.view.xml'/><view-ref view='other.view.xml'/></stack></content></app-shell>");
			String shell = ViewLoader.fullPath("shell.view.xml");
			ReactControl view = ViewUnitControl.forView(_context, shell, ViewLoader.loadView(shell));
			attach(view);
			List<ReactButtonControl> before = buttons(view);
			assertEquals(List.of("Create", "Other", "Create"), labels(before));

			write(webapp, "bar.view.xml", appBar("Add"));
			assertTrue(bar.setLastModified(modified));
			assertEquals(modified, bar.lastModified());
			_context.fireViewChanged(Set.of(ViewLoader.fullPath("bar.view.xml")));
			attach(view);

			List<ReactButtonControl> after = buttons(view);
			assertEquals(List.of("Add", "Other", "Add"), labels(after));
			assertSame("A view without a reference to the changed one is kept.", before.get(1), after.get(1));
			click(after.get(0));
			assertEquals(1, ArgumentsProbe.SEEN.size());

			_context.fireViewChanged(Set.of(shell));
			assertEquals("Each view is built once.", List.of("Add", "Other", "Add"), labels(buttons(view)));
		} finally {
			FileManager.setInstance(fileManagerBefore);
			FileUtilities.deleteR(webapp);
		}
	}

	private static String appBar(String label) {
		return "<app-bar><commands>" + command("create", label, "", "") + "</commands></app-bar>";
	}

	private static File write(File webapp, String view, String content) throws IOException {
		Path file = new File(webapp, ViewLoader.fullPath(view).substring(1)).toPath();
		Files.createDirectories(file.getParent());
		Files.writeString(file, "<view>" + content + "</view>");
		return file.toFile();
	}

	/** An alert shows the icon of a referenced command beside its label, as for a command of its own. */
	public void testAlertShowsIconOfOriginal() throws Exception {
		List<ReactButtonControl> buttons = buttons(display(panel(
			command("create", "Create", "placement='NONE' image='css:bi bi-plus' display='icon-only'", ""),
			"<alert><message><en>Nothing here</en></message><command-ref name='create'/></alert>")));

		assertEquals(List.of(ButtonDisplayMode.ICON_LABEL.getExternalName()),
			states(buttons, ButtonState.DISPLAY_MODE__PROP));
	}

	/** The command of a button is written directly in it, or as its action. */
	public void testSpellingsInButton() throws Exception {
		String reference = "<command-ref name='create'/>";
		String action = "<action class='" + CommandReference.class.getName() + "' name='create'/>";
		for (String content : List.of(reference, action)) {
			ButtonElement.Config config = (ButtonElement.Config) config(button(content)).getContent();
			assertTrue(content, config.getAction() instanceof CommandReference.Config);
			assertEquals("create", ((CommandReference.Config) config.getAction()).getName());
			assertEquals(List.of("Create", "Create"),
				labels(buttons(display(panel(command("create", "Create", "", ""), button(content))))));
		}

		ButtonElement.Config generic = (ButtonElement.Config) config(button(command("own", "Own", "", ""))).getContent();
		assertTrue(generic.getAction() instanceof GenericViewCommand.Config);
	}

	/** The command of a sidebar item is written directly in it, or as its action. */
	public void testSpellingsInCommandItem() throws Exception {
		for (String content : List.of("<command-ref name='create'/>",
			"<action class='" + CommandReference.class.getName() + "' name='create'/>")) {
			ViewElement.Config config =
				config("<sidebar><command-item id='item'>" + content + "</command-item></sidebar>");
			CommandItemElement.Config item =
				(CommandItemElement.Config) ((SidebarElement.Config) config.getContent())
					.getItems().get(0);
			assertTrue(content, item.getAction() instanceof CommandReference.Config);
		}
	}

	private static String panel(String commands, String content) {
		return "<panel><commands>" + commands + "</commands>" + content + "</panel>";
	}

	private static String button(String content) {
		return "<button>" + content + "</button>";
	}

	private static String command(String name, String label, String attributes, String content) {
		return "<generic-command name='" + name + "' " + attributes + "><label><en>" + label + "</en></label>"
			+ content + PROBE + "</generic-command>";
	}

	/** The model of the given command run by a trigger supplying a value of the given name. */
	private static ViewCommandModel model(ViewContext context, String command, String trigger) throws Exception {
		ViewCommand.Config config =
			(ViewCommand.Config) ((ButtonElement.Config) config(button(command)).getContent()).getAction();
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestCommandReference.class);
		ViewCommand instance = trigger == null ? instantiation.getInstance(config)
			: ViewCommands.instantiate(instantiation, config, trigger);
		instantiation.checkErrors();
		return ViewCommandModel.forCommand(context, instance, config, trigger);
	}

	private static ViewElement.Config config(String content) throws ConfigurationException {
		return ViewLoader.parseConfig(
			List.of(CharacterContents.newContent("<view>" + content + "</view>", VIEW_FILE)));
	}

	private static ViewElement view(String content) throws ConfigurationException {
		return ViewLoader.instantiateView(config(content));
	}

	/** The displayed control of a view with the given content. */
	private ReactControl display(String content) throws ConfigurationException {
		ReactControl result = (ReactControl) view(content).createControl(_context);
		attach(result);
		return result;
	}

	/** Displays the given control with all it contains, as rendering it does. */
	private static void attach(ReactControl control) {
		control.attach();
		control.stateAsJSON();
		control.displayedChildren().forEach(TestCommandReference::attach);
	}

	private static List<ReactButtonControl> buttons(ReactControl control) {
		return find(control, ReactButtonControl.class);
	}

	/** The displayed controls of the given type, in the order toolbar before content. */
	private static <T> List<T> find(ReactControl control, Class<T> type) {
		List<T> result = new ArrayList<>();
		if (type.isInstance(control)) {
			result.add(type.cast(control));
		}
		List<ReactControl> children = new ArrayList<>(control.displayedChildren());
		children.sort((a, b) -> Boolean.compare(isContent(a), isContent(b)));
		children.forEach(child -> result.addAll(find(child, type)));
		return result;
	}

	private static boolean isContent(ReactControl control) {
		return !(control instanceof ReactToolbarControl)
			&& !(control instanceof ReactAppBarControl);
	}

	private static List<String> labels(List<ReactButtonControl> buttons) {
		return buttons.stream().map(button -> (String) state(button).get(ButtonState.LABEL__PROP)).toList();
	}

	private static List<Boolean> disabled(List<ReactButtonControl> buttons) {
		return buttons.stream().map(button -> Boolean.TRUE.equals(state(button).get(ButtonState.DISABLED__PROP)))
			.toList();
	}

	private static List<Object> states(List<ReactButtonControl> buttons, String property) {
		List<Object> result = new ArrayList<>();
		buttons.forEach(button -> result.add(state(button).get(property)));
		return result;
	}

	private static void click(ReactButtonControl button) {
		button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private static Map<?, ?> state(ReactControl control) {
		String json = control.stateAsJSON();
		try {
			return (Map<?, ?>) JSON.fromString(json);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not a state object: " + json, ex);
		}
	}

	/** Keeps the entries of the menu opened. */
	private final class Menu implements MenuRenderer {

		Menu() {
			super();
		}

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler, Runnable closeHandler) {
			_menu.addAll(items);
		}

		@Override
		public void hide() {
			// Nothing displayed.
		}
	}

	/** The page the views are displayed on, which holds no object others observe. */
	private static final class PageContext extends DefaultReactContext {

		PageContext() {
			super("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		}

		@Override
		public ModelScope getModelScope() {
			return null;
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, which resolves the element tags of a view,
	 * the services evaluating the scripts of a command, and those labels and toolbars need.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestCommandReference.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, CommandCliqueService.Module.INSTANCE));
	}
}
