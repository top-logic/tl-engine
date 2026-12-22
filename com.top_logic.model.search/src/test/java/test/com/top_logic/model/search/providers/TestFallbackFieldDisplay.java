/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.providers;

import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.Utils;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.AttributeFormFactory;
import com.top_logic.element.meta.form.FallbackFieldDisplay;
import com.top_logic.element.meta.form.FieldModeObserver;
import com.top_logic.element.meta.form.fieldprovider.CompositionFieldProvider;
import com.top_logic.element.meta.form.overlay.FormObjectOverlay;
import com.top_logic.element.meta.form.tag.BooleanTagProvider;
import com.top_logic.element.model.copy.CopyOperation;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.Control;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.control.IconSelectControl;
import com.top_logic.layout.form.model.TableField;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test for {@link FallbackFieldDisplay}: the field of an attribute with an
 * {@link AttributeWithFallbackStorage} in a form built by the {@link AttributeFormFactory}.
 *
 * <p>
 * The fallback attribute is derived from the attribute {@code name}, the explicit value is stored
 * in the attribute {@code valueStorage}.
 * </p>
 *
 * <p>
 * The boolean attributes use the datatypes of the engine: a boolean reads an empty value as
 * {@code false}, a tristate does not.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestFallbackFieldDisplay extends AbstractSearchExpressionTest {

	private static final ResPrefix RES_PREFIX = ResPrefix.forTest("TestFallbackFieldDisplay");

	private static final String TYPE = "TestFallbackFieldDisplay:Item";

	private static final String NAME = "name";

	private static final String VALUE = "value";

	private static final String VALUE_STORAGE = "valueStorage";

	/** A boolean attribute storing its explicit value as tristate. */
	private static final String FLAG = "flag";

	private static final String FLAG_STORAGE = "flagStorage";

	/** The fallback of {@link #FLAG} and {@link #FILLED_FLAG}. */
	private static final String FLAG_FALLBACK = "flagFallback";

	/** An attribute computed from {@link #FLAG}. */
	private static final String FLAG_DEPENDENT = "flagDependent";

	/** A boolean attribute storing its explicit value as boolean, which is never empty. */
	private static final String FILLED_FLAG = "filledFlag";

	private static final String FILLED_FLAG_STORAGE = "filledFlagStorage";

	/** An attribute computed from {@link #FILLED_FLAG}. */
	private static final String FILLED_FLAG_DEPENDENT = "filledFlagDependent";

	/**
	 * A boolean attribute storing its explicit value as boolean with a storage mapping of its own,
	 * which keeps an empty value.
	 */
	private static final String NULLABLE_FLAG = "nullableFlag";

	private static final String NULLABLE_FLAG_STORAGE = "nullableFlagStorage";

	/** A type holding objects of the type {@link #TYPE} in its {@link #ITEMS}. */
	private static final String CONTAINER_TYPE = "TestFallbackFieldDisplay:Container";

	private static final String ITEMS = "items";

	private static final String CSS_EXPLICIT = "tl-info";

	private static final String CSS_FALLBACK = "tl-debug";

	private AttributeFormContext _form;

	private FormObjectOverlay _item;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_form = new AttributeFormContext(RES_PREFIX);
		_item = _form.createObject(type(), null);
	}

	@Override
	protected void tearDown() throws Exception {
		_item = null;
		_form = null;
		super.tearDown();
	}

	public void testDerivedFallbackWithoutField() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);

		nameField.setValue("first");
		assertEquals("first", valueField.getPlaceholder());
		assertEmpty(valueField.getValue());

		nameField.setValue("second");
		assertEquals("Fallback derived from another field is updated.", "second", valueField.getPlaceholder());
	}

	public void testFallbackChangeInInactiveField() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("first");

		valueField.setImmutable(true);
		assertEquals("Inactive field displays fallback as value.", "first", valueField.getValue());
		assertNull(valueField.getPlaceholder());

		nameField.setValue("second");
		assertEquals("Inactive field displays changed fallback.", "second", valueField.getValue());
		assertNull(valueField.getPlaceholder());

		valueField.setImmutable(false);
		assertEmpty(valueField.getValue());
		assertEquals("Fallback did not become an explicit value.", "second", valueField.getPlaceholder());
		assertEmpty(storedValue(VALUE));
	}

	public void testExplicitValueInInactiveField() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");
		valueField.setValue("explicit");

		valueField.setImmutable(true);
		assertEquals("explicit", valueField.getValue());

		nameField.setValue("other");
		assertEquals("explicit", valueField.getValue());

		valueField.setImmutable(false);
		assertEquals("explicit", valueField.getValue());
		assertEquals("other", valueField.getPlaceholder());
		assertEquals("explicit", storedValue(VALUE));
	}

	public void testStorageAttributeChange() {
		FormField storageField = field(VALUE_STORAGE);
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");

		storageField.setValue("explicit");
		assertEquals("Change of storage attribute is displayed.", "explicit", valueField.getValue());

		valueField.setImmutable(true);
		storageField.setValue(null);
		assertEquals("Removing the explicit value displays the fallback.", "fallback", valueField.getValue());
	}

	public void testDynamicallyHidden() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");

		FieldModeObserver observer = modeObserver(valueField);
		observer.valueChanged(FormVisibility.HIDDEN);
		observer.valueChanged(FormVisibility.EDITABLE);

		assertEmpty(valueField.getValue());
		assertEquals("Hiding the field keeps the fallback.", "fallback", valueField.getPlaceholder());
	}

	public void testDynamicallyHiddenClearsExplicitValue() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");
		valueField.setValue("explicit");

		FieldModeObserver observer = modeObserver(valueField);
		observer.valueChanged(FormVisibility.HIDDEN);
		assertTrue("Hiding the field clears the explicit value.", Utils.isEmpty(storedValue(VALUE)));

		observer.valueChanged(FormVisibility.EDITABLE);
		assertEmpty(valueField.getValue());
		assertEquals("fallback", valueField.getPlaceholder());
	}

	public void testDynamicallyReadOnly() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");

		FieldModeObserver observer = modeObserver(valueField);
		observer.valueChanged(FormVisibility.READ_ONLY);
		assertEquals("Read-only field displays fallback.", "fallback", valueField.getValue());
		assertEmpty(storedValue(VALUE));

		nameField.setValue("other");
		assertEquals("other", valueField.getValue());
	}

	/**
	 * Fallback, explicit value, changed fallback and reset of the explicit value in an active
	 * field: an explicit value hides a changed fallback, after the reset the new fallback shows.
	 */
	public void testExplicitValueAndChangedFallback() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("first");
		assertEmpty(valueField.getValue());
		assertEquals("first", valueField.getPlaceholder());

		valueField.setValue("explicit");
		assertEquals("explicit", valueField.getValue());

		nameField.setValue("second");
		assertEquals("The explicit value is kept.", "explicit", valueField.getValue());
		assertEquals("second", valueField.getPlaceholder());

		valueField.setValue(null);
		assertEmpty(valueField.getValue());
		assertEquals("The new fallback shows.", "second", valueField.getPlaceholder());
	}

	/**
	 * Fallback, explicit value, changed fallback and reset of the explicit value in an inactive
	 * field, with the explicit value set in the field of the storage attribute.
	 */
	public void testExplicitValueAndChangedFallbackInactive() {
		FormField storageField = field(VALUE_STORAGE);
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("first");
		valueField.setImmutable(true);
		assertEquals("first", valueField.getValue());

		storageField.setValue("explicit");
		assertEquals("explicit", valueField.getValue());

		nameField.setValue("second");
		assertEquals("The explicit value is kept.", "explicit", valueField.getValue());

		storageField.setValue(null);
		assertEquals("The new fallback shows.", "second", valueField.getValue());
	}

	public void testStorageAttributeOfOverlay() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");
		valueField.setValue("explicit");

		assertEquals("Storage attribute without field reflects the explicit value.", "explicit",
			_item.tValue(part(VALUE_STORAGE)));
		assertEquals("explicit", _item.tValue(part(VALUE)));

		valueField.setValue(null);
		assertEmpty(_item.tValue(part(VALUE_STORAGE)));
		assertEquals("fallback", _item.tValue(part(VALUE)));
	}

	public void testCopyOverlay() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");
		valueField.setValue("explicit");

		TLObject copy = transientCopy();
		assertEquals("Copy keeps the entered explicit value.", "explicit", copy.tValue(part(VALUE_STORAGE)));
		assertEquals("explicit", copy.tValue(part(VALUE)));
	}

	public void testCopyOverlayDisplayingFallback() {
		FormField nameField = field(NAME);
		FormField valueField = field(VALUE);
		nameField.setValue("fallback");
		valueField.setImmutable(true);
		assertEquals("fallback", valueField.getValue());

		TLObject copy = transientCopy();
		assertEmpty(copy.tValue(part(VALUE_STORAGE)));
	}

	/**
	 * A boolean attribute with a tristate storage displays the inherited value, also when the value
	 * it is computed from is entered in the form. An attribute computed from it sees the value in
	 * force.
	 */
	public void testBooleanInheritsValue() {
		FormField fallbackField = field(FLAG_FALLBACK);
		FormField flagField = field(FLAG);
		fallbackField.setValue(Boolean.TRUE);

		assertNull(flagField.getValue());
		assertEquals(Boolean.TRUE, flagField.getPlaceholder());
		assertTrue(hasCssClass(flagField, CSS_FALLBACK));
		assertEquals(Boolean.TRUE, _item.tValue(part(FLAG)));
		assertEquals("The computed value sees the inherited value.", Boolean.TRUE,
			_item.tValue(part(FLAG_DEPENDENT)));

		flagField.setValue(Boolean.FALSE);
		assertTrue(hasCssClass(flagField, CSS_EXPLICIT));
		assertEquals(Boolean.FALSE, _item.tValue(part(FLAG)));
		assertEquals(Boolean.FALSE, _item.tValue(part(FLAG_DEPENDENT)));

		flagField.setValue(null);
		assertEquals("The reset returns to the inherited value.", Boolean.TRUE, flagField.getPlaceholder());
		assertEquals(Boolean.TRUE, _item.tValue(part(FLAG)));
		assertEquals(Boolean.TRUE, _item.tValue(part(FLAG_DEPENDENT)));
	}

	/**
	 * In view mode, the inherited value is the value of the field, which tells that it is inherited.
	 */
	public void testValueInherited() {
		FormField fallbackField = field(FLAG_FALLBACK);
		FormField flagField = field(FLAG);
		FormField filledField = field(FILLED_FLAG);
		flagField.setImmutable(true);
		filledField.setImmutable(true);
		fallbackField.setValue(Boolean.TRUE);
		assertEquals(Boolean.TRUE, flagField.getValue());
		assertTrue(flagField.isValueInherited());
		assertFalse("The attribute cannot inherit.", filledField.isValueInherited());

		flagField.setImmutable(false);
		assertFalse("The inherited value is the placeholder.", flagField.isValueInherited());

		flagField.setValue(Boolean.TRUE);
		flagField.setImmutable(true);
		assertEquals(Boolean.TRUE, flagField.getValue());
		assertFalse("An explicit value equal to the fallback.", flagField.isValueInherited());
	}

	/**
	 * The input of a boolean attribute offers returning to the inherited value, if there is one and
	 * the attribute is not mandatory.
	 */
	public void testBooleanResetable() {
		assertTrue(isResetable(FLAG, false));
		assertFalse("A mandatory attribute needs a value.",
			isResetable(FLAG, true));
		assertFalse("An attribute that is never empty cannot be reset.",
			isResetable(FILLED_FLAG, false));
		assertFalse("An attribute without fallback cannot be reset.",
			isResetable(FLAG_FALLBACK, false));
	}

	/**
	 * Saving and reloading a boolean attribute with a tristate storage keeps the inherited value, the
	 * explicit value, and the reset to the inherited value.
	 */
	public void testBooleanStored() {
		TLObject item = newObject(TYPE, "stored");
		editFlag(item, FLAG_FALLBACK, Boolean.TRUE);
		assertNull(item.tValue(part(FLAG_STORAGE)));
		assertEquals(Boolean.TRUE, item.tValue(part(FLAG)));

		editFlag(item, FLAG, Boolean.FALSE);
		assertEquals(Boolean.FALSE, item.tValue(part(FLAG_STORAGE)));
		assertEquals(Boolean.FALSE, item.tValue(part(FLAG)));

		FormField reloaded = editField(new AttributeFormContext(RES_PREFIX), item, FLAG);
		assertEquals(Boolean.FALSE, reloaded.getValue());
		assertEquals(Boolean.TRUE, reloaded.getPlaceholder());

		editFlag(item, FLAG, null);
		assertNull(item.tValue(part(FLAG_STORAGE)));
		assertEquals(Boolean.TRUE, item.tValue(part(FLAG)));

		reloaded = editField(new AttributeFormContext(RES_PREFIX), item, FLAG);
		assertNull(reloaded.getValue());
		assertEquals(Boolean.TRUE, reloaded.getPlaceholder());
	}

	/**
	 * A boolean attribute with a boolean storage has an explicit value in each stored object. Its
	 * field shows no inherited value.
	 */
	public void testBooleanStorageNeverEmpty() {
		FormField fallbackField = field(FLAG_FALLBACK);
		FormField filledField = field(FILLED_FLAG);
		fallbackField.setValue(Boolean.TRUE);
		assertNull(filledField.getPlaceholder());
		assertTrue(hasCssClass(filledField, CSS_EXPLICIT));
		assertFalse(hasCssClass(filledField, CSS_FALLBACK));

		TLObject item = newObject(TYPE, "filled");
		editFlag(item, FLAG_FALLBACK, Boolean.TRUE);
		assertEquals(Boolean.FALSE, item.tValue(part(FILLED_FLAG)));

		FormField edited = editField(new AttributeFormContext(RES_PREFIX), item, FILLED_FLAG);
		assertEquals(Boolean.FALSE, edited.getValue());
		assertNull(edited.getPlaceholder());

		editFlag(item, FILLED_FLAG, Boolean.TRUE);
		assertEquals(Boolean.TRUE, item.tValue(part(FILLED_FLAG_STORAGE)));
		assertEquals(Boolean.TRUE, item.tValue(part(FILLED_FLAG)));
	}

	/**
	 * While an object is created, a computed value sees the value that is going to be stored, not the
	 * fallback, which never applies to the stored object.
	 */
	public void testCreateStorageNeverEmpty() {
		field(FLAG_FALLBACK).setValue(Boolean.TRUE);

		assertEquals("Without a field for the attribute.", Boolean.FALSE, _item.tValue(part(FILLED_FLAG)));
		assertEquals(Boolean.FALSE, _item.tValue(part(FILLED_FLAG_DEPENDENT)));
		assertEquals("The fallback applies to an attribute that can inherit.", Boolean.TRUE,
			_item.tValue(part(FLAG)));

		FormField filledField = field(FILLED_FLAG);
		assertEquals(Boolean.FALSE, _item.tValue(part(FILLED_FLAG_DEPENDENT)));
		filledField.setValue(Boolean.TRUE);
		assertEquals(Boolean.TRUE, _item.tValue(part(FILLED_FLAG_DEPENDENT)));
	}

	/**
	 * A transient object has the values that are going to be stored.
	 */
	public void testTransientObject() {
		TLObject item = TransientObjectFactory.INSTANCE.createObject(type());
		item.tUpdate(part(FLAG_FALLBACK), Boolean.TRUE);

		assertEquals(Boolean.TRUE, item.tValue(part(FLAG)));
		assertEquals(Boolean.FALSE, item.tValue(part(FILLED_FLAG)));
		assertEquals(Boolean.FALSE, item.tValue(part(FILLED_FLAG_DEPENDENT)));

		assertNull(item.tValue(part(NULLABLE_FLAG_STORAGE)));
		assertEquals(Boolean.TRUE, item.tValue(part(NULLABLE_FLAG)));
		item.tUpdate(part(NULLABLE_FLAG), Boolean.FALSE);
		assertEquals(Boolean.FALSE, item.tValue(part(NULLABLE_FLAG)));
		item.tUpdate(part(NULLABLE_FLAG), null);
		assertEquals(Boolean.TRUE, item.tValue(part(NULLABLE_FLAG)));
	}

	/**
	 * The storage mapping of the storage attribute decides whether the attribute inherits a value,
	 * also if it differs from the one of its type.
	 */
	public void testOwnStorageMapping() {
		FormField fallbackField = field(FLAG_FALLBACK);
		FormField nullableField = field(NULLABLE_FLAG);
		fallbackField.setValue(Boolean.TRUE);

		assertNull(nullableField.getValue());
		assertEquals(Boolean.TRUE, nullableField.getPlaceholder());
		assertNull(_item.tValue(part(NULLABLE_FLAG_STORAGE)));
		assertEquals(Boolean.TRUE, _item.tValue(part(NULLABLE_FLAG)));

		nullableField.setValue(Boolean.FALSE);
		assertEquals(Boolean.FALSE, _item.tValue(part(NULLABLE_FLAG)));

		TLObject item = newObject(TYPE, "nullable");
		editFlag(item, FLAG_FALLBACK, Boolean.TRUE);
		assertEquals(Boolean.TRUE, item.tValue(part(NULLABLE_FLAG)));
		editFlag(item, NULLABLE_FLAG, Boolean.FALSE);
		assertEquals(Boolean.FALSE, item.tValue(part(NULLABLE_FLAG)));
		editFlag(item, NULLABLE_FLAG, null);
		assertEquals(Boolean.TRUE, item.tValue(part(NULLABLE_FLAG)));
	}

	/**
	 * A table of edited objects sorts and filters by the value its cells display, which is the
	 * inherited value while there is no explicit one.
	 */
	public void testCompositionTable() {
		TableFieldRows.installLayoutContext();
		TLObject inheriting = newObject(TYPE, "m");
		TLObject first = newObject(TYPE, "x");
		TLObject last = newObject(TYPE, "y");
		TLObject container = newObject(CONTAINER_TYPE, "container");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			first.tUpdate(part(VALUE), "a");
			last.tUpdate(part(VALUE), "z");
			inheriting.tUpdate(part(FLAG_FALLBACK), Boolean.TRUE);
			first.tUpdate(part(FLAG), Boolean.FALSE);
			last.tUpdate(part(FLAG), Boolean.TRUE);
			container.tUpdateByName(ITEMS, List.of(inheriting, last, first));
			tx.commit();
		}

		TableField table = compositionTable(container);
		assertEquals(List.of(first, inheriting, last), edited(TableFieldRows.sorted(table, VALUE)));
		assertEquals(List.of(inheriting), edited(TableFieldRows.filtered(table, VALUE, "m")));

		table = compositionTable(container);
		assertEquals(Set.of(inheriting, last), Set.copyOf(edited(TableFieldRows.filtered(table, FLAG, Boolean.TRUE))));

		table = compositionTable(container);
		((FormField) overlay(table, inheriting).getField(part(NAME))).setValue("zz");
		assertEquals("The inherited value follows the edits in the row.", List.of(first, last, inheriting),
			edited(TableFieldRows.sorted(table, VALUE)));
	}

	/**
	 * The table of a form editing the {@link #ITEMS} of the given object.
	 */
	private static TableField compositionTable(TLObject container) {
		AttributeFormContext form = new AttributeFormContext(RES_PREFIX);
		AttributeUpdate update =
			form.editObject(container).newEditUpdateCustom(container.tType().getPart(ITEMS), false, false);
		FormContainer field = (FormContainer) AttributeFormFactory.getInstance().toFormMember(update,
			form.getAttributeUpdateContainer());
		return (TableField) field.getMember(CompositionFieldProvider.TABLE_FIELD_NAME);
	}

	private static FormObjectOverlay overlay(TableField table, TLObject item) {
		for (Object row : table.getTableModel().getAllRows()) {
			if (((FormObjectOverlay) row).getEditedObject() == item) {
				return (FormObjectOverlay) row;
			}
		}
		throw new IllegalArgumentException("No row for " + item);
	}

	private static List<TLObject> edited(List<?> rows) {
		return rows.stream().map(row -> ((FormObjectOverlay) row).getEditedObject()).toList();
	}

	/**
	 * Stores the given value with a form editing the given attribute.
	 */
	private void editFlag(TLObject item, String attribute, Boolean value) {
		AttributeFormContext form = new AttributeFormContext(RES_PREFIX);
		editField(form, item, attribute).setValue(value);
		form.getAttributeUpdateContainer().update();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			form.store();
			tx.commit();
		}
	}

	private static FormField editField(AttributeFormContext form, TLObject item, String attribute) {
		AttributeUpdate update = form.editObject(item).newEditUpdateCustom(part(attribute), false, false);
		return (FormField) AttributeFormFactory.getInstance().toFormMember(update,
			form.getAttributeUpdateContainer());
	}

	private boolean isResetable(String attribute, boolean mandatory) {
		AttributeUpdate update = _form.editObject(newObject(TYPE, "resetable"))
			.newEditUpdateCustom(part(attribute), false, mandatory);
		FormField field = (FormField) AttributeFormFactory.getInstance().toFormMember(update,
			_form.getAttributeUpdateContainer());
		Control control = new BooleanTagProvider(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(BooleanTagProvider.Config.class))
				.getControlProvider(update).createControl(field, null);
		return control instanceof IconSelectControl icons && icons.isResetable();
	}

	private static boolean hasCssClass(FormField field, String cssClass) {
		String classes = field.getCssClasses();
		return classes != null && List.of(classes.split(" ")).contains(cssClass);
	}

	private TLObject transientCopy() {
		CopyOperation operation = CopyOperation.initial();
		operation.setContext(null, null);
		operation.setTransient(true);
		TLObject copy = (TLObject) operation.copyReference(_item);
		operation.finish();
		return copy;
	}

	private FieldModeObserver modeObserver(FormField field) {
		return new FieldModeObserver(field, _form.getAttributeUpdateContainer(), null, _item, part(VALUE), true);
	}

	/**
	 * The value that is transferred to the model, when the form is stored.
	 */
	private Object storedValue(String name) {
		_form.getAttributeUpdateContainer().update();
		AttributeUpdate update = _item.getUpdate(part(name));
		return update.getCorrectValues();
	}

	private static void assertEmpty(Object value) {
		assertTrue("Expected empty value, got: " + value, Utils.isEmpty(value));
	}

	private FormField field(String name) {
		AttributeUpdate update = _item.newCreateUpdate(part(name));
		return (FormField) AttributeFormFactory.getInstance().toFormMember(update,
			_form.getAttributeUpdateContainer());
	}

	private static TLStructuredTypePart part(String name) {
		return type().getPart(name);
	}

	private static TLClass type() {
		return (TLClass) TLModelUtil.findType(TYPE);
	}

	public static Test suite() {
		return suite(TestFallbackFieldDisplay.class, TableFieldRows.MODULES);
	}

}
