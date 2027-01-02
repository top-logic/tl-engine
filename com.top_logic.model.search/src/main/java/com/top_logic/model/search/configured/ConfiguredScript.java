/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.configured;

import java.util.List;
import java.util.function.Function;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.compile.SearchExpressionCompiler;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Define;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptorBuilder;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.model.ModelService;

/**
 * {@link ScriptFunction} evaluating a script that is stored in the configuration.
 *
 * @implNote The script is compiled into a separate {@link QueryExecutor} that is shared by all callers.
 *           The caller's {@link FunctionCall#usesSecurity() security setting} can therefore not be
 *           applied by mutating that shared tree; instead the executor is resolved separately for the
 *           secured and the unsecured variant at each call. A secured call of a {@link PrivilegedScript}
 *           runs the unsecured variant after the check of
 *           {@link ConfiguredTLScriptFunctions#call(String, boolean, Object[], Function)}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class ConfiguredScript extends ScriptFunction implements ConfiguredInstance<ConfiguredScript.Config> {

	/**
	 * Configuration for {@link ConfiguredScript}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	@TagName("configured-script")
	public interface Config extends PolymorphicConfiguration<ConfiguredScript>, ScriptConfiguration {
		// sum interface
	}

	private final Config _config;

	private final ArgumentDescriptor _descriptor;

	/**
	 * Create a {@link ConfiguredScript}.
	 * 
	 * @param context
	 *        the {@link InstantiationContext} to create the new object in
	 * @param config
	 *        the configuration object to be used for instantiation
	 */
	public ConfiguredScript(InstantiationContext context, Config config) {
		super(config.getName());
		_config = config;
		_descriptor = createArgumentDescriptor();
	}

	@Override
	public Config getConfig() {
		return _config;
	}

	private ArgumentDescriptor createArgumentDescriptor() {
		ArgumentDescriptorBuilder builder = ArgumentDescriptor.builder();
		for (ScriptParameter parameter : getConfig().getParameters()) {
			addArgument(builder, parameter);
		}
		return builder.build();
	}

	private void addArgument(ArgumentDescriptorBuilder builder, ScriptParameter parameter) {
		if (parameter.isMandatory()) {
			builder.mandatory(parameter.getName());
		} else {
			Expr defaultValue = parameter.getDefaultValue();
			if (defaultValue == null) {
				builder.optional(parameter.getName());
			} else {
				builder.optional(parameter.getName(), () -> SearchBuilder.toSearchExpression(ModelService.getApplicationModel(), defaultValue));
			}
		}
	}

	/**
	 * Creates the {@link QueryExecutor} to call when evaluating a call of this function.
	 */
	public QueryExecutor createExecutor() {
		Expr expr = createBaseExpression();
		return QueryExecutor.compile(expr);
	}

	private Expr createBaseExpression() {
		return withParameters(getConfig().getImplementation());
	}

	/**
	 * Wraps the given expression into a function of the configured
	 * {@link ScriptConfiguration#getParameters() parameters}, so that it is executed with the
	 * arguments of a call in the same way as the {@link ScriptConfiguration#getImplementation()
	 * implementation}.
	 */
	protected Expr withParameters(Expr body) {
		List<String> names = getConfig().getParameters().stream().map(ScriptParameter::getName).toList();
		return Define.withVariables(names, body);
	}

	/**
	 * A call of a configured function counts as having a side effect, whatever its body does.
	 *
	 * <p>
	 * The compiler decides on transformations that require freedom of side effects once, when compiling
	 * an expression, see {@link SearchExpressionCompiler#compile(SearchExpression)}. The configured
	 * function can be changed afterwards, without the compiled expressions calling it being compiled
	 * again. Whether the configured function is free of side effects at the current point in time is
	 * answered by {@link ConfiguredTLScriptFunctions#isSideEffectFree(String)}.
	 * </p>
	 */
	@Override
	public boolean isSideEffectFree(SearchExpression[] arguments) {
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
	public SideEffect getSideEffect(SearchExpression[] arguments) {
		return SideEffect.NONE;
	}

	/**
	 * The script may change, therefore it must not be evaluated at compile time.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

	/**
	 * {@inheritDoc}
	 *
	 * @implNote The configured function is called from within an ongoing script evaluation, so its
	 *           result is an intermediate result of the calling script and must not be filtered for
	 *           the current user's read rights, see
	 *           {@link QueryExecutor#executeIntermediate(Object...)}. The result of the calling script is
	 *           secured by the execution that started it. A secured call of a
	 *           {@link PrivilegedScript} is checked and filtered by
	 *           {@link ConfiguredTLScriptFunctions#call(String, boolean, Object[], Function)}. The
	 *           script is looked up by name, since a compiled call survives a change of the
	 *           configuration.
	 */
	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		ConfiguredTLScriptFunctions<?> functions =
			ConfiguredTLScriptFunctions.Module.INSTANCE.getImplementationInstance();
		return functions.call(getName(), call.usesSecurity(), arguments,
			secured -> functions.getExecutor(getName(), secured).executeIntermediate(arguments));
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return _descriptor;
	}

	@Override
	public HTMLFragment documentation() {
		return new ConfiguredScriptDocumentation(getConfig());
	}

}
