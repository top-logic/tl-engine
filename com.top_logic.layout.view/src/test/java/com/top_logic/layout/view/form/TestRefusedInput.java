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

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.state.ControlState;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests that a refusal from outside of the model shows at the field the value was entered in, see
 * {@link FormControl#refuseInput(TLStructuredTypePart, ResKey)}.
 */
@SuppressWarnings("javadoc")
public class TestRefusedInput extends AbstractTicketFormTest {

	/** Name of an attribute the form does not show. */
	private static final String HIDDEN = "hidden";

	private static final ResKey REFUSED = I18NConstants.ERROR_FORM_HAS_VALIDATION_ERRORS;

	/**
	 * The field shows the error and takes the focus, the form cannot be saved with the refused value,
	 * and the next input takes the error back.
	 */
	public void testShownUntilTheNextInput() {
		assertTrue(_form.enterEditMode());

		assertTrue(_form.refuseInput(part(TITLE), REFUSED));

		assertEquals(REFUSED, model(_title).getError());
		assertFalse(model(_status).hasError());
		assertTrue(takesFocus(_title));
		assertFalse(takesFocus(_status));
		try {
			_form.executeSave();
			fail("Saved a refused input.");
		} catch (TopLogicException ex) {
			// Expected.
		}

		((ReactFormFieldControl) _title.getInnerControl()).executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, "Another title"));

		assertFalse(model(_title).hasError());
		_form.executeSave();
		assertEquals("Another title", _ticket.tValueByName(TITLE));
	}

	/** Without a field for input, the caller learns that nobody shows the refusal. */
	public void testNotShownWithoutAnInput() {
		assertFalse("Not edited.", _form.refuseInput(part(TITLE), REFUSED));

		assertTrue(_form.enterEditMode());
		assertFalse("No field.", _form.refuseInput(part(HIDDEN), REFUSED));
	}

	@Override
	protected void addAttributes(TLModule module, TLPrimitive text) {
		TLModelUtil.addProperty(_ticketType, HIDDEN, text);
	}

	private static boolean takesFocus(AttributeFieldControl field) {
		return field.getInnerControl().stateAsJSON().contains("\"" + ControlState.FOCUS__PROP + "\":");
	}

	private TLStructuredTypePart part(String name) {
		return _ticketType.getPart(name);
	}

	/** Test suite requiring the {@link FieldControlService} building the inputs of the fields. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestRefusedInput.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE, ModelService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE));
	}

}
