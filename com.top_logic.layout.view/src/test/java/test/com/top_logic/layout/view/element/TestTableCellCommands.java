/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.command.ArgumentsProbe;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.table.CellContentReactAdapter;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.CellCommand;
import com.top_logic.layout.view.table.CellCommandConfig;
import com.top_logic.layout.view.table.ColumnBinding;
import com.top_logic.layout.view.table.ColumnExport;
import com.top_logic.layout.view.table.ColumnHeader;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Aggregator;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.Group;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;
import com.top_logic.table.impl.SimpleGroup;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@link CellCommandConfig#getOnActivate() command} of the cell values of a column, in a
 * {@link TableElement table} and a {@link TreeTableElement tree table}.
 */
public class TestTableCellCommands extends BasicTestCase {

	private static final String INLINE_VIEW = "inline-cell-commands.view.xml";

	private static final String INPUT = "input";

	private static final String SELECTED = "selected";

	/** Channel holding the value the command is disabled for. */
	private static final String LOCKED = "locked";

	private static final String ROOT = "root";

	private static final String OPEN = "open";

	private static final String HIDDEN = "hidden";

	private static final String OTHER = "other";

	/** A row without a value in the column {@link #COMPUTED}. */
	private static final String EMPTY = "empty";

	private static final String REASON = "The value is locked.";

	private static final List<String> ROWS = List.of(OPEN, HIDDEN, OTHER, EMPTY);

	private static final String COMPUTED = "computed";

	/** Name of the column of the column object {@code a}. */
	private static final String DYNAMIC_A = "dynamic.a";

	/** Name of the column of the column object {@code b}. */
	private static final String DYNAMIC_B = "dynamic.b";

	private ViewContext _context;

	private ViewChannel _selected;

	private ViewChannel _locked;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		ArgumentsProbe.reset();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_selected = register(SELECTED);
		_locked = register(LOCKED);
		_locked.set("none");
		register(INPUT).set(ROOT);
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		_context = null;
		_selected = null;
		_locked = null;

		super.tearDown();
	}

	private ViewChannel register(String name) {
		ViewChannel channel = new DefaultViewChannel(name);
		_context.registerChannel(name, channel);
		return channel;
	}

	/**
	 * The value is displayed in a button named by the value and the heading of the column.
	 */
	public void testButtonShowsValue() throws Exception {
		withTable(table("", ""), control -> {
			ReactButtonControl button = button(control, COMPUTED, OPEN);
			assertEquals("open!, Heading", state(button).get(ButtonState.LABEL__PROP));
			assertEquals("The value is displayed by the control of the column.", 1,
				button.displayedChildren().size());
		});
	}

	/**
	 * A press runs the command with the value as main argument and the row, leaves the selection as it
	 * is and does not run the activation command of the table.
	 */
	public void testPressRunsWithValueAndRow() throws Exception {
		withTable(table("", activation()), control -> {
			press(control, COMPUTED, OPEN);

			ActionArguments arguments = onlyRun();
			assertEquals("open!", arguments.value());
			assertEquals("open!", arguments.get("value"));
			assertEquals(OPEN, arguments.get("row"));
			assertNull("The press selects nothing.", _selected.get());
			assertTrue(control.getSelectedKeys().isEmpty());
		});
	}

	/** The columns of a declaration for several objects run the command with their own object. */
	public void testColumnObject() throws Exception {
		withTable(table("", ""), control -> {
			press(control, DYNAMIC_B, OPEN);

			ActionArguments arguments = onlyRun();
			assertEquals("open/b", arguments.value());
			assertEquals(OPEN, arguments.get("row"));
			assertEquals("b", arguments.get("column"));
		});
	}

	/** The arguments have the names the table and the column give them. */
	public void testRenamedArguments() throws Exception {
		String columns = """
			<dynamic-columns name="dynamic" column-as="year" value-as="amount" type="tl.core:String">
				<columns>["a", "b"]</columns>
				<value>$account + "/" + $year</value>
				%s
			</dynamic-columns>
			""".formatted(command("<visible-if expr='$account == \"open\" &amp;&amp; $year == \"a\" "
			+ "&amp;&amp; $amount == \"open/a\"'/>").replace("$value", "$amount"));
		withTable(tableOf("row-as='account'", columns, ""), control -> {
			assertPlain(control, DYNAMIC_B, OPEN);
			press(control, DYNAMIC_A, OPEN);

			ActionArguments arguments = onlyRun();
			assertEquals(OPEN, arguments.get("account"));
			assertEquals("a", arguments.get("year"));
			assertEquals("open/a", arguments.get("amount"));
		});
	}

	/** The rules decide for each cell, over its value, its row and its column. */
	public void testExecutabilityPerCell() throws Exception {
		_locked.set("other/a");
		withTable(table("", ""), control -> {
			assertEnabled(control, DYNAMIC_A, OPEN);
			assertPlain(control, DYNAMIC_A, HIDDEN);
			assertDisabled(control, DYNAMIC_A, OTHER);
			assertEnabled(control, DYNAMIC_B, OTHER);

			assertNotNull("Pressing the disabled button is refused.",
				CommandFailures.outcome(() -> press(control, DYNAMIC_A, OTHER)));
			assertEquals(List.of(), ArgumentsProbe.SEEN);
		});
	}

	/** A button that is still enabled on the client does not run a command disabled since. */
	public void testRefusedWhenDisabledSince() throws Exception {
		withTable(table("", ""), control -> {
			ReactButtonControl button = button(control, DYNAMIC_A, OPEN);
			_locked.set("open/a");
			assertNotNull(CommandFailures.outcome(() -> click(button)));
			assertEquals(List.of(), ArgumentsProbe.SEEN);
		});
	}

	/**
	 * A new value of an input channel updates the buttons for which the command decides differently.
	 */
	public void testFollowsChannel() throws Exception {
		withTable(table("", ""), this::assertFollowsChannel);
	}

	/** As {@link #testFollowsChannel()}, in a tree table. */
	public void testFollowsChannelInTree() throws Exception {
		withTable(treeTable(), this::assertFollowsChannel);
	}

	private void assertFollowsChannel(TableViewControl<?> control) throws Exception {
		ReactButtonControl changing = displayed(control, "open/a, a");
		ReactButtonControl staying = displayed(control, "other/a, a");
		assertNotNull(changing);
		assertNotNull(staying);

		_locked.set("open/a");
		ReactButtonControl changed = displayed(control, "open/a, a");
		assertSame("The button stays, with its focus.", changing, changed);
		assertEquals(Boolean.TRUE, state(changed).get(ButtonState.DISABLED__PROP));
		assertEquals(REASON, state(changed).get(ButtonState.TOOLTIP__PROP));
		assertSame(staying, displayed(control, "other/a, a"));
		assertEquals(Boolean.FALSE, state(staying).get(ButtonState.DISABLED__PROP));

		_locked.set("none");
		assertEquals(Boolean.FALSE, state(displayed(control, "open/a, a")).get(ButtonState.DISABLED__PROP));

		control.detach();
		_locked.set("open/a");
		assertEquals("Nothing is followed once the table is closed.", Boolean.FALSE,
			state(displayed(control, "open/a, a")).get(ButtonState.DISABLED__PROP));
	}

	/**
	 * A cell keeps its button when it is updated: a press on its way - the one that ends the input in
	 * another cell, say - runs the command with the value the cell has then.
	 */
	public void testPressDuringUpdate() throws Exception {
		Object[] value = { "former" };
		Column<Object, ?> column = commandColumn(value);
		ReactButtonControl button =
			(ReactButtonControl) CellContentReactAdapter.toControl(_context, column.renderCell(OPEN));
		ReactControl former = button.displayedChildren().iterator().next();

		value[0] = "locked";
		_locked.set("locked");
		assertTrue(factory(column).update(button));
		assertEquals("locked, Heading", state(button).get(ButtonState.LABEL__PROP));
		assertEquals(Boolean.TRUE, state(button).get(ButtonState.DISABLED__PROP));
		assertNull("The former display is disposed.", _context.getSSEQueue().getControl(former.getID()));

		value[0] = "new";
		assertTrue(factory(column).update(button));
		assertEquals("new, Heading", state(button).get(ButtonState.LABEL__PROP));
		assertEquals(Boolean.FALSE, state(button).get(ButtonState.DISABLED__PROP));
		assertNull(state(button).get(ButtonState.TOOLTIP__PROP));
		assertTrue(button.displayedChildren().iterator().next().stateAsJSON().contains("new"));
		click(button);
		assertEquals("new", onlyRun().value());

		assertFalse("The button of another command.", factory(commandColumn(value)).update(button));
	}

	private static CellControlFactory factory(Column<Object, ?> column) {
		return (CellControlFactory) ((CellContent.Raw) column.renderCell(OPEN)).payload();
	}

	/** In a tree table, the command runs with the node and leaves the selection as it is. */
	public void testTreeTable() throws Exception {
		_locked.set("other/a");
		withTable(treeTable(), control -> {
			assertPlain(control, DYNAMIC_A, HIDDEN);
			assertDisabled(control, DYNAMIC_A, OTHER);
			press(control, DYNAMIC_A, OPEN);
			assertEquals(OPEN, onlyRun().get("row"));
			assertNull(_selected.get());
		});
	}

	/** A cell without a value, one with an empty text and a group header offer no command. */
	public void testNoCommandWithoutValue() throws Exception {
		withTable(table("", ""), control -> assertPlain(control, COMPUTED, EMPTY));

		String columns = """
			<computed-column name="computed" type="tl.core:String">
				<value>""</value>
				<aggregate>"sum"</aggregate>
				%s
			</computed-column>
			""".formatted(command(""));
		withTable(tableOf("", columns, ""), control -> {
			assertPlain(control, COMPUTED, OPEN);
			Column<?, ?> column = control.getView().column(COMPUTED);
			assertFalse("The cell of a group is no button.", aggregate(column) instanceof ReactButtonControl);
		});
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private ReactControl aggregate(Column column) {
		Group group = new SimpleGroup(null, List.of(OPEN));
		return CellContentReactAdapter.toControl(_context,
			((Aggregator) column.aggregate().get()).over(group));
	}

	/** A script of the command using an unknown name is reported when the view is loaded. */
	public void testUnknownName() throws Exception {
		List<String> errors = errors(tableOf("",
			"<computed-column name='c' type='tl.core:String'><value>$row</value><on-activate class='"
				+ GenericViewCommand.class.getName()
				+ "'><execute-script function='$column'/></on-activate></computed-column>",
			""));
		assertTrue("A column standing for no object supplies none: " + errors,
			errors.stream().anyMatch(message -> message.contains("column")));
	}

	/**
	 * A rule of the command using an unknown name is reported when the view is loaded, a rule using the
	 * names of its cell is not.
	 */
	public void testUnknownNameInRule() throws Exception {
		assertEquals(List.of(), errors(ruleView("$row == $value &amp;&amp; $column == $locked")));

		List<String> errors = errors(ruleView("$column == $unknown"));
		assertEquals(errors.toString(), 1, errors.size());
		assertTrue(errors.toString(), errors.get(0).contains("$unknown"));
	}

	private static String ruleView(String condition) {
		return tableOf("", "<dynamic-columns name='c' type='tl.core:String'><columns>['a']</columns><value>$row</value>"
			+ command("<visible-if expr='" + condition + "'/>") + "</dynamic-columns>", "");
	}

	/** An input of the command named like a value of the cell is reported when the view is loaded. */
	public void testNameClash() throws Exception {
		String clashing = command("").replace("inputs=\"" + LOCKED + "\"", "inputs=\"" + LOCKED + " as row\"");
		List<String> errors = errors(tableOf("",
			"<computed-column name='c' type='tl.core:String'><value>$row</value>" + clashing + "</computed-column>", ""));
		assertTrue(errors.toString(), errors.stream().anyMatch(message -> message.contains("'row'")));
	}

	/** Only the cell changes: what the column sorts, searches, exports and aligns stays the same. */
	public void testColumnStaysTheSame() throws Exception {
		withTable(tableOf("", numberColumn(command("")), ""), with -> withTable(tableOf("", numberColumn(""), ""),
			without -> {
				Column<Object, Object> expected = column(without);
				Column<Object, Object> actual = column(with);
				assertEquals(expected.alignment(), actual.alignment());
				assertEquals(expected.searchText(OPEN), actual.searchText(OPEN));
				assertEquals(expected.exportValue(OPEN), actual.exportValue(OPEN));
				assertEquals(expected.sort().isPresent(), actual.sort().isPresent());
				assertEquals(expected.filters().size(), actual.filters().size());
				assertTrue(control(with, "c", OPEN) instanceof ReactButtonControl);
				assertFalse(control(without, "c", OPEN) instanceof ReactButtonControl);
			}));
	}

	@SuppressWarnings("unchecked")
	private static Column<Object, Object> column(TableViewControl<?> control) {
		return (Column<Object, Object>) control.getView().column("c");
	}

	private static String numberColumn(String command) {
		return "<computed-column name='c' type='tl.core:Double'><value>12.5</value>" + command + "</computed-column>";
	}

	/** The cell keeps the tooltip of the column. */
	public void testColumnTooltip() throws Exception {
		withTable(tableOf("", "<computed-column name='c' type='tl.core:String' tooltip='\"tip\"'><value>$row</value>"
			+ command("") + "</computed-column>", ""), control -> {
				assertEquals("tip", cell(control, "c", OPEN).tooltip());
				assertNull(state(button(control, "c", OPEN)).get(ButtonState.TOOLTIP__PROP));
			});
	}

	/** A cell that does not exist in its row, and a value the user may not read, offer no command. */
	public void testMissingAndUnreadableCell() throws Exception {
		Object[] value = { "readable" };
		Column<Object, ?> column = commandColumn(value);
		assertTrue(CellContentReactAdapter.toControl(_context, column.renderCell(OPEN)) instanceof ReactButtonControl);
		assertFalse(CellContentReactAdapter.toControl(_context, column.renderCell(OTHER)) instanceof ReactButtonControl);

		value[0] = ColumnProviderService.UNREADABLE;
		assertFalse(CellContentReactAdapter.toControl(_context, column.renderCell(OPEN)) instanceof ReactButtonControl);
		value[0] = List.of("readable", ColumnProviderService.UNREADABLE);
		assertFalse(CellContentReactAdapter.toControl(_context, column.renderCell(OPEN)) instanceof ReactButtonControl);
	}

	/** A column showing the given value in every row but {@link #OTHER}, with a command. */
	private Column<Object, ?> commandColumn(Object[] value) throws ConfigurationException {
		CellCommand command = CellCommand.compile(
			new DefaultInstantiationContext(TestTableCellCommands.class), cellCommand());
		ColumnSetup setup = new ColumnSetup("c", ResKey.text("Heading"),
			ColumnType.UNRESOLVED, row -> value[0], _context,
			ColumnBinding.TYPE_DERIVED, 0, null, null, null, false,
			ColumnExport.DEFAULT, null, null, null, null, true, null,
			ChannelCondition.ALWAYS, row -> row != OTHER,
			ColumnHeader.NONE,
			ChannelCondition.ALWAYS, null, null, command);
		return setup.buildColumn();
	}

	/** Where the cell is edited in place, it shows its input, elsewhere the button. */
	public void testInPlaceEdit() throws Exception {
		String columns = """
			<computed-column name="c" type="tl.core:String">
				<value>$row</value>
				<update>null</update>
				<can-update>$row == "%s"</can-update>
				%s
			</computed-column>
			""".formatted(OTHER, command(""));
		withTable(tableOf("edit-in-place='true'", columns, ""), control -> {
			assertFalse("The edited cell shows its input.", control(control, "c", OTHER) instanceof ReactButtonControl);
			assertEnabled(control, "c", OPEN);
		});
	}

	// -- Fixture --

	private interface Check {
		void check(TableViewControl<?> control) throws Exception;
	}

	private void withTable(String view, Check check) throws Exception {
		ViewElement.Config config = parse(view);
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestTableCellCommands.class);
		UIElement element =
			(UIElement) instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		TableViewControl<?> control = (TableViewControl<?>) element.createControl(_context);
		control.attach();
		try {
			check.check(control);
		} finally {
			control.cleanupTree();
		}
	}

	private static List<String> errors(String view) throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		try {
			new DefaultInstantiationContext(log).getInstance(parse(view));
		} catch (RuntimeException ex) {
			return List.of(String.valueOf(ex.getMessage()));
		}
		return log.getErrors();
	}

	private static ViewElement.Config parse(String view) throws ConfigurationException {
		return ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, INLINE_VIEW)));
	}

	/** The declaration of a column with a command. */
	private static CellCommandConfig cellCommand() throws ConfigurationException {
		TableElement.Config table = (TableElement.Config) parse(tableOf("", numberColumn(command("")), ""))
			.getContent();
		return (CellCommandConfig) table.getColumns().getColumns().get(0);
	}

	private static String command(String rules) {
		return """
			<on-activate class="%s" inputs="%s">
				<executability>
					%s
					<disabled-if expr='if($value == $%s, "%s")'/>
				</executability>
				<action class="%s"/>
			</on-activate>
			""".formatted(GenericViewCommand.class.getName(), LOCKED, rules, LOCKED, REASON,
			ArgumentsProbe.class.getName());
	}

	private static String activation() {
		return "<on-activate class='" + GenericViewCommand.class.getName() + "'><action class='"
			+ ArgumentsProbe.class.getName() + "'/></on-activate>";
	}

	private static String columns() {
		String rule = "<visible-if expr='$row != \"" + HIDDEN + "\"'/>";
		return """
			<computed-column name="computed" type="tl.core:String">
				<label><en>Heading</en></label>
				<value>if($row == "%s", null, $row + "!")</value>
				%s
			</computed-column>
			<dynamic-columns name="dynamic" type="tl.core:String">
				<columns>["a", "b"]</columns>
				<value>$row + "/" + $column</value>
				%s
			</dynamic-columns>
			""".formatted(EMPTY, command(rule), command(rule));
	}

	private static String table(String attributes, String content) {
		return tableOf(attributes, columns(), content);
	}

	private static String tableOf(String attributes, String columns, String content) {
		return """
			<view>
				<table selection="%s" %s>
					<rows>["%s"]</rows>
					<columns>%s</columns>
					%s
				</table>
			</view>
			""".formatted(SELECTED, attributes, String.join("\", \"", ROWS), columns, content);
	}

	private static String treeTable() {
		return """
			<view>
				<tree-table selection="%s" inputs="%s">
					<root>$%s</root>
					<children>if($node == "%s", ["%s"], [])</children>
					<columns>%s</columns>
				</tree-table>
			</view>
			""".formatted(SELECTED, INPUT, INPUT, ROOT, String.join("\", \"", ROWS), columns());
	}

	private static ActionArguments onlyRun() {
		assertEquals("The command runs once.", 1, ArgumentsProbe.SEEN.size());
		return ArgumentsProbe.SEEN.get(0);
	}

	private void press(TableViewControl<?> control, String column, String row) {
		click(button(control, column, row));
	}

	private static void click(ReactButtonControl button) {
		button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private void assertPlain(TableViewControl<?> control, String column, String row) {
		assertFalse("No command for: " + row, control(control, column, row) instanceof ReactButtonControl);
	}

	private void assertEnabled(TableViewControl<?> control, String column, String row) throws Exception {
		assertEquals(Boolean.FALSE, state(button(control, column, row)).get(ButtonState.DISABLED__PROP));
	}

	private void assertDisabled(TableViewControl<?> control, String column, String row) throws Exception {
		Map<?, ?> state = state(button(control, column, row));
		assertEquals(Boolean.TRUE, state.get(ButtonState.DISABLED__PROP));
		assertEquals("The reason is the tooltip.", REASON, state.get(ButtonState.TOOLTIP__PROP));
	}

	private ReactButtonControl button(TableViewControl<?> control, String column, String row) {
		ReactControl result = control(control, column, row);
		assertTrue("A button: " + result, result instanceof ReactButtonControl);
		return (ReactButtonControl) result;
	}

	private ReactControl control(TableViewControl<?> control, String column, String row) {
		return CellContentReactAdapter.toControl(_context, cell(control, column, row));
	}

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

	/** The button with the given name the table displays. */
	private static ReactButtonControl displayed(ReactControl control, String label) throws Exception {
		if (control instanceof ReactButtonControl button && label.equals(state(button).get(ButtonState.LABEL__PROP))) {
			return button;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl result = displayed(child, label);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static Map<?, ?> state(ReactControl control) throws Exception {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The rows, the columns and the rules are TL-Script expressions, whose compilation and
	 *           evaluation need the application model and the
	 *           {@link com.top_logic.knowledge.service.KnowledgeBase} they are executed against.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTableCellCommands.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

}
