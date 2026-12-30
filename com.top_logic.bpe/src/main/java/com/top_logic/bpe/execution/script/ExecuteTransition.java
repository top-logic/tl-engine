/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.script;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.bpe.BPEUtil;
import com.top_logic.bpe.bpml.model.Edge;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.execution.engine.ExecutionEngine;
import com.top_logic.bpe.execution.engine.ProcessExecutions;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * A {@link GenericMethod} implementation that executes a transition from a given {@link Token} to a
 * specified {@link Node}.
 *
 * <p>
 * With {@link #usesSecurity() security}, the current user must be allowed to finish the token, the
 * same check the user interface applies, see {@link ProcessExecutions#checkMayFinish(Person, Token)}.
 * </p>
 * 
 * @author <a href="mailto:Jonathan.Hüsing@top-logic.com">Jonathan Hüsing</a>
 */
public class ExecuteTransition extends GenericMethodWithSecurity {

	/**
	 * Creates a new {@link ExecuteTransition}.
	 *
	 */
	protected ExecuteTransition(String name, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new ExecuteTransition(getName(), arguments, usesSecurity());
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return TLModelUtil.findType(TypeSpec.BOOLEAN_TYPE);
	}

	@Override
	public boolean isSideEffectFree() {
		return false;
	}

	/**
	 * Attempts transition from a given {@link Token} to a specified {@link Node}.
	 * 
	 * @param arguments
	 *        args[0]: source token, args[1]: target node
	 * @param definitions
	 *        evaluation context
	 * @return true if transition executed successfully
	 * @throws TopLogicException
	 *         With security, if the current user may not finish the token.
	 */
	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		if (arguments.length < 2 || arguments[0] == null || arguments[1] == null) {
			return false;
		}

		Token token = (Token) arguments[0];
		Node target = (Node) arguments[1];
		if (usesSecurity() && !ThreadContext.isSecurityBypassed()) {
			ProcessExecutions.checkMayFinish(TLContext.currentUser(), token);
		}

		// validate transition path
		List<Edge> path = BPEUtil.getPossibleTransitions(token).getOrDefault(target, new ArrayList<>());
		if (path.isEmpty()) {
			return false;
		}

		// execute path
		ExecutionEngine.getInstance().execute(token, path, null);
		return true;
	}

	/**
	 * {@link AbstractSimpleMethodBuilder} creating an {@link ExecuteTransition} function.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<ExecuteTransition> {

		/** Description of parameters for a {@link ExecuteTransition}. */
		public static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory("currentToken")
			.mandatory("target")
			.build();

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

		@Override
		public ExecuteTransition build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			return new ExecuteTransition(getConfig().getName(), args, true);
		}

	}

}