/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.html;

import java.io.IOException;
import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} evaluating to a {@link HTMLFragment} that can be rendered directly.
 * 
 * <p>
 * A content part that reads a value the user must not read ({@link ReadDenied}) is rendered as
 * placeholder, the other parts are rendered as usual.
 * </p>
 *
 * @param contents
 *        The contents to render.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record HtmlMacro(List<SearchExpression> contents)
		implements RenderExpression {

	/**
	 * Creates a {@link HtmlMacro}.
	 */
	public HtmlMacro {
		contents = List.copyOf(contents);
	}

	@Override
	public void write(DisplayContext context, TagWriter out, Args args, EvalContext definitions) throws IOException {
		for (SearchExpression content : contents()) {
			Object result;
			try {
				result = content.evalWith(definitions, args);
			} catch (ReadDenied ex) {
				RenderExpression.writeReadDenied(out);
				continue;
			}
			RenderExpression.writeValue(context, out, result);
		}
	}

	@Override
	public HtmlMacro mapParts(UnaryOperator<SearchExpression> mapping) {
		List<SearchExpression> newContents = SearchExpression.mapAll(contents, mapping);
		return newContents == contents ? this
			: new HtmlMacro(newContents);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
