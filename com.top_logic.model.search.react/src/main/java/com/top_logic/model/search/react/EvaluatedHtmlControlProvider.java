/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactRenderedHtmlControl;
import com.top_logic.layout.react.control.html.HtmlText;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.persistency.attribute.macro.MacroAttribute;
import com.top_logic.model.search.persistency.attribute.macro.MacroEvaluation;

/**
 * Displays the HTML a value computes for the object owning it: the value is a function of that
 * object - the expression of a {@link MacroAttribute macro}, a compiled template - and the field
 * shows what it produces, never the function itself.
 *
 * <p>
 * The object is the {@link FieldSpec#getOwner() owner} of the field, the same in a form field and
 * a table cell. Without an owner, nothing is displayed. The display follows every change of the
 * value, and the HTML passes the application's HTML safety check before it is shown, see
 * {@link ReactRenderedHtmlControl}.
 * </p>
 *
 * <p>
 * The field only displays: the value is computed, not entered.
 * </p>
 *
 * @implNote The display is {@link #isLarge(FieldSpec) large}: where it has no room, the
 *           {@link HtmlText#firstLine(String) first line} of the computed HTML stands for it.
 */
@Label("Computed HTML")
@InApp
@TargetType(value = TLTypeKind.CUSTOM, name = EvaluatedHtmlControlProvider.MACRO_TYPE)
public class EvaluatedHtmlControlProvider implements ReactFieldControlProvider {

	/** Qualified name of the model type of macro attributes. */
	public static final String MACRO_TYPE = "tl.model.search:Macro";

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		Object owner = field.getOwner();
		return new ReactRenderedHtmlControl(context, model, value -> html(owner, value));
	}

	@Override
	public boolean isLarge(FieldSpec field) {
		return true;
	}

	@Override
	public boolean isEmpty(FieldSpec field, Object value) {
		try {
			return HtmlText.isEmpty(html(field.getOwner(), value));
		} catch (I18NRuntimeException ex) {
			// The display reports the failure.
			return false;
		}
	}

	@Override
	public String previewText(FieldSpec field, Object value) {
		try {
			return HtmlText.firstLine(html(field.getOwner(), value));
		} catch (I18NRuntimeException ex) {
			// The display reports the failure.
			return "";
		}
	}

	/**
	 * The HTML the given value computes for the given object, the empty string where there is no
	 * object or no function.
	 */
	public static String html(Object owner, Object value) {
		if (owner == null || !(value instanceof SearchExpression fun)) {
			return "";
		}
		return MacroEvaluation.toHtml(owner, fun);
	}

}
