/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Arrays;

import com.top_logic.basic.col.LazyTypedAnnotatable;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.interpreter.SearchExpressionPart;
import com.top_logic.util.error.TopLogicException;

/**
 * Stands for the call of a function, or for one of its arguments, in an error message.
 *
 * <p>
 * The Java method implementing a function does not know the expression calling it. It passes a
 * {@link CallReference} where a message names the expression. The evaluation of the call
 * {@link #resolve(TopLogicException, GenericMethod) replaces} it by the expression.
 * </p>
 *
 * @see TLScriptFunctions#CALL
 * @see TLScriptFunctions#argument(int)
 */
public final class CallReference extends LazyTypedAnnotatable implements SearchExpressionPart {

	private static final int WHOLE_CALL = -1;

	/** The call itself. */
	public static final CallReference CALL = new CallReference(WHOLE_CALL);

	private final int _argument;

	private CallReference(int argument) {
		_argument = argument;
	}

	/**
	 * The argument with the given index.
	 */
	public static CallReference argument(int index) {
		return new CallReference(index);
	}

	private Object resolve(GenericMethod call) {
		return _argument == WHOLE_CALL ? call : call.getArguments()[_argument];
	}

	/**
	 * The given failure of the given call with all {@link CallReference}s in its message replaced.
	 *
	 * @return The given exception, if its message refers to no call.
	 */
	public static TopLogicException resolve(TopLogicException failure, GenericMethod call) {
		ResKey message = failure.getErrorKey();
		Object[] arguments = message.arguments();
		if (failure.getClass() != TopLogicException.class
			|| Arrays.stream(arguments).noneMatch(CallReference.class::isInstance)) {
			return failure;
		}
		Object[] resolved = Arrays.stream(arguments)
			.map(argument -> argument instanceof CallReference reference ? reference.resolve(call) : argument)
			.toArray();
		TopLogicException result =
			new TopLogicException(message.plain().asResKeyN().fill(resolved), failure.getCause());
		result.setStackTrace(failure.getStackTrace());
		return result;
	}

	@Override
	public String toString() {
		return _argument == WHOLE_CALL ? "call" : "argument " + _argument;
	}

}
