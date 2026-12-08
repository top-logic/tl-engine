/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.List;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.util.TLModelUtil;

/**
 * TL-Script function <code>resolveAlias(text)</code> replacing all configuration variables
 * (aliases) occurring in a text by their values, see {@link AliasManager#replace(String)}.
 *
 * <p>
 * To read the value of a single configuration variable (alias) by its name, use the TL-Script
 * function <code>configVariable(name)</code> ({@link ConfigFunctions#variable(String)}).
 * </p>
 *
 * <p>
 * When the function is evaluated {@link #usesSecurity() with security checks}, the current user
 * must hold the operation {@link FunctionOperations#ADMINISTRATION} on the security root.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class AliasResolver extends GenericMethodWithSecurity {

	/**
	 * Creates a new {@link AliasResolver}.
	 *
	 * @param usesSecurity
	 *        See {@link #usesSecurity()}.
	 */
	protected AliasResolver(String name, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new AliasResolver(getName(), arguments, usesSecurity());
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return TLModelUtil.findType(TypeSpec.STRING_TYPE);
	}

	/**
	 * The check of the required operation depends on the current user and on the security setting
	 * of the calling script, so a call with a literal argument must not be replaced by its value
	 * when the expression is compiled.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		checkOperation(FunctionOperations.ADMINISTRATION);

		String alias = asString(arguments[0]);
		if (alias == null) {
			return null;
		}
		return AliasManager.getInstance().replace(alias);
	}

	/**
	 * {@link AbstractSimpleMethodBuilder} creating {@link AliasResolver}.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<AliasResolver> {

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public AliasResolver build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			checkSingleArg(expr, args);
			return new AliasResolver(getConfig().getName(), args, true);
		}

	}
}

