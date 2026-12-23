/*
 * SPDX-FileCopyrightText: 2011 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.recorder.gui.inspector;

import java.util.Collections;
import java.util.Date;
import java.util.List;

import com.top_logic.layout.Control;
import com.top_logic.layout.basic.SimpleConstantControl;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.template.ControlProvider;

/**
 * Utility methods for the gui inspector.
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class GuiInspectorUtil {

	/**
	 * Creates a field for the type of the given value.
	 * 
	 * @param value
	 *        The value to create a field for. The returned field does not have the given value as
	 *        value.
	 * @param name
	 *        The Name of the expected field.
	 * 
	 * @return A {@link FormField} appropriate to the given value type.
	 */
	public static FormField newFieldForValueType(Object value, String name) {
		FormField valueField;
		if (value instanceof String) {
			valueField = FormFactory.newStringField(name);
		} else if (value instanceof Integer) {
			valueField = FormFactory.newIntField(name);
		} else if (value instanceof Long) {
			valueField = FormFactory.newLongField(name, null, false);
		} else if (value instanceof Double) {
			valueField = FormFactory.newDoubleField(name, 0.0, false);
		} else if (value instanceof Date) {
			valueField = FormFactory.newDateField(name, new Date(), false);
		} else if (value instanceof Boolean) {
			valueField = FormFactory.newBooleanField(name);
		} else if (value instanceof List<?>) {
			valueField = FormFactory.newSelectField(name, Collections.emptyList(), FormFactory.MULTIPLE,
				Collections.emptyList(), FormFactory.IMMUTABLE);
		} else {
			valueField = FormFactory.newHiddenField(name);
			valueField.setControlProvider(new ControlProvider() {

				@Override
				public Control createControl(Object model, String style) {
					return new SimpleConstantControl<>(((FormField) model).getValue());
				}
			});
		}
		return valueField;
	}

}
