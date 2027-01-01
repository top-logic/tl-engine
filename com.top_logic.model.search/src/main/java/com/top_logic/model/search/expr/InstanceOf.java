/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.model.util.TLModelUtil;

/**
 * {@link SearchExpression} testing the concrete type of an instance.
 * 
 * @param value
 *
 * @param checkType
 *
 *
 * @see DynamicInstanceOf
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record InstanceOf(SearchExpression value, TLStructuredType checkType)
		implements SearchExpression, BooleanExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		SearchExpression inputExpr = value();
		Object value = inputExpr.evalWith(definitions, args);

		return isInstanceOf(value, checkType());
	}

	/**
	 * Whether the given value is an instance of the given type.
	 *
	 * <p>
	 * An object that is no longer {@link TLObject#tValid() valid} (a persistent object deleted in
	 * the meantime) counts as a missing value and is an instance of no type.
	 * </p>
	 */
	static Object isInstanceOf(Object input, TLStructuredType expectedType) {
		if (!(input instanceof TLObject item)) {
			return false;
		}
		if (!item.tValid()) {
			return false;
		}
	
		return TLModelUtil.isCompatibleInstance(expectedType, item);
	}

	@Override
	public InstanceOf mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newValue = mapping.apply(value);
		return newValue == value ? this
			: new InstanceOf(newValue, checkType);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
