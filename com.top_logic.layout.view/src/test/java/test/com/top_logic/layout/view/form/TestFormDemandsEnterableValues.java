/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.element.AttributeViewControl;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.QueryRowSetBinding;
import com.top_logic.layout.view.form.RightsRecheck;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.form.ViewOnlyFormModel;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that a form demands a value for a mandatory attribute only where the user can enter one: not
 * without the right to write the attribute, and not where the form displays the attribute read-only
 * only.
 *
 * <p>
 * The {@link #_responsible} user edits the inspection of the {@link #_project}. The user may write its
 * {@link #VERDICT}, needs the additional role of the viewer to write its {@link #RESULT}, and to read its
 * {@link #FINDING}.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestFormDemandsEnterableValues extends AbstractModelAccessTest {

	/** Type with the mandatory attributes {@link #VERDICT}, {@link #RESULT}, and {@link #FINDING}. */
	private static final String INSPECTION = "Inspection";

	/** Composition of {@link #INSPECTION}s of a project. */
	private static final String INSPECTIONS = "inspections";

	/** Composition of {@link #INSPECTION}s of an {@link #INSPECTION}. */
	private static final String CHECKS = "checks";

	/** Mandatory attribute written by the responsible. */
	private static final String VERDICT = "verdict";

	/** Mandatory attribute written by the viewer only. */
	private static final String RESULT = "result";

	/** Mandatory attribute written by the responsible, but read by the viewer only. */
	private static final String FINDING = "finding";

	private static final String VALUE = "value";

	private GlobalModelEventForwarder _scope;

	private ReactContext _context;

	private FormControl _form;

	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = CommittedModelChanges.modelScope();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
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
			_context = null;
			super.tearDown();
		}
	}

	// -- The right to write the attribute --

	/** An empty mandatory attribute the user may not write does not block the form. */
	public void testWithoutWriteRight() {
		edit(inspection(VERDICT, FINDING));
		AttributeFieldControl result = field(RESULT);

		assertFalse(model(result).isEditable());
		assertFalse("The field is not marked.", required(result));
		assertFalse("The form demands no value.", _form.hasErrors());
		_form.validateOrThrow();
	}

	/** Saving a value nobody set is refused by the check at commit. */
	public void testCheckAtCommitStays() {
		TLObject stored = inspection(VERDICT, FINDING);
		edit(stored);
		field(RESULT);
		model(field(NAME)).setValue(VALUE);
		assertFalse(_form.hasErrors());
		_form.validateOrThrow();

		try {
			_form.executeSave();
			fail("The commit refuses the empty value.");
		} catch (TopLogicException ex) {
			assertEquals(INSPECTION, stored.tValueByName(NAME));
		}
		assertTrue(_form.isEditMode());
	}

	/** The right decides, whether or not a field displays the attribute. */
	public void testWithoutWriteRightUndisplayed() {
		edit(inspection(VERDICT, FINDING));
		assertFalse(_form.hasErrors());
	}

	/** An attribute the user may write is demanded, with and without a field. */
	public void testWithWriteRight() {
		edit(inspection(RESULT, FINDING));
		assertTrue("An attribute without field stays demanded.", _form.hasErrors());

		AttributeFieldControl verdict = field(VERDICT);
		assertTrue(required(verdict));
		assertTrue(_form.hasErrors());
		assertRefused(VERDICT);

		model(verdict).setValue(VALUE);
		assertFalse(_form.hasErrors());
		_form.validateOrThrow();
	}

	/** The form follows the right the user gets and loses while editing. */
	public void testRightChanges() {
		edit(inspection(VERDICT, FINDING));
		AttributeFieldControl result = field(RESULT);
		assertFalse(_form.hasErrors());

		setViewer(_responsible);
		assertTrue(model(result).isEditable());
		assertTrue(required(result));
		assertTrue("The value is demanded from now on.", _form.hasErrors());
		assertRefused(RESULT);

		setViewer(null);
		assertFalse(required(result));
		assertFalse(_form.hasErrors());
		_form.validateOrThrow();
	}

	/** Like {@link #testRightChanges()} for an attribute without field. */
	public void testRightChangesUndisplayed() {
		edit(inspection(VERDICT, FINDING));
		assertFalse(_form.hasErrors());

		setViewer(_responsible);
		assertTrue(_form.hasErrors());

		setViewer(null);
		assertFalse(_form.hasErrors());
	}

	/** A value the user may write but not read has no input, and nothing tells that it is empty. */
	public void testWithoutReadRight() {
		edit(inspection(VERDICT, RESULT));
		AttributeFieldControl finding = field(FINDING);

		assertFalse(finding.getChromeControl().isVisible());
		assertFalse(_form.hasErrors());
		_form.validateOrThrow();
		assertEquals(List.of(), _form.visibleErrorDetails());

		setViewer(_responsible);
		assertTrue(_form.hasErrors());
	}

	/** The draft of a create dialog follows the same rule. */
	public void testDraft() {
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(type(INSPECTION), _project);
		draft.tUpdateByName(VERDICT, VALUE);
		edit(draft);
		AttributeFieldControl verdict = field(VERDICT);
		field(RESULT);
		field(FINDING);
		assertFalse(_form.hasErrors());

		model(verdict).setValue(null);
		assertTrue(_form.hasErrors());
		assertRefused(VERDICT);
	}

	// -- The display of the attribute --

	/** An attribute displayed by a read-only field is neither marked nor demanded. */
	public void testReadOnlyField() {
		edit(inspection(RESULT, FINDING));
		AttributeFieldControl verdict = field(_form, VERDICT, true);

		assertFalse("The field is not marked.", required(verdict));
		assertFalse("The form demands no value.", _form.hasErrors());
		_form.validateOrThrow();
	}

	/** Nor is an attribute displayed in a part of the form that is not edited. */
	public void testReadOnlyPartOfForm() {
		edit(inspection(RESULT, FINDING));
		AttributeFieldControl verdict = field(new ViewOnlyFormModel(_form), VERDICT, false);

		assertFalse(required(verdict));
		assertFalse(_form.hasErrors());
	}

	/** One editable field is enough for the attribute to be demanded, whatever comes first. */
	public void testReadOnlyAndEditableField() {
		edit(inspection(RESULT, FINDING));
		AttributeFieldControl readOnly = field(_form, VERDICT, true);
		assertFalse(_form.hasErrors());

		AttributeFieldControl editable = field(VERDICT);
		assertTrue(_form.hasErrors());
		assertFalse(required(readOnly));
		assertTrue(required(editable));
		assertRefused(VERDICT);

		editable.getChromeControl().cleanupTree();
		assertFalse("Only the read-only field is left.", _form.hasErrors());

		readOnly.getChromeControl().cleanupTree();
		assertTrue("No field is left.", _form.hasErrors());
	}

	/** An attribute displayed by a view is demanded only where the view can be edited. */
	public void testAttributeView() {
		TLObject stored = inspection(RESULT, FINDING);
		setVerdictView(TLModelUtil.<TLStructuredTypePart> findPart(model(), "TestViewAttributeView:Owner#note")
			.getAnnotation(TLAttributeView.class));
		try {
			edit(stored);
			view(VERDICT, false);
			assertTrue(_form.hasErrors());

			AttributeViewControl readOnly = view(VERDICT, true);
			assertFalse(_form.hasErrors());

			readOnly.cleanupTree();
			assertTrue(_form.hasErrors());
		} finally {
			becomeUser(_root);
			setVerdictView(null);
		}
	}

	private AttributeViewControl view(String attribute, boolean readOnly) {
		DefaultViewContext context = new DefaultViewContext(_context);
		context.setFormModel(_form);
		AttributeViewControl result = new AttributeViewControl(context, _form, attribute, x -> {
			throw new AssertionError("The attribute has a view.");
		}, false, null, true, null, readOnly, null);
		_controls.add(result);
		return result;
	}

	private static void setVerdictView(TLAttributeView view) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLStructuredTypePart verdict = part(INSPECTION, VERDICT);
			if (view == null) {
				verdict.removeAnnotation(TLAttributeView.class);
			} else {
				verdict.setAnnotation(TypedConfiguration.copy(view));
			}
			tx.commit();
		}
	}

	// -- Rows --

	/** The rows of a table in a form. */
	public void testRowsInForm() {
		TLObject stored = inspection(VERDICT, FINDING);
		edit(_project);
		RowSetTableControl table = table(column(VERDICT), column(RESULT));
		assertFalse("No right to write the result.", _form.hasErrors());

		setViewer(_responsible);
		assertTrue(_form.hasErrors());
		setViewer(null);
		assertFalse(_form.hasErrors());

		table.session().findRow(stored).tUpdateByName(VERDICT, null);
		assertTrue(_form.hasErrors());
		assertRefused(VERDICT);
	}

	/** A row added to the table is demanded what its columns let the user enter. */
	public void testNewRow() {
		edit(_project);
		RowSetTableControl table = table(readOnlyColumn(VERDICT), column(RESULT));
		assertNotNull(table.session().addRow(null));
		assertFalse(_form.hasErrors());

		RowSetTableControl other = table(column(VERDICT));
		assertTrue("Another table lets the user enter the value.", _form.hasErrors());
		assertNotNull(other.session());
	}

	/** A read-only column demands no value, an attribute without column stays demanded. */
	public void testReadOnlyColumn() {
		inspection(RESULT, FINDING);
		edit(_project);
		RowSetTableControl readOnly = table(readOnlyColumn(VERDICT));
		assertFalse(_form.hasErrors());
		_form.validateOrThrow();
		readOnly.cleanupTree();

		table(column(NAME));
		assertTrue("The attribute has no column.", _form.hasErrors());
	}

	/** A column that may be edited on some rows only follows the values of the rows. */
	public void testConditionalColumn() throws ConfigurationException {
		TLObject stored = inspection(RESULT, FINDING);
		edit(_project);
		AttributeColumn.Config config = TypedConfiguration.parse(AttributeColumn.TAG_NAME, AttributeColumn.Config.class,
			CharacterContents.newContent("<" + AttributeColumn.TAG_NAME + " attribute='" + VERDICT + "' can-update=\"$row.get(`"
				+ qualified(INSPECTION) + "#" + NAME + "`) == '" + VALUE + "'\"/>"));
		RowSetTableControl table = table(TypedConfigUtil.createInstance(config));
		assertFalse(_form.hasErrors());

		TLObject row = table.session().findRow(stored);
		row.tUpdateByName(NAME, VALUE);
		assertTrue(_form.hasErrors());

		row.tUpdateByName(NAME, INSPECTION);
		assertFalse(_form.hasErrors());
	}

	/** The rows of a table that is read-only as a whole. */
	public void testReadOnlyTable() {
		inspection(RESULT, FINDING);
		edit(_project);
		RowSetTableControl table = newTable(column(VERDICT));
		table.setReadOnly(true);
		table.init();
		assertFalse(table.session().isEditable());
		assertFalse(_form.hasErrors());
	}

	/** The table of the dialog opened from a cell is confirmed without the values it cannot take. */
	public void testDialogOfCell() {
		TLObject stored = inspection(VERDICT, RESULT, FINDING);
		TLObject check = inspectionOf(stored, CHECKS);
		edit(_project);
		RowSetTableControl table = table(column(NAME));

		assertDialogErrors(table, stored, List.of(VERDICT), column(VERDICT), column(RESULT));
		assertDialogErrors(table, stored, List.of(VERDICT), column(NAME));
		assertDialogErrors(table, stored, List.of(), readOnlyColumn(VERDICT), column(RESULT));

		setViewer(_responsible);
		assertDialogErrors(table, stored, List.of(RESULT, FINDING), readOnlyColumn(VERDICT), column(RESULT));
		assertTrue(check.tValid());
	}

	/** The rows of a table that edits them without a form. */
	public void testRowsWithoutForm() {
		TLObject stored = inspection(FINDING);
		becomeUser(_responsible);
		RightsRecheck rights = new RightsRecheck(_context);
		RowSetEditSession session = new RowSetEditSession(RowSetOwner.ofTable(() -> {
			// No display.
		}, () -> {
			// No display.
		}, () -> {
			// No display.
		}, rights), new QueryRowSetBinding(() -> List.of(stored), type(INSPECTION), List.of(type(INSPECTION)),
			RowSetBinding.RemoveMode.NONE));
		session.start();
		TLObject row = session.findRow(stored);
		FormValidationModel validation = session.owner().validationModel();

		assertFalse(validation.getValidation(row, part(INSPECTION, VERDICT)).isValid());
		assertTrue(validation.getValidation(row, part(INSPECTION, RESULT)).isValid());

		setViewer(_responsible);
		rights.recheck();
		assertFalse(validation.getValidation(row, part(INSPECTION, RESULT)).isValid());
		session.end();
	}

	private void assertDialogErrors(RowSetTableControl table, TLObject stored, List<String> expected,
			ColumnDeclaration... columns) {
		TLObject row = table.session().findRow(stored);
		AttributeRowSetBinding binding = new AttributeRowSetBinding(CHECKS);
		binding.resolve(row);
		RowSetEditSession session =
			new RowSetEditSession(RowSetOwner.ofRow(table.session().owner(), row), binding, table.session().level());
		session.setEditable(true);
		session.start();
		RowSetTableControl dialog =
			new RowSetTableControl(new DefaultViewContext(_context), session, List.of(columns), RowEditPolicy.ALL);
		dialog.init();
		List<String> errors = session.checkErrors().stream().map(Resources.getInstance()::getString).toList();
		dialog.cleanupTree();
		session.end();

		assertEquals(errors.toString(), expected.size(), errors.size());
		for (int n = 0; n < expected.size(); n++) {
			assertNames(expected.get(n), errors.get(n));
		}
	}

	// -- Helpers --

	/** A stored inspection of the project, holding values for the given attributes only. */
	private TLObject inspection(String... filled) {
		return inspectionOf(_project, INSPECTIONS, filled);
	}

	/**
	 * Stores an inspection in the given composition as it was stored before the attributes became
	 * mandatory.
	 */
	private TLObject inspectionOf(TLObject container, String composition, String... filled) {
		setMandatory(false);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(INSPECTION));
			result.tUpdateByName(NAME, INSPECTION);
			for (String attribute : filled) {
				result.tUpdateByName(attribute, VALUE);
			}
			container.tUpdateByName(composition, List.of(result));
			tx.commit();
			return result;
		} finally {
			setMandatory(true);
		}
	}

	private static void setMandatory(boolean mandatory) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (String attribute : List.of(VERDICT, RESULT, FINDING)) {
				part(INSPECTION, attribute).setMandatory(mandatory);
			}
			tx.commit();
		}
	}

	private void edit(TLObject object) {
		becomeUser(_responsible);
		_form = new FormControl(_context, object, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(_scope);
		_form.attach();
		assertTrue(_form.enterEditMode());
	}

	private AttributeFieldControl field(String attribute) {
		return field(_form, attribute, false);
	}

	private AttributeFieldControl field(FormModel form, String attribute, boolean readOnly) {
		AttributeFieldControl result =
			new AttributeFieldControl(_context, form, _form, attribute, null, readOnly, null);
		_controls.add(result.createChromeControl());
		return result;
	}

	private RowSetTableControl table(ColumnDeclaration... columns) {
		RowSetTableControl result = newTable(columns);
		result.init();
		return result;
	}

	private RowSetTableControl newTable(ColumnDeclaration... columns) {
		RowSetTableControl result = new RowSetTableControl(new DefaultViewContext(_context), _form,
			new AttributeRowSetBinding(INSPECTIONS), List.of(columns), RowEditPolicy.ALL);
		_controls.add(result);
		return result;
	}

	private static ColumnDeclaration column(String attribute) {
		return AttributeColumn.derived(type(INSPECTION).getPartOrFail(attribute));
	}

	private static ColumnDeclaration readOnlyColumn(String attribute) {
		AttributeColumn.Config config = TypedConfiguration.newConfigItem(AttributeColumn.Config.class);
		config.update(config.descriptor().getProperty(AttributeColumn.Config.ATTRIBUTE), attribute);
		config.update(config.descriptor().getProperty(AttributeColumn.Config.READONLY), Boolean.TRUE);
		return TypedConfigUtil.createInstance(config);
	}

	private static AbstractFieldModel model(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	private static boolean required(AttributeFieldControl field) {
		return Boolean.TRUE.equals(field.getChromeControl().scriptingScalarState().get(FormFieldState.REQUIRED__PROP));
	}

	/** Checks that the form refuses to be stored, naming the given attribute only. */
	private void assertRefused(String attribute) {
		try {
			_form.validateOrThrow();
		} catch (TopLogicException ex) {
			List<ResKey> details = _form.visibleErrorDetails();
			assertEquals(1, details.size());
			assertNames(attribute, Resources.getInstance().getString(details.get(0)));
			return;
		}
		fail("The form demands a value for: " + attribute);
	}

	private static void assertNames(String expected, String error) {
		List<String> named = Stream.of(VERDICT, RESULT, FINDING)
			.filter(attribute -> error.contains(
				Resources.getInstance().getString(TLModelI18N.getI18NKey(type(INSPECTION).getPartOrFail(attribute)))))
			.toList();
		assertEquals(error, List.of(expected), named);
	}

	private void setViewer(Person viewer) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(VIEWER, viewer);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	/**
	 * The test suite, starting the services the fields and tables need.
	 */
	public static Test suite() {
		return suiteWith(TestFormDemandsEnterableValues.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
