/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.reflect.JavaTypeUtil;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.Argument;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Method;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * Plugin into the search expression evaluation engine that translates {@link Method}
 * {@link Expr}s.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface MethodBuilder<E extends SearchExpression> {

	/**
	 * A {@link MethodBuilder} that implements the interpretation of a pre-defined method in
	 * TL-Script.
	 */
	public interface Config<I extends MethodBuilder<?>> extends NamedConfigMandatory, PolymorphicConfiguration<I> {
		// Pure base config.
	}

	/**
	 * Builds the implementation of the given {@link Method}.
	 *
	 * @param expr
	 *        The {@link Expr source expression} to translate (for error reporting only). If
	 *        <code>null</code>, potential errors are are unusable.
	 * @param args
	 *        The translated arguments to the method call.
	 * @return The resulting {@link SearchExpression} for evaluation.
	 * @throws ConfigurationException
	 *         If the expression has errors.
	 */
	default E build(Method expr, Argument[] args) throws ConfigurationException {
		return build(expr, descriptor().unwrap(expr.getName(), args));
	}

	/**
	 * Description of arguments of this method.
	 * 
	 * <p>
	 * When overriding this method, return a constant descriptor instance. This constant can be
	 * build using the utility {@link ArgumentDescriptor#builder()}.
	 * </p>
	 */
	default ArgumentDescriptor descriptor() {
		return ArgumentDescriptorImpl.ANY;
	}

	/**
	 * Builds the implementation of the given {@link Method} with only positional arguments.
	 *
	 * @param expr
	 *        The {@link Expr source expression} to translate (for error reporting only). If
	 *        <code>null</code>, potential errors are are unusable.
	 * @param args
	 *        The translated arguments to the method call.
	 * @return The resulting {@link SearchExpression} for evaluation.
	 * @throws ConfigurationException
	 *         If the expression has errors.
	 * 
	 * @see #build(Method, Argument[])
	 */
	E build(Expr expr, SearchExpression[] args) throws ConfigurationException;

	/**
	 * The custom identifier for this builder that triggers its usage when instantiating generic
	 * expression trees from transformation.
	 * 
	 * @return A custom identifier or <code>null</code> which means that the concrete implementation
	 *         class of the built {@link SearchExpression} is used as identifier.
	 * 
	 * @see SearchExpression#getId()
	 */
	default Object getId() {
		return null;
	}

	/**
	 * The type of the expressions this builder creates.
	 *
	 * <p>
	 * An abstract type tells that expressions of different types are created.
	 * </p>
	 */
	default Class<?> getExpressionType() {
		return JavaTypeUtil.getTypeBound(getClass(), MethodBuilder.class, 0);
	}

	/**
	 * The id of the operation the built function declares to require: the one the current user
	 * must hold on the security root to call the function from a script that is evaluated with the
	 * user's access rights, unless the configuration of the functions assigns the function another
	 * operation.
	 *
	 * <p>
	 * The operation is the one the class of the built expression declares with a
	 * {@link RequiresOperation} annotation.
	 * </p>
	 *
	 * @return The {@link BoundCommandGroup#getID() id} of the declared operation, or
	 *         <code>null</code>, if the function declares none.
	 *
	 * @see GenericMethodWithSecurity#getDeclaredOperation()
	 * @see SearchBuilder#getRequiredOperation(String)
	 */
	default String getDeclaredOperation() {
		return FunctionOperations.declaredOperation(getExpressionType());
	}
}
