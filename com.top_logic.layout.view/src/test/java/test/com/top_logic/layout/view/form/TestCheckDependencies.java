/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.form.constraint.UniqueConstraint;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.ValidationResult;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.providers.ConstraintCheckByExpression;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that the {@link FormValidationModel} of a {@link FormControl} checks an attribute again
 * when an attribute changes that its check reads: through a derived attribute, as the attribute
 * overriding or overridden by the changed one, or from another edited object.
 *
 * <p>
 * The entry (<code>TestViewCheckDependencies.model.xml</code>) has a {@link #SUMMARY} derived from
 * its {@link #TITLE}, and a {@link #CODE} with a {@link ConstraintCheckByExpression} rejecting an
 * entry without {@link #SUMMARY}. The derived {@link #SUMMARY} is computed over the overlay of the
 * form by reading the edited object, see
 * {@link com.top_logic.model.form.TracingScope#computeOnOverlay(TLObject, TLObject, com.top_logic.model.TLStructuredTypePart)}.
 * </p>
 *
 * <p>
 * The type {@link #SUB} overrides the {@link #KIND} of its generalization {@link #BASE}. The check of
 * {@link #CHECKED_BY_BASE} reads the overridden attribute, the one of {@link #CHECKED_BY_SUB} the
 * overriding one. The check of {@link #PARTS_OPEN} reads the {@link #KIND} of the {@link #PARTS},
 * the {@link #NUMBER} of a {@link #NUMBERED} object is unique. The {@link #REASON} is mandatory while one of the {@link #PARTS} is
 * {@link #CLOSED}.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestCheckDependencies extends AbstractModelAccessTest {

	/** The test type. */
	private static final String ENTRY = "TestViewCheckDependencies:Entry";

	/** The stored attribute the {@link #SUMMARY} is derived from. */
	private static final String TITLE = "title";

	/** The derived attribute the check of the {@link #CODE} reads. */
	private static final String SUMMARY = "summary";

	/** The checked attribute. */
	private static final String CODE = "code";

	private static final String BASE = "TestViewCheckDependencies:Base";

	/** The type overriding the {@link #KIND} of {@link #BASE}. */
	private static final String SUB = "TestViewCheckDependencies:Sub";

	/** The attribute of {@link #BASE} that {@link #SUB} overrides. */
	private static final String KIND = "kind";

	/** An attribute no check reads. */
	private static final String REMARK = "remark";

	private static final String PARTS = "parts";

	/** The attribute whose mode reads the {@link #KIND} of the {@link #PARTS}. */
	private static final String REASON = "reason";

	/** The attribute refused while the {@link #KIND}, read from {@link #BASE}, is {@link #CLOSED}. */
	private static final String CHECKED_BY_BASE = "checkedByBase";

	/** The attribute refused while the {@link #KIND}, read from {@link #SUB}, is {@link #CLOSED}. */
	private static final String CHECKED_BY_SUB = "checkedBySub";

	/** The attribute refused while one of the {@link #PARTS} is {@link #CLOSED}. */
	private static final String PARTS_OPEN = "partsOpen";

	/** The specialization of {@link #BASE} with a {@link #NUMBER}. */
	private static final String NUMBERED = "TestViewCheckDependencies:Numbered";

	/** The attribute of {@link #NUMBERED} with an {@link UniqueConstraint}. */
	private static final String NUMBER = "number";

	private static final String OPEN = "open";

	private static final String CLOSED = "closed";

	private ReactContext _reactContext;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reactContext = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		_reactContext = null;
		super.tearDown();
	}

	/**
	 * The tests are about the checks, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * A check reading a derived attribute follows the attribute the derived attribute is computed
	 * from, without saving.
	 */
	public void testCheckFollowsDerivedAttribute() {
		TLObject entry = newEntry();
		FormControl form = new FormControl(_reactContext, entry, "no model", NoTokenHandling.INSTANCE);
		form.setModelScope(new RecordingScope());
		AttributeFieldControl title = field(form, TITLE);
		field(form, CODE);
		form.attach();
		assertTrue(form.enterEditMode());

		assertTrue(validation(form, CODE).isValid());

		model(title).setValue(null);

		assertNull(form.getOverlay().tValueByName(SUMMARY));
		assertFalse("The check sees that the cleared title leaves no summary.", validation(form, CODE).isValid());
		assertFalse(form.getValidationModel().isValid());

		model(title).setValue("Logout fails");

		assertEquals("Logout fails", form.getOverlay().tValueByName(SUMMARY));
		assertTrue("The check sees the summary computed from the entered title.", validation(form, CODE).isValid());
		assertTrue(form.getValidationModel().isValid());
		assertEquals("Nothing is stored.", "Login fails", entry.tValueByName(TITLE));
	}

	/**
	 * A check reading the overridden attribute follows the field of the overriding one.
	 */
	public void testCheckReadingOverriddenAttribute() {
		assertCheckFollowsField(CHECKED_BY_BASE);
	}

	/**
	 * A check reading the overriding attribute follows its field.
	 */
	public void testCheckReadingOverridingAttribute() {
		assertCheckFollowsField(CHECKED_BY_SUB);
	}

	private void assertCheckFollowsField(String checked) {
		FormControl form = newForm(newObject(SUB));
		AttributeFieldControl kind = field(form, KIND);
		AttributeFieldControl checkedField = field(form, checked);
		edit(form);
		model(checkedField).setRevealed(true);
		assertTrue(validation(form, checked).isValid());

		model(kind).setValue(CLOSED);
		assertFalse(validation(form, checked).isValid());
		assertTrue("The field shows the error.", model(checkedField).hasError());
		assertFalse(form.getValidationModel().isValid());

		model(kind).setValue(OPEN);
		assertTrue(validation(form, checked).isValid());
		assertFalse(model(checkedField).hasError());
		assertTrue(form.getValidationModel().isValid());
	}

	/**
	 * The checks follow a value code writes through the overridden attribute, whichever of the
	 * attributes they read.
	 */
	public void testChecksFollowWriteThroughOverriddenAttribute() {
		FormControl form = newForm(newObject(SUB));
		edit(form);
		TLStructuredTypePart overridden = part(form, KIND).getDefinition();
		assertNotSame(part(form, KIND), overridden);

		form.getOverlay().tUpdate(overridden, CLOSED);
		assertFalse(validation(form, CHECKED_BY_BASE).isValid());
		assertFalse(validation(form, CHECKED_BY_SUB).isValid());

		form.getOverlay().tUpdate(overridden, OPEN);
		assertTrue(validation(form, CHECKED_BY_BASE).isValid());
		assertTrue(validation(form, CHECKED_BY_SUB).isValid());
	}

	/**
	 * The change of an attribute no check reads announces no result.
	 */
	public void testUnrelatedAttributeKeepsResults() {
		FormControl form = newForm(newObject(SUB));
		AttributeFieldControl kind = field(form, KIND);
		AttributeFieldControl remark = field(form, REMARK);
		edit(form);
		List<String> announced = new ArrayList<>();
		form.getValidationModel()
			.addConstraintValidationListener((overlay, attribute, result) -> announced.add(attribute.getName()));

		model(remark).setValue("changed");
		assertEquals(List.of(), announced);

		model(kind).setValue(CLOSED);
		assertEquals(2, announced.size());
	}

	/**
	 * Whether a value is mandatory is decided by the values entered for other objects of the form:
	 * the field and the check agree.
	 */
	public void testMandatoryFollowsEditedPart() {
		TLObject part = newObject(SUB);
		FormControl form = newForm(newObject(BASE, part));
		AttributeFieldControl reason = field(form, REASON);
		edit(form);
		TLObjectOverlay partOverlay = overlay(form, part);
		assertMandatory(false, form, reason);

		write(form, partOverlay, KIND, CLOSED);
		assertMandatory(true, form, reason);

		write(form, partOverlay, KIND, OPEN);
		assertMandatory(false, form, reason);
	}

	/**
	 * A check reading an attribute of another object of the form sees the value entered there.
	 */
	public void testCheckFollowsEditedPart() {
		TLObject part = newObject(SUB);
		FormControl form = newForm(newObject(BASE, part));
		edit(form);
		TLObjectOverlay partOverlay = overlay(form, part);
		assertTrue(validation(form, PARTS_OPEN).isValid());

		write(form, partOverlay, KIND, CLOSED);
		assertFalse(validation(form, PARTS_OPEN).isValid());

		write(form, partOverlay, KIND, OPEN);
		assertTrue(validation(form, PARTS_OPEN).isValid());
	}

	/**
	 * Checking all values again sees what was stored meanwhile for an object the form does not edit.
	 */
	public void testRevalidateSeesStoredValues() {
		TLObject part = newObject(BASE);
		FormControl form = newForm(newObject(BASE, part));
		edit(form);
		assertTrue(validation(form, PARTS_OPEN).isValid());

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			part.tUpdateByName(KIND, CLOSED);
			tx.commit();
		}
		form.getValidationModel().revalidateAll();

		assertFalse(validation(form, PARTS_OPEN).isValid());
	}

	/**
	 * A unique value conflicts with the stored value of an object the form does not edit, but not
	 * with the stored value of the edited object itself.
	 */
	public void testUniqueAmongStoredObjects() {
		newNumbered("stored-2");
		FormControl form = newForm(newNumbered("stored-1"));
		edit(form);
		assertTrue(validation(form, NUMBER).isValid());

		write(form, form.getOverlay(), NUMBER, "stored-2");
		assertFalse(validation(form, NUMBER).isValid());

		write(form, form.getOverlay(), NUMBER, "stored-1");
		assertTrue("No conflict with itself.", validation(form, NUMBER).isValid());
	}

	/**
	 * A value given up by another object of the form is free: it is no conflict that the other
	 * object still has it stored. The check does not follow the other object by itself, but sees
	 * its entered value when the form checks all values before saving.
	 */
	public void testUniqueValueGivenUpInForm() {
		TLObject part = newNumbered("moved");
		FormControl form = newForm(newNumbered("other", part));
		edit(form);
		TLObjectOverlay partOverlay = overlay(form, part);
		write(form, form.getOverlay(), NUMBER, "moved");
		assertFalse(validation(form, NUMBER).isValid());

		write(form, partOverlay, NUMBER, "given-up");
		assertFalse("Not checked again yet.", validation(form, NUMBER).isValid());

		form.getValidationModel().revalidateAll();
		assertTrue(validation(form, NUMBER).isValid());
		assertTrue(form.getValidationModel().isValid());
	}

	/**
	 * A field shows the errors of its own object, not those of the same attribute of another object
	 * of the form.
	 */
	public void testFieldShowsOwnErrorsOnly() {
		TLObject part = newObject(SUB);
		FormControl form = newForm(newObject(SUB, part));
		AttributeFieldControl checked = field(form, CHECKED_BY_BASE);
		edit(form);
		model(checked).setRevealed(true);
		TLObjectOverlay partOverlay = overlay(form, part);

		write(form, partOverlay, KIND, CLOSED);
		TLStructuredTypePart attribute = part(form, CHECKED_BY_BASE);
		assertFalse(form.getValidationModel().getValidation(partOverlay, attribute).isValid());
		assertFalse("The error of the part.", model(checked).hasError());

		write(form, form.getOverlay(), KIND, CLOSED);
		assertTrue("The own error.", model(checked).hasError());

		write(form, partOverlay, KIND, OPEN);
		assertTrue("The part is valid again, the own object is not.", model(checked).hasError());
	}

	/**
	 * Edits the given object in the given form, as a table of the form does with its rows.
	 */
	private static TLObjectOverlay overlay(FormControl form, TLObject object) {
		TLObjectOverlay result = TLObjectOverlay.newOverlay(object);
		form.getValidationModel().addOverlay(result, object);
		return result;
	}

	private TLObject newNumbered(String number, TLObject... parts) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = createObject(NUMBERED, parts);
			result.tUpdateByName(NUMBER, number);
			tx.commit();
			return result;
		}
	}

	private static void assertMandatory(boolean expected, FormControl form, AttributeFieldControl reason) {
		assertEquals("The field", expected, model(reason).isMandatory());
		assertEquals("The check", expected, !validation(form, REASON).isValid());
	}

	/**
	 * Writes and announces a value of an object edited in the given form.
	 */
	private static void write(FormControl form, TLObject overlay, String attribute, Object value) {
		TLStructuredTypePart part = overlay.tType().getPartOrFail(attribute);
		overlay.tUpdate(part, value);
		form.getValidationModel().onValueChanged(overlay, part);
		form.notifyFieldChanged(overlay, part);
	}

	private FormControl newForm(TLObject object) {
		FormControl result = new FormControl(_reactContext, object, "no model", NoTokenHandling.INSTANCE);
		result.setModelScope(new RecordingScope());
		return result;
	}

	private static void edit(FormControl form) {
		form.attach();
		assertTrue(form.enterEditMode());
	}

	private TLObject newObject(String typeName, TLObject... parts) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = createObject(typeName, parts);
			tx.commit();
			return result;
		}
	}

	private TLObject createObject(String typeName, TLObject... parts) {
		TLClass type = (TLClass) TLModelUtil.findType(model(), typeName);
		TLObject result = DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
		result.tUpdateByName(KIND, OPEN);
		result.tUpdateByName(PARTS, List.of(parts));
		return result;
	}

	private TLObject newEntry() {
		TLClass type = (TLClass) TLModelUtil.findType(model(), ENTRY);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
			result.tUpdateByName(TITLE, "Login fails");
			tx.commit();
			return result;
		}
	}

	private static ValidationResult validation(FormControl form, String attribute) {
		TLStructuredTypePart part = part(form, attribute);
		ValidationResult result = form.getValidationModel().getValidation(form.getOverlay(), part);
		assertEquals("The overridden attribute has the same result.", result,
			form.getValidationModel().getValidation(form.getOverlay(), part.getDefinition()));
		return result;
	}

	private static TLStructuredTypePart part(FormControl form, String attribute) {
		return form.getOverlay().tType().getPartOrFail(attribute);
	}

	private AttributeFieldControl field(FormControl form, String attribute) {
		AttributeFieldControl result =
			new AttributeFieldControl(_reactContext, form, form, attribute, null, false, null);
		result.createChromeControl();
		return result;
	}

	private static AbstractFieldModel model(AttributeFieldControl field) {
		return (AbstractFieldModel) ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	/**
	 * The test suite, starting the services building the fields and compiling the scripts of the
	 * model.
	 */
	public static Test suite() {
		return suiteWith(TestCheckDependencies.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
