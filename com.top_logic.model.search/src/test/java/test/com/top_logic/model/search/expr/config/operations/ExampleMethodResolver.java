/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import test.com.top_logic.model.search.expr.trace.OtherValueMethod;

import com.top_logic.model.search.expr.config.MethodResolver;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * Test {@link MethodResolver} defining functions that are not implemented by a static Java method.
 */
public class ExampleMethodResolver implements MethodResolver {

	private final Map<String, ScriptFunction> _functions = new LinkedHashMap<>();

	/**
	 * Creates an {@link ExampleMethodResolver}.
	 */
	public ExampleMethodResolver() {
		add(new OtherValueMethod());
		add(new OperationCheckedMethod(OperationCheckedMethod.NAME));
		add(new OperationCheckedMethod(OperationCheckedMethod.REASSIGNED_NAME));
	}

	private void add(ScriptFunction function) {
		_functions.put(function.getName(), function);
	}

	@Override
	public ScriptFunction getFunction(String functionName) {
		return _functions.get(functionName);
	}

	@Override
	public Collection<String> getMethodNames() {
		return _functions.keySet();
	}

}
