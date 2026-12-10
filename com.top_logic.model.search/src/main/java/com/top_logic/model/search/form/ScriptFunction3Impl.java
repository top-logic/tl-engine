/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.form;

import java.lang.reflect.Method;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.basic.func.Function3;
import com.top_logic.basic.func.IFunction3;
import com.top_logic.basic.reflect.JavaTypeUtil;
import com.top_logic.layout.ScriptFunction3;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.script.ScriptImplementation;
import com.top_logic.model.search.script.WithImplementedType;
import com.top_logic.model.search.script.WithScriptSecurity;

/**
 * An implementation written as a TL-Script expression. This option is for developers who know
 * TL-Script.
 *
 * <p>
 * The {@link Expr expression} takes the three arguments of the function and computes its result.
 * </p>
 *
 * @see Function3
 * @see ScriptFunction3
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@Label("TL-Script")
@Hidden
public class ScriptFunction3Impl<R, A1, A2, A3> extends Function3<R, A1, A2, A3>
		implements ConfiguredInstance<ScriptFunction3Impl.Config<R, A1, A2, A3>> {

	/**
	 * Configuration of a {@link ScriptFunction3Impl}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Config<r1, a1, a2, a3> extends WithExpression, WithImplementedType, WithScriptSecurity, ScriptFunction3<r1, a1, a2, a3> {

		@ClassDefault(ScriptFunction3Impl.class)
		@Override
		Class<? extends IFunction3<r1, a1, a2, a3>> getImplementationClass();

	}

	/**
	 * The method implemented by the script, see
	 * {@link ScriptImplementation#resultConverter(java.lang.reflect.Type, Method)}.
	 */
	private static final Method APPLY = JavaTypeUtil.getAbstractMethods(IFunction3.class).get(0);

	private final Config<R, A1, A2, A3> _config;

	private QueryExecutor _query;

	private final ValueConverter _result;

	/**
	 * Creates a {@link ScriptFunction3Impl} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ScriptFunction3Impl(InstantiationContext context, Config<R, A1, A2, A3> config) {
		_config = config;
		ScriptImplementation.checkArity(context, config.getImplementedType(), APPLY, config.getExpression());
		_query = ScriptImplementation.compile(config.getExpression(), config.isWithoutSecurity());
		_result = ScriptImplementation.resultConverter(config.getImplementedType(), APPLY);
	}

	@Override
	public Config<R, A1, A2, A3> getConfig() {
		return _config;
	}

	@SuppressWarnings("unchecked")
	@Override
	public R apply(A1 arg1, A2 arg2, A3 arg3) {
		return (R) ScriptImplementation.convertResult(_result, _query.execute(arg1, arg2, arg3));
	}

}

