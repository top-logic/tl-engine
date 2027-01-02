/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLInstanceAccess;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link SearchExpression} conceptually looking up all instances of a certain {@link #instanceType()}.
 * 
 * <p>
 * When the expression {@link #usesSecurity() uses security}, only instances the current user may
 * discover are delivered.
 * </p>
 * 
 * @param instanceType
 *        The model {@link TLStructuredType} to load instances from.
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record All(TLStructuredType instanceType, boolean usesSecurity)
		implements SearchExpression, WithSecurityCheck {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return all(this, instanceType(), usesSecurity());
	}

	/**
	 * Retrieves all instances of the given type.
	 *
	 * <p>
	 * The classifiers of a {@link TLEnumeration} are model elements and are delivered unfiltered.
	 * </p>
	 * 
	 * @param usesSecurity
	 *        Whether to deliver only the instances the current user may discover.
	 */
	public static List<? extends TLObject> all(SearchExpression self, TLStructuredType type,
			boolean usesSecurity) {
		switch (type.getModelKind()) {
			case CLASS: {
				ArrayList<TLObject> result = new ArrayList<>();
				try (CloseableIterator<TLObject> instances =
					type.getModel().getQuery(TLInstanceAccess.class).getAllInstances((TLClass) type)) {
					while (instances.hasNext()) {
						TLObject instance = instances.next();
						result.add(instance);
					}
				}
				return usesSecurity ? filterDiscoverable(result) : result;
			}

			case ENUMERATION: {
				return ((TLEnumeration) type).getClassifiers();
			}

			default: {
				throw new TopLogicException(I18NConstants.ERROR_NEITHER_CLASS_NOR_ENUM__TYPE_EXPR.fill(type, self));
			}
		}
	}

	@SuppressWarnings("unchecked")
	static List<TLObject> filterDiscoverable(List<TLObject> instances) {
		return (List<TLObject>) SearchExpression.filterSecurity(instances);
	}

	@Override
	public All mapParts(UnaryOperator<SearchExpression> mapping) {
		return this;
	}

	@Override
	public All withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new All(instanceType, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
