/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.List;

import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.util.TLModelUtil;

/**
 * The function <code>instanceOf</code> testing for a type that is computed when the script runs.
 *
 * @see InstanceOf
 */
public final class DynamicInstanceOf extends ScriptFunction {

	/** Singleton {@link DynamicInstanceOf} instance. */
	public static final DynamicInstanceOf INSTANCE = new DynamicInstanceOf();

	private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
		.mandatory("object")
		.mandatory("class")
		.build();

	private DynamicInstanceOf() {
		super("instanceOf");
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return DESCRIPTOR;
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return TLModelUtil.findType(TypeSpec.BOOLEAN_TYPE);
	}

	@Override
	public boolean isSideEffectFree(SearchExpression[] arguments) {
		return true;
	}

	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return true;
	}

	@Override
	public boolean dependsOnSecurity() {
		return false;
	}

	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		TLStructuredType expectedType =
			SearchExpression.asStructuredTypeNonNull(arguments[1], call.arguments().get(1));

		return InstanceOf.isInstanceOf(arguments[0], expectedType);
	}

}
