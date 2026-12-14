/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingErrorSink;
import test.com.top_logic.layout.view.form.TestFormLocking;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.base.locking.handler.DefaultLockHandler;
import com.top_logic.base.locking.token.Token;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a cell edited in place keeps a value a constraint of the model rejects and shows the
 * reason as its error, whatever kind of input the value is entered with.
 */
@SuppressWarnings("javadoc")
public class TestInPlaceRejection extends AbstractModelAccessTest {

	private static final String TABLE = "table";

	private static final String ENTRY_CHANNEL = "entry";

	/** The type with the constraints, see <code>TestViewRejectedValue.model.xml</code>. */
	private static final String ENTRY = "TestViewRejectedValue:Entry";

	/** Rejects a text containing a blank. */
	private static final String TEXT = "text";

	/** Rejects a number above 100. */
	private static final String AMOUNT = "amount";

	/** Rejects {@code true}. */
	private static final String FLAG = "flag";

	/** Rejects the object itself. */
	private static final String PARTNER = "partner";

	private static final String STRING = "tl.core:String";

	private RecordingErrorSink _messages;

	private ViewContext _context;

	private List<ReactControl> _controls;

	private TLObject _entry;

	private TLObject _other;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_entry = newObject(ENTRY, "first");
		_other = newObject(ENTRY, "second");
		_messages = new RecordingErrorSink();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withErrorSink(_messages);
		DefaultViewChannel entry = new DefaultViewChannel(ENTRY_CHANNEL);
		entry.set(_entry);
		_context.registerChannel(ENTRY_CHANNEL, entry);
		_controls = new ArrayList<>();
	}

	@Override
	protected Person initialUser() {
		// Bypasses the model access rights: the tests are about the constraints.
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		for (ReactControl control : _controls) {
			control.cleanupTree();
		}
		_controls = null;
		_context = null;
		_messages = null;
		_entry = null;
		_other = null;
		super.tearDown();
	}

	/** A rejected text stays until a valid one is entered. */
	public void testText() throws Exception {
		ReactTextInputControl field = (ReactTextInputControl) cell(TEXT);
		enter(field, "ab");
		assertAccepted(field, TEXT, "ab", "ab");

		enter(field, "a b");
		assertRejected(field, TEXT, "ab", "a b", "No blank allowed.");

		// Rejected again: another text, and the same one.
		enter(field, "a b c");
		assertRejected(field, TEXT, "ab", "a b c", "No blank allowed.");
		enter(field, "a b c");
		assertRejected(field, TEXT, "ab", "a b c", "No blank allowed.");

		enter(field, "abc");
		assertAccepted(field, TEXT, "abc", "abc");

		// The stored value withdraws the rejected one.
		enter(field, "a b");
		assertRejected(field, TEXT, "abc", "a b", "No blank allowed.");
		enter(field, "abc");
		assertAccepted(field, TEXT, "abc", "abc");
	}

	/** A rejected number stays, also where a text that is no number follows. */
	public void testNumber() throws Exception {
		ReactNumberInputControl field = (ReactNumberInputControl) cell(AMOUNT);
		enter(field, "7");
		assertAccepted(field, AMOUNT, 7L, "7");

		enter(field, "500");
		assertRejected(field, AMOUNT, 7L, "500", "At most 100.");

		enter(field, "abc");
		assertEquals("abc", state(field).get(FieldState.VALUE__PROP));
		assertNotNull(field.getFieldModel().getInputError());
		assertFalse(errorText(field).contains("At most 100."));

		enter(field, "500");
		assertRejected(field, AMOUNT, 7L, "500", "At most 100.");

		enter(field, "8");
		assertAccepted(field, AMOUNT, 8L, "8");
	}

	/** A box whose state is rejected stays in that state. */
	public void testCheckbox() throws Exception {
		ReactCheckboxControl field = (ReactCheckboxControl) cell(FLAG);
		enter(field, false);
		assertAccepted(field, FLAG, false, false);

		enter(field, true);
		assertRejected(field, FLAG, false, true, "Must not be set.");

		enter(field, false);
		assertAccepted(field, FLAG, false, false);
	}

	/** A rejected choice stays chosen. */
	public void testChoice() throws Exception {
		ReactDropdownSelectControl field = (ReactDropdownSelectControl) cell(PARTNER);
		field.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());

		choose(field, "second");
		assertChosen(field, "second");
		assertSame(_other, _entry.tValueByName(PARTNER));
		assertNoError(field);

		choose(field, "first");
		assertChosen(field, "first");
		assertSame("The rejected choice is not stored.", _other, _entry.tValueByName(PARTNER));
		assertError(field, PARTNER, "Not its own partner.");

		choose(field, "second");
		assertChosen(field, "second");
		assertSame(_other, _entry.tValueByName(PARTNER));
		assertNoError(field);
	}

	/** Discarding the rejected input shows the stored value. */
	public void testDiscard() throws Exception {
		ReactFormFieldControl text = cell(TEXT);
		enter(text, "ab");
		enter(text, "a b");
		text.getFieldModel().discardRejectedInput();
		assertAccepted(text, TEXT, "ab", "ab");

		ReactFormFieldControl amount = cell(AMOUNT);
		enter(amount, "7");
		enter(amount, "500");
		enter(amount, "abc");
		amount.getFieldModel().discardRejectedInput();
		assertAccepted(amount, AMOUNT, 7L, "7");
	}

	/** While someone else holds the lock, the cell shows the stored value, also after a rejection. */
	public void testLockedAfterRejection() throws Exception {
		ReactFormFieldControl field = cell(TEXT);
		enter(field, "ab");
		enter(field, "a b");

		FormControl form = new FormControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), _entry,
			"no model", DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION));
		_controls.add(form);
		assertTrue(form.enterEditMode());

		assertEquals("a b", state(field).get(FieldState.VALUE__PROP));

		enter(field, "abc");

		assertEquals("ab", _entry.tValueByName(TEXT));
		assertEquals("ab", state(field).get(FieldState.VALUE__PROP));
		assertNoErrorState(field);
		assertEquals(List.of(TestFormLocking.lockConflictInfo(I18NConstants.CELL_VALUE_NOT_SAVED, _entry)),
			_messages.shown());
	}

	/** An internal error is no rejection: it is thrown, and the cell shows the stored value. */
	public void testInternalError() throws Exception {
		IllegalStateException internalError = new IllegalStateException("Broken invariant.");
		TopLogicException rejection = new TopLogicException(I18NConstants.CELL_VALUE_NOT_SAVED);
		ColumnType type = ColumnType.of(TLModelUtil.findType(model(), STRING), false);
		ValueCellEditing editing = new ValueCellEditing(type, row -> "stored", (row, value) -> {
			throw "rejected".equals(value) ? rejection : internalError;
		}, row -> true);
		BoundFieldModel model = editing.createInPlaceModel(_context, _entry,
			DefaultLockHandler.newInstance(Token.DEFAULT_OPERATION), () -> fail("Nothing was written."));

		assertThrown(internalError, model);

		model.setValue("rejected");
		assertEquals("rejected", model.getValue());
		assertEquals(I18NConstants.CELL_VALUE_NOT_SAVED, model.getInputError());

		assertThrown(internalError, model);
	}

	private void assertThrown(RuntimeException expected, BoundFieldModel model) {
		try {
			model.setValue("entered");
		} catch (RuntimeException ex) {
			assertSame(expected, ex);
			assertEquals("stored", model.getValue());
			assertNull(model.getInputError());
			TestFormLocking.assertNotLocked(_entry);
			return;
		}
		fail("The failure must be reported.");
	}

	private void assertRejected(ReactFormFieldControl field, String attribute, Object stored, Object shown,
			String reason) {
		assertEquals("The rejected value is not stored.", stored, _entry.tValueByName(attribute));
		assertEquals("The rejected value stays.", shown, state(field).get(FieldState.VALUE__PROP));
		assertError(field, attribute, reason);
	}

	private void assertError(ReactFormFieldControl field, String attribute, String reason) {
		assertEquals(Boolean.TRUE, state(field).get(FieldState.HAS_ERROR__PROP));
		assertTrue(field.getFieldModel().isDirty());
		String error = errorText(field);
		assertEquals(error, state(field).get(FieldState.ERROR_MESSAGE__PROP));
		assertTrue("Names the attribute: " + error, error.toLowerCase(Locale.ROOT).contains('"' + attribute + '"'));
		assertTrue("Gives the reason: " + error, error.contains(reason));
		assertEquals("The error of the cell is the only message.", List.of(), _messages.shown());
		TestFormLocking.assertNotLocked(_entry);
	}

	private void assertAccepted(ReactFormFieldControl field, String attribute, Object stored, Object shown) {
		assertEquals(stored, _entry.tValueByName(attribute));
		assertEquals(shown, state(field).get(FieldState.VALUE__PROP));
		assertNoError(field);
	}

	private void assertNoError(ReactFormFieldControl field) {
		assertNoErrorState(field);
		assertEquals(List.of(), _messages.shown());
	}

	private void assertNoErrorState(ReactFormFieldControl field) {
		assertNull(field.getFieldModel().getInputError());
		assertNull(field.getFieldModel().getRejectedInput());
		assertEquals(Boolean.FALSE, state(field).get(FieldState.HAS_ERROR__PROP));
	}

	private static String errorText(ReactFormFieldControl field) {
		return Resources.getInstance().getString(field.getFieldModel().getInputError());
	}

	/** The labels of the options the field shows as chosen. */
	private static void assertChosen(ReactDropdownSelectControl field, String label) {
		List<?> value = (List<?>) state(field).get(FieldState.VALUE__PROP);
		assertEquals(List.of(label), value.stream()
			.map(option -> ((Map<?, ?>) option).get(DropdownSelectState.Option.LABEL__PROP)).toList());
	}

	private static void choose(ReactDropdownSelectControl field, String label) {
		List<?> options = (List<?>) state(field).get(DropdownSelectState.OPTIONS__PROP);
		Object id = options.stream().map(option -> (Map<?, ?>) option)
			.filter(option -> label.equals(option.get(DropdownSelectState.Option.LABEL__PROP))).findFirst().get()
			.get(DropdownSelectState.Option.VALUE__PROP);
		enter(field, List.of(id));
	}

	private static void enter(ReactFormFieldControl field, Object value) {
		field.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, value));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> state(ReactControl control) {
		try {
			return (Map<String, Object>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	/** The input of the cell of the entry in the column editing the given attribute. */
	private ReactFormFieldControl cell(String attribute) throws ConfigurationException {
		@SuppressWarnings("unchecked")
		TableViewControl<Object> table = (TableViewControl<Object>) table();
		CellContent content = table.getView().column(attribute).renderCell(_entry);
		ReactControl control = ((CellControlFactory) ((CellContent.Raw) content).payload()).create(_context);
		_controls.add(control);
		return (ReactFormFieldControl) ((ReactFormFieldChromeControl) control).getField();
	}

	/** A table edited in place, showing the entry with a column for each constrained attribute. */
	private TableViewControl<?> table() throws ConfigurationException {
		String xml = "<table inputs='" + ENTRY_CHANNEL + "' rows='[$" + ENTRY_CHANNEL + "]' edit-in-place='true'>"
			+ "<columns>"
			+ column(TEXT, STRING)
			+ column(AMOUNT, "tl.core:Long")
			+ column(FLAG, "tl.core:Boolean")
			+ column(PARTNER, ENTRY)
			+ "</columns></table>";
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestInPlaceRejection.class);
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(TABLE, descriptor));
		reader.setSource(CharacterContents.newContent(xml));
		TableElement.Config config = (TableElement.Config) reader.read();
		TableElement element = (TableElement) context.getInstance(config);
		context.checkErrors();
		TableViewControl<?> result = (TableViewControl<?>) element.createControl(_context);
		_controls.add(result);
		return result;
	}

	private static String column(String attribute, String type) {
		String part = "`" + ENTRY + "#" + attribute + "`";
		return "<computed-column name='" + attribute + "' type='" + type + "'>"
			+ "<value>$row.get(" + part + ")</value>"
			+ "<update>$row.set(" + part + ", $value)</update>"
			+ "</computed-column>";
	}

	/**
	 * The test suite, starting the services building the columns of a table and their cells.
	 */
	public static Test suite() {
		return suiteWith(TestInPlaceRejection.class, LockService.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
