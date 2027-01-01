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
 * {@link RenderExpression} producing a start tag.
 *
 * @param tag
 *        The tag name.
 * @param empty
 *        Whether the tag is empty (has no explicit end tag).
 * @param attributes
 *        The tag's attributes.
 *
 *        <p>
 *        The attributes are expected to be of {@link AttributeMacro} type.
 *        </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record TagMacro(String tag, boolean empty, List<SearchExpression> attributes)
		implements RenderExpression {

	/**
	 * Creates a {@link TagMacro}.
	 */
	public TagMacro {
		attributes = List.copyOf(attributes);
	}

	@Override
	public void write(DisplayContext context, TagWriter out, Args args, EvalContext definitions) throws IOException {
		out.beginBeginTag(tag());
		for (SearchExpression attr : attributes()) {
			Object result;
			try {
				result = attr.evalWith(definitions, args);
			} catch (ReadDenied ex) {
				// An attribute that depends on a value the user must not read is left out. An
				// AttributeMacro handles the signal itself and writes the placeholder as its value.
				continue;
			}
			if (result instanceof HTMLFragment) {
				((HTMLFragment) result).write(context, out);
			}
		}
		if (empty()) {
			out.endEmptyTag();
		} else {
			out.endBeginTag();
		}
	}

	@Override
	public TagMacro mapParts(UnaryOperator<SearchExpression> mapping) {
		List<SearchExpression> newAttributes = SearchExpression.mapAll(attributes, mapping);
		return newAttributes == attributes ? this
			: new TagMacro(tag, empty, newAttributes);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
