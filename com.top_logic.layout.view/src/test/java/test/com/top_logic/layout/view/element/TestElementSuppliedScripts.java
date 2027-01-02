/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.DateUtil;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.form.values.edit.DefaultValueModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.calendar.CalendarEvent;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.AdaptiveDetailElement;
import com.top_logic.layout.view.element.CalendarElement;
import com.top_logic.layout.view.element.ExpressionCalendarModel;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeElement;
import com.top_logic.layout.view.element.TreeFunctions;
import com.top_logic.layout.view.element.TreeStructureConfig;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.list.DataGridElement;
import com.top_logic.layout.view.list.ObjectListElement;
import com.top_logic.layout.view.list.ObjectListScope;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ComputedColumn;
import com.top_logic.layout.view.table.RowAsConfig;
import com.top_logic.layout.view.table.RowKeyConfig;
import com.top_logic.layout.view.wizard.DynamicStepsSource;
import com.top_logic.layout.view.wizard.WizardStep;
import com.top_logic.layout.view.wizard.WizardStepSource;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.script.ScriptImplementationType;
import com.top_logic.model.search.script.TLScriptImplementationProvider;
import com.top_logic.model.search.ui.ScriptContextVariablesResolver;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the scripts of trees, object lists, data grids, calendars, dynamic wizard steps,
 * master-detail elements and the row key of tables, which see the inputs of their element as
 * variables and the values the element supplies - the node, the element, the column, the calendar
 * entry, the values of an edit, the element of a step, the selected object and the row - under
 * their default names or the names the element gives them.
 */
public class TestElementSuppliedScripts extends BasicTestCase {

	private static final String TREE = "tree";

	private static final String TREE_TABLE = "tree-table";

	private static final String OBJECT_LIST = "object-list";

	private static final String DATA_GRID = "data-grid";

	private static final String CALENDAR = "calendar";

	private static final String DYNAMIC_STEPS = "dynamic-steps";

	private static final String ADAPTIVE_DETAIL = "adaptive-detail";

	private static final String TABLE = "table";

	/** The key of the selected dictionaries the label scripts of the master-detail tests read. */
	private static final String NAME = "name";

	private ViewContext _context;

	private ViewChannel _factor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_factor = new DefaultViewChannel("factor");
		_context.registerChannel("factor", _factor);
		_factor.set("f");
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_factor = null;
		super.tearDown();
	}

	/**
	 * Tests that the functions of a tree see its inputs and the node by the name the tree gives it,
	 * in the editor and at runtime.
	 */
	public void testTree() throws Exception {
		TreeElement.Config tree = (TreeElement.Config) parse(TREE,
			"<tree inputs='factor as f' node-as='folder' root=\"$f + 'root'\""
				+ " children=\"if($folder == $f + 'root', [$folder + '/a', $folder + '/b'], [])\""
				+ " parents=\"$f + 'root'\"/>");
		assertScope(List.of("f"), tree, TreeStructureConfig.ROOT);
		assertScope(List.of("f", "folder"), tree, TreeStructureConfig.CHILDREN);
		assertScope(List.of("f", "folder"), tree, TreeStructureConfig.PARENTS);

		TreeFunctions functions = new TreeFunctions(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, tree);
		List<ViewChannel> inputs = List.of(_factor);
		DefaultTreeUINodeModel model = functions.treeModel(functions.builder(inputs), inputs);
		assertEquals("froot", model.getRoot().getBusinessObject());
		List<Object> children = new ArrayList<>();
		for (DefaultTreeUINode child : model.getRoot().getChildren()) {
			children.add(child.getBusinessObject());
		}
		assertEquals(List.of("froot/a", "froot/b"), children);
		assertEquals("froot", functions.parentFunction(inputs).apply("froot/a"));
	}

	/**
	 * Tests that the tree functions of a tree table see the node, while the scripts of its rows see
	 * the row.
	 */
	public void testTreeTable() throws Exception {
		TreeTableElement.Config treeTable = (TreeTableElement.Config) parse(TREE_TABLE,
			"<tree-table root='1' children='[$node]'><columns>"
				+ "<computed-column name='c' type='tl.core:String'><value>$row</value></computed-column>"
				+ "</columns></tree-table>");
		assertScope(List.of(), treeTable, TreeStructureConfig.ROOT);
		assertScope(List.of(TreeStructureConfig.DEFAULT_NODE_AS), treeTable, TreeStructureConfig.CHILDREN);
		assertScope(List.of(RowAsConfig.DEFAULT_ROW_AS), treeTable.getColumns().getColumns().get(0),
			ComputedColumn.Config.VALUE);
	}

	/**
	 * Tests that a tree reports an input named like its node.
	 */
	public void testNodeClashesWithInput() throws Exception {
		assertInstantiationFails(TREE, "<tree inputs='factor as node' root='$node' children='[]'/>",
			TreeStructureConfig.NODE_AS);
	}

	/**
	 * Tests that a tree script with a lambda header is an error naming the variables.
	 */
	public void testTreeLambdaHeaderIsAnError() throws Exception {
		assertInstantiationFails(TREE, "<tree root='1' children='n -> []'/>", "$node");
	}

	/**
	 * Tests that the link and remove functions of an object list see its inputs and the element by
	 * the name the list gives it.
	 */
	public void testObjectList() throws Exception {
		ObjectListElement.Config list = (ObjectListElement.Config) parse(OBJECT_LIST,
			"<object-list inputs='factor as f' element-as='comment' items='[]'"
				+ " link=\"$f + ':link:' + $comment\" remove=\"$f + ':remove:' + $comment\">"
				+ "<item><text input='element'/></item>"
				+ "</object-list>");
		assertScope(List.of("f", "comment"), list, ObjectListElement.Config.LINK);
		assertScope(List.of("f", "comment"), list, ObjectListElement.Config.REMOVE);

		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestElementSuppliedScripts.class);
		ObjectListScope scope = new ObjectListScope(list.getInputs(), List.of(_factor),
			instantiation.getInstance(list.getLink()), instantiation.getInstance(list.getRemove()));
		instantiation.checkErrors();
		assertEquals("f:link:x", scope.linkElement("x"));
		assertEquals("f:remove:x", scope.removeElement("x"));

		ObjectListElement.Config defaultName = (ObjectListElement.Config) parse(OBJECT_LIST,
			"<object-list items='[]' link='$element'><item><text input='element'/></item></object-list>");
		assertScope(List.of("element"), defaultName, ObjectListElement.Config.LINK);
	}

	/**
	 * Tests that the scripts of a data grid see its inputs, the object of a card and the column
	 * by the names the grid gives them, and the reordered objects.
	 */
	public void testDataGrid() throws Exception {
		DataGridElement.Config grid = (DataGridElement.Config) parse(DATA_GRID,
			"<data-grid inputs='factor as f' element-as='card' column-as='lane'"
				+ " columns=\"[$f + 'x', $f + 'y']\" items=\"['a', 'y', 'b']\""
				+ " column=\"$f + if($card == 'y', 'y', 'x')\" column-label=\"$lane + '!' + $f\""
				+ " column-width=\"if($lane == $f + 'x', 80, null)\""
				+ " on-reorder=\"throw($lane + ':' + $objects.size() + ':' + $f)\">"
				+ "<card><text input='element'/></card>"
				+ "</data-grid>");
		assertScope(List.of("f", "card"), grid, DataGridElement.Config.COLUMN);
		assertScope(List.of("f", "lane"), grid, DataGridElement.Config.COLUMN_LABEL);
		assertScope(List.of("f", "lane"), grid, DataGridElement.Config.COLUMN_WIDTH);
		assertScope(List.of("f", "lane", DataGridElement.Config.DEFAULT_ROW_AS, DataGridElement.Config.OBJECTS_VARIABLE),
			grid, DataGridElement.Config.ON_REORDER);

		ReactDataGridControl control =
			(ReactDataGridControl) instantiate(grid).createControl(_context);
		List<Map<String, Object>> columns = columns(control);
		assertEquals(2, columns.size());
		assertEquals("fx!f", columns.get(0).get(ReactDataGridControl.COLUMN_LABEL));
		assertEquals(2, ((Number) columns.get(0).get(ReactDataGridControl.COLUMN_COUNT)).intValue());
		assertEquals("fy!f", columns.get(1).get(ReactDataGridControl.COLUMN_LABEL));
		assertEquals(1, ((Number) columns.get(1).get(ReactDataGridControl.COLUMN_COUNT)).intValue());

		try {
			new DefaultInstantiationContext(TestElementSuppliedScripts.class).getInstance(grid.getOnReorder())
				.reorder(InputValues.of(InputRef.names(grid.getInputs()), "f"), "fx", null, List.of("x", "x"));
			fail("The reorder function throws.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), String.valueOf(ex.getMessage()).contains("fx:2:f"));
		}
	}

	/**
	 * Tests that the scripts of a data grid with rows see its inputs, the object by the name the
	 * grid gives it, and the row value by the name given with {@value DataGridElement.Config#ROW_AS}.
	 */
	public void testDataGridWithRows() throws Exception {
		DataGridElement.Config grid = (DataGridElement.Config) parse(DATA_GRID,
			"<data-grid inputs='factor as f' element-as='card' column-as='lane' row-as='swimlane'"
				+ " columns=\"['x', 'y']\" rows=\"[$f + '1', $f + '2']\" items=\"['a1', 'b2', 'c1', 'd3']\""
				+ " column=\"if($card == 'b2', 'y', 'x')\" row=\"$f + $card.subString(1)\""
				+ " row-label=\"$swimlane + '!' + $f\""
				+ " on-reorder=\"throw($lane + ':' + $swimlane + ':' + $objects.size() + ':' + $f)\">"
				+ "<card><text input='element'/></card>"
				+ "</data-grid>");
		assertScope(List.of("f", "card"), grid, DataGridElement.Config.ROW);
		assertScope(List.of("f", "swimlane"), grid, DataGridElement.Config.ROW_LABEL);
		assertScope(List.of("f", "lane", "swimlane", DataGridElement.Config.OBJECTS_VARIABLE), grid,
			DataGridElement.Config.ON_REORDER);

		ReactDataGridControl control =
			(ReactDataGridControl) instantiate(grid).createControl(_context);
		List<Map<String, Object>> rows = rows(control);
		assertEquals(2, rows.size());
		assertEquals("f1!f", rows.get(0).get(ReactDataGridControl.ROW_LABEL));
		assertEquals("The object of an unknown row is not displayed.", 2,
			((Number) rows.get(0).get(ReactDataGridControl.ROW_COUNT)).intValue());
		assertEquals("f2!f", rows.get(1).get(ReactDataGridControl.ROW_LABEL));
		assertEquals(1, ((Number) rows.get(1).get(ReactDataGridControl.ROW_COUNT)).intValue());

		try {
			new DefaultInstantiationContext(TestElementSuppliedScripts.class).getInstance(grid.getOnReorder())
				.reorder(InputValues.of(InputRef.names(grid.getInputs()), "f"), "x", "f1", List.of("a1", "c1"));
			fail("The reorder function throws.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), String.valueOf(ex.getMessage()).contains("x:f1:2:f"));
		}
	}

	/**
	 * Tests that a data grid with rows but without a row function is a configuration error.
	 */
	public void testDataGridRowsNeedRow() throws Exception {
		DataGridElement.Config grid = (DataGridElement.Config) parse(DATA_GRID,
			"<data-grid columns=\"['x']\" rows=\"['r']\" items=\"[]\" column=\"'x'\">"
				+ "<card><text input='element'/></card>"
				+ "</data-grid>");
		BufferingProtocol log = new BufferingProtocol();
		new DefaultInstantiationContext(log).getInstance(grid);
		assertTrue("Rows without a row function must be refused.", log.hasErrors());
	}

	/**
	 * Tests that the scripts of a calendar see its inputs, the entry by the name the calendar gives
	 * it, and the values of an edit.
	 */
	public void testCalendar() throws Exception {
		CalendarElement.Config calendar = (CalendarElement.Config) parse(CALENDAR,
			"<calendar inputs='factor as f' entry-as='appointment' objects='[]'>"
				+ "<event><start>null</start><title>$appointment + $f</title></event>"
				+ "<on-move>throw($appointment + ':' + $f + ':' + ($start == $end))</on-move>"
				+ "<on-resize>throw($appointment + ':' + $f + ':' + ($end != null))</on-resize>"
				+ "<on-create>$title + ':' + $f + ':' + $allDay + ':' + ($start == $end)</on-create>"
				+ "</calendar>");
		CalendarElement.EventConfig event = calendar.getEvent();
		assertScope(List.of("f", "appointment"), event, CalendarElement.EventConfig.START);
		assertScope(List.of("f", "appointment"), event, CalendarElement.EventConfig.TITLE);
		assertScope(List.of("f", "appointment", "start", "end"), calendar, CalendarElement.Config.ON_MOVE);
		assertScope(List.of("f", "appointment", "end"), calendar, CalendarElement.Config.ON_RESIZE);
		assertScope(List.of("f", "start", "end", "allDay", "title"), calendar, CalendarElement.Config.ON_CREATE);

		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestElementSuppliedScripts.class);
		ExpressionCalendarModel model = new ExpressionCalendarModel(calendar.getInputs(), List.of(_factor), List.of(),
			new ExpressionCalendarModel.EventExprs(
				instantiation.getInstance(event.getStart()),
				null, null,
				instantiation.getInstance(event.getTitle()),
				null, null, null, null, null),
			instantiation.getInstance(calendar.getOnMove()),
			instantiation.getInstance(calendar.getOnResize()),
			instantiation.getInstance(calendar.getOnCreate()));
		instantiation.checkErrors();

		// A slot of whole days starts and ends at the start of a day.
		Date date = DateUtil.adjustToDayBegin(new Date());
		CalendarEvent created = model.createEvent(date, date, true, "t");
		assertEquals("t:f:true:true", created.getBusinessObject());
		assertEquals("t:f:true:truef", created.getTitle());

		try {
			model.moveEvent(created, date, date);
			fail("The move function throws.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), String.valueOf(ex.getMessage()).contains("t:f:true:true:f:true"));
		}
		try {
			model.resizeEvent(created, date);
			fail("The resize function throws.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), String.valueOf(ex.getMessage()).contains("t:f:true:true:f:true"));
		}
	}

	/**
	 * Tests that a calendar reports an input named like the value of an edit, which cannot be
	 * renamed.
	 */
	public void testCalendarFixedNameClashesWithInput() throws Exception {
		assertInstantiationFails(CALENDAR,
			"<calendar inputs='factor as start' objects='[]'><event><start>null</start></event>"
				+ "<on-create>$start</on-create></calendar>",
			"factor as start");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> rows(ReactDataGridControl control) {
		try {
			Map<String, Object> state = (Map<String, Object>) JSON.fromString(control.stateAsJSON());
			return (List<Map<String, Object>>) state.get(ReactDataGridControl.ROWS);
		} catch (JSON.ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> columns(ReactDataGridControl control) {
		try {
			Map<String, Object> state = (Map<String, Object>) JSON.fromString(control.stateAsJSON());
			return (List<Map<String, Object>>) state.get(ReactDataGridControl.COLUMNS);
		} catch (JSON.ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * Tests that the scripts naming the steps of a wizard see the inputs of the source and the
	 * element of the step by the name the source gives it, in the editor and at runtime.
	 */
	public void testDynamicSteps() throws Exception {
		DynamicStepsSource.Config config = (DynamicStepsSource.Config) parse(DYNAMIC_STEPS,
			"<dynamic-steps steps='questions' inputs='factor as f' step-as='q'"
				+ " label='$q + $f' icon=\"'css:' + $q\" auto-advance='if($q == \"a\", 2000, null)'/>");
		for (String property : List.of(DynamicStepsSource.Config.LABEL, DynamicStepsSource.Config.ICON,
			DynamicStepsSource.Config.AUTO_ADVANCE)) {
			assertScope(List.of("f", "q"), config, property);
		}
		assertScope(List.of(DynamicStepsSource.Config.DEFAULT_STEP_AS),
			parse(DYNAMIC_STEPS, "<dynamic-steps steps='questions' label='$step'/>"), DynamicStepsSource.Config.LABEL);

		ViewChannel questions = new DefaultViewChannel("questions");
		_context.registerChannel("questions", questions);
		questions.set(List.of("a", "b"));
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestElementSuppliedScripts.class);
		WizardStepSource source = context.getInstance(config);
		context.checkErrors();
		List<WizardStep> steps = source.steps(_context);
		assertEquals(ResKey.text("af"), steps.get(0).label());
		assertEquals(ResKey.text("bf"), steps.get(1).label());
		assertEquals("css:a", steps.get(0).icon());
		assertEquals(Long.valueOf(2000L), steps.get(0).autoAdvanceMillis());
		assertNull(steps.get(1).autoAdvanceMillis());
		assertEquals("The source follows its inputs.", List.of(questions, _factor), source.observedChannels(_context));
	}

	/**
	 * Tests that the label script of a master-detail element sees its inputs and the selected
	 * object, names a value by the text it computes, and leaves a value it yields nothing for to
	 * the value's own label.
	 */
	public void testAdaptiveDetailLabel() throws Exception {
		AdaptiveDetailElement.Config config = (AdaptiveDetailElement.Config) parse(ADAPTIVE_DETAIL,
			"<adaptive-detail selection='selected' label=\"$entry['" + NAME + "']\"><selector/><detail/></adaptive-detail>");
		assertScope(List.of(AdaptiveDetailElement.Config.ENTRY), config, AdaptiveDetailElement.Config.LABEL);

		AdaptiveDetailElement element = (AdaptiveDetailElement) instantiate(config);
		assertEquals("Alpha", element.label(Map.of(NAME, "Alpha", "other", "x")));
		Map<String, String> unnamed = Map.of("other", "y");
		assertEquals(MetaLabelProvider.INSTANCE.getLabel(unnamed), element.label(unnamed));

		AdaptiveDetailElement plain = (AdaptiveDetailElement) instantiate((AdaptiveDetailElement.Config) parse(ADAPTIVE_DETAIL,
			"<adaptive-detail selection='selected'><selector/><detail/></adaptive-detail>"));
		assertEquals("Without a script, a value is named by its own label.",
			MetaLabelProvider.INSTANCE.getLabel(unnamed), plain.label(unnamed));
	}

	/**
	 * Tests that the crumb of the compact breadcrumb and the title of the drawer name the selected
	 * object by the label script of their level.
	 */
	public void testAdaptiveDetailNamesSelection() throws Exception {
		ViewChannel selected = new DefaultViewChannel("selected");
		_context.registerChannel("selected", selected);
		ViewChannel nested = new DefaultViewChannel("nested");
		_context.registerChannel("nested", nested);

		DisplayClassModel display = DisplayClassModel.forCurrentSubSession();
		DisplayClass displayBefore = display.getDisplayClass();
		try {
			display.setDisplayClass(DisplayClass.COMPACT);
			ReactControl compact = (ReactControl) instantiate((AdaptiveDetailElement.Config) parse(ADAPTIVE_DETAIL,
				"<adaptive-detail selection='selected' label=\"'outer:' + $entry['" + NAME + "']\">"
					+ "<selector/><detail>"
					+ "<adaptive-detail selection='nested' label=\"'inner:' + $entry['" + NAME + "']\">"
					+ "<selector/><detail/></adaptive-detail>"
					+ "</detail></adaptive-detail>")).createControl(_context);
			selected.set(Map.of(NAME, "a", "other", "x"));
			nested.set(Map.of(NAME, "b", "other", "x"));
			String state = compact.stateAsJSON();
			assertTrue("The outer crumb is named by the outer label: " + state, state.contains("\"outer:a\""));
			assertTrue("The inner crumb is named by the inner label: " + state, state.contains("\"inner:b\""));
			assertFalse("No crumb lists a dictionary: " + state, state.contains("other="));
			compact.cleanupTree();

			display.setDisplayClass(DisplayClass.REGULAR);
			selected.set(null);
			ReactControl drawer = (ReactControl) instantiate((AdaptiveDetailElement.Config) parse(ADAPTIVE_DETAIL,
				"<adaptive-detail detail-display='drawer' selection='selected' label=\"$entry['" + NAME + "']\">"
					+ "<selector/><detail/></adaptive-detail>")).createControl(_context);
			selected.set(Map.of(NAME, "Beta", "other", "x"));
			state = drawer.stateAsJSON();
			assertTrue("The drawer is titled by the label: " + state, state.contains("\"Beta\""));
			assertFalse("The title does not list the dictionary: " + state, state.contains("other="));
			drawer.cleanupTree();
		} finally {
			display.setDisplayClass(displayBefore);
		}
	}

	/**
	 * Tests that a table whose rows are computed anew keeps a selected row by its row key: the
	 * selection channel receives the new row of the same key, and gives up a row whose key no row
	 * has any more.
	 */
	public void testTableRowKey() throws Exception {
		ViewChannel selected = new DefaultViewChannel("selected");
		_context.registerChannel("selected", selected);
		TableElement.Config config = (TableElement.Config) parse(TABLE,
			"<table inputs='factor as f' selection='selected' row-key=\"$row['id']\">"
				+ "<columns><computed-column name='v' type='tl.core:String'><value>$row['v']</value></computed-column></columns>"
				+ "<rows>if($f == 'gone', [{'id': 'b', 'v': 'x'}], [{'id': 'a', 'v': $f}, {'id': 'b', 'v': 'x'}])</rows>"
				+ "</table>");
		assertScope(List.of("f", RowAsConfig.DEFAULT_ROW_AS), config, RowKeyConfig.ROW_KEY);

		ReactControl control = (ReactControl) instantiate(config).createControl(_context);
		control.attach();
		try {
			selected.set(Map.of("id", "a", "v", "f"));
			assertEquals(Map.of("id", "a", "v", "f"), selected.get());

			_factor.set("g");
			assertEquals("The selection follows the row of the same key.", Map.of("id", "a", "v", "g"),
				selected.get());

			_factor.set("gone");
			assertNull("A row whose key is gone leaves the selection.", selected.get());
		} finally {
			control.cleanupTree();
		}
	}

	private static UIElement instantiate(PolymorphicConfiguration<? extends UIElement> config)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestElementSuppliedScripts.class);
		UIElement result = context.getInstance(config);
		context.checkErrors();
		return result;
	}

	private static List<String> editorVariables(ConfigurationItem config, String property) {
		PropertyDescriptor descriptor = config.descriptor().getProperty(property);
		Object value = config.value(descriptor);
		boolean unset = value == null && PolymorphicConfiguration.class.isAssignableFrom(descriptor.getType());
		if (unset) {
			// The editor creates the script implementation, before it edits its script.
			try {
				value = TLScriptImplementationProvider.newScriptConfig(descriptor);
			} catch (ConfigurationException ex) {
				throw new AssertionError(ex);
			}
			config.update(descriptor, value);
		}
		try {
			if (value instanceof PolymorphicConfiguration<?> function) {
				// A function implemented by a script: the editor edits the script of the implementation.
				ScriptImplementationType type = ScriptImplementationType.forDescriptor(function.descriptor());
				return ScriptContextVariablesResolver
					.resolve(new DefaultValueModel(function, type.getProperty(type.getFunctionalMethod())));
			}
			return ScriptContextVariablesResolver.resolve(new DefaultValueModel(config, descriptor));
		} finally {
			if (unset) {
				config.update(descriptor, null);
			}
		}
	}

	private static void assertScope(List<String> expected, ConfigurationItem config, String property) {
		assertEquals("Scope of '" + property + "'.", expected, editorVariables(config, property));
	}

	/**
	 * Asserts that instantiating the given configuration reports an error whose text contains the
	 * given fragment.
	 */
	private static void assertInstantiationFails(String tag, String xml, String expected)
			throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(log);
		PolymorphicConfiguration<?> config = (PolymorphicConfiguration<?>) parse(tag, xml);
		instantiation.getInstance(config);
		assertTrue("The configuration must be rejected: " + xml, log.hasErrors());
		assertTrue("The error names '" + expected + "': " + log.getError(), log.getError().contains(expected));
	}

	private static ConfigurationItem parse(String tag, String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestElementSuppliedScripts.class);
		Map<String, ConfigurationDescriptor> descriptors = Map.of(
			TREE, TypedConfiguration.getConfigurationDescriptor(TreeElement.Config.class),
			TREE_TABLE, TypedConfiguration.getConfigurationDescriptor(TreeTableElement.Config.class),
			OBJECT_LIST, TypedConfiguration.getConfigurationDescriptor(ObjectListElement.Config.class),
			DATA_GRID, TypedConfiguration.getConfigurationDescriptor(DataGridElement.Config.class),
			CALENDAR, TypedConfiguration.getConfigurationDescriptor(CalendarElement.Config.class),
			DYNAMIC_STEPS, TypedConfiguration.getConfigurationDescriptor(DynamicStepsSource.Config.class),
			ADAPTIVE_DETAIL, TypedConfiguration.getConfigurationDescriptor(AdaptiveDetailElement.Config.class),
			TABLE, TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class));
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(tag, descriptors.get(tag)));
		reader.setSource(CharacterContents.newContent(xml));
		ConfigurationItem result = reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The scripts are compiled and evaluated against the application model and the
	 *           knowledge base; a table builds its columns and their cells with the services of
	 *           columns, fields and labels.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestElementSuppliedScripts.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}
}
