/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collections;

import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * The function <code>all</code> looking up all instances of a type that is computed when the script runs.
 *
 * @see All
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class DynamicAll extends ScriptFunction {

	/** Singleton {@link DynamicAll} instance. */
	public static final DynamicAll INSTANCE = new DynamicAll();

	private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
		.mandatory("classLiteral")
		.build();

	private DynamicAll() {
		super("all");
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return DESCRIPTOR;
	}

	@Override
	public boolean isSideEffectFree(SearchExpression[] arguments) {
		return true;
	}

	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		if (arguments[0] == null) {
			return Collections.emptyList();
		}
		return WithFlatMapSemantics.evalPotentialFlatMap(arguments[0], value -> {
			TLStructuredType type = SearchExpression.asStructuredTypeNonNull(value, call.arguments().get(0));
			return All.all(call, type, call.usesSecurity());
		});
	}

}
