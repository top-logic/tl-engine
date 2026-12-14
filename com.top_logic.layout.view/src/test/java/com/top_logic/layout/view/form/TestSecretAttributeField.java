/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.form.AbstractTicketFormTest;
import test.com.top_logic.layout.view.form.IdentifiedObject;

import com.top_logic.base.security.util.Password;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.ConcealedValue;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.element.meta.kbbased.storage.mappings.PasswordMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.SecretMapping;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.control.form.MappedFieldModel;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests that an attribute holding a {@link Secret} is never edited in a {@link FormControl}, see
 * {@link AttributeModeTracker#isNeverEditable(com.top_logic.model.TLStructuredTypePart)}, while a
 * string and a password attribute are edited as before.
 */
@SuppressWarnings("javadoc")
public class TestSecretAttributeField extends AbstractTicketFormTest {

	/** Name of the attribute holding a {@link Secret}. */
	private static final String SECRET = "secret";

	/** Name of the attribute holding a {@link Password}. */
	private static final String PASSWORD = "password";

	private static final String SECRET_VALUE = "secret-hash-4711";

	@Override
	protected void addAttributes(TLModule module, TLPrimitive text) {
		TLPrimitive secret =
			TLModelUtil.addDatatype(module, module, "Secret", Kind.STRING, SecretMapping.INSTANCE);
		TLPrimitive password =
			TLModelUtil.addDatatype(module, module, "Password", Kind.STRING, PasswordMapping.INSTANCE);
		TLModelUtil.addProperty(_ticketType, SECRET, secret);
		TLModelUtil.addProperty(_ticketType, PASSWORD, password);
	}

	@Override
	protected IdentifiedObject newTicket(String title, String status) {
		IdentifiedObject result = super.newTicket(title, status);
		result.tUpdateByName(SECRET, new Secret(SECRET_VALUE));
		return result;
	}

	/**
	 * A secret is displayed but not edited while the object is edited, a string is edited. A
	 * password is editable by its mode; without an input control of its own it is displayed by its
	 * label, not edited as plain text that is no password.
	 */
	public void testSecretNotEditable() {
		AttributeFieldControl secret = field(SECRET);
		AttributeFieldControl password = field(PASSWORD);

		assertTrue(_form.enterEditMode());

		assertFalse("A secret is never edited.", inputModel(secret).isEditable());
		assertFalse("A secret is never edited.", attributeModel(secret).isEditable());
		assertTrue("A string is edited.", model(_title).isEditable());
		assertTrue("A password is edited.", attributeModel(password).isEditable());
		assertFalse("A password is not edited as plain text.", inputModel(password).isEditable());
	}

	/**
	 * The model of the field's input, the text a value no input edits is displayed by.
	 */
	private static FieldModel inputModel(AttributeFieldControl field) {
		return ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	/**
	 * The model of the attribute behind the displayed text of the given field.
	 */
	private static FieldModel attributeModel(AttributeFieldControl field) {
		return ((MappedFieldModel) inputModel(field)).getDelegate();
	}

	/**
	 * The field of a secret shows {@link ConcealedValue#CONCEALED_TEXT}, not the stored string.
	 */
	public void testSecretConcealed() {
		AttributeFieldControl secret = field(SECRET);

		Object shown = shown(secret);
		assertEquals(ConcealedValue.CONCEALED_TEXT, String.valueOf(shown));
	}

	/**
	 * The static visibility of a secret attribute never lets it be edited, that of a string and a
	 * password attribute does.
	 */
	public void testStaticallyEditable() {
		assertFalse(AttributeModeTracker.isStaticallyEditable(_ticket, _ticketType.getPart(SECRET)));
		assertTrue(AttributeModeTracker.isStaticallyEditable(_ticket, _ticketType.getPart(TITLE)));
		assertTrue(AttributeModeTracker.isStaticallyEditable(_ticket, _ticketType.getPart(PASSWORD)));
	}

	/**
	 * Test suite requiring the {@link FieldControlService} building the inputs of the fields.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestSecretAttributeField.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, ModelService.Module.INSTANCE, FieldControlService.Module.INSTANCE));
	}
}
