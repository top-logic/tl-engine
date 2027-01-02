/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl;

import java.util.Arrays;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptorBuilder;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.conf.ParameterDefinition;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * TL-Script function invoking an external API.
 *
 * <p>
 * When the function is evaluated {@link FunctionCall#usesSecurity() with security checks}, the current user
 * must hold the operation {@link FunctionOperations#EXTERNAL_COMMUNICATION} on the security root.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@RequiresOperation(FunctionOperations.EXTERNAL_COMMUNICATION)
public class RPCMethod extends ScriptFunction {

	private final MethodDefinition _definition;

	private final CallHandler _handler;

	private final ArgumentDescriptor _descriptor;

	/**
	 * Creates a {@link RPCMethod}.
	 *
	 * @param definition
	 *        The configuration of the function.
	 * @param handler
	 *        Implementation of the calls.
	 */
	public RPCMethod(MethodDefinition definition, CallHandler handler) {
		super(definition.getName());
		_definition = definition;
		_handler = handler;
		_descriptor = createDescriptor(definition);
	}

	private ArgumentDescriptor createDescriptor(MethodDefinition method) {
		ArgumentDescriptorBuilder builder = ArgumentDescriptor.builder();
		for (ParameterDefinition param : method.getParameters()) {
			String name = param.getName();
			if (param.isRequired()) {
				builder.mandatory(name);
			} else {
				Expr defaultValue = param.getDefaultValue();
				if (defaultValue == null) {
					builder.optional(name);
				} else {
					builder.optional(name, () -> SearchBuilder.toSearchExpression(ModelService.getApplicationModel(), defaultValue));
				}
			}
		}
		return builder.build();
	}

	/**
	 * Initializes the implementation of the function.
	 */
	public void init() {
		_handler.init();
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return _descriptor;
	}

	@Override
	public HTMLFragment documentation() {
		return new MethodDefinitionDocumentation(_definition);
	}

	/**
	 * @implNote The call evaluates the configured expressions of the request, of computed values and
	 *           of the response processing. Those expressions apply the access rights of the current
	 *           user, which must not happen when the calling script was executed with definer's
	 *           rights: its author decided that the computation is not subject to the user's rights,
	 *           and an attribute read that silently delivers <code>null</code> would send a request
	 *           with missing values instead of failing. The whole call is therefore performed
	 *           {@link ThreadContext#withoutSecurityChecks(com.top_logic.basic.util.ComputationEx2)
	 *           without security checks} in that case.
	 */
	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		try {
			if (call.usesSecurity()) {
				return _handler.execute(arguments);
			}
			return ThreadContext.<Object, Exception, RuntimeException> withoutSecurityChecks(
				() -> _handler.execute(arguments));
		} catch (I18NRuntimeException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_REQUEST_FAILED__METHOD_ARGS_MESSAGE.fill(getName(), Arrays.asList(arguments),
					ExceptionUtil.reasonKey(ex)),
				ex);
		}
	}

	/**
	 * It might be, that the handler modifies global state.
	 */
	@Override
	public boolean isSideEffectFree(SearchExpression[] arguments) {
		return false;
	}

	/**
	 * The call must be executed each time, not just at compile time.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

}
