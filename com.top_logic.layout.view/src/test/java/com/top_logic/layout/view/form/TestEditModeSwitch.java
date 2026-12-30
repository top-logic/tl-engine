/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.element.SwitchElement;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.CellContent;
import com.top_logic.table.Row;
import com.top_logic.table.TableView;

/**
 * Tests a form showing other content while it is edited: a <code>&lt;switch&gt;</code> in the
 * <code>&lt;form&gt;</code> decides over the {@link FormElement.Config#getEditMode() edit-mode
 * channel} of the form, so that writing the channel builds the content of the mode.
 *
 * <p>
 * The form displays a <code>Plan</code> with a composition of <code>trips</code>. Both cases hold a
 * field and a table of the trips; the table has the column {@link #NOTE} only while the form is
 * edited.
 * </p>
 */
public class TestEditModeSwitch extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewRowCommands";

	private static final String PLAN = "Plan";

	private static final String TRIP = "Trip";

	private static final String TRIPS = "trips";

	private static final String NOTE = "note";

	private static final String FORM = "form";

	private static final String INPUT = "selected";

	private static final String EDITING = "editing";

	private static final String CONTENT_PROBE = "test-edit-mode-content-probe";

	/** The contents built since the list was cleared last, recorded by the {@link ContentProbe}s. */
	private static final List<Built> BUILT = new ArrayList<>();

	private AssertNoErrorLogListener _log;

	/** Delivers the changes committed to the knowledge base to the displayed controls. */
	private GlobalModelEventForwarder _scope;

	private ViewContext _context;

	private DefaultViewChannel _input;

	private DefaultViewChannel _editing;

	/** The values of {@link #_editing} in the order they were announced. */
	private List<Object> _announced;

	private TLObject _plan;

	private TLObject _other;

	private FormControl _form;

	private List<ReactControl> _cells;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_plan = newPlan("plan", "alpha", "beta");
		_other = newPlan("other", "gamma");

		_scope = GlobalModelEventForwarder.createForWindow();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return _scope;
				}
			});
		_input = new DefaultViewChannel(INPUT);
		_input.set(_plan);
		_context.registerChannel(INPUT, _input);
		_editing = new DefaultViewChannel(EDITING);
		_context.registerChannel(EDITING, _editing);
		_announced = new ArrayList<>();
		_editing.addListener((sender, oldValue, newValue) -> _announced.add(newValue));
		_cells = new ArrayList<>();

		// Content that cannot be built is replaced by a message; its failure is logged only.
		_log = new AssertNoErrorLogListener(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		_log = null;
		_cells.forEach(ReactControl::cleanupTree);
		_cells = null;
		if (_form != null) {
			_form.cleanupTree();
			_form = null;
		}
		_context = null;
		_scope = null;
		_input = null;
		_editing = null;
		_announced = null;
		_plan = null;
		_other = null;
		BUILT.clear();
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	private TLObject newPlan(String name, String... trips) {
		TLObject result = newObject(qualifiedType(PLAN), name);
		TLClass tripType = (TLClass) TLModelUtil.findType(model(), qualifiedType(TRIP));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			List<TLObject> parts = new ArrayList<>();
			for (String trip : trips) {
				TLObject part = DynamicModelService.getFactoryFor(MODULE_NAME).createObject(tripType, result);
				part.tUpdateByName(NAME, trip);
				parts.add(part);
			}
			result.tUpdateByName(TRIPS, parts);
			tx.commit();
		}
		return result;
	}

	/**
	 * Entering edit mode shows the content for editing, built for the edit session. What is entered
	 * in its field and in the rows of its table is saved, and saving shows the content for viewing
	 * with the stored values.
	 */
	public void testEditAndSave() throws Exception {
		display();
		assertViewContent("plan", "alpha", "beta");

		assertTrue(_form.enterEditMode());
		assertBuilt(new Built(true, _plan, true));
		assertEditContent("plan", "alpha", "beta");
		assertFalse("Building the content changes nothing.", _form.isDirty());

		enter("renamed", "changed");
		assertTrue(_form.isDirty());
		_form.executeSave();

		assertFalse(_form.isEditMode());
		assertBuilt(new Built(false, _plan, false));
		assertEquals("renamed", _plan.tValueByName(NAME));
		assertEquals(List.of("changed", "beta"), storedTrips());
		assertViewContent("renamed", "changed", "beta");
		assertEquals(List.of(Boolean.TRUE, Boolean.FALSE), _announced);
		assertNoErrorLogged();
	}

	/**
	 * Cancelling drops the input and shows the content for viewing with the stored values; the
	 * object can be edited again.
	 */
	public void testCancel() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		enter("renamed", "changed");
		BUILT.clear();

		_form.executeCancel();

		assertBuilt(new Built(false, _plan, false));
		assertViewContent("plan", "alpha", "beta");
		assertEquals(List.of("alpha", "beta"), storedTrips());

		assertTrue(_form.enterEditMode());
		assertEditContent("plan", "alpha", "beta");
		assertNoErrorLogged();
	}

	/**
	 * Applying keeps the content for editing, in which the edit goes on.
	 */
	public void testApply() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		enter("renamed", "changed");
		BUILT.clear();

		_form.executeApply();

		assertBuilt();
		assertEditContent("renamed", "changed", "beta");
		enter("again", "twice");
		_form.executeSave();
		assertViewContent("again", "twice", "beta");
		assertEquals(List.of("twice", "beta"), storedTrips());
		assertNoErrorLogged();
	}

	/**
	 * A value written to the channel by someone else switches the mode of the form and with it the
	 * content.
	 */
	public void testModeSwitchedByChannel() throws Exception {
		display();

		_editing.set(Boolean.TRUE);
		assertTrue(_form.isEditMode());
		assertBuilt(new Built(true, _plan, true));
		assertEditContent("plan", "alpha", "beta");

		_editing.set(Boolean.FALSE);
		assertFalse(_form.isEditMode());
		assertBuilt(new Built(false, _plan, false));
		assertViewContent("plan", "alpha", "beta");
		assertNoErrorLogged();
	}

	/**
	 * Leaving the page of an edited form without input ends the edit session, and displaying the page
	 * again begins another one: only the content for the new session is built.
	 */
	public void testPageCoveredWhileEditing() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		BUILT.clear();

		_form.detach();
		assertFalse(_form.isEditMode());
		assertBuilt();

		_form.attach();
		assertTrue(_form.isEditMode());
		assertBuilt(new Built(true, _plan, true));
		assertEditContent("plan", "alpha", "beta");
		enter("renamed", "changed");
		_form.executeSave();
		assertViewContent("renamed", "changed", "beta");
		assertNoErrorLogged();
	}

	/**
	 * Unsaved input is kept with its content while the page is covered, and is saved afterwards.
	 */
	public void testPageCoveredWithUnsavedInput() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		enter("renamed", "changed");
		BUILT.clear();

		_form.detach();
		assertTrue(_form.isDirty());
		_form.attach();

		assertBuilt();
		assertEditContent("renamed", "changed", "beta");
		_form.executeSave();
		assertViewContent("renamed", "changed", "beta");
		assertEquals(List.of("changed", "beta"), storedTrips());
		assertNoErrorLogged();
	}

	/**
	 * Another object arriving during the edit ends the edit; the content for viewing is built for
	 * that object only.
	 */
	public void testObjectSwitch() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		BUILT.clear();

		_input.set(_other);

		assertBuilt(new Built(false, _other, false));
		assertViewContent("other", "gamma");
		assertNoErrorLogged();
	}

	/**
	 * No object arriving during the edit builds the content for viewing without an object.
	 */
	public void testObjectWithdrawn() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		BUILT.clear();

		_input.set(null);

		assertBuilt(new Built(false, null, false));
		assertNoErrorLogged();
	}

	/**
	 * A form that is editable whenever an object is available reports that it left the edit of the
	 * former object before it reports the edit of the next one.
	 */
	public void testObjectSwitchWithAutoEditMode() throws Exception {
		display();
		_form.setAutoEditMode(true);
		assertTrue(_form.enterEditMode());
		BUILT.clear();
		_announced.clear();

		_input.set(_other);

		assertEquals(List.of(Boolean.FALSE, Boolean.TRUE), _announced);
		assertBuilt(new Built(false, _other, false), new Built(true, _other, true));
		assertEditContent("other", "gamma");
		assertNoErrorLogged();
	}

	/**
	 * The object is deleted during the edit, and the form is told by the event of the deletion.
	 */
	public void testObjectDeleted() throws Exception {
		assertDeleted(() -> _scope.synthesizeModelEvents());
	}

	/**
	 * The object is deleted during the edit, which the form finds out when it is saved.
	 */
	public void testObjectDeletedBeforeSave() throws Exception {
		assertDeleted(() -> _form.executeSave());
	}

	/**
	 * The object is deleted during the edit, and the form is hidden before the event arrives. The
	 * content for viewing is built when the form is displayed again.
	 */
	public void testObjectDeletedBeforeDetach() throws Exception {
		assertDeleted(() -> {
			_form.detach();
			assertBuilt();
			_form.attach();
		});
	}

	/**
	 * The object is deleted during the edit, and the selection moves on before the event arrives.
	 */
	public void testObjectDeletedBeforeSwitch() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		BUILT.clear();
		delete(_plan);

		_input.set(_other);
		_scope.synthesizeModelEvents();

		assertBuilt(new Built(false, _other, false));
		assertViewContent("other", "gamma");
		assertNoErrorLogged();
	}

	/** Checks that no content is built for the deleted object when the form learns about it. */
	private void assertDeleted(Runnable notice) throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		BUILT.clear();
		delete(_plan);

		notice.run();

		assertFalse(_form.isEditMode());
		assertNull(_form.getCurrentObject());
		assertEquals(Boolean.FALSE, _editing.get());
		assertBuilt(new Built(false, null, false));
		assertNoErrorLogged();
	}

	/**
	 * A listener of the form ending the edit while it starts leaves the channel and the content in
	 * the mode of the form.
	 */
	public void testCancelledByListener() throws Exception {
		display();
		_form.addFormModelListener(new FormModelListener() {
			@Override
			public void onFormStateChanged(FormModel source) {
				if (source.isEditMode()) {
					_form.executeCancel();
				}
			}
		});

		_form.enterEditMode();

		assertFalse(_form.isEditMode());
		assertEquals(Boolean.FALSE, Boolean.valueOf(Boolean.TRUE.equals(_editing.get())));
		assertViewContent("plan", "alpha", "beta");
		assertNoErrorLogged();
	}

	/**
	 * A listener of the form starting an edit while another one ends leaves the channel and the
	 * content in the mode of the form.
	 */
	public void testEditedAgainByListener() throws Exception {
		display();
		assertTrue(_form.enterEditMode());
		_form.addFormModelListener(new FormModelListener() {
			@Override
			public void onFormStateChanged(FormModel source) {
				if (!source.isEditMode()) {
					_form.enterEditMode();
				}
			}
		});

		_input.set(_other);

		assertTrue(_form.isEditMode());
		assertEquals(Boolean.TRUE, _editing.get());
		assertEditContent("other", "gamma");
		assertNoErrorLogged();
	}

	/**
	 * Disposing an edited form resets the channel, also with unsaved input.
	 */
	public void testDisposed() throws Exception {
		for (boolean changed : new boolean[] { false, true }) {
			display();
			assertTrue(_form.enterEditMode());
			if (changed) {
				enter("renamed", "changed");
			}

			_form.cleanupTree();

			assertEquals(Boolean.FALSE, _editing.get());
			assertNoErrorLogged();
		}
	}

	// -- Helpers --

	private void display() throws ConfigurationException {
		String editCase = field() + table("<column attribute='" + NAME + "'/><column attribute='" + NOTE + "'/>");
		String viewCase = field() + table("<column attribute='" + NAME + "'/>");
		_form = (FormControl) formElement(
			"<" + FORM + " " + FormElement.Config.INPUT + "='" + INPUT + "' " + FormElement.Config.EDIT_MODE + "='"
				+ EDITING + "'>"
				+ "<switch " + SwitchElement.Config.INPUT + "='" + EDITING + "'>"
				+ "<case " + SwitchElement.CaseConfig.TEST + "='$" + EDITING + " == true'>" + probe() + editCase
				+ "</case>"
				+ "<" + SwitchElement.Config.DEFAULT + ">" + probe() + viewCase + "</" + SwitchElement.Config.DEFAULT
				+ ">"
				+ "</switch>"
				+ "</" + FORM + ">").createControl(_context);
		_form.attach();
		BUILT.clear();
	}

	private static String probe() {
		return "<" + CONTENT_PROBE + "/>";
	}

	private static String field() {
		return "<" + FieldElement.Config.TAG_NAME + " " + FieldElement.Config.ATTRIBUTE + "='" + NAME + "'/>";
	}

	private static String table(String columns) {
		return "<" + AttributeTableElement.Config.TAG_NAME + " " + AttributeTableElement.Config.ATTRIBUTE + "='"
			+ TRIPS + "'><" + AttributeTableElement.Config.COLUMNS + ">" + columns + "</"
			+ AttributeTableElement.Config.COLUMNS + "></" + AttributeTableElement.Config.TAG_NAME + ">";
	}

	private static FormElement formElement(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestEditModeSwitch.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(FORM, TypedConfiguration.getConfigurationDescriptor(FormElement.Config.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FormElement.Config config = (FormElement.Config) reader.read();
		context.checkErrors();
		FormElement result = (FormElement) context.getInstance(config);
		context.checkErrors();
		return result;
	}

	/** Enters a name for the displayed object and one for its first trip. */
	private void enter(String name, String tripName) {
		nameField().setValue(name);
		RowSetTableControl table = table();
		TLObject first = table.session().currentRows().get(0);
		assertTrue(isInput(table, 0));
		table.session().findRowModel(first).getColumnModel(NAME).setValue(tripName);
	}

	/** Checks that the content for viewing is displayed with the given values. */
	private void assertViewContent(String name, String... trips) {
		assertFalse(hasColumn(table(), NOTE));
		assertContent(false, name, trips);
	}

	/** Checks that the content for editing is displayed with the given values. */
	private void assertEditContent(String name, String... trips) {
		assertTrue(hasColumn(table(), NOTE));
		assertContent(true, name, trips);
	}

	private void assertContent(boolean editable, String name, String... trips) {
		assertEquals(name, nameField().getValue());
		assertEquals(editable, nameField().isEditable());

		RowSetTableControl table = table();
		TableView<TLObject> view = table.getTableControl().getView();
		assertEquals(trips.length, view.rowCount());
		for (int n = 0; n < trips.length; n++) {
			ReactControl control = cellControl(table, n);
			String shown = control != null ? control.stateAsJSON() : String.valueOf(cell(table, n));
			assertTrue(trips[n] + " shown in " + shown, shown.contains(trips[n]));
			assertEquals(editable, isInput(table, n));
		}
	}

	private static void assertBuilt(Built... expected) {
		assertEquals(List.of(expected), BUILT);
		BUILT.clear();
	}

	private void assertNoErrorLogged() {
		_log.assertNoErrorLogged("Following the mode of the form.");
	}

	/** The model of the only field displayed outside the table. */
	private FieldModel nameField() {
		List<ReactFormFieldControl> fields = displayed(ReactFormFieldControl.class);
		assertEquals("Displayed fields", 1, fields.size());
		return fields.get(0).getFieldModel();
	}

	/** The only table displayed. */
	private RowSetTableControl table() {
		List<RowSetTableControl> tables = displayed(RowSetTableControl.class);
		assertEquals("Displayed tables", 1, tables.size());
		return tables.get(0);
	}

	private <T extends ReactControl> List<T> displayed(Class<T> kind) {
		List<T> result = new ArrayList<>();
		collect(_form, kind, result);
		return result;
	}

	private static <T extends ReactControl> void collect(ReactControl control, Class<T> kind, List<T> result) {
		if (kind.isInstance(control)) {
			result.add(kind.cast(control));
			return;
		}
		if (control instanceof RowSetTableControl) {
			return;
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, kind, result);
		}
	}

	private static boolean hasColumn(RowSetTableControl table, String name) {
		return table.getTableControl().getView().columns().stream().anyMatch(column -> column.name().equals(name));
	}

	private static CellContent cell(RowSetTableControl table, int index) {
		TableView<TLObject> view = table.getTableControl().getView();
		Row<TLObject> row = view.rows(index, index + 1).get(0);
		return view.cell(row, NAME);
	}

	/** The control of the name of the given row, {@code null} for a cell displaying a plain text. */
	private ReactControl cellControl(RowSetTableControl table, int index) {
		if (cell(table, index) instanceof CellContent.Raw raw && raw.payload() instanceof CellControlFactory factory) {
			ReactControl result = factory.create(_context);
			_cells.add(result);
			return result;
		}
		return null;
	}

	/** Whether the name of the given row is entered in its cell. */
	private boolean isInput(RowSetTableControl table, int index) {
		ReactControl control = cellControl(table, index);
		if (control instanceof ReactFormFieldChromeControl chrome) {
			control = chrome.getField();
		}
		return control instanceof ReactFormFieldControl input && input.getFieldModel().isEditable();
	}

	private List<Object> storedTrips() {
		List<Object> result = new ArrayList<>();
		for (Object trip : SearchExpression.asList(_plan.tValueByName(TRIPS))) {
			result.add(((TLObject) trip).tValueByName(NAME));
		}
		return result;
	}

	private static String qualifiedType(String name) {
		return MODULE_NAME + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name;
	}

	/**
	 * A content of the form that was built.
	 *
	 * @param editMode
	 *        Whether the form was in edit mode.
	 * @param object
	 *        The object the form displayed, that is the edited one while the form was edited.
	 * @param buffered
	 *        Whether the form had an editing buffer of the object.
	 */
	private record Built(boolean editMode, TLObject object, boolean buffered) {
		// Pure data.
	}

	/**
	 * Element recording the state of the enclosing form when the content holding it is built.
	 */
	public static class ContentProbe implements UIElement {

		/**
		 * Configuration of a {@link ContentProbe}.
		 */
		@TagName(CONTENT_PROBE)
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(ContentProbe.class)
			Class<? extends UIElement> getImplementationClass();
		}

		/**
		 * Creates a {@link ContentProbe}.
		 */
		@CalledByReflection
		public ContentProbe(InstantiationContext context, Config config) {
			// Nothing to configure.
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			FormControl form = context.getFormModel().getFormControl();
			TLObject object = form.getCurrentObject();
			BUILT.add(new Built(form.isEditMode(), object instanceof TLObjectOverlay overlay ? overlay.getBase() : object,
				form.getOverlay() != null));
			return new ReactStackControl(context, List.of());
		}
	}

	/**
	 * The test suite, starting the services building the fields and locking the edited objects.
	 */
	public static Test suite() {
		return suiteWith(TestEditModeSwitch.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, LockService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE);
	}

}
