/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.util.Collection;

import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.treexf.FactoryResolver;
import com.top_logic.basic.treexf.TreeMaterializer.Factory;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * Plug-in to the TL-Script function registry.
 * 
 * <p>
 * A {@link MethodResolver} delivers the descriptions of TL-Script functions.
 * </p>
 * 
 * @see SearchBuilder.Config#getMethodResolvers()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface MethodResolver extends FactoryResolver {

	/**
	 * The TL-Script function with the given name, or <code>null</code>, if this resolver does not
	 * define it.
	 */
	ScriptFunction getFunction(String functionName);

	/**
	 * The factory re-creating an expression of the given type, if a function of this resolver
	 * {@link ScriptFunction#getExpressionType() builds} such an expression.
	 *
	 * <p>
	 * No factory is required for a {@link FunctionCall}.
	 * </p>
	 */
	@Override
	default Factory getFactory(Object type) {
		return null;
	}

	/**
	 * Whether the functions of this resolver are defined.
	 *
	 * <p>
	 * A resolver whose functions are defined by a {@link #getDefiningService() service} that starts
	 * after the {@link SearchBuilder} is not available until that service has started. Such a
	 * service calls {@link SearchBuilder#checkRequiredOperations()} when it has defined its
	 * functions.
	 * </p>
	 */
	default boolean isAvailable() {
		BasicRuntimeModule<?> service = getDefiningService();
		return service == null || service.isActive();
	}

	/**
	 * The service that defines the functions of this resolver when it starts.
	 *
	 * <p>
	 * From this service, the {@link SearchBuilder} decides whether a resolver that is not
	 * {@link #isAvailable() available} will define its functions later, or never, because the
	 * application does not start the service.
	 * </p>
	 *
	 * @return The module of the service, or <code>null</code>, if this resolver defines its
	 *         functions itself.
	 */
	default BasicRuntimeModule<?> getDefiningService() {
		return null;
	}

	/**
	 * All function names of functions defined by this resolver.
	 */
	Collection<String> getMethodNames();

}
