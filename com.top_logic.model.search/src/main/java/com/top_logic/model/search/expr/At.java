/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collection;
import java.util.Map;
import java.util.function.UnaryOperator;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.util.error.TopLogicException;

/**
 * Collection access expression.
 * 
 * @param self
 *        The collection/object being accessed.
 * @param index
 *        The expression creating the index value.
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 *
 * @see SearchExpressionFactory#at(SearchExpression, SearchExpression)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record At(SearchExpression self, SearchExpression index, boolean usesSecurity)
		implements SearchExpression, WithSecurityCheck {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object self = self().eval(definitions);
		Object indexArg = index().eval(definitions);

		if (self == null) {
			return null;
		} else if (self instanceof Map<?, ?> map) {
			return evalForMap(map, indexArg);
		} else if (self instanceof Collection<?> col) {
			return evalForCollection(col, indexArg);
		} else if (self instanceof TLObject obj) {
			return evalForTLObject(obj, indexArg);
		} else if (self instanceof ConfigurationItem config) {
			return evalForConfiguration(config, indexArg);
		} else {
			throw new TopLogicException(I18NConstants.ERROR_LIST_MAP_OR_OBJECT_REQUIRED__VALUE_EXPR.fill(self, this));
		}
	}

	private Object evalForConfiguration(ConfigurationItem config, Object indexArg) {
		String propertyName = SearchExpression.asString(indexArg);
		switch (propertyName) {
			case "$tag":
				TagName annotation = config.descriptor().getConfigurationInterface().getAnnotation(TagName.class);
				return annotation == null ? null : annotation.value();
			case "$intf":
				return config.descriptor().getConfigurationInterface().getName();
			case "$class":
				return (config instanceof PolymorphicConfiguration<?>)
					? ((PolymorphicConfiguration<?>) config).getImplementationClass().getName()
					: null;
			default:
				PropertyDescriptor property = config.descriptor().getProperty(propertyName);
				if (property == null) {
					throw new TopLogicException(
						I18NConstants.ERROR_NO_SUCH_PROPERTY__OBJ_NAME_EXPR.fill(
							"Config<" + config.descriptor().getConfigurationInterface().getName() + ">",
							propertyName, this));
				}
				return config.value(property);
		}
	}

	private Object evalForMap(Map<?, ?> map, Object indexArg) {
		return SearchExpression.normalizeValue(map.get(indexArg));
	}

	/**
	 * Reads the attribute given by the index from the given object.
	 *
	 * <p>
	 * An object that is no longer {@link TLObject#tValid() valid} (a persistent object deleted in
	 * the meantime) counts as a missing value: an attribute given as {@link TLStructuredTypePart}
	 * reads as its empty value (see
	 * {@link AccessLike#lookupValue(TLObject, TLStructuredTypePart, boolean)}), an attribute given
	 * by name reads as <code>null</code>, since the type of a deleted object that resolves the
	 * name is no longer available.
	 * </p>
	 *
	 * @param obj
	 *        The object to read from.
	 * @param indexArg
	 *        The attribute or the name of the attribute.
	 * @return The value of the attribute.
	 */
	private Object evalForTLObject(TLObject obj, Object indexArg) {
		TLStructuredTypePart property;
		if (indexArg instanceof TLStructuredTypePart) {
			property = (TLStructuredTypePart) indexArg;
		} else {
			if (!obj.tValid()) {
				return null;
			}
			String propertyName = SearchExpression.asString(indexArg);
			property = obj.tType().getPart(propertyName);
			if (property == null) {
				throw new TopLogicException(
					I18NConstants.ERROR_NO_SUCH_PROPERTY__OBJ_NAME_EXPR.fill(obj, propertyName, this));
			}
		}

		return AccessLike.lookupValue(obj, property, usesSecurity());
	}

	private Object evalForCollection(Collection<?> col, Object indexArg) {
		int index = asInt(indexArg);
		try {
			return SearchExpression.normalizeValue(CollectionUtil.getElementAt(col, index));
		} catch (IndexOutOfBoundsException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_INVALID_LIST_INDEX__LIST_INDEX_EXPR.fill(col, index, this));
		}
	}

	@Override
	public At mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newSelf = mapping.apply(self);
		SearchExpression newIndex = mapping.apply(index);
		return newSelf == self && newIndex == index ? this
			: new At(newSelf, newIndex, usesSecurity);
	}

	@Override
	public At withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new At(self, index, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
