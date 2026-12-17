/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.struct;

import java.util.Arrays;
import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.MethodBuilder;
import com.top_logic.util.error.TopLogicException;

/**
 * Constructor function for a {@link StructValue}.
 * 
 * <p>
 * The self argument is expected to be a {@link StructType}, all following arguments are expected to
 * be the struct values.
 * </p>
 * 
 * <p>
 * For a {@link StructType} whose keys were given as a list (see {@link StructType#isFromList()}),
 * the values may be given as a single list as well.
 * </p>
 * 
 * @see StructTypeDef
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class NewStruct extends GenericMethod {

	/**
	 * Creates a {@link NewStruct}.
	 */
	protected NewStruct(String name, SearchExpression[] arguments) {
		super(name, arguments);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new NewStruct(getName(), arguments);
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return null;
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		if (!(arguments[0] instanceof StructType)) {
			throw new TopLogicException(
				I18NConstants.ERROR_STRUCT_TYPE_EXPECTED__VALUE_EXPR.fill(arguments[0], getArguments()[0]));
		}
		StructType type = (StructType) arguments[0];

		Object[] values;
		if (type.isFromList() && arguments.length == 2 && arguments[1] instanceof List<?> list) {
			values = list.toArray();
		} else {
			values = Arrays.copyOfRange(arguments, 1, arguments.length);
		}

		if (values.length != type.size()) {
			throw new TopLogicException(I18NConstants.ERROR_ARGUMENT_COUNT_MISMATCH__EXPECTED_ACTUAL_EXPR
				.fill(type, values.length, this));
		}

		return new StructValue(type, values);
	}

	/**
	 * {@link MethodBuilder} creating {@link NewStruct}.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<NewStruct> {
		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public NewStruct build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			checkMinArgs(expr, args, 1);
			return new NewStruct(getConfig().getName(), args);
		}
	}

}
