/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.form.AbstractTicketFormTest;
import test.com.top_logic.layout.view.form.IdentifiedObject;

import com.top_logic.base.security.util.CryptSupport;
import com.top_logic.base.security.util.Password;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.ConcealedValue;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.element.meta.kbbased.storage.mappings.PasswordMapping;
import com.top_logic.element.meta.kbbased.storage.mappings.SecretMapping;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.MappedFieldModel;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactConcealedPasswordInputControl;
import com.top_logic.layout.react.state.PasswordInputState;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests that an attribute holding a {@link Secret} is never edited in a {@link FormControl}, see
 * {@link AttributeModeTracker#isNeverEditable(com.top_logic.model.TLStructuredTypePart)}, while a
 * string attribute is edited as before and a password attribute in a password input, see
 * {@link PasswordValueControlProvider}.
 */
@SuppressWarnings("javadoc")
public class TestSecretAttributeField extends AbstractTicketFormTest {

	/** Name of the attribute holding a {@link Secret}. */
	private static final String SECRET = "secret";

	/** Name of the attribute holding a {@link Password}. */
	private static final String PASSWORD = "password";

	/**
	 * Name of the attribute holding a {@link Password} that is annotated to be entered in the
	 * browser only.
	 */
	private static final String API_KEY = "apiKey";

	private static final String SECRET_VALUE = "secret-hash-4711";

	/** The plain text of the password the ticket holds initially. */
	private static final String PASSWORD_VALUE = "initial-4711";

	@Override
	protected void addAttributes(TLModule module, TLPrimitive text) {
		TLPrimitive secret =
			TLModelUtil.addDatatype(module, module, "Secret", Kind.STRING, SecretMapping.INSTANCE);
		TLPrimitive password =
			TLModelUtil.addDatatype(module, module, "Password", Kind.STRING, PasswordMapping.INSTANCE);
		TLModelUtil.addProperty(_ticketType, SECRET, secret);
		TLModelUtil.addProperty(_ticketType, PASSWORD, password);
		TLModelUtil.addProperty(_ticketType, API_KEY, password).setAnnotation(browserOnly());
	}

	private static TLInputControl browserOnly() {
		PasswordValueControlProvider.Config provider =
			TypedConfiguration.newConfigItem(PasswordValueControlProvider.Config.class);
		provider.update(provider.descriptor().getProperty(PasswordInputConfig.BROWSER_ONLY), Boolean.TRUE);
		TLInputControl annotation = TypedConfiguration.newConfigItem(TLInputControl.class);
		annotation.setImpl(provider);
		return annotation;
	}

	@Override
	protected IdentifiedObject newTicket(String title, String status) {
		IdentifiedObject result = super.newTicket(title, status);
		result.tUpdateByName(SECRET, new Secret(SECRET_VALUE));
		result.tUpdateByName(PASSWORD, Password.fromPlainText(PASSWORD_VALUE));
		return result;
	}

	/**
	 * A secret is displayed but not edited while the object is edited, a string is edited. A
	 * password is edited in a password input, also without an input control annotated.
	 */
	public void testSecretNotEditable() {
		AttributeFieldControl secret = field(SECRET);
		AttributeFieldControl password = field(PASSWORD);

		assertTrue(_form.enterEditMode());

		assertFalse("A secret is never edited.", inputModel(secret).isEditable());
		assertFalse("A secret is never edited.", attributeModel(secret).isEditable());
		assertTrue("A string is edited.", model(_title).isEditable());
		assertTrue("A password is edited.", attributeModel(password).isEditable());
		assertTrue("A password is edited.", inputModel(password).isEditable());
		assertTrue("A password is edited in a password input.",
			password.getInnerControl() instanceof ReactConcealedPasswordInputControl);
	}

	/**
	 * The client learns only that a password is set, neither its plain text nor its encrypted form.
	 */
	public void testPasswordConcealed() {
		AttributeFieldControl password = field(PASSWORD);
		assertTrue(_form.enterEditMode());

		assertNull(shown(password));
		assertEquals(Boolean.TRUE, concealed(password));
		assertNoPasswordInState(password, PASSWORD_VALUE, storedPassword().getCryptedValue());
	}

	/**
	 * A password entered in the input is stored as the {@link Password} it is the plain text of,
	 * without the state of the input holding it.
	 */
	public void testEnterPassword() {
		AttributeFieldControl password = field(PASSWORD);
		assertTrue(_form.enterEditMode());

		enter(password, "changed-0815");
		assertNoPasswordInState(password, "changed-0815");
		assertEquals(Boolean.TRUE, concealed(password));
		_form.executeSave();

		assertEquals("changed-0815", storedPassword().decrypt());
	}

	/**
	 * A password input left without typing sends nothing, which keeps the password.
	 */
	public void testKeepPassword() {
		Password before = storedPassword();
		field(PASSWORD);
		assertTrue(_form.enterEditMode());

		_form.executeSave();

		assertSame(before, storedPassword());
	}

	/**
	 * The empty text the clear button of the input sends removes the password, which the client
	 * learns.
	 */
	public void testClearPassword() {
		AttributeFieldControl password = field(PASSWORD);
		assertTrue(_form.enterEditMode());

		enter(password, "");
		assertEquals(Boolean.FALSE, concealed(password));
		_form.executeSave();

		assertNull(_ticket.tValueByName(PASSWORD));
	}

	/**
	 * An attribute annotated with an input control that takes its value from the browser only is
	 * neither recorded nor entered by an agent, but by the user. Without the annotation, the input
	 * is recorded.
	 */
	public void testBrowserOnly() {
		AttributeFieldControl password = field(PASSWORD);
		AttributeFieldControl apiKey = field(API_KEY);
		assertTrue(_form.enterEditMode());

		assertTrue(password.getInnerControl().isRecordable(ReactFormFieldControl.CMD_VALUE_CHANGED));
		assertFalse(apiKey.getInnerControl().isRecordable(ReactFormFieldControl.CMD_VALUE_CHANGED));
		try {
			enter(apiKey, "of-an-agent");
			fail("Input of an agent taken.");
		} catch (TopLogicException ex) {
			assertEquals(Boolean.FALSE, concealed(apiKey));
		}

		apiKey.getInnerControl().executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, "key-0815"));
		assertNoPasswordInState(apiKey, "key-0815");
		_form.executeSave();

		assertEquals("key-0815", ((Password) _ticket.tValueByName(API_KEY)).decrypt());
	}

	private static void enter(AttributeFieldControl field, String text) {
		((ReactFormFieldControl) field.getInnerControl()).executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, text));
	}

	private static Object concealed(AttributeFieldControl field) {
		return field.getInnerControl().scriptingScalarState().get(PasswordInputState.CONCEALED__PROP);
	}

	private static void assertNoPasswordInState(AttributeFieldControl field, String... secrets) {
		String state = field.getInnerControl().stateAsJSON();
		for (String secret : secrets) {
			assertFalse("The client must not learn the password: " + state, state.contains(secret));
		}
	}

	private Password storedPassword() {
		return (Password) _ticket.tValueByName(PASSWORD);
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
				TypeIndex.Module.INSTANCE, ModelService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				CryptSupport.Module.INSTANCE));
	}
}
