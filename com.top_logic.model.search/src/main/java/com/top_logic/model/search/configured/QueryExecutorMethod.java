/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.configured;

import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.top_logic.basic.thread.DryRun;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.compile.SearchExpressionCompiler;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * {@link GenericMethod} delegating execution to a given {@link QueryExecutor}.
 *
 * <p>
 * The configured function is compiled into a separate {@link QueryExecutor} that is shared by all
 * callers. The caller's {@link #usesSecurity() security setting} can therefore not be applied by
 * mutating that shared tree; instead the executor is resolved separately for the secured and the
 * unsecured variant at each call, see {@link #eval(Object[], EvalContext)}. A secured call of a
 * {@link PrivilegedScript} runs the unsecured variant after the check of
 * {@link ConfiguredTLScriptFunctions#call(String, boolean, Object[], Function)}.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class QueryExecutorMethod extends GenericMethodWithSecurity {

	private final BiFunction<String, Boolean, QueryExecutor> _executor;

	private Function<List<TLType>, TLType> _typeComputation = argumentTypes -> null;

	/**
	 * Creates a {@link QueryExecutorMethod}.
	 *
	 * @param executor
	 *        Resolves the {@link QueryExecutor} that is executed during evaluation by function name
	 *        and {@link #usesSecurity() security setting}.
	 * @param name
	 *        See {@link #getName()}.
	 * @param arguments
	 *        See {@link #getArguments()}.
	 * @param usesSecurity
	 *        See {@link #usesSecurity()}.
	 */
	QueryExecutorMethod(BiFunction<String, Boolean, QueryExecutor> executor, String name, SearchExpression[] arguments,
			boolean usesSecurity) {
		super(name, arguments, usesSecurity);
		_executor = executor;
	}

	/**
	 * {@link Function} computing the return type of this method from the {@link #getArguments()
	 * argument types}.
	 * 
	 * @see #getType(List)
	 */
	public Function<List<TLType>, TLType> getTypeComputation() {
		return _typeComputation;
	}

	/**
	 * Setter for {@link #getTypeComputation()}.
	 */
	public void setTypeComputation(Function<List<TLType>, TLType> typeComputation) {
		_typeComputation = Objects.requireNonNull(typeComputation);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		QueryExecutorMethod configuredMethod =
			new QueryExecutorMethod(_executor, getName(), arguments, usesSecurity());
		configuredMethod.setTypeComputation(getTypeComputation());
		return configuredMethod;
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return getTypeComputation().apply(argumentTypes);
	}

	/**
	 * @implNote The configured function is called from within an ongoing script evaluation, so its
	 *           result is an intermediate result of the calling script and must not be filtered for
	 *           the current user's read rights, see
	 *           {@link QueryExecutor#executeIntermediate(Object...)}. The result of the calling script is
	 *           secured by the execution that started it. A secured call of a
	 *           {@link PrivilegedScript} is checked and filtered by
	 *           {@link ConfiguredTLScriptFunctions#call(String, boolean, Object[], Function)}.
	 */
	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		return ConfiguredTLScriptFunctions.Module.INSTANCE.getImplementationInstance().call(getName(),
			usesSecurity(), arguments,
			secured -> _executor.apply(getName(), secured).executeIntermediate(arguments));
	}

	@Override
	public Object getId() {
		return getName();
	}

	/**
	 * A call of a configured function counts as having a side effect, whatever its body does.
	 *
	 * <p>
	 * The compiler decides on transformations that require freedom of side effects once, when
	 * compiling an expression, see {@link SearchExpressionCompiler#compile(SearchExpression)}. The
	 * configured function can be changed afterwards, without the compiled expressions calling it
	 * being compiled again. Whether the configured function is free of side effects at the current
	 * point in time is answered by {@link ConfiguredTLScriptFunctions#isSideEffectFree(String)}.
	 * </p>
	 */
	@Override
	public boolean isSideEffectFree() {
		return false;
	}

	/**
	 * The call itself does nothing but executing the body of the configured function.
	 *
	 * <p>
	 * Each function called in the body decides for itself, so the body is also executed in a
	 * {@link DryRun}. What the body does is answered by
	 * {@link ConfiguredTLScriptFunctions#getSideEffect(String)}.
	 * </p>
	 */
	@Override
	public SideEffect getSideEffect() {
		return SideEffect.NONE;
	}

	/**
	 * The query on which this method bases may change, therefore this method must not be evaluated
	 * at compile time.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

}
