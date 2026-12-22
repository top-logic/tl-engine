/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.element.AttributeViewControl;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.RowChoiceFieldModel;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the table of an ordinary reference in a form: its new rows are existing objects chosen
 * from the options of the reference, its rows are not edited, and removing a row unlinks the
 * object.
 *
 * @see TestInputsFollowRights The table of a composition.
 */
@SuppressWarnings("javadoc")
public class TestRowSetChooseRows extends AbstractModelAccessTest {

	/** Composition of tasks, which the responsible of the project creates. */
	private static final String OPEN_TASKS = "openTasks";

	/** Composition of categories, whose rows are created and edited. */
	private static final String OWN_CATEGORIES = "ownCategories";

	private ReactContext _reactContext;

	private GlobalModelEventForwarder _scope;

	private FormControl _form;

	private final List<ReactControl> _controls = new ArrayList<>();

	private TLObject _first;

	private TLObject _second;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_first = newObject(qualified(CATEGORY), "first");
		_second = newObject(qualified(CATEGORY), "second");
		setReader(_first, _responsible);
		setReader(_second, _responsible);
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			for (ReactControl control : _controls) {
				control.cleanupTree();
			}
			if (_form != null) {
				if (_form.isEditMode()) {
					_form.executeCancel();
				}
				_form.cleanupTree();
			}
		} finally {
			_controls.clear();
			_form = null;
			_scope = null;
			_reactContext = null;
			_first = null;
			_second = null;
			super.tearDown();
		}
	}

	/** A plain reference chooses its new rows; a composition creates them. */
	public void testAddMode() {
		assertEquals(RowSetBinding.AddMode.CHOOSE, binding(CATEGORIES).getAddMode());
		assertEquals(RowSetBinding.AddMode.CHOOSE, binding(SPONSOR).getAddMode());
		assertEquals(RowSetBinding.AddMode.CREATE, binding(OWN_CATEGORIES).getAddMode());
	}

	/** An attribute that is no reference cannot be the rows of a table. */
	public void testNoReference() {
		try {
			new AttributeRowSetBinding(NAME).resolve(_project);
			fail("A property has no rows.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.layout.view.I18NConstants.ERROR_ROW_ATTRIBUTE_NO_REFERENCE__ATTRIBUTE_TYPE
				.fill(NAME, _project.tType()), ex.getErrorKey());
		}
	}

	/** The objects chosen become rows of the edit and are in the reference after the save. */
	public void testChooseAndSave() {
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		assertTrue(table.offersRowChoice());
		SelectFieldModel choice = choice(table);
		assertTrue(choice.isMultiple());

		((FieldModel) choice).setValue(List.of(_first, _second));
		assertEquals(Set.of(_first, _second), Set.copyOf(rowObjects(table)));
		assertEquals("The field is emptied for the next choice.", List.of(), ((FieldModel) choice).getValue());
		assertTrue(_form.isDirty());
		assertEquals("Not stored before the save.", Set.of(), Set.copyOf(stored(CATEGORIES)));

		_form.executeSave();
		assertEquals(Set.of(_first, _second), Set.copyOf(stored(CATEGORIES)));
	}

	/**
	 * The options leave out the objects that are rows of the running edit: an object added in it is
	 * not offered, an object removed in it is offered again.
	 */
	public void testOptionsWithoutRows() {
		set(_project, CATEGORIES, Set.of(_first));
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		SelectFieldModel choice = choice(table);
		assertFalse(choice.getOptions().contains(_first));
		assertTrue(choice.getOptions().contains(_second));
		assertFalse("Not visible to the user.", choice.getOptions().contains(_hiddenCategory));

		((FieldModel) choice).setValue(List.of(_second));
		assertFalse(choice.getOptions().contains(_second));

		table.removeRow(table.session().findRow(_first));
		assertTrue(choice.getOptions().contains(_first));
	}

	/** Removing a row and saving unlinks the object; the object itself persists. */
	public void testRemoveUnlinks() {
		set(_project, CATEGORIES, Set.of(_first, _second));
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		table.removeRow(table.session().findRow(_first));
		assertEquals(List.of(_second), rowObjects(table));

		_form.executeSave();
		assertEquals(List.of(_second), stored(CATEGORIES));
		assertTrue("Not deleted.", _first.tValid());
	}

	/** Cancelling the edit restores the stored rows. */
	public void testCancel() {
		set(_project, CATEGORIES, Set.of(_first));
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		((FieldModel) choice(table)).setValue(List.of(_second));
		table.removeRow(table.session().findRow(_first));
		assertEquals(List.of(_second), rowObjects(table));

		_form.executeCancel();
		assertEquals(List.of(_first), stored(CATEGORIES));
		assertTrue(_form.enterEditMode());
		assertEquals(List.of(_first), rowObjects(table));
	}

	/** The cells of a chosen object offer no input, whatever the row edit policy says. */
	public void testNoInputs() {
		set(_project, CATEGORIES, Set.of(_first));
		TLObject own = newObject(qualified(CATEGORY), "own");
		setReader(own, _responsible);
		set(_project, OWN_CATEGORIES, List.of(own));
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		((FieldModel) choice(table)).setValue(List.of(_second));
		assertEquals(List.of(), inputs(table));
		assertTrue("Shown.", state(table).contains("first"));
		assertTrue("Shown.", state(table).contains("second"));

		RowSetTableControl composition = table(OWN_CATEGORIES);
		assertFalse("The rows of a composition are edited.", inputs(composition).isEmpty());
	}

	/**
	 * An object the user may not see stays in the reference on save: it is neither a row nor an
	 * option, and not dropped by writing the rows back.
	 */
	public void testHiddenObjectStays() {
		set(_project, CATEGORIES, Set.of(_first, _hiddenCategory));
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		assertEquals(List.of(_first), rowObjects(table));
		assertFalse(choice(table).getOptions().contains(_hiddenCategory));
		assertFalse(state(table).contains("hiddenCategory"));

		((FieldModel) choice(table)).setValue(List.of(_second));
		table.removeRow(table.session().findRow(_first));
		_form.executeSave();
		assertEquals(Set.of(_second, _hiddenCategory), Set.copyOf(stored(CATEGORIES)));
	}

	/**
	 * A cell of a chosen object shows the placeholder once the user may not read the object any
	 * longer.
	 */
	public void testReadLost() {
		set(_project, CATEGORIES, Set.of(_first, _second));
		editProject();
		RowSetTableControl table = table(CATEGORIES);
		assertTrue(state(table).contains("first"));

		setReader(_first, _outsider);
		assertFalse("The value is withheld.", state(table).contains("first"));
		assertTrue(state(table).contains(MaskedValues.placeholder()));
		assertTrue("The other row is displayed on.", state(table).contains("second"));
	}

	/**
	 * A field of the same attribute and the table show one value: a change in the field changes the
	 * rows and the options, a choice in the table changes the field, the save stores the merged
	 * value.
	 */
	public void testFieldAndTable() {
		TLObject third = newObject(qualified(CATEGORY), "third");
		setReader(third, _responsible);
		set(_project, CATEGORIES, Set.of(_first));
		editProject();
		FieldModel field = field(CATEGORIES);
		RowSetTableControl table = table(CATEGORIES);

		field.setValue(List.of(_first, _second));
		assertEquals(Set.of(_first, _second), Set.copyOf(rowObjects(table)));
		assertFalse("A value of the field is no option.", choice(table).getOptions().contains(_second));

		((FieldModel) choice(table)).setValue(List.of(third));
		assertEquals(Set.of(_first, _second, third), Set.copyOf(bases(field.getValue())));

		field.setValue(List.of(_second, third));
		assertEquals(Set.of(_second, third), Set.copyOf(rowObjects(table)));
		assertTrue("Removed in the field, offered again.", choice(table).getOptions().contains(_first));

		_form.executeSave();
		assertEquals(Set.of(_second, third), Set.copyOf(stored(CATEGORIES)));
		assertEquals("Each object once.", 2, stored(CATEGORIES).size());
	}

	/** A single-valued field and the table of the same attribute show one value. */
	public void testSingleValuedFieldAndTable() {
		editProject();
		FieldModel field = field(SPONSOR);
		RowSetTableControl table = table(SPONSOR);

		field.setValue(_first);
		assertEquals(List.of(_first), rowObjects(table));
		assertFalse(table.offersRowChoice());

		field.setValue(_second);
		assertEquals(List.of(_second), rowObjects(table));

		field.setValue(null);
		assertEquals(List.of(), rowObjects(table));
		assertTrue(table.offersRowChoice());
		((FieldModel) choice(table)).setValue(_first);
		assertEquals(_first, base(field.getValue()));

		_form.executeSave();
		assertEquals(_first, _project.tValueByName(SPONSOR));
	}

	/**
	 * Two tables of the same composition in one form show one set of parts, edited through one
	 * buffer each, and the save stores each part once.
	 */
	public void testCompositionTwice() {
		TLObject own = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl first = table(OPEN_TASKS);
		RowSetTableControl second = table(OPEN_TASKS);

		TLObject added = first.addRow(row -> row.tUpdateByName(NAME, "added"));
		assertNotNull(added);
		assertEquals("The other table shows the new part.", 2, second.session().currentRows().size());
		assertSame("One buffer of the new part.", added, second.session().findRow(added));
		assertEquals("The new part is checked once.", 1, registrations(added));

		second.session().findRow(own).tUpdateByName(NAME, "edited");
		assertEquals("edited", first.session().findRow(own).tValueByName(NAME));

		second.removeRow(second.session().findRow(own));
		assertEquals("The other table drops the removed part.", 1, first.session().currentRows().size());

		_form.executeSave();
		List<?> parts = stored(OPEN_TASKS);
		assertEquals(1, parts.size());
		assertEquals("added", ((TLObject) parts.get(0)).tValueByName(NAME));
		assertFalse("Deleted.", own.tValid());
	}

	/**
	 * A part edited in one table and removed in another one is deleted, its edit is not stored.
	 */
	public void testCompositionEditAndRemove() {
		TLObject own = newPart(_project, OPEN_TASKS, TASK);
		TLObject kept = addPart(OPEN_TASKS);
		editProject();
		RowSetTableControl first = table(OPEN_TASKS);
		RowSetTableControl second = table(OPEN_TASKS);

		TLObject edited = second.session().findRow(own);
		edited.tUpdateByName(NAME, "edited");
		second.session().findRow(kept).tUpdateByName(NAME, "kept");
		first.removeRow(first.session().findRow(own));
		assertNull(second.session().findRow(own));
		assertEquals("No longer checked.", 0, registrations(edited));

		_form.executeSave();
		assertFalse("Deleted.", own.tValid());
		assertEquals(List.of(kept), stored(OPEN_TASKS));
		assertEquals("kept", kept.tValueByName(NAME));
	}

	/** Cancelling drops the parts added in any table; the next edit starts from the stored parts. */
	public void testCompositionCancel() {
		TLObject own = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl first = table(OPEN_TASKS);
		RowSetTableControl second = table(OPEN_TASKS);
		first.addRow(row -> row.tUpdateByName(NAME, "added"));
		second.session().findRow(own).tUpdateByName(NAME, "edited");

		_form.executeCancel();
		assertEquals(List.of(own), stored(OPEN_TASKS));

		assertTrue(_form.enterEditMode());
		assertEquals(List.of(own), rowObjects(first));
		assertEquals(List.of(own), rowObjects(second));
		assertSame(first.session().findRow(own), second.session().findRow(own));
		assertFalse("The edit is dropped.", "edited".equals(second.session().findRow(own).tValueByName(NAME)));
		assertFalse(_form.isDirty());
	}

	/** A table shown after another table changed the parts starts with the changed parts. */
	public void testCompositionShownLater() {
		TLObject own = newPart(_project, OPEN_TASKS, TASK);
		TLObject removed = addPart(OPEN_TASKS);
		editProject();
		RowSetTableControl first = table(OPEN_TASKS);
		TLObject added = first.addRow(row -> row.tUpdateByName(NAME, "added"));
		first.removeRow(first.session().findRow(removed));

		RowSetTableControl later = table(OPEN_TASKS);
		assertEquals(List.of(first.session().findRow(own), added), later.session().currentRows());

		_form.executeSave();
		assertEquals(2, stored(OPEN_TASKS).size());
		assertFalse("Deleted.", removed.tValid());
	}

	/** The field of a composition and a table of it show one set of parts. */
	public void testCompositionFieldAndTable() {
		TLObject own = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		RowSetTableControl field = compositionTable(OPEN_TASKS);
		RowSetTableControl table = table(OPEN_TASKS);

		TLObject added = table.addRow(row -> row.tUpdateByName(NAME, "added"));
		assertSame(added, field.session().findRow(added));
		field.removeRow(field.session().findRow(own));
		assertEquals(List.of(added), table.session().currentRows());

		_form.executeSave();
		assertEquals(1, stored(OPEN_TASKS).size());
		assertEquals("added", ((TLObject) stored(OPEN_TASKS).get(0)).tValueByName(NAME));
		assertFalse("Deleted.", own.tValid());
	}

	/**
	 * Two forms of the same object - a form and the form of a detail dialog, say - are edit
	 * sessions of their own: the rows of one are no rows of the other until saved. After the save
	 * of one, the table of the other one without changes shows the stored rows.
	 */
	public void testCompositionInOtherForm() {
		TLObject own = newPart(_project, OPEN_TASKS, TASK);
		editProject();
		FormControl outerForm = _form;
		RowSetTableControl outer = table(OPEN_TASKS);

		FormControl dialogForm = newForm();
		RowSetTableControl dialog = table(dialogForm, OPEN_TASKS);
		TLObject added = dialog.addRow(row -> row.tUpdateByName(NAME, "added"));
		assertNull("No row of the other form.", outer.session().findRow(added));
		assertEquals(List.of(own), rowObjects(outer));

		dialogForm.executeSave();
		_scope.synthesizeModelEvents();
		assertEquals("The stored rows are shown.", 2, outer.session().currentRows().size());
		assertFalse("Nothing to save.", outerForm.isDirty());

		outerForm.executeSave();
		assertEquals("The rows the dialog stored are kept.", 2, stored(OPEN_TASKS).size());
	}

	/** A single-valued reference takes one row: the choice is offered only while it has none. */
	public void testSingleValued() {
		editProject();
		RowSetTableControl table = table(SPONSOR);
		assertTrue(table.offersRowChoice());
		SelectFieldModel choice = choice(table);
		assertFalse(choice.isMultiple());

		((FieldModel) choice).setValue(_first);
		assertEquals(List.of(_first), rowObjects(table));
		assertFalse(table.offersRowChoice());
		assertNull("No choice offered.", findChoice(table));
		assertEquals("Takes no further row.", List.of(), table.session().chooseRows(List.of(_second)));

		_form.executeSave();
		assertEquals(_first, _project.tValueByName(SPONSOR));

		assertTrue(_form.enterEditMode());
		table.removeRow(table.session().findRow(_first));
		assertTrue("Offered again without a row.", table.offersRowChoice());
	}

	/** Several objects chosen at once for a single-valued reference: only one becomes a row. */
	public void testSingleValuedTakesOne() {
		editProject();
		RowSetTableControl table = table(SPONSOR);
		table.session().chooseRows(List.of(_first, _second));
		assertEquals(List.of(_first), rowObjects(table));
	}

	/** In view mode, a table of a reference offers no choice. */
	public void testViewMode() {
		set(_project, CATEGORIES, Set.of(_first));
		editProject();
		_form.executeCancel();
		RowSetTableControl table = table(CATEGORIES);
		assertFalse(table.offersRowChoice());
		assertNull(findChoice(table));
	}

	/** The table of a composition offers no choice: it creates its rows. */
	public void testCompositionCreates() {
		editProject();
		RowSetTableControl table = table(OWN_CATEGORIES);
		assertFalse(table.offersRowChoice());
		assertNull(findChoice(table));
		assertFalse(table.session().offersChoice());
		assertTrue(table.session().ownsRows());
	}

	private FieldModel field(String attribute) {
		AttributeFieldControl result = new AttributeFieldControl(_reactContext, _form, _form, attribute, null, false, null);
		ReactControl chrome = result.createChromeControl();
		chrome.attach();
		_controls.add(chrome);
		return ((ReactFormFieldControl) result.getInnerControl()).getFieldModel();
	}

	private static List<Object> bases(Object value) {
		List<Object> result = new ArrayList<>();
		for (Object entry : (Collection<?>) value) {
			result.add(base(entry));
		}
		return result;
	}

	private static Object base(Object value) {
		return value instanceof TLObjectOverlay overlay ? overlay.getBase() : value;
	}

	private AttributeRowSetBinding binding(String reference) {
		AttributeRowSetBinding result = new AttributeRowSetBinding(reference);
		assertTrue(result.resolve(_project));
		return result;
	}

	/** Adds a new stored task to the given composition of the project. */
	private TLObject addPart(String composition) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(TASK));
			result.tUpdateByName(NAME, TASK);
			List<Object> parts = new ArrayList<>((Collection<?>) _project.tValueByName(composition));
			parts.add(result);
			_project.tUpdateByName(composition, parts);
			tx.commit();
			return result;
		}
	}

	/** Another form editing the project, as the form of a detail dialog does. */
	private FormControl newForm() {
		FormControl result = new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
		result.setModelScope(_scope);
		result.attach();
		assertTrue(result.enterEditMode());
		_controls.add(result);
		return result;
	}

	/** The table the field of the given composition shows. */
	private RowSetTableControl compositionTable(String composition) {
		DefaultViewContext context = new DefaultViewContext(_reactContext);
		context.setFormModel(_form);
		AttributeViewControl result = new AttributeViewControl(context, _form, composition, x -> {
			throw new AssertionError("The composition is shown by a table.");
		}, false, null, true, null, false, null);
		result.attach();
		_controls.add(result);
		RowSetTableControl table = find(result, RowSetTableControl.class);
		assertNotNull(table);
		return table;
	}

	private static <T> T find(ReactControl control, Class<T> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		for (ReactControl child : control.visibleChildren()) {
			T result = find(child, type);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** How often the given buffer is registered with the validation of the form. */
	private int registrations(TLObject buffer) {
		int result = 0;
		for (TLObject overlay : _form.getValidationModel().getOverlays()) {
			if (overlay == buffer) {
				result++;
			}
		}
		return result;
	}

	private void editProject() {
		_scope = CommittedModelChanges.modelScope();
		_reactContext = new CommittedModelChanges.ScopedReactContext(_scope);
		becomeUser(_responsible);
		_form = new FormControl(_reactContext, _project, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(_scope);
		_form.attach();
		assertTrue(_form.enterEditMode());
	}

	private RowSetTableControl table(String reference) {
		return table(_form, reference);
	}

	private RowSetTableControl table(FormControl form, String reference) {
		RowSetTableControl result = new RowSetTableControl(new DefaultViewContext(_reactContext), form,
			new AttributeRowSetBinding(reference), List.of(), RowEditPolicy.ALL);
		result.init();
		result.attach();
		_controls.add(result);
		return result;
	}

	private static List<TLObject> rowObjects(RowSetTableControl table) {
		RowSetEditSession session = table.session();
		List<TLObject> result = new ArrayList<>();
		for (TLObject row : session.currentRows()) {
			result.add(row instanceof TLObjectOverlay overlay ? overlay.getBase() : row);
		}
		return result;
	}

	private List<?> stored(String reference) {
		Object value = _project.tValueByName(reference);
		return value instanceof Collection<?> collection ? new ArrayList<>(collection) : List.of(value);
	}

	private static SelectFieldModel choice(RowSetTableControl table) {
		ReactDropdownSelectControl result = findChoice(table);
		assertNotNull("The table offers a choice.", result);
		return (SelectFieldModel) result.getFieldModel();
	}

	private static ReactDropdownSelectControl findChoice(ReactControl control) {
		if (control instanceof ReactDropdownSelectControl select
			&& select.getFieldModel() instanceof RowChoiceFieldModel) {
			return select;
		}
		for (ReactControl child : control.visibleChildren()) {
			ReactDropdownSelectControl result = findChoice(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/** The editable inputs among the controls of the table, without its choice. */
	private static List<ReactFormFieldControl> inputs(ReactControl control) {
		List<ReactFormFieldControl> result = new ArrayList<>();
		collectInputs(result, control);
		return result;
	}

	private static void collectInputs(List<ReactFormFieldControl> result, ReactControl control) {
		if (control instanceof ReactFormFieldControl input && input.getFieldModel().isEditable()
			&& !(input.getFieldModel() instanceof RowChoiceFieldModel)) {
			result.add(input);
		}
		for (ReactControl child : control.visibleChildren()) {
			collectInputs(result, child);
		}
	}

	private static String state(ReactControl control) {
		StringBuilder result = new StringBuilder();
		collectState(result, control);
		return result.toString();
	}

	private static void collectState(StringBuilder result, ReactControl control) {
		result.append(control.scriptingScalarState());
		for (ReactControl child : control.visibleChildren()) {
			collectState(result, child);
		}
	}

	private void setReader(TLObject category, Person reader) {
		set(category, READER, reader);
	}

	private void set(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
		if (_scope != null) {
			_scope.synthesizeModelEvents();
		}
	}

	public static Test suite() {
		return suiteWith(TestRowSetChooseRows.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
