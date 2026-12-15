/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormCommandModel;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.ObjectFieldsControl;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.Resources;

/**
 * Tests that an {@link AttributeFieldControl} follows the model access rights of the current user
 * on the displayed object, see
 * {@link ModelAccessPolicy#onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)}.
 *
 * <p>
 * A value the user may not read is hidden and not sent to the client. A value the user may not
 * write is read-only, whether the refusal depends on the object or not.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestAttributeFieldAccessRights extends AbstractModelAccessTest {

	/**
	 * Name of the {@link #STEP} (and {@link #TASK}) attribute only {@link #ROLE_RESPONSIBLE} may
	 * write.
	 */
	private static final String NOTE = "note";

	/** The {@link #BUDGET} of {@link #_project}. */
	private static final String BUDGET_VALUE = "budget-of-project";

	/** Name of the {@link #STEP} attribute computed from its {@link #NAME}. */
	private static final String SUMMARY = "summary";

	/** The {@link #BUDGET} of {@link #_own}. */
	private static final String OWN_BUDGET_VALUE = "budget-of-own";

	/** The {@link #CLASSIFIED} value of {@link #_project}. */
	private static final String CLASSIFIED_VALUE = "classified-of-project";

	/**
	 * A project the {@link #_roleless} user is responsible for; on {@link #_project} the same user
	 * is viewer only.
	 */
	private TLObject _own;

	private FormControl _form;

	private AttributeFieldControl _field;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_own = newObject(qualified(PROJECT), "own");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(VIEWER, _roleless);
			_project.tUpdateByName(BUDGET, BUDGET_VALUE);
			_project.tUpdateByName(CLASSIFIED, CLASSIFIED_VALUE);
			_project.tUpdateByName(CODE, "P-1");
			_own.tUpdateByName(RESPONSIBLE, _roleless);
			_own.tUpdateByName(BUDGET, OWN_BUDGET_VALUE);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_field = null;
		_form = null;
		_own = null;
		super.tearDown();
	}

	/**
	 * The user holds the role the attribute grants reading to: the value is shown.
	 */
	public void testReadGranted() {
		becomeUser(_responsible);
		createField(_project, BUDGET);

		assertTrue(chrome().isVisible());
		assertEquals(BUDGET_VALUE, inputState(FieldState.VALUE__PROP));
		assertTrue("The value reaches the client.", chrome().stateAsJSON().contains(BUDGET_VALUE));
	}

	/**
	 * Reading is refused on the displayed object: the field is hidden, and its value does not reach
	 * the client.
	 */
	public void testReadRefusedOnObject() {
		becomeUser(_roleless);
		createField(_project, BUDGET);

		assertHiddenWithout(BUDGET_VALUE);
	}

	/**
	 * Reading is granted to no role: the field is hidden, and its value does not reach the client.
	 */
	public void testReadGrantedToNoRole() {
		becomeUser(_responsible);
		createField(_project, CLASSIFIED);

		assertHiddenWithout(CLASSIFIED_VALUE);
	}

	/**
	 * A user bypassing the model security reads every value.
	 */
	public void testReadAsRoot() {
		becomeUser(_root);
		createField(_project, CLASSIFIED);

		assertTrue(chrome().isVisible());
		assertEquals(CLASSIFIED_VALUE, inputState(FieldState.VALUE__PROP));
	}

	/**
	 * A field follows the input of the form from an object whose value the user may not read to
	 * one whose value the user may read, and back.
	 */
	public void testReadAfterInputSwitch() {
		becomeUser(_roleless);
		ViewChannel input = createField(_project, BUDGET);
		assertHiddenWithout(BUDGET_VALUE);

		input.set(_own);
		assertTrue(chrome().isVisible());
		assertEquals(OWN_BUDGET_VALUE, inputState(FieldState.VALUE__PROP));
		assertTrue(chrome().stateAsJSON().contains(OWN_BUDGET_VALUE));

		input.set(_project);
		assertHiddenWithout(BUDGET_VALUE);
		assertFalse("The value of the former object is dropped.", chrome().stateAsJSON().contains(OWN_BUDGET_VALUE));

		input.set(_own);
		assertTrue(chrome().isVisible());
		assertEquals(OWN_BUDGET_VALUE, inputState(FieldState.VALUE__PROP));
	}

	/**
	 * A commit changing a computed value together with the right to read it hides the field instead
	 * of showing the changed value, also while the form is edited.
	 */
	public void testReadLostWithChangeOfComputedValue() {
		TLObject step = newPart(_project, STEPS, STEP);
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		becomeUser(_responsible);
		createField(step, SUMMARY);
		_form.setModelScope(scope);
		chrome().attach();
		assertTrue(_form.enterEditMode());
		assertTrue(chrome().isVisible());
		assertEquals(STEP, inputState(FieldState.VALUE__PROP));

		String renamed = "renamed-step";
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			step.tUpdateByName(NAME, renamed);
			_project.tUpdateByName(RESPONSIBLE, _outsider);
			tx.commit();
		}
		scope.synthesizeModelEvents();

		assertHiddenWithout(renamed);
		_form.executeCancel();
		_form.cleanupTree();
		chrome().cleanupTree();
	}

	/**
	 * A commit taking the right to read a stored value hides its field while the form is edited. An
	 * input that the user may not write any longer is dropped with it.
	 */
	public void testReadLostWhileEditing() {
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		becomeUser(_responsible);
		createField(_project, BUDGET);
		_form.setModelScope(scope);
		chrome().attach();
		assertTrue(_form.enterEditMode());
		assertEditable();
		String entered = "entered-budget";
		((AbstractFieldModel) fieldModel()).setValue(entered);
		assertTrue(_form.isDirty());

		String changed = "changed-budget";
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(BUDGET, changed);
			_project.tUpdateByName(RESPONSIBLE, _outsider);
			tx.commit();
		}
		scope.synthesizeModelEvents();

		assertHiddenWithout(changed);
		assertHiddenWithout(entered);
		assertFalse(_form.getOverlay().isChanged(part(PROJECT, BUDGET)));
		assertFalse("Nothing is left to save.", _form.isDirty());

		_form.executeSave();
		assertEquals(changed, _project.tValueByName(BUDGET));
		_form.cleanupTree();
		chrome().cleanupTree();
	}

	/**
	 * A commit taking the right to read a value, but not the right to write it: the field is hidden,
	 * and the input is saved.
	 */
	public void testReadLostWriteKept() {
		setRoles(_responsible, _responsible);
		GlobalModelEventForwarder scope = displayField(_responsible, _project, ESTIMATE);
		assertTrue(_form.enterEditMode());
		assertEditable();
		String entered = "entered-estimate";
		enter(entered);

		setRoles(_outsider, _responsible);
		scope.synthesizeModelEvents();

		assertHiddenWithout(entered);
		assertTrue("The input is kept.", _form.isDirty());

		setRoles(_responsible, _responsible);
		scope.synthesizeModelEvents();
		assertEditable();
		assertEquals("The input is displayed again.", entered, inputState(FieldState.VALUE__PROP));
		assertTrue(chrome().isVisible());
		assertEquals(Boolean.TRUE, chrome().scriptingScalarState().get(FormFieldState.DIRTY__PROP));

		setRoles(_outsider, _responsible);
		scope.synthesizeModelEvents();
		assertHiddenWithout(entered);

		_form.executeSave();
		assertEquals(entered, _project.tValueByName(ESTIMATE));
		hideForm();
	}

	/**
	 * An input kept while its field is hidden is dropped, when the user loses the right to write it
	 * as well.
	 */
	public void testWriteLostAfterRead() {
		setRoles(_responsible, _responsible);
		GlobalModelEventForwarder scope = displayField(_responsible, _project, ESTIMATE);
		assertTrue(_form.enterEditMode());
		enter("entered-estimate");
		setRoles(_outsider, _responsible);
		scope.synthesizeModelEvents();
		assertTrue(_form.isDirty());

		setRoles(_outsider, _outsider);
		scope.synthesizeModelEvents();

		assertFalse("Nothing is left to save.", _form.isDirty());
		_form.executeSave();
		assertNull(_project.tValueByName(ESTIMATE));
		hideForm();
	}

	/**
	 * A commit taking the right to write a value makes its field read-only while the form is edited
	 * and drops the input. With the right given back, the field is editable again.
	 */
	public void testWriteLostWhileEditing() {
		GlobalModelEventForwarder scope = displayField(_responsible, _project, NAME);
		Object stored = _project.tValueByName(NAME);
		assertTrue(_form.enterEditMode());
		enter("entered-name");

		setRoles(_outsider, _responsible);
		scope.synthesizeModelEvents();

		assertTrue(chrome().isVisible());
		assertReadOnly(part(PROJECT, NAME));
		assertEquals(stored, inputState(FieldState.VALUE__PROP));
		assertFalse("Nothing is left to save.", _form.isDirty());

		setRoles(_responsible, null);
		scope.synthesizeModelEvents();
		assertEditable();
		enter("renamed");
		_form.executeSave();
		assertEquals("renamed", _project.tValueByName(NAME));
		hideForm();
	}

	/**
	 * The field follows the rights given and taken by a commit that does not touch the displayed
	 * object, but the one it gets its roles from.
	 */
	public void testRightsOfOtherObject() {
		TLObject step = newPart(_project, STEPS, STEP);
		GlobalModelEventForwarder scope = displayField(_responsible, step, NOTE);
		checkRightsOfOtherObject(scope);

		assertTrue(_form.enterEditMode());
		assertEditable();
		checkRightsOfOtherObject(scope);
		assertEditable();

		setRoles(_outsider, _responsible);
		scope.synthesizeModelEvents();
		assertTrue(chrome().isVisible());
		assertReadOnly(part(STEP, NOTE));
		hideForm();
	}

	private void checkRightsOfOtherObject(GlobalModelEventForwarder scope) {
		assertTrue(chrome().isVisible());

		setRoles(_outsider, null);
		scope.synthesizeModelEvents();
		assertFalse(chrome().isVisible());

		setRoles(_responsible, null);
		scope.synthesizeModelEvents();
		assertTrue(chrome().isVisible());
	}

	/**
	 * The field follows the rights that changed while the form was not displayed.
	 */
	public void testRightsChangedWhileHidden() {
		TLObject step = newPart(_project, STEPS, STEP);
		GlobalModelEventForwarder scope = displayField(_responsible, step, NOTE);
		assertTrue(chrome().isVisible());

		_form.detach();
		setRoles(_outsider, null);
		scope.synthesizeModelEvents();
		_form.attach();
		assertFalse(chrome().isVisible());

		_form.detach();
		setRoles(_responsible, null);
		scope.synthesizeModelEvents();
		_form.attach();
		assertTrue(chrome().isVisible());
		hideForm();
	}

	/**
	 * The command entering the edit mode follows the rights given and taken by a commit that does
	 * not touch the displayed object.
	 */
	public void testEditCommandFollowsRights() {
		TLObject step = newPart(_project, STEPS, STEP);
		GlobalModelEventForwarder scope = displayField(_responsible, step, NOTE);
		FormCommandModel edit = FormCommandModel.editCommand(_form);
		edit.attach();
		assertTrue(edit.isExecutable());

		setRoles(_outsider, _responsible);
		scope.synthesizeModelEvents();
		assertFalse(edit.isExecutable());

		setRoles(_responsible, null);
		scope.synthesizeModelEvents();
		assertTrue(edit.isExecutable());
		edit.detach();
		hideForm();
	}

	/**
	 * The fields of a referenced object follow the right to read the reference.
	 */
	public void testReferenceOfObjectFields() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(SPONSOR, _category);
			tx.commit();
		}
		setRoles(_outsider, _responsible);
		GlobalModelEventForwarder scope = displayField(_responsible, _project, NAME);
		ObjectFieldsControl sponsor = new ObjectFieldsControl(_form.getReactContext(), _form, SPONSOR, false, scope);
		sponsor.attach();
		assertTrue(sponsor.isHidden());
		assertNull(sponsor.getReferencedObject());

		setRoles(_responsible, null);
		scope.synthesizeModelEvents();
		assertFalse(sponsor.isHidden());
		assertEquals(_category, sponsor.getReferencedObject());

		setRoles(_outsider, _responsible);
		scope.synthesizeModelEvents();
		assertTrue(sponsor.isHidden());
		assertNull(sponsor.getReferencedObject());
		sponsor.cleanupTree();
		hideForm();
	}

	private GlobalModelEventForwarder displayField(Person user, TLObject object, String attribute) {
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		becomeUser(user);
		createField(object, attribute);
		_form.setModelScope(scope);
		chrome().attach();
		return scope;
	}

	private void hideForm() {
		if (_form.isEditMode()) {
			_form.executeCancel();
		}
		_form.cleanupTree();
		chrome().cleanupTree();
	}

	private void enter(Object value) {
		((AbstractFieldModel) fieldModel()).setValue(value);
		assertTrue(_form.isDirty());
	}

	private void setRoles(Person responsible, Person viewer) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(RESPONSIBLE, responsible);
			_project.tUpdateByName(VIEWER, viewer);
			tx.commit();
		}
	}

	/**
	 * Writing the attribute is allowed: the field is editable.
	 */
	public void testWriteAllowed() {
		becomeUser(_responsible);
		createField(_project, NAME);
		assertTrue(_form.enterEditMode());

		assertEditable();
	}

	/**
	 * Writing is granted to no role: the field is read-only while the form is edited.
	 */
	public void testWriteGrantedToNoRole() {
		becomeUser(_responsible);
		createField(_project, SECRET);
		assertTrue(_form.enterEditMode());

		assertReadOnly(part(PROJECT, SECRET));
	}

	/**
	 * Writing is refused on the edited object (the user may write the project, but does not hold the
	 * role the attribute grants writing to on it): the field is read-only while the form is edited,
	 * like a field whose write is refused independent of the object.
	 */
	public void testWriteRefusedOnObject() {
		becomeUser(_responsible);
		createField(_project, RATING);
		assertTrue(_form.enterEditMode());

		assertReadOnly(part(PROJECT, RATING));

		_form.executeCancel();
		assertReadOnly(part(PROJECT, RATING));
	}

	/**
	 * A user bypassing the model security writes every value.
	 */
	public void testWriteAsRoot() {
		becomeUser(_root);
		createField(_project, SECRET);
		assertTrue(_form.enterEditMode());

		assertEditable();
	}

	/**
	 * A mode of the model stricter than the access rights wins: an attribute that is read-only by
	 * its display annotation stays read-only, also where the rights refuse writing it.
	 */
	public void testModelModeStricter() {
		becomeUser(_responsible);
		createField(_project, CODE);
		assertTrue(_form.enterEditMode());
		assertReadOnly(part(PROJECT, CODE));
	}

	/**
	 * A draft is decided by its access parent: a user holding the role the attribute grants writing
	 * to on the container may set the value.
	 */
	public void testDraftWriteGrantedInContext() {
		becomeUser(_responsible);
		createField(draftIn(_project), NOTE);
		assertTrue(_form.enterEditMode());

		assertEditable();
	}

	/**
	 * A draft is decided by its access parent: a user not holding the role the attribute grants
	 * writing to on the container gets the field read-only.
	 */
	public void testDraftWriteRefusedInContext() {
		becomeUser(_roleless);
		createField(draftIn(_project), NOTE);
		assertTrue(_form.enterEditMode());

		assertReadOnly(part(STEP, NOTE));
	}

	/**
	 * The attribute grants of a type deciding by its own roles do not restrict a draft: the roles the
	 * object will hold are unknown before it exists.
	 */
	public void testSelfDecidingDraft() {
		becomeUser(_roleless);
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(type(TASK), _project);
		createField(draft, NOTE);
		assertTrue(_form.enterEditMode());

		assertEditable();
	}

	/**
	 * An attribute of a draft without a grant of its own is not restricted, neither for a user
	 * without roles nor without a user at all (e.g. the input object of a login dialog).
	 */
	public void testDraftUngrantedAttribute() {
		becomeUser(_roleless);
		createField(draftIn(_project), NAME);
		assertTrue(_form.enterEditMode());
		assertEditable();

		becomeUser(null);
		try {
			createField(draftIn(null), NAME);
			assertTrue(chrome().isVisible());
			assertTrue(_form.enterEditMode());
			assertEditable();
		} finally {
			// Cleaning up the fixture needs a user.
			becomeUser(_root);
		}
	}

	/**
	 * An attribute of a draft granted to no role is read-only, in every context.
	 */
	public void testDraftWriteGrantedToNoRole() {
		becomeUser(_responsible);
		createField(draftIn(_project), SECRET);
		assertTrue(_form.enterEditMode());

		assertReadOnly(part(STEP, SECRET));
	}

	/**
	 * A user bypassing the model security sets every value of a draft.
	 */
	public void testDraftWriteAsRoot() {
		becomeUser(_root);
		createField(draftIn(_project), SECRET);
		assertTrue(_form.enterEditMode());

		assertEditable();
	}

	private ViewChannel createField(TLObject object, String attribute) {
		_form = new FormControl(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test")), object, "no model", NoTokenHandling.INSTANCE);
		ViewChannel input = new DefaultViewChannel("input");
		input.set(object);
		_form.setInputChannel(input);
		_field = new AttributeFieldControl(_form.getReactContext(), _form, _form, attribute, null, false, null);
		_field.createChromeControl();
		_form.attach();
		return input;
	}

	private static TLObject draftIn(TLObject container) {
		TLObject result = TransientObjectFactory.INSTANCE.createObject(type(STEP), container);
		result.tUpdateByName(NAME, "draft");
		return result;
	}

	private void assertHiddenWithout(String value) {
		assertFalse("The field is hidden.", chrome().isVisible());
		assertNull(inputState(FieldState.VALUE__PROP));
		assertFalse("The value does not reach the client.", chrome().stateAsJSON().contains(value));
	}

	private void assertEditable() {
		assertTrue(fieldModel().isEditable());
		assertFalse(fieldModel().isDisabled());
		assertEquals(Boolean.TRUE, inputState(FieldState.EDITABLE__PROP));
	}

	private void assertReadOnly(TLStructuredTypePart attribute) {
		assertFalse(fieldModel().isEditable());
		assertFalse("A read-only field shows its value instead of an inactive input.", fieldModel().isDisabled());
		assertEquals(Boolean.FALSE, inputState(FieldState.EDITABLE__PROP));
		assertEquals(Boolean.FALSE, inputState(FieldState.DISABLED__PROP));
		assertTooltipWithoutReason(attribute);
	}

	private void assertTooltipWithoutReason(TLStructuredTypePart attribute) {
		Object tooltip = chrome().scriptingScalarState().get(FormFieldState.TOOLTIP_TEXT__PROP);
		assertTrue("No refusal in the tooltip: " + tooltip,
			tooltip == null || !tooltip.toString().contains(writeDenied(attribute)));
	}

	private static String writeDenied(TLStructuredTypePart attribute) {
		ResKey reason = com.top_logic.layout.view.security.I18NConstants.ERROR_ATTRIBUTE_WRITE_DENIED__ATTRIBUTE
			.fill(TLModelI18N.getI18NKey(attribute));
		return Resources.getInstance().getString(reason);
	}

	private ReactFormFieldChromeControl chrome() {
		return _field.getChromeControl();
	}

	private FieldModel fieldModel() {
		return ((ReactFormFieldControl) _field.getInnerControl()).getFieldModel();
	}

	private Object inputState(String key) {
		return _field.getInnerControl().scriptingScalarState().get(key);
	}

	/**
	 * The test suite, additionally starting the {@link FieldControlService} building the inputs of
	 * the fields.
	 */
	public static Test suite() {
		return suiteWith(TestAttributeFieldAccessRights.class, TypeIndex.Module.INSTANCE,
			FieldControlService.Module.INSTANCE);
	}
}
