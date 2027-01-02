/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.html;

import java.io.IOException;
import java.util.function.UnaryOperator;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link RenderExpression} creating an attribute of a {@link TagMacro}.
 * 
 * <p>
 * If the value reads a value the user must not read ({@link ReadDenied}), the attribute value is
 * the placeholder (nothing for a {@link #cssAttribute() CSS attribute}).
 * </p>
 * 
 * @param cssAttribute
 *        Whether separate values are separated by spaces automatically.
 * @param name
 *        The attribute name.
 * @param value
 *        The expression producing the attribute value.
 *
 * @see TagMacro#attributes()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record AttributeMacro(boolean cssAttribute, String name, SearchExpression value)
		implements RenderExpression {

	@Override
	public void write(DisplayContext context, TagWriter out, Args args, EvalContext definitions) throws IOException {
		if (cssAttribute()) {
			out.beginCssClasses(name());
			writeAttribute(context, definitions, out);
			out.endCssClasses();
		} else {
			out.beginAttribute(name());
			writeAttribute(context, definitions, out);
			out.endAttribute();
		}
	}

	private void writeAttribute(DisplayContext context, EvalContext definitions, TagWriter out)
			throws IOException {
		Object value;
		try {
			value = value().eval(definitions);
		} catch (ReadDenied ex) {
			RenderExpression.writeReadDenied(out);
			return;
		}
		RenderExpression.writeValue(context, out, value);
	}

	@Override
	public AttributeMacro mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newValue = mapping.apply(value);
		return newValue == value ? this
			: new AttributeMacro(cssAttribute, name, newValue);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
