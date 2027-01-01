/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * Access to a model property.
 * 
 * @param self
 *        The model instance to accesss.
 * @param part
 *        The model part to resolve from {@link #self()}.
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Access(SearchExpression self, TLStructuredTypePart part, boolean usesSecurity)
		implements SearchExpression, AccessLike {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object base = self().evalWith(definitions, args);

		return evalPotentialFlatMap(definitions, base, part());
	}

	@Override
	public Access mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newSelf = mapping.apply(self);
		return newSelf == self ? this
			: new Access(newSelf, part, usesSecurity);
	}

	@Override
	public Access withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new Access(self, part, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
