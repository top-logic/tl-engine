/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.common.TextTone;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.react.state.TextState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;

/**
 * Tests that the input of a table cell shows the value its attribute inherits as the field of a form
 * does, see {@link FallbackPlaceholder}: in each kind of table editing its rows.
 */
@SuppressWarnings("javadoc")
public class TestFallbackCells extends AbstractModelAccessTest {

	private static final String PARAGRAPH = "Paragraph";

	/** Composition of the project holding the {@link #PARAGRAPH}s. */
	private static final String PARAGRAPHS = "paragraphs";

	/** Composition of a {@link #PARAGRAPH} holding further ones. */
	private static final String PARTS = "parts";

	/** Attribute with the storage attribute {@link #OWN_HEADING} and the fallback {@link #DEFAULT_HEADING}. */
	private static final String HEADING = "heading";

	private static final String OWN_HEADING = "ownHeading";

	private static final String DEFAULT_HEADING = "defaultHeading";

	/** Mandatory attribute with fallback. */
	private static final String CODE = "code";

	private static final String OWN_CODE = "ownCode";

	private static final String DEFAULT_CODE = "defaultCode";

	/** Mandatory attribute with fallback, a text of several lines. */
	private static final String TEXT = "text";

	private static final String OWN_TEXT = "ownText";

	private static final String DEFAULT_TEXT = "defaultText";

	/** Attribute with fallback holding several texts. */
	private static final String LABELS = "labels";

	private static final String DEFAULT_LABELS = "defaultLabels";

	/** Reference with fallback. */
	private static final String SPONSOR = "sponsor";

	private static final String DEFAULT_SPONSOR = "defaultSponsor";

	/** Attribute whose storage attribute is never empty, so that it cannot inherit a value. */
	private static final String FLAG = "flag";

	private static final String DEFAULT_FLAG = "defaultFlag";

	private static final String INHERITED = "inherited";

	private static final String CHANGED = "changed";

	private static final String OWN = "own";

	private static final String TABLE = "table";

	private static final String TREE_TABLE = "tree-table";

	private static final String ATTRIBUTE_TABLE = "attribute-table";

	private static final String CHANNEL = "project";

	/** The command a button is pressed with. */
	private static final String CLICK = "click";

	private static final String COLUMNS = "<columns>"
		+ "<column attribute='" + NAME + "'/>"
		+ "<column attribute='" + HEADING + "'/>"
		+ "<column attribute='" + DEFAULT_HEADING + "'/>"
		+ "<column attribute='" + CODE + "'/>"
		+ "<column attribute='" + DEFAULT_CODE + "'/>"
		+ "<column attribute='" + TEXT + "'/>"
		+ "<column attribute='" + DEFAULT_TEXT + "'/>"
		+ "<column attribute='" + LABELS + "'/>"
		+ "<column attribute='" + SPONSOR + "'/>"
		+ "<column attribute='" + FLAG + "'/>"
		+ "<column attribute='" + PARTS + "'/>"
		+ "</columns>";

	private static final String PARAGRAPHS_EXPR =
		"$" + CHANNEL + ".get(`" + qualified(PROJECT) + "#" + PARAGRAPHS + "`)";

	private GlobalModelEventForwarder _scope;

	private Dialogs _dialogs;

	private ReactContext _reactContext;

	private DefaultViewContext _context;

	private TLObject _paragraph;

	private TLObject _other;

	private TLObject _part;

	/** The form of the table, {@code null} for a table without a form. */
	private FormControl _form;

	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = CommittedModelChanges.modelScope();
		_dialogs = new Dialogs();
		SSEUpdateQueue queue = new SSEUpdateQueue();
		queue.setDialogManager(_dialogs);
		_reactContext = new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")) {
			@Override
			public ModelScope getModelScope() {
				return _scope;
			}
		};
		_context = new DefaultViewContext(_reactContext);
		DefaultViewChannel channel = new DefaultViewChannel(CHANNEL);
		channel.set(_project);
		_context.registerChannel(CHANNEL, channel);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_paragraph = newParagraph("paragraph");
			_other = newParagraph("other");
			_part = newParagraph("part");
			_paragraph.tUpdateByName(PARTS, List.of(_part));
			_project.tUpdateByName(PARAGRAPHS, List.of(_paragraph, _other));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_controls.forEach(ReactControl::cleanupTree);
		_controls.clear();
		_form = null;
		_context = null;
		_reactContext = null;
		_dialogs = null;
		_scope = null;
		_paragraph = null;
		_other = null;
		_part = null;
		super.tearDown();
	}

	private TLObject newParagraph(String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(PARAGRAPH));
		result.tUpdateByName(NAME, name);
		result.tUpdateByName(DEFAULT_HEADING, INHERITED);
		result.tUpdateByName(DEFAULT_CODE, INHERITED);
		result.tUpdateByName(DEFAULT_TEXT, INHERITED);
		result.tUpdateByName(DEFAULT_LABELS, List.of("a", "b"));
		result.tUpdateByName(DEFAULT_SPONSOR, _category);
		result.tUpdateByName(DEFAULT_FLAG, Boolean.TRUE);
		return result;
	}

	public void testTableInForm() throws Exception {
		checkInherited(formTable(), _paragraph);
	}

	public void testTableEditingItsRows() throws Exception {
		checkInherited(rowTable(), _paragraph);
	}

	public void testTreeTableInForm() throws Exception {
		_form = newForm();
		checkInherited(edited(treeTable()), _paragraph);
	}

	public void testTreeTableEditingItsRows() throws Exception {
		checkInherited(treeTable(), _paragraph);
	}

	public void testAttributeTable() throws Exception {
		checkInherited(attributeTable(), _paragraph);
	}

	/** The parts of a composition edited in the dialog of its cell. */
	public void testCompositionDialog() throws Exception {
		RowSetTableControl table = formTable();
		press(descendants(cell(table, _paragraph, PARTS), ReactButtonControl.class).get(0));
		checkInherited(descendants(_dialogs.top(), RowSetTableControl.class).get(0), _part);
	}

	/** The parts of a composition edited in the dialog of its cell in a table without form. */
	public void testCompositionDialogWithoutForm() throws Exception {
		RowSetTableControl table = rowTable();
		press(descendants(cell(table, _paragraph, PARTS), ReactButtonControl.class).get(0));
		checkInherited(descendants(_dialogs.top(), RowSetTableControl.class).get(0), _part);
	}

	/**
	 * The inherited value is shown while no own value is entered, and follows the fallback attribute
	 * of its own row.
	 */
	private void checkInherited(RowSetTableControl table, TLObject paragraph) {
		ReactFormFieldChromeControl heading = cell(table, paragraph, HEADING);
		assertNull("The input holds the own value only.", model(heading).getValue());
		assertEquals(INHERITED, placeholder(heading));
		assertNull(resetLabel(heading));
		String fallbackClass = heading.getCssClass();
		assertNotNull(fallbackClass);

		enter(cell(table, paragraph, DEFAULT_HEADING), CHANGED);
		assertEquals("Follows the row.", CHANGED, placeholder(heading));
		assertNull(model(heading).getValue());

		enter(heading, OWN);
		assertEquals(OWN, model(heading).getValue());
		assertNotNull("The own value can be reset.", resetLabel(heading));
		assertFalse(fallbackClass.equals(heading.getCssClass()));

		enter(heading, null);
		assertEquals(CHANGED, placeholder(heading));
		assertNull(resetLabel(heading));
		assertEquals(fallbackClass, heading.getCssClass());

		enter(heading, OWN);
		interaction(() -> heading.executeCommand(ReactFormFieldChromeControl.RESET_COMMAND, Map.of()));
		assertNull(model(heading).getValue());
		assertEquals(CHANGED, placeholder(heading));

		checkCompact(table, paragraph);

		ReactFormFieldChromeControl sponsor = cell(table, paragraph, SPONSOR);
		assertEquals(input(sponsor).formatValue(_category),
			input(sponsor).scriptingScalarState().get(DropdownSelectState.EMPTY_OPTION_LABEL__PROP));

		assertNull("No fallback.", placeholder(cell(table, paragraph, NAME)));
		ReactFormFieldChromeControl flag = cell(table, paragraph, FLAG);
		assertNull("Cannot inherit.", placeholder(flag));
		assertNull(resetLabel(flag));
	}

	/** A value edited in a dialog shows the inherited value in its preview and in the dialog. */
	private void checkCompact(RowSetTableControl table, TLObject paragraph) {
		assertPreview("a, b", true, cell(table, paragraph, LABELS));

		ReactFormFieldChromeControl text = cell(table, paragraph, TEXT);
		assertPreview(INHERITED, true, text);
		enter(cell(table, paragraph, DEFAULT_TEXT), CHANGED);
		assertPreview(CHANGED, true, text);

		enter(text, OWN);
		assertPreview(OWN, false, text);
		assertNotNull(resetLabel(text));
		enter(text, null);
		assertPreview(CHANGED, true, text);

		int open = _dialogs._open.size();
		press(descendants(text, ReactButtonControl.class).get(0));
		assertEquals(open + 1, _dialogs._open.size());
		ReactFormFieldControl editor = descendants(_dialogs.top(), ReactFormFieldControl.class).get(0);
		assertEquals(CHANGED, editor.scriptingScalarState().get(FieldState.PLACEHOLDER__PROP));
		pressOk();
		assertEquals("A mandatory value that is inherited is not missing.", open, _dialogs._open.size());
		assertPreview(CHANGED, true, text);
	}

	/** An empty mandatory value without anything to inherit is still refused by the dialog. */
	public void testMissingValueRefusedInDialog() throws Exception {
		RowSetTableControl table = formTable();
		ReactFormFieldChromeControl text = cell(table, _paragraph, TEXT);
		enter(cell(table, _paragraph, DEFAULT_TEXT), null);
		assertPreview("", false, text);

		press(descendants(text, ReactButtonControl.class).get(0));
		pressOk();
		assertEquals("The dialog stays open.", 1, _dialogs._open.size());
	}

	/** Mandatory values that are inherited are no errors, and the save stores no own value. */
	public void testSaveMandatoryInherited() throws Exception {
		RowSetTableControl table = formTable();
		ReactFormFieldChromeControl code = cell(table, _paragraph, CODE);
		assertTrue(model(code).isMandatory());
		enter(cell(table, _paragraph, NAME), CHANGED);

		_form.executeSave();

		assertEquals(CHANGED, _paragraph.tValueByName(NAME));
		assertNull(_paragraph.tValueByName(OWN_CODE));
		assertNull(_paragraph.tValueByName(OWN_TEXT));
		assertEquals(INHERITED, _paragraph.tValueByName(CODE));
	}

	/** As {@link #testSaveMandatoryInherited()}, in a table without form. */
	public void testSaveRowMandatoryInherited() throws Exception {
		RowSetTableControl table = rowTable();
		ReactFormFieldChromeControl code = cell(table, _paragraph, CODE);
		assertTrue(model(code).isMandatory());
		enter(cell(table, _paragraph, NAME), CHANGED);
		TLObject row = (TLObject) row(table.getTableControl().getView(), _paragraph).data();
		assertEquals(List.of(), table.session().checkRowErrors(row));
		assertFalse(model(code).hasError());

		table.session().saveRow(row, null);

		assertEquals(CHANGED, _paragraph.tValueByName(NAME));
		assertNull(_paragraph.tValueByName(OWN_CODE));
		assertNull(_paragraph.tValueByName(OWN_TEXT));
		assertEquals(INHERITED, _paragraph.tValueByName(CODE));
	}

	/** An empty mandatory cell without anything to inherit is an error. */
	public void testMandatoryWithoutFallbackValue() throws Exception {
		RowSetTableControl table = formTable();
		ReactFormFieldChromeControl code = cell(table, _paragraph, CODE);
		enter(cell(table, _paragraph, DEFAULT_CODE), null);
		table.session().revealAll();
		assertNull(placeholder(code));
		assertTrue(model(code).hasError());
	}

	/** A change of another row is none of this one. */
	public void testOtherRow() throws Exception {
		RowSetTableControl table = rowTable();
		ReactFormFieldChromeControl heading = cell(table, _paragraph, HEADING);
		enter(cell(table, _other, DEFAULT_HEADING), CHANGED);
		assertEquals(INHERITED, placeholder(heading));
		assertEquals(CHANGED, placeholder(cell(table, _other, HEADING)));
	}

	/** A displayed cell of a table in a form follows a fallback value stored by someone else. */
	public void testFollowsCommitInForm() throws Exception {
		checkFollowsCommit(formTable());
	}

	/** A displayed cell of a table editing its rows follows a fallback value stored by someone else. */
	public void testFollowsCommitInRow() throws Exception {
		checkFollowsCommit(rowTable());
	}

	private void checkFollowsCommit(RowSetTableControl table) throws Exception {
		ReactFormFieldChromeControl heading = cell(table, _paragraph, HEADING);
		heading.attach();
		assertTrue(heading.isAttached());
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_paragraph.tUpdateByName(DEFAULT_HEADING, CHANGED);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
		assertEquals(CHANGED, placeholder(heading));
	}

	/** Nothing observes the edit or the model for an editor that is gone. */
	public void testEditorReleased() throws Exception {
		checkReleased(rowTable());
		checkReleased(formTable());
	}

	private void checkReleased(RowSetTableControl table) throws Exception {
		// Creates the field model, which lives as long as the row.
		cell(table, _paragraph, HEADING).cleanupTree();
		List<Collection<?>> listeners = new ArrayList<>();
		listeners.add(listeners(table.session(), RowSetEditSession.class, "_listeners"));
		if (_form != null) {
			listeners.add(listeners(_form, FormControl.class, "_fieldChangeListeners"));
		}
		List<Integer> before = listeners.stream().map(Collection::size).toList();

		ReactFormFieldChromeControl heading = cell(table, _paragraph, HEADING);
		heading.attach();
		assertFalse("The editor observes the edit.", before.equals(listeners.stream().map(Collection::size).toList()));
		heading.cleanupTree();

		assertEquals(before, listeners.stream().map(Collection::size).toList());
		Object shown = placeholder(heading);
		enter(cell(table, _paragraph, DEFAULT_HEADING), CHANGED);
		assertEquals("Not updated any longer.", shown, placeholder(heading));
	}

	private static Collection<?> listeners(Object owner, Class<?> type, String field) throws Exception {
		Field listeners = type.getDeclaredField(field);
		listeners.setAccessible(true);
		return (Collection<?>) listeners.get(owner);
	}

	private void assertPreview(String expected, boolean inherited, ReactFormFieldChromeControl cell) {
		ReactCompactFieldControl compact = descendants(cell, ReactCompactFieldControl.class).get(0);
		assertEquals(expected, compact.getPreviewText());
		assertEquals(inherited, TextTone.PLACEHOLDER.getExternalName().equals(tone(compact)));
	}

	/** The tone of the preview as the client receives it: a mere presentation for an agent. */
	private static Object tone(ReactCompactFieldControl compact) {
		String state = descendants(compact, ReactTextControl.class).get(0).stateAsJSON();
		try {
			return ((Map<?, ?>) JSON.fromString(state)).get(TextState.TONE__PROP);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + state, ex);
		}
	}

	private static Object placeholder(ReactFormFieldChromeControl cell) {
		return input(cell).scriptingScalarState().get(FieldState.PLACEHOLDER__PROP);
	}

	private static Object resetLabel(ReactFormFieldChromeControl cell) {
		return cell.scriptingScalarState().get(FormFieldState.RESET_LABEL__PROP);
	}

	private static ReactFormFieldControl input(ReactFormFieldChromeControl cell) {
		return descendants(cell, ReactFormFieldControl.class).get(0);
	}

	private static BoundFieldModel model(ReactFormFieldChromeControl cell) {
		return (BoundFieldModel) cell.getFieldModel();
	}

	private static void enter(ReactFormFieldChromeControl cell, Object value) {
		interaction(() -> model(cell).setValue(value));
	}

	/** Runs the given change as an interaction of the client does. */
	private static void interaction(Runnable change) {
		DeliveryScope.enter();
		try {
			change.run();
		} finally {
			DeliveryScope.exit();
		}
	}

	private static void press(ReactButtonControl button) {
		interaction(() -> button.executeCommand(CLICK, Map.of()));
	}

	/** Presses the last button of the top dialog. */
	private void pressOk() {
		List<ReactButtonControl> buttons = descendants(_dialogs.top(), ReactButtonControl.class);
		press(buttons.get(buttons.size() - 1));
	}

	/** The editor of a cell, created as when the cell is displayed. */
	private ReactFormFieldChromeControl cell(RowSetTableControl table, TLObject paragraph, String column) {
		CellContent content = cell(table.getTableControl().getView(), paragraph, column);
		ReactControl control = ((CellControlFactory) ((CellContent.Raw) content).payload()).create(_reactContext);
		_controls.add(control);
		return descendants(control, ReactFormFieldChromeControl.class).get(0);
	}

	private static <R> CellContent cell(TableView<R> view, TLObject paragraph, String column) {
		return view.cell(row(view, paragraph), column);
	}

	private static <R> Row<R> row(TableView<R> view, TLObject paragraph) {
		for (Row<R> row : view.rows(0, view.rowCount())) {
			if (row.data() instanceof TLObject data && TLFormObjectBase.editedObject(data) == paragraph) {
				return row;
			}
		}
		throw new AssertionError("No row for " + paragraph.tValueByName(NAME));
	}

	private FormControl newForm() {
		FormControl result = new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
		result.setModelScope(_scope);
		_context.setFormModel(result);
		return result;
	}

	private RowSetTableControl edited(RowSetTableControl table) {
		assertTrue(_form.enterEditMode());
		return table;
	}

	private RowSetTableControl formTable() throws Exception {
		_form = newForm();
		return edited(rowsTable());
	}

	/** A table without a form, which edits its rows itself. */
	private RowSetTableControl rowTable() throws Exception {
		return rowsTable();
	}

	private RowSetTableControl rowsTable() throws Exception {
		return create(TABLE, TableElement.Config.class, "<" + TABLE + " inputs='" + CHANNEL + "' rows='" + PARAGRAPHS_EXPR
			+ "' row-edit='ALL' types='" + qualified(PARAGRAPH) + "'>" + COLUMNS + "</" + TABLE + ">");
	}

	private RowSetTableControl treeTable() throws Exception {
		return create(TREE_TABLE, TreeTableElement.Config.class, "<" + TREE_TABLE + " inputs='" + CHANNEL + "' root='$"
			+ CHANNEL + "' row-edit='ALL' types='" + qualified(PARAGRAPH) + "'><children>if($node == $" + CHANNEL + ", "
			+ PARAGRAPHS_EXPR + ", $node.get(`" + qualified(PARAGRAPH) + "#" + PARTS + "`))</children>" + COLUMNS + "</"
			+ TREE_TABLE + ">");
	}

	private RowSetTableControl attributeTable() throws Exception {
		_form = newForm();
		RowSetTableControl result = create(ATTRIBUTE_TABLE, AttributeTableElement.Config.class,
			"<" + ATTRIBUTE_TABLE + " attribute='" + PARAGRAPHS + "'>" + COLUMNS + "</" + ATTRIBUTE_TABLE + ">");
		return edited(result);
	}

	private RowSetTableControl create(String tag, Class<? extends UIElement.Config> type, String xml)
			throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFallbackCells.class);
		ConfigurationReader reader =
			new ConfigurationReader(context,
				Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type)));
		reader.setSource(CharacterContents.newContent(xml));
		UIElement element = (UIElement) context.getInstance((PolymorphicConfiguration<?>) reader.read());
		context.checkErrors();
		ReactControl control = (ReactControl) element.createControl(_context);
		_controls.add(control);
		return descendants(control, RowSetTableControl.class).get(0);
	}

	private static <T> List<T> descendants(ReactControl root, Class<T> type) {
		List<T> result = new ArrayList<>();
		collect(root, control -> {
			if (type.isInstance(control)) {
				result.add(type.cast(control));
			}
		});
		return result;
	}

	private static void collect(ReactControl control, Consumer<ReactControl> visitor) {
		visitor.accept(control);
		for (ReactControl child : control.displayedChildren()) {
			collect(child, visitor);
		}
	}

	/** The stack of open dialogs. */
	private static final class Dialogs implements DialogManager {

		record Dialog(ReactControl content, DialogResultHandler<Void> handler) {
			// Pure data.
		}

		final Deque<Dialog> _open = new ArrayDeque<>();

		ReactControl top() {
			return _open.peek().content();
		}

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child, DialogResultHandler<Void> handler) {
			_open.push(new Dialog(child, handler));
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			_open.pop();
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			// Not used.
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
		}
	}

	public static Test suite() {
		return suiteWith(TestFallbackCells.class, LockService.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
