/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactRenderedTextControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.view.channel.I18NConstants;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the field of a {@link com.top_logic.layout.view.form.FormControl} draws the error of
 * its model under the input also when the input is composed of several controls rather than being
 * a {@link ReactFormFieldControl} itself.
 */
@SuppressWarnings("javadoc")
public class TestComposedInputFieldError extends AbstractTicketFormTest {

	/**
	 * A field whose input is a {@link ReactRenderedTextControl}: a text input while editable, the
	 * text as HTML otherwise.
	 */
	public static class ComposedInputProvider implements ReactFieldControlProvider {

		@Override
		public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
			return new ReactRenderedTextControl(context, model, () -> new ReactTextInputControl(context, model),
				value -> value == null ? null : value.toString(), text -> "<p>" + text + "</p>");
		}

	}

	/**
	 * The error of the field model is shown at the field of a composed input, and it is cleared
	 * there with the model's error.
	 */
	public void testErrorOfComposedInputShownAtField() throws ConfigurationException {
		AttributeFieldControl field = new AttributeFieldControl(_context, _form, _form, TITLE, null, false, null,
			null, TypedConfiguration.createConfigItemForImplementationClass(ComposedInputProvider.class));
		field.createChromeControl();
		assertTrue(field.getInnerControl() instanceof ReactRenderedTextControl);

		_form.enterEditMode();
		AbstractFieldModel model =
			(AbstractFieldModel) ((ReactFormFieldControl) ((ReactRenderedTextControl) field.getInnerControl())
				.getInput()).getFieldModel();

		ResKey error = I18NConstants.ERROR_INVALID_INPUT__VALUE.fill("x");
		model.setError(error);

		assertEquals("The error of a composed input is drawn at the field.",
			Resources.getInstance().getString(error),
			field.getChromeControl().scriptingScalarState().get(FormFieldState.ERROR__PROP));

		model.setError(null);
		assertNull(field.getChromeControl().scriptingScalarState().get(FormFieldState.ERROR__PROP));
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestComposedInputFieldError.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, ModelService.Module.INSTANCE, FieldControlService.Module.INSTANCE));
	}
}
