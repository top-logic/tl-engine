/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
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
import com.top_logic.basic.thread.InContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.form.constraint.UniqueConstraint;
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
import com.top_logic.layout.react.control.CommandErrors;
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
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.TLVisibility;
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

	/** Attribute of a {@link #STEP} computed from its {@link #NAME}. */
	private static final String SUMMARY = "summary";

	private static final String VALUE = "value";

	/** Value a new object is created with. */
	private static final String INITIAL = "initial";

	private RecordingErrorSink _messages;

	private GlobalModelEventForwarder _scope;

	private ReactContext _context;

	private FormControl _form;

	/** The length the {@link #FINDING} must have in {@link #violating(TLObject)}. */
	private static final int MIN_LENGTH = 471;

	private final List<ReactControl> _controls = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = CommittedModelChanges.modelScope();
		_messages = new RecordingErrorSink();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withErrorSink(_messages);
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
			_messages = null;
			removeAnnotation(FINDING, TLSize.class);
			removeAnnotation(NAME, TLConstraints.class);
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

	/** Nor is a computed attribute, although the model declares it mandatory. */
	public void testDerivedAttribute() {
		TLObject step = stepWithoutName();
		setMandatory(true, STEP, SUMMARY);
		try {
			edit(step);
			AttributeFieldControl summary = field(SUMMARY);

			assertFalse(model(summary).isEditable());
			assertFalse("The field is not marked.", required(summary));
			assertFalse("The input is not marked.", model(summary).isMandatory());
			assertFalse("The form demands no value.", _form.hasErrors());
			_form.validateOrThrow();
		} finally {
			setMandatory(false, STEP, SUMMARY);
		}
	}

	/** A computed attribute is not demanded without a field either. */
	public void testDerivedAttributeUndisplayed() {
		TLObject step = stepWithoutName();
		setMandatory(true, STEP, SUMMARY);
		try {
			edit(step);
			assertFalse(_form.hasErrors());
			_form.validateOrThrow();
		} finally {
			setMandatory(false, STEP, SUMMARY);
		}
	}

	/** Nor is it in the rows of a table, whether or not a column displays it. */
	public void testDerivedAttributeOfRow() {
		stepWithoutName();
		setMandatory(true, STEP, SUMMARY);
		try {
			edit(_project);
			for (String column : List.of(NAME, SUMMARY)) {
				RowSetTableControl table =
					newTable(STEPS, AttributeColumn.derived(type(STEP).getPartOrFail(column)));
				table.init();
				assertEquals(1, table.session().currentRows().size());
				assertFalse(column, _form.hasErrors());
				table.cleanupTree();
			}
		} finally {
			setMandatory(false, STEP, SUMMARY);
		}
	}

	/** Nor is it in the rows of a table that edits them without a form. */
	public void testDerivedAttributeOfRowWithoutForm() {
		TLObject stored = stepWithoutName();
		setMandatory(true, STEP, SUMMARY);
		try {
			becomeUser(_responsible);
			RowSetEditSession session = sessionWithoutForm(new RightsRecheck(_context), stored);
			assertTrue(valid(session, session.findRow(stored), SUMMARY));
			session.end();
		} finally {
			setMandatory(false, STEP, SUMMARY);
		}
	}

	/** The other checks of a computed attribute stay, also for an empty value. */
	public void testOtherChecksOfDerivedAttribute() {
		TLObject step = stepWithoutName();
		TLSize size = TypedConfiguration.newConfigItem(TLSize.class);
		size.setLowerBound(2);
		size.setUpperBound(VALUE.length());
		annotate(STEP, SUMMARY, size);
		setMandatory(true, STEP, SUMMARY);
		try {
			edit(step);
			AttributeFieldControl summary = field(SUMMARY);
			AbstractFieldModel name = model(field(NAME));
			assertTrue("Too short.", _form.hasErrors());

			name.setValue(VALUE);
			assertFalse(_form.hasErrors());

			name.setValue(VALUE + VALUE);
			assertTrue("Too long.", _form.hasErrors());

			summary.getChromeControl().cleanupTree();
			assertTrue("Also without a field.", _form.hasErrors());
		} finally {
			becomeUser(_root);
			setMandatory(false, STEP, SUMMARY);
			removeAnnotation(STEP, SUMMARY, TLSize.class);
		}
	}

	/**
	 * An attribute that is stored, but displayed read-only by its visibility, is no computed one:
	 * the form leaves its empty value to the check at commit, which refuses it.
	 */
	public void testStoredReadOnlyAttribute() {
		TLObject stored = inspection(RESULT, FINDING);
		annotate(VERDICT, DisplayAnnotations.readOnly());
		try {
			edit(stored);
			model(field(NAME)).setValue(VALUE);
			assertFalse(_form.hasErrors());
			try {
				_form.executeSave();
			} catch (TopLogicException ex) {
				assertEquals(INSPECTION, stored.tValueByName(NAME));
				assertTrue(_form.isEditMode());
				return;
			}
			fail("The commit refuses the empty value.");
		} finally {
			becomeUser(_root);
			removeAnnotation(VERDICT, TLVisibility.class);
		}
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
		RowSetEditSession session = sessionWithoutForm(rights, stored);
		TLObject row = session.findRow(stored);
		FormValidationModel validation = session.owner().validationModel();

		assertFalse(validation.getValidation(row, part(INSPECTION, VERDICT)).isValid());
		assertTrue(validation.getValidation(row, part(INSPECTION, RESULT)).isValid());

		setViewer(_responsible);
		rights.recheck();
		assertFalse(validation.getValidation(row, part(INSPECTION, RESULT)).isValid());
		session.end();
	}

	/** Starts the edit of the given stored row in a table without a form. */
	private static RowSetEditSession sessionWithoutForm(RightsRecheck rights, TLObject stored) {
		TLClass type = (TLClass) stored.tType();
		RowSetEditSession result = new RowSetEditSession(RowSetOwner.ofTable(() -> {
			// No display.
		}, () -> {
			// No display.
		}, () -> {
			// No display.
		}, rights, null), new QueryRowSetBinding(() -> List.of(stored), type, List.of(type),
			RowSetBinding.RemoveMode.NONE));
		result.start();
		return result;
	}

	private void assertDialogErrors(RowSetTableControl table, TLObject stored, List<String> expected,
			ColumnDeclaration... columns) {
		List<String> errors =
			dialogErrors(table, stored, columns).stream().map(Resources.getInstance()::getString).toList();
		assertEquals(errors.toString(), expected.size(), errors.size());
		for (int n = 0; n < expected.size(); n++) {
			assertNames(expected.get(n), errors.get(n));
		}
	}

	/** The errors that keep the dialog of the {@link #CHECKS} of the given row from being confirmed. */
	private List<ResKey> dialogErrors(RowSetTableControl table, TLObject stored, ColumnDeclaration... columns) {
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
		List<ResKey> errors = session.checkErrors();
		dialog.cleanupTree();
		session.end();
		return errors;
	}

	/** A part moved into another composition is demanded where it is displayed now, as is one it leaves. */
	public void testMovedPart() {
		TLObject stored = inspection(VERDICT, RESULT, FINDING);
		TLObject check = inspectionOf(stored, CHECKS, FINDING);
		for (boolean readOnly : new boolean[] { true, false }) {
			edit(_project);
			RowSetTableControl table = table(column(NAME), readOnly ? readOnlyColumn(VERDICT) : column(VERDICT));
			TLObject row = table.session().findRow(stored);
			assertFalse(_form.hasErrors());

			row.tUpdateByName(CHECKS, List.of());
			write(List.of(row, check));
			TLObject moved = table.session().findRow(check);
			assertNotNull(moved);
			assertEquals(readOnly, valid(table, moved, VERDICT));
			assertTrue("Without right, in no place.", valid(table, moved, RESULT));
			assertEquals(!readOnly, _form.hasErrors());
			assertEquals(readOnly, table.session().checkRowErrors(moved).isEmpty());

			write(List.of(row));
			row.tUpdateByName(CHECKS, List.of(check));
			assertFalse("Moved back, the part is displayed nowhere.", _form.hasErrors());
			_form.executeCancel();
		}
	}

	/** An object created by a script, as of a drop, that writes it into the edited list. */
	public void testDroppedRow() {
		TLObject stored = inspection(VERDICT, RESULT, FINDING);
		for (boolean readOnly : new boolean[] { true, false }) {
			edit(_project);
			RowSetTableControl table = table(column(NAME), readOnly ? readOnlyColumn(VERDICT) : column(VERDICT));
			TLObject created = TransientObjectFactory.INSTANCE.createObject(type(INSPECTION), _project);
			write(List.of(table.session().findRow(stored), created));

			TLObject row = table.session().currentRows().get(1);
			assertEquals(readOnly, valid(table, row, VERDICT));
			assertTrue(valid(table, row, RESULT));
			assertEquals(!readOnly, _form.hasErrors());

			row.tUpdateByName(VERDICT, VALUE);
			assertFalse(_form.hasErrors());
			_form.executeCancel();
		}
	}

	/** A table editing its rows one by one demands of a stored and of a new row what its columns accept. */
	public void testRowByRow() {
		TLObject stored = inspection(FINDING);
		becomeUser(_responsible);
		for (boolean readOnly : new boolean[] { true, false }) {
			RowSetTableControl table = RowSetTableControl.forTable(new DefaultViewContext(_context),
				NoTokenHandling.INSTANCE, new QueryRowSetBinding(() -> List.of(stored), type(INSPECTION),
					List.of(type(INSPECTION)), RowSetBinding.RemoveMode.DELETE),
				List.of(column(NAME), readOnly ? readOnlyColumn(VERDICT) : column(VERDICT)), RowEditPolicy.ALL);
			table.init();
			_controls.add(table);
			TLObject edited = table.session().findRow(stored);
			TLObject created = table.session().addRow(null);
			assertTrue("Without right.", valid(table, edited, RESULT));
			assertFalse("Nothing restricts an object without container.", valid(table, created, RESULT));
			for (TLObject row : List.of(edited, created)) {
				assertEquals(readOnly, valid(table, row, VERDICT));
				assertEquals(readOnly, table.session().checkRowErrors(row).isEmpty());
			}
		}
	}

	/**
	 * An object dropped into the list that was created without container has the rights of its place. The
	 * values it was created with stay.
	 */
	public void testDroppedRowWithoutContainer() {
		edit(_project);
		RowSetTableControl table = table(column(NAME), column(VERDICT));
		TLObject created = TransientObjectFactory.INSTANCE.createObject(type(INSPECTION));
		TLObject filled = TransientObjectFactory.INSTANCE.createObject(type(INSPECTION));
		filled.tUpdateByName(RESULT, VALUE);
		write(List.of(created, filled));

		TLObject row = table.session().currentRows().get(0);
		assertFalse(valid(table, row, VERDICT));
		assertTrue("Without right in the project.", valid(table, row, RESULT));
		assertEquals(VALUE, table.session().currentRows().get(1).tValueByName(RESULT));
		assertEquals(List.of(), _messages.shown());

		setViewer(_responsible);
		assertFalse("With right in the project.", valid(table, row, RESULT));
	}

	/** A new row has the rights of the container it is put into, not those of a row in no container. */
	public void testRowByRowEntersContainer() {
		becomeUser(_responsible);
		RowSetEditSession session = queryTable().session();
		TLObject row = session.addRow(null);
		assertFalse("Nothing restricts an object without container.", valid(session, row, RESULT));

		enterProject(session, row);
		assertFalse(valid(session, row, VERDICT));
		assertTrue("Without right in the project.", valid(session, row, RESULT));
		assertEquals(List.of(), _messages.shown());
	}

	/**
	 * A value entered before the row is put into a container goes back to the initial one, if the user
	 * may not write it there, and the user is told so.
	 */
	public void testInputBeforeEnteringContainer() {
		becomeUser(_responsible);
		RowSetEditSession session = queryTable().session();
		TLObject row = session.addRow(object -> object.tUpdateByName(RESULT, INITIAL));
		row.tUpdateByName(VERDICT, VALUE);
		row.tUpdateByName(RESULT, VALUE);

		enterProject(session, row);
		assertEquals("With right.", VALUE, row.tValueByName(VERDICT));
		assertEquals("Without right.", INITIAL, row.tValueByName(RESULT));
		assertEquals(1, _messages.shown().size());
		String message = _messages.shown().get(0);
		assertTrue(message, message.contains(label(RESULT)));
		assertFalse(message, message.contains(label(VERDICT)));
	}

	/** With the right in the container, the value entered before stays. */
	public void testPermittedInputBeforeEnteringContainer() {
		setViewer(_responsible);
		becomeUser(_responsible);
		RowSetEditSession session = queryTable().session();
		TLObject row = session.addRow(null);
		row.tUpdateByName(RESULT, VALUE);

		enterProject(session, row);
		assertEquals(VALUE, row.tValueByName(RESULT));
		assertEquals(List.of(), _messages.shown());
	}

	/** A table saving its rows one by one that names no container for a new row. */
	private RowSetTableControl queryTable() {
		RowSetTableControl result = RowSetTableControl.forTable(new DefaultViewContext(_context),
			NoTokenHandling.INSTANCE, new QueryRowSetBinding(() -> List.of(), type(INSPECTION),
				List.of(type(INSPECTION)), RowSetBinding.RemoveMode.DELETE),
			List.of(column(NAME), column(VERDICT), column(RESULT)), RowEditPolicy.ALL);
		result.init();
		_controls.add(result);
		return result;
	}

	/** Puts the row into the project, as the insert function of a tree does. */
	private void enterProject(RowSetEditSession session, TLObject row) {
		session.placeNewRow(row, () -> session.editObject(_project).tUpdateByName(INSPECTIONS, List.of(row)));
	}

	private static String label(String attribute) {
		return Resources.getInstance().getString(TLModelI18N.getI18NKey(type(INSPECTION).getPartOrFail(attribute)));
	}

	/** Writes the given rows into the edited list, as a move or a drop does. */
	private void write(List<TLObject> rows) {
		_form.getOverlay().tUpdateByName(INSPECTIONS, rows);
	}

	private static boolean valid(RowSetTableControl table, TLObject row, String attribute) {
		return valid(table.session(), row, attribute);
	}

	private static boolean valid(RowSetEditSession session, TLObject row, String attribute) {
		return session.owner().validationModel().getValidation(row, row.tType().getPartOrFail(attribute))
			.isValid();
	}

	// -- Violations at a value the user may not read --

	/** The field of a value the user may write but not read tells nothing about the check it violates. */
	public void testHiddenViolationInForm() {
		edit(violating(inspection(VERDICT, RESULT, FINDING)));
		AttributeFieldControl finding = field(FINDING);
		_form.revealAllValidation();

		assertNotDisclosed(_form.visibleErrorDetails());
		assertNotDisclosed(List.of(_form.visibleErrorMessage()));
		ResKey error = model(finding).getError();
		assertNotDisclosed(error == null ? List.of() : List.of(error));
		assertTrue("The object cannot be saved.", _form.hasErrors());
		try {
			_form.validateOrThrow();
		} catch (TopLogicException ex) {
			assertHidden(CommandErrors.messages(ex));
		}

		setViewer(_responsible);
		_form.revealAllValidation();
		assertDisclosed(_form.visibleErrorDetails());

		setViewer(null);
		assertNotDisclosed(_form.visibleErrorDetails());
	}

	/** The refusal of the commit, as the message of a failed save shows it. */
	public void testHiddenViolationAtCommit() {
		TLObject stored = violating(inspection(VERDICT, RESULT, FINDING));
		edit(stored);
		model(field(NAME)).setValue(VALUE);
		assertHidden(refusal(_form::executeSave));
		assertEquals(INSPECTION, stored.tValueByName(NAME));

		setViewer(_responsible);
		assertDisclosed(refusal(() -> store(stored)));

		// Neither do switched off access checks disclose it to the user.
		setViewer(null);
		assertHidden(refusal(() -> ThreadContext.withoutSecurityChecks(() -> store(stored))));
		becomeUser(_root);
		assertDisclosed(refusal(() -> store(stored)));
	}

	/** An object created in the transaction holds no roles yet, its container decides. */
	public void testHiddenViolationOfNewObject() {
		violating(null);
		becomeUser(_responsible);
		InContext create = () -> {
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				TLObject created = DynamicModelService.getFactoryFor(MODULE).createObject(type(INSPECTION));
				for (String attribute : List.of(NAME, VERDICT, RESULT, FINDING)) {
					created.tUpdateByName(attribute, VALUE);
				}
				_project.tUpdateByName(INSPECTIONS, List.of(created));
				tx.commit();
			}
		};
		assertHidden(refusal(create));

		setViewer(_responsible);
		assertDisclosed(refusal(create));
	}

	/** The rows of a table in a form, and of the dialog of a cell. */
	public void testHiddenViolationInRows() {
		TLObject stored = inspection(VERDICT, RESULT, FINDING);
		inspectionOf(stored, CHECKS, VERDICT, RESULT, FINDING);
		violating(stored);
		edit(_project);
		RowSetTableControl table = table(column(NAME), column(FINDING));
		_form.revealAllValidation();
		assertNotDisclosed(_form.visibleErrorDetails());
		assertHidden(table.session().checkErrors());
		assertNotDisclosed(table.session().checkRowErrors(table.session().findRow(stored)));
		assertHidden(dialogErrors(table, stored, column(NAME)));
		assertHidden(dialogErrors(table, stored, column(NAME), column(FINDING)));

		setViewer(_responsible);
		assertDisclosed(dialogErrors(table, stored, column(NAME)));
	}

	/** An object the user may not discover is not named by the violation at a readable value. */
	public void testHiddenConflict() {
		TLObject stored = inspection(VERDICT, RESULT, FINDING);
		inspectionOf(_otherProject, INSPECTIONS, VERDICT, RESULT, FINDING);
		TLConstraints unique = TypedConfiguration.newConfigItem(TLConstraints.class);
		unique.getConstraints().add(TypedConfiguration.newConfigItem(UniqueConstraint.Config.class));
		annotate(NAME, unique);
		String masked = Resources.getInstance()
			.getString(com.top_logic.model.annotate.util.I18NConstants.MASKED_OBJECT);
		edit(stored);
		model(field(VERDICT)).setValue(INSPECTION);
		field(NAME);
		_form.revealAllValidation();
		String error = text(_form.visibleErrorDetails());
		assertTrue(error, error.contains(masked));

		InContext change = () -> {
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				stored.tUpdateByName(VERDICT, INSPECTION);
				tx.commit();
			}
		};
		String refused = text(refusal(change));
		assertTrue(refused, refused.contains(masked));

		becomeUser(_root);
		String complete = text(refusal(change));
		assertFalse(complete, complete.contains(masked));
	}

	/** Changes the given object. */
	private void store(TLObject object) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(NAME, VALUE);
			tx.commit();
		}
	}

	/** What the user is told when the given job is refused. */
	private static List<ResKey> refusal(InContext job) {
		try {
			job.inContext();
		} catch (RuntimeException ex) {
			return CommandErrors.messages(ex);
		}
		fail("Refused expected.");
		return null;
	}

	/** Lets the {@link #FINDING} of all inspections violate a check that the given object fulfilled when it was stored. */
	private TLObject violating(TLObject stored) {
		TLSize size = TypedConfiguration.newConfigItem(TLSize.class);
		size.setLowerBound(MIN_LENGTH);
		annotate(FINDING, size);
		return stored;
	}

	private static void removeAnnotation(String attribute, Class<? extends TLAttributeAnnotation> annotation) {
		removeAnnotation(INSPECTION, attribute, annotation);
	}

	private static void removeAnnotation(String type, String attribute,
			Class<? extends TLAttributeAnnotation> annotation) {
		if (part(type, attribute).getAnnotationLocal(annotation) != null) {
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				part(type, attribute).removeAnnotation(annotation);
				tx.commit();
			}
		}
	}

	private static void annotate(String attribute, TLAttributeAnnotation annotation) {
		annotate(INSPECTION, attribute, annotation);
	}

	private static void annotate(String type, String attribute, TLAttributeAnnotation annotation) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			part(type, attribute).setAnnotation(annotation);
			tx.commit();
		}
	}

	private static void assertHidden(List<ResKey> errors) {
		assertNotDisclosed(errors);
		String hidden = Resources.getInstance()
			.getString(com.top_logic.util.model.I18NConstants.ERROR_HIDDEN_RULE_VIOLATED);
		assertTrue(text(errors), text(errors).contains(hidden));
	}

	private static void assertNotDisclosed(List<ResKey> errors) {
		assertFalse(text(errors), text(errors).contains(findingLabel()));
		assertFalse(text(errors), text(errors).contains(String.valueOf(MIN_LENGTH)));
	}

	private static void assertDisclosed(List<ResKey> errors) {
		assertTrue(text(errors), text(errors).contains(findingLabel()));
		assertTrue(text(errors), text(errors).contains(String.valueOf(MIN_LENGTH)));
	}

	private static String findingLabel() {
		return label(FINDING);
	}

	private static String text(List<ResKey> errors) {
		return errors.stream().map(Resources.getInstance()::getString).collect(Collectors.joining("\n"));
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

	/** A stored step of the project, whose {@link #SUMMARY} is empty, since it has no name. */
	private TLObject stepWithoutName() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(STEP));
			_project.tUpdateByName(STEPS, List.of(result));
			tx.commit();
			return result;
		}
	}

	private static void setMandatory(boolean mandatory) {
		setMandatory(mandatory, INSPECTION, VERDICT, RESULT, FINDING);
	}

	private static void setMandatory(boolean mandatory, String type, String... attributes) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (String attribute : attributes) {
				part(type, attribute).setMandatory(mandatory);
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
		return newTable(INSPECTIONS, columns);
	}

	private RowSetTableControl newTable(String composition, ColumnDeclaration... columns) {
		RowSetTableControl result = new RowSetTableControl(new DefaultViewContext(_context), _form,
			new AttributeRowSetBinding(composition), List.of(columns), RowEditPolicy.ALL);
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
