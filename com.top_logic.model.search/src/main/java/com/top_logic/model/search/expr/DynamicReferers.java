/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.TLReference;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * The function <code>referers</code> looking up the objects pointing to an object through a
 * {@link TLReference reference} that is computed when the script runs.
 *
 * @see Referers
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public final class DynamicReferers extends ScriptFunction {

	/** Singleton {@link DynamicReferers} instance. */
	public static final DynamicReferers INSTANCE = new DynamicReferers();

	private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
		.mandatory("object")
		.mandatory("attr")
		.build();

	private DynamicReferers() {
		super("referers");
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
	 * The value of a reference can change over time, so that an evaluation at compile time is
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
		TLReference reference = SearchExpression.asReference(call.arguments().get(1), attribute);
		return WithFlatMapSemantics.evalPotentialFlatMap(arguments[0],
			value -> Referers.lookupReferrers(call.usesSecurity(), value, reference));
	}

}
