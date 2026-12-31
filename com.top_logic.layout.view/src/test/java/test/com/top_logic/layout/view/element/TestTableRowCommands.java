/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.command.ArgumentsProbe;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.DisabledIf;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.VisibleIf;
import com.top_logic.layout.view.element.AbstractTableElement;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.CellContent;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@link AbstractTableElement.Config#getRowCommands() row commands} of a
 * {@link TableElement table} and a {@link TreeTableElement tree table}: one column per command,
 * before the activation button, each button deciding by the command's rules for its row, running
 * the command with its row and leaving the selection as it is.
 */
public class TestTableRowCommands extends BasicTestCase {

	/** Name of the views given inline. */
	private static final String INLINE_VIEW = "inline-row-commands.view.xml";

	/** Name of the channel holding the object the rows of a tree table are the children of. */
	private static final String INPUT = "input";

	/** Name of the selection channel. */
	private static final String SELECTED = "selected";

	/** The object the rows of a tree table are the children of, displayed as no row. */
	private static final String ROOT = "root";

	/** A row every command accepts. */
	private static final String OPEN = "open";

	/** A row the {@link VisibleIf} rule of the {@link #FIRST} command hides it for. */
	private static final String HIDDEN = "hidden";

	/** A row the {@link DisabledIf} rule of the {@link #FIRST} command disables it for. */
	private static final String DISABLED = "disabled";

	/** The reason the {@link DisabledIf} rule gives for the {@link #DISABLED} row. */
	private static final String REASON = "The row is locked.";

	/** The rows, in display order. */
	private static final List<String> ROWS = List.of(OPEN, HIDDEN, DISABLED);

	/** Tooltip of the first row command, which decides by rules over its row. */
	private static final String FIRST = "first";

	/** Tooltip of the second row command, which accepts every row. */
	private static final String SECOND = "second";

	/** Tooltip of the activation command. */
	private static final String ACTIVATE = "activate";

	/** The client command a button press sends. */
	private static final String CMD_CLICK = ReactButtonControl.CMD_CLICK;

	private ViewContext _context;

	private ViewChannel _selected;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		ArgumentsProbe.reset();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_selected = register(SELECTED);
		register(INPUT).set(ROOT);
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		_context = null;
		_selected = null;

		super.tearDown();
	}

	private ViewChannel register(String name) {
		ViewChannel channel = new DefaultViewChannel(name);
		_context.registerChannel(name, channel);
		return channel;
	}

	/**
	 * Two row commands and an activation command give three pinned columns: the row commands in
	 * the order of the configuration, the activation button last. None of them is exported.
	 */
	public void testColumnOrder() throws Exception {
		TableViewControl<?> control = tableControl(true, AbstractTableElement.Config.DEFAULT_ACTIVATE_AS);
		control.attach();
		try {
			List<String> commandColumns = commandColumns(control);
			assertEquals("One column per row command and one for the activation.", 3, commandColumns.size());
			assertEquals(FIRST, tooltip(button(control, commandColumns.get(0), OPEN)));
			assertEquals(SECOND, tooltip(button(control, commandColumns.get(1), OPEN)));
			assertEquals("The activation button is the last column.", ACTIVATE,
				tooltip(button(control, commandColumns.get(2), OPEN)));
			for (String column : commandColumns) {
				assertFalse("A command column is not exported: " + column,
					control.getView().column(column).exportable());
			}
		} finally {
			control.detach();
		}
	}

	/**
	 * Without an activation command, the row commands are offered all the same.
	 */
	public void testWithoutActivation() throws Exception {
		TableViewControl<?> control = tableControl(false, AbstractTableElement.Config.DEFAULT_ACTIVATE_AS);
		control.attach();
		try {
			List<String> commandColumns = commandColumns(control);
			assertEquals("Only the row commands have columns.", 2, commandColumns.size());
			assertEquals(FIRST, tooltip(button(control, commandColumns.get(0), OPEN)));
			assertEquals(SECOND, tooltip(button(control, commandColumns.get(1), OPEN)));
		} finally {
			control.detach();
		}
	}

	/**
	 * The rules of a row command decide per row: a rejected row shows a disabled button naming the
	 * reason, a hidden row an empty cell, the other rows an enabled button. A command without rules
	 * is offered on every row.
	 */
	public void testExecutabilityPerRow() throws Exception {
		TableViewControl<?> control = tableControl(true, AbstractTableElement.Config.DEFAULT_ACTIVATE_AS);
		control.attach();
		try {
			List<String> commandColumns = commandColumns(control);
			String first = commandColumns.get(0);
			String second = commandColumns.get(1);

			Map<?, ?> open = state(button(control, first, OPEN));
			assertNotSame(Boolean.TRUE, open.get(ButtonState.DISABLED__PROP));

			Map<?, ?> disabled = state(button(control, first, DISABLED));
			assertEquals("A rejected row shows a disabled button.", Boolean.TRUE,
				disabled.get(ButtonState.DISABLED__PROP));
			assertEquals("The disabled button names the reason.", REASON, disabled.get(ButtonState.TOOLTIP__PROP));

			assertEquals("A row the command is hidden for has an empty cell.", CellContent.EMPTY,
				cell(control, first, HIDDEN));

			for (String row : ROWS) {
				assertNotSame("The second command accepts every row: " + row, Boolean.TRUE,
					state(button(control, second, row)).get(ButtonState.DISABLED__PROP));
			}

			assertNotNull("Pressing a disabled button is refused.",
				CommandFailures.outcome(() -> button(control, first, DISABLED).executeClientCommand(CMD_CLICK, Map.of())));
			assertEquals("A disabled button runs nothing.", List.of(), ArgumentsProbe.SEEN);
		} finally {
			control.detach();
		}
	}

	/**
	 * Pressing the button of a row command runs the command with that row as its main argument and
	 * leaves the selection as it is.
	 */
	public void testPressRunsWithRowAndKeepsSelection() throws Exception {
		TableViewControl<?> control = tableControl(true, AbstractTableElement.Config.DEFAULT_ACTIVATE_AS);
		control.attach();
		try {
			String second = commandColumns(control).get(1);
			button(control, second, DISABLED).executeClientCommand(CMD_CLICK, Map.of());

			assertEquals("The command runs once.", 1, ArgumentsProbe.SEEN.size());
			assertEquals("The command runs with the row of its button.", DISABLED,
				ArgumentsProbe.SEEN.get(0).value());
			assertEquals("The row is the argument named by activate-as.", DISABLED,
				ArgumentsProbe.SEEN.get(0).get(AbstractTableElement.Config.DEFAULT_ACTIVATE_AS));
			assertNull("A row command does not select its row.", _selected.get());
			assertTrue("A row command does not select its row.", control.getSelectedKeys().isEmpty());
		} finally {
			control.detach();
		}
	}

	/** The buttons stay when the table is updated, so that a press already on its way is not lost. */
	public void testButtonStaysWithUpdate() throws Exception {
		TableViewControl<?> control = tableControl(true, AbstractTableElement.Config.DEFAULT_ACTIVATE_AS);
		control.attach();
		try {
			List<ReactControl> before = buttons(control);
			assertFalse(before.isEmpty());
			control.refreshData();
			assertEquals(before, buttons(control));

			before.get(0).executeClientCommand(CMD_CLICK, Map.of());
			assertEquals(OPEN, ArgumentsProbe.SEEN.get(0).value());
		} finally {
			control.detach();
		}
	}

	/** The buttons in the cells the table displays. */
	private static List<ReactControl> buttons(TableViewControl<?> control) {
		return control.displayedChildren().stream().filter(ReactButtonControl.class::isInstance)
			.map(ReactControl.class::cast).toList();
	}

	/**
	 * In a tree table, the row commands follow the {@link AbstractTableElement.Config#getOnActivateAs()
	 * activate-as} name: their rules and their actions see the row under it.
	 */
	public void testTreeTableActivateAs() throws Exception {
		String node = "node";
		TableViewControl<?> control = treeTableControl(node);
		control.attach();
		try {
			List<String> commandColumns = commandColumns(control);
			assertEquals(3, commandColumns.size());
			String first = commandColumns.get(0);
			assertEquals("The rules see the row under the activate-as name.", CellContent.EMPTY,
				cell(control, first, HIDDEN));
			assertEquals(Boolean.TRUE, state(button(control, first, DISABLED)).get(ButtonState.DISABLED__PROP));

			button(control, first, OPEN).executeClientCommand(CMD_CLICK, Map.of());
			assertEquals(1, ArgumentsProbe.SEEN.size());
			assertEquals("The row is the argument named by activate-as.", OPEN,
				ArgumentsProbe.SEEN.get(0).get(node));
			assertNull("A row command does not select its row.", _selected.get());
		} finally {
			control.detach();
		}
	}

	/** The names of the columns pinned to the end of the table, in display order. */
	private static List<String> commandColumns(TableViewControl<?> control) {
		List<String> result = new ArrayList<>();
		for (ColumnView column : control.getView().columns()) {
			if (column.pinnedEnd()) {
				result.add(column.name());
			}
		}
		return result;
	}

	/** The content the table shows in the given column of the row displaying the given object. */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static CellContent cell(TableViewControl<?> control, String column, String object) {
		TableView view = control.getView();
		for (Row<?> row : (List<Row<?>>) view.allRows()) {
			if (object.equals(row.data())) {
				return view.cell(row, column);
			}
		}
		throw new AssertionError("No row displays: " + object);
	}

	/** The button the table shows in the given column of the row displaying the given object. */
	private ReactButtonControl button(TableViewControl<?> control, String column, String object) {
		CellContent content = cell(control, column, object);
		assertTrue("The cell carries a control factory: " + content, content instanceof CellContent.Raw);
		Object payload = ((CellContent.Raw) content).payload();
		assertTrue("The payload builds the cell control: " + payload, payload instanceof CellControlFactory);
		ReactControl button = ((CellControlFactory) payload).create(_context);
		assertTrue("The cell control is a button: " + button, button instanceof ReactButtonControl);
		return (ReactButtonControl) button;
	}

	private static String tooltip(ReactButtonControl button) throws Exception {
		return (String) state(button).get(ButtonState.TOOLTIP__PROP);
	}

	/** The state of the given control as the client parses it. */
	private static Map<?, ?> state(ReactControl control) throws Exception {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	/**
	 * A command recording its runs in the {@link ArgumentsProbe}, told apart by its tooltip.
	 *
	 * @param tag
	 *        The tag of the command's configuration.
	 * @param tooltip
	 *        The tooltip of the command.
	 * @param variable
	 *        The name of the row in the rules, {@code null} for a command without rules.
	 */
	private static String command(String tag, String tooltip, String variable) {
		String rules = variable == null ? "" : """
			<executability>
				<%s expr='$%s != "%s"'/>
				<%s expr='if($%s == "%s", "%s")'/>
			</executability>
			""".formatted(VisibleIf.Config.TAG_NAME, variable, HIDDEN,
			DisabledIf.Config.TAG_NAME, variable, DISABLED, REASON);
		return """
			<%s class="%s" tooltip-expr='"%s"'>
				%s
				<action class="%s"/>
			</%s>
			""".formatted(tag, GenericViewCommand.class.getName(), tooltip, rules,
			ArgumentsProbe.class.getName(), tag);
	}

	/** The row commands and, if requested, the activation command, deciding over the given name. */
	private static String commands(boolean withActivation, String variable) {
		return """
			<row-commands>
				%s
				%s
			</row-commands>
			%s
			""".formatted(command("command", FIRST, variable), command("command", SECOND, null),
			withActivation ? command("on-activate", ACTIVATE, null) : "");
	}

	private TableViewControl<?> tableControl(boolean withActivation, String activateAs) throws ConfigurationException {
		String view = """
			<view>
				<table selection="%s" activate-as="%s">
					<rows>["%s"]</rows>
					<columns>
						<computed-column name="value" type="tl.core:String">
							<value>$row</value>
						</computed-column>
					</columns>
					%s
				</table>
			</view>
			""".formatted(SELECTED, activateAs, String.join("\", \"", ROWS), commands(withActivation, activateAs));
		TableElement element = (TableElement) instantiate(view);
		return (TableViewControl<?>) element.createControl(_context);
	}

	private TableViewControl<?> treeTableControl(String activateAs) throws ConfigurationException {
		String view = """
			<view>
				<tree-table selection="%s" activate-as="%s">
					<inputs>
						<input channel="%s"/>
					</inputs>
					<root>$%s</root>
					<children>if($node == "%s", ["%s"], [])</children>
					<columns>
						<computed-column name="value" type="tl.core:String">
							<value>$row</value>
						</computed-column>
					</columns>
					%s
				</tree-table>
			</view>
			""".formatted(SELECTED, activateAs, INPUT, INPUT, ROOT, String.join("\", \"", ROWS),
			commands(true, activateAs));
		TreeTableElement element = (TreeTableElement) instantiate(view);
		return (TableViewControl<?>) element.createControl(_context);
	}

	private static Object instantiate(String view) throws ConfigurationException {
		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, INLINE_VIEW)));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestTableRowCommands.class);
		Object element = instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		return element;
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The rows, the columns and the rules are TL-Script expressions, whose compilation and
	 *           evaluation need the application model and the
	 *           {@link com.top_logic.knowledge.service.KnowledgeBase} they are executed against.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTableRowCommands.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

}
