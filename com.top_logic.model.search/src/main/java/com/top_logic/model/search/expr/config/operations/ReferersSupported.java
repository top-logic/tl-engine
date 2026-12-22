/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.Referers;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.util.TLModelUtil;

/**
 * TL-Script function {@value #NAME} telling whether {@link Referers} can navigate a given reference
 * backwards.
 *
 * @see TLReference#supportsReferers()
 * @see TLObject#tReferers(TLReference)
 */
public class ReferersSupported extends GenericMethod {

	/**
	 * The name of the TL-Script function.
	 */
	public static final String NAME = "referersSupported";

	/**
	 * Creates a {@link ReferersSupported} expression.
	 */
	protected ReferersSupported(String name, SearchExpression[] arguments) {
		super(name, arguments);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new ReferersSupported(getName(), arguments);
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return TLModelUtil.findType(TypeSpec.BOOLEAN_TYPE);
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		Object input = arguments[0];
		if (input == null) {
			return Boolean.FALSE;
		}
		return Boolean.valueOf(asReference(getArguments()[0], input).supportsReferers());
	}

	/**
	 * The storage of a reference can change with the model, therefore the result is computed when
	 * the expression is evaluated.
	 */
	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return false;
	}

	/**
	 * {@link MethodBuilder} for {@link ReferersSupported}.
	 */
	public static class Builder extends AbstractSimpleMethodBuilder<ReferersSupported> {

		/**
		 * Name of the argument holding the reference.
		 */
		private static final String REFERENCE = "reference";

		private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory(REFERENCE)
			.build();

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public ReferersSupported build(Expr expr, SearchExpression[] args) throws ConfigurationException {
			return new ReferersSupported(getName(), args);
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

	}
}
