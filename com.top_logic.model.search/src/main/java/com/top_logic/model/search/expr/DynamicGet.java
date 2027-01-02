/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * The function <code>get</code> reading an attribute of an object, where the {@link TLStructuredTypePart
 * attribute} is computed when the script runs.
 *
 * @see Access
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public final class DynamicGet extends ScriptFunction {

	/** Singleton {@link DynamicGet} instance. */
	public static final DynamicGet INSTANCE = new DynamicGet();

	private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
		.mandatory("object")
		.mandatory("attribute")
		.build();

	private DynamicGet() {
		super("get");
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return DESCRIPTOR;
	}

	@Override
	public boolean isSideEffectFree(SearchExpression[] arguments) {
		return true;
	}

	/**
	 * The value of an attribute can change over time, so that an evaluation at compile time is
	 * generally not possible.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return arguments[1] == null;
	}

	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		Object attribute = arguments[1];
		if (attribute == null) {
			// Not yet set
			return null;
		}
		TLStructuredTypePart part = SearchExpression.asTypePart(call.arguments().get(1), attribute);
		return WithFlatMapSemantics.evalPotentialFlatMap(arguments[0],
			value -> AccessLike.access(call, value, part, call.usesSecurity()));
	}

}
