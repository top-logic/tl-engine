/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta.form.validation;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.StringID;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.dob.identifier.DefaultObjectKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MOClassImpl;
import com.top_logic.element.meta.form.validation.AttributeInputs;
import com.top_logic.element.meta.form.validation.AttributeInputs.Display;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TransientObject;
import com.top_logic.model.access.IdentityMapping;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.TLVisibility;
import com.top_logic.model.annotate.Visibility;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.CompatibilityService;

/**
 * Tests for {@link FormValidationModel}.
 */
public class TestFormValidationModel extends TestCase {

	/** Branch context of the trunk branch, the only branch mock objects live on. */
	private static final long TRUNK = 1L;

	/**
	 * Tests that isValid() returns true initially when no constraints exist.
	 */
	public void testEmptyModelIsValid() {
		FormValidationModel model = new FormValidationModel();
		assertTrue(model.isValid());
	}

	/**
	 * Tests that the overlay of an edited object is found, and that the overlay itself is reported
	 * as its own overlay.
	 *
	 * <p>
	 * An overlay shares the identity of the object it edits, so an equality-based lookup would
	 * answer the edited object itself instead of its overlay.
	 * </p>
	 */
	public void testOverlayLookup() {
		FormValidationModel model = new FormValidationModel();
		MockObject base = new MockObject(objectKey("o1"));
		MockOverlay overlay = new MockOverlay(base);
		model.addOverlay(overlay, base);

		assertSame(overlay, model.getExistingOverlay(base));
		assertSame(overlay, model.getExistingOverlay(overlay));
	}

	/**
	 * Tests that a created object without a persistent base is reported as its own overlay.
	 */
	public void testCreatedObjectIsItsOwnOverlay() {
		FormValidationModel model = new FormValidationModel();
		MockObject created = new MockObject(null);
		model.addOverlay(created, null);

		assertSame(created, model.getExistingOverlay(created));
	}

	/**
	 * Tests that removing an overlay does not remove the object it edits.
	 */
	public void testRemoveDoesNotMatchEditedObject() {
		FormValidationModel model = new FormValidationModel();
		MockObject base = new MockObject(objectKey("o1"));
		MockOverlay overlay = new MockOverlay(base);
		model.addOverlay(overlay, base);

		model.removeOverlay(base);
		assertSame("Removing the edited object must not drop its overlay.", overlay,
			model.getExistingOverlay(base));

		model.removeOverlay(overlay);
		assertNull(model.getExistingOverlay(base));
	}

	/**
	 * Tests that the overlay of a deleted object is not checked and does not make the model
	 * invalid.
	 */
	public void testDeletedObject() {
		FormValidationModel model = new FormValidationModel();
		boolean[] deleted = { false };
		MockObject base = new MockObject(objectKey("o1"));
		MockOverlay overlay = new MockOverlay(base) {
			@Override
			public boolean tValid() {
				return !deleted[0];
			}

			@Override
			public TLStructuredType tType() {
				if (deleted[0]) {
					throw new IllegalStateException("Target object is deleted.");
				}
				return super.tType();
			}
		};
		model.addOverlay(overlay, base);

		deleted[0] = true;
		assertTrue(model.isValid());
		assertTrue(model.getValidation(overlay, null).isValid());
		model.revalidateAll();
		assertTrue(model.isValid());
		model.removeOverlay(overlay);
		assertNull(model.getExistingOverlay(base));

		model.addOverlay(overlay, base);
		assertTrue(model.isValid());
	}

	/**
	 * Tests that a mandatory attribute demands a value only while the user has the right to enter one,
	 * and not while all its displays are read-only.
	 */
	public void testDemandsOnlyEnterableValues() {
		TLModelImpl types = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(types, "test");
		TLPrimitive string = TLModelUtil.addDatatype(module, module, "String", Kind.STRING, IdentityMapping.INSTANCE);
		TLClass type = TLModelUtil.addClass(module, "Type");
		TLStructuredTypePart name = TLModelUtil.addProperty(type, "name", string);
		name.setMandatory(true);
		TLSize size = TypedConfiguration.newConfigItem(TLSize.class);
		size.setLowerBound(2);
		name.setAnnotation(size);
		MockTypedObject object = new MockTypedObject(type);
		boolean[] permitted = { false };
		int[] asked = { 0 };
		FormValidationModel model = new FormValidationModel((checked, attribute) -> {
			assertSame(object, checked);
			assertSame(name, attribute);
			asked[0]++;
			return permitted[0];
		});
		List<Boolean> announced = new ArrayList<>();
		model.addConstraintValidationListener((overlay, attribute, result) -> announced.add(result.isValid()));

		object._name = "initial";
		model.addOverlay(object, null);
		model.inputsChanged();
		assertEquals("A value that is present needs no right.", 0, asked[0]);

		object._name = null;
		model.onValueChanged(object, name);
		assertTrue("Without the right, no value is demanded.", model.isValid());
		object._name = "x";
		model.onValueChanged(object, name);
		assertFalse("A value that is present is checked as before.", model.isValid());
		object._name = null;
		model.onValueChanged(object, name);
		assertTrue(model.isValid());
		permitted[0] = true;
		model.inputsChanged();
		assertFalse("With the right, the value is demanded.", model.isValid());

		Display[] displays = { Display.NONE, Display.NONE };
		AttributeInputs first = (displayed, attribute) -> displays[0];
		AttributeInputs second = (displayed, attribute) -> displays[1];
		model.addInputs(first);
		model.addInputs(second);
		model.inputsChanged();
		assertFalse("An attribute without display stays demanded.", model.isValid());

		displays[0] = Display.READ_ONLY;
		model.inputsChanged(object, name);
		assertTrue("A read-only display demands no value.", model.isValid());

		displays[1] = Display.EDITABLE;
		model.inputsChanged(object, name);
		assertFalse("One editable display is enough.", model.isValid());

		model.removeInputs(second);
		model.inputsChanged();
		assertTrue(model.isValid());

		permitted[0] = false;
		displays[0] = Display.EDITABLE;
		model.inputsChanged();
		assertTrue("An editable display does not replace the right.", model.isValid());
		assertEquals("Only changes are announced.", List.of(false, true, false, true, false, true), announced);
	}

	/**
	 * Tests that an attribute and the one it overrides are the same for the validation: a change of
	 * either one checks the value again, both have the same result, and the listeners are told the
	 * attribute of the type of the object.
	 */
	public void testOverriddenAttribute() {
		TLModelImpl types = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(types, "test");
		TLPrimitive string = TLModelUtil.addDatatype(module, module, "String", Kind.STRING, IdentityMapping.INSTANCE);
		TLClass base = TLModelUtil.addClass(module, "Base");
		TLStructuredTypePart overridden = TLModelUtil.addProperty(base, "name", string);
		TLStructuredTypePart other = TLModelUtil.addProperty(base, "other", string);
		TLClass sub = TLModelUtil.addClass(module, "Sub");
		sub.getGeneralizations().add(base);
		TLStructuredTypePart overriding = TLModelUtil.addProperty(sub, "name", string);
		overriding.setMandatory(true);
		assertSame(overridden, overriding.getDefinition());

		MockTypedObject object = new MockTypedObject(sub);
		object._name = "initial";
		FormValidationModel model = new FormValidationModel();
		model.addOverlay(object, null);
		List<TLStructuredTypePart> announced = new ArrayList<>();
		model.addConstraintValidationListener((overlay, attribute, result) -> announced.add(attribute));
		assertTrue(model.isValid());

		object._name = null;
		model.onValueChanged(object, other);
		assertEquals("Another attribute checks nothing.", List.of(), announced);

		model.onValueChanged(object, overridden);
		assertEquals(List.of(overriding), announced);
		assertFalse(model.getValidation(object, overriding).isValid());
		assertFalse(model.getValidation(object, overridden).isValid());
		assertTrue(model.getValidation(object, other).isValid());

		object._name = "changed";
		model.onValueChanged(object, overriding);
		assertEquals(List.of(overriding, overriding), announced);
		assertTrue(model.getValidation(object, overriding).isValid());
		assertTrue(model.getValidation(object, overridden).isValid());
	}

	/**
	 * Tests that a new object needs no value for a mandatory attribute that the user cannot enter: one
	 * that is displayed read-only or hidden. Its create visibility decides, if it has one.
	 */
	public void testMandatoryFollowsVisibilityOfNewObject() {
		TLStructuredTypePart name = mandatoryName();
		assertFalse("A mandatory attribute.", isValid(name, true));

		name.setAnnotation(DisplayAnnotations.readOnly());
		assertTrue("A read-only attribute.", isValid(name, true));

		name.setAnnotation(DisplayAnnotations.hidden());
		assertTrue("A hidden attribute.", isValid(name, true));

		name.setAnnotation(DisplayAnnotations.newCreateVisibility(Visibility.DEFAULT));
		assertFalse("Hidden later, but entered on creation.", isValid(name, true));

		name.removeAnnotation(TLVisibility.class);
		name.setAnnotation(DisplayAnnotations.newCreateVisibility(Visibility.READ_ONLY));
		assertTrue("Read-only on creation.", isValid(name, true));

		name.setAnnotation(DisplayAnnotations.newCreateVisibility(Visibility.HIDDEN));
		assertTrue("Hidden on creation.", isValid(name, true));
	}

	/**
	 * Tests that the visibility decides whether a stored object needs a value, not the create
	 * visibility.
	 */
	public void testMandatoryFollowsVisibilityOfStoredObject() {
		TLStructuredTypePart name = mandatoryName();
		assertFalse("A mandatory attribute.", isValid(name, false));

		name.setAnnotation(DisplayAnnotations.newCreateVisibility(Visibility.HIDDEN));
		assertFalse("Hidden on creation only.", isValid(name, false));

		name.setAnnotation(DisplayAnnotations.readOnly());
		assertTrue("A read-only attribute.", isValid(name, false));

		name.setAnnotation(DisplayAnnotations.hidden());
		assertTrue("A hidden attribute.", isValid(name, false));
	}

	/**
	 * Tests that an attribute that is mandatory in the form only needs a value.
	 */
	public void testMandatoryByVisibility() {
		TLStructuredTypePart name = mandatoryName();
		name.setMandatory(false);
		assertTrue(isValid(name, true));

		name.setAnnotation(DisplayAnnotations.newVisibility(Visibility.MANDATORY));
		assertFalse(isValid(name, true));
		assertFalse(isValid(name, false));
	}

	private static TLStructuredTypePart mandatoryName() {
		TLModule module = TLModelUtil.addModule(new TLModelImpl(), "test");
		TLPrimitive string = TLModelUtil.addDatatype(module, module, "String", Kind.STRING, IdentityMapping.INSTANCE);
		TLStructuredTypePart result = TLModelUtil.addProperty(TLModelUtil.addClass(module, "Type"), "name", string);
		result.setMandatory(true);
		return result;
	}

	/** Whether a form accepts an object without a value of the given attribute. */
	private static boolean isValid(TLStructuredTypePart attribute, boolean create) {
		MockTypedObject object = new MockTypedObject((TLClass) attribute.getOwner()) {
			@Override
			public boolean tTransient() {
				return create;
			}
		};
		FormValidationModel model = new FormValidationModel();
		model.addOverlay(object, null);
		return model.isValid();
	}

	/**
	 * Creates an {@link ObjectKey} identifying a mock object.
	 */
	private static ObjectKey objectKey(String id) {
		return new DefaultObjectKey(TRUNK, Revision.CURRENT_REV, new MOClassImpl("MockType"),
			StringID.valueOf(id));
	}

	/**
	 * Minimal mock {@link TLObject} without a type, so that no model infrastructure is needed.
	 */
	private static class MockObject extends TransientObject {

		private final ObjectKey _id;

		/**
		 * Creates a {@link MockObject} identified by the given key, or without identity for
		 * <code>null</code>.
		 */
		MockObject(ObjectKey id) {
			_id = id;
		}

		@Override
		public ObjectKey tId() {
			return _id;
		}
	}

	/**
	 * Mock object of a given type with a value for its attribute <code>name</code>.
	 */
	private static class MockTypedObject extends TransientObject {

		private final TLClass _type;

		String _name;

		/**
		 * Creates a {@link MockTypedObject}.
		 */
		MockTypedObject(TLClass type) {
			_type = type;
		}

		@Override
		public TLStructuredType tType() {
			return _type;
		}

		@Override
		public Object tValue(TLStructuredTypePart part) {
			return "name".equals(part.getName()) ? _name : null;
		}
	}

	/**
	 * Minimal mock editing buffer sharing the identity of the object it edits, as the productive
	 * overlay implementations do.
	 */
	private static class MockOverlay extends TransientObject implements TLFormObjectBase {

		private final TLObject _base;

		/**
		 * Creates a {@link MockOverlay} for the given object.
		 */
		MockOverlay(TLObject base) {
			_base = base;
		}

		@Override
		public ObjectKey tId() {
			return _base.tId();
		}

		@Override
		public boolean isCreate() {
			return false;
		}

		@Override
		public TLObject getEditedObject() {
			return _base;
		}

		@Override
		public String getDomain() {
			return null;
		}

		@Override
		public Object getFieldValue(TLStructuredTypePart attribute) {
			return _base.tValue(attribute);
		}

		@Override
		public Object getBaseValue(TLStructuredTypePart attribute) {
			return _base.tValue(attribute);
		}

		@Override
		public Object defaultValue(TLStructuredTypePart part) {
			return _base.tValue(part);
		}
	}

	/**
	 * The test suite, starting the services the attributes of a model need.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestFormValidationModel.class,
			AttributeSettings.Module.INSTANCE, CompatibilityService.Module.INSTANCE));
	}
}
