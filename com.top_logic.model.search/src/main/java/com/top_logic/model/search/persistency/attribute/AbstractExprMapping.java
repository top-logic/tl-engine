/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.persistency.attribute;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.TLModel;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.search.expr.AnnotatedSearchExpression;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * {@link StorageMapping} for Storing {@link SearchExpression}s in source code.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class AbstractExprMapping extends AbstractConfigurationValueProvider<SearchExpression>
		implements StorageMapping<SearchExpression> {

	/**
	 * Creates a {@link AbstractExprMapping}.
	 */
	public AbstractExprMapping() {
		super(SearchExpression.class);
	}

	@Override
	public Class<SearchExpression> getApplicationType() {
		return SearchExpression.class;
	}

	/**
	 * Besides an {@link AnnotatedSearchExpression}, the source code of an expression is
	 * compatible: It is compiled, when it is stored.
	 */
	@Override
	public boolean isCompatible(Object businessObject) {
		return businessObject == null || businessObject instanceof AnnotatedSearchExpression
			|| businessObject instanceof CharSequence;
	}

	@Override
	protected SearchExpression getValueNonEmpty(String propertyName, CharSequence propertyValue)
			throws ConfigurationException {
		return compile(propertyValue.toString());
	}

	@Override
	public Object normalizeValue(Object value) {
		if (value instanceof CharSequence source) {
			return compileSource(source);
		}
		if (value != null && !getApplicationType().isInstance(value)) {
			throw new IllegalArgumentException("Value '" + value + "' is of type '" + value.getClass().getName()
				+ "', expected is '" + getApplicationType().getName() + "'.");
		}
		return value;
	}

	@Override
	public SearchExpression getBusinessObject(Object aStorageObject) {
		if (StringServices.isEmpty(aStorageObject)) {
			return null;
		}
		try {
			return compile((String) aStorageObject);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

	@Override
	protected String getSpecificationNonNull(SearchExpression configValue) {
		if (configValue instanceof AnnotatedSearchExpression expr) {
			return expr.getSource();
		} else {
			// Note: This must not fail here, since this happens by accident, when an attribute
			// returning a function closure is displayed as option in the form editor.
			return null;
		}
	}

	@Override
	public Object getStorageObject(Object aBusinessObject) {
		if (aBusinessObject == null) {
			return null;
		}
		return serialize(aBusinessObject);
	}

	/**
	 * Compiles the given source code, when it is set as value of an attribute.
	 *
	 * @param source
	 *        The source code of the expression.
	 * @return The compiled expression, <code>null</code> for an empty source.
	 * @throws TopLogicException
	 *         If the source cannot be compiled.
	 */
	private SearchExpression compileSource(CharSequence source) {
		if (StringServices.isEmpty(source)) {
			return null;
		}
		try {
			return compile(source.toString());
		} catch (ConfigurationException ex) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_SOURCE__MSG.fill(ex.getErrorKey()), ex);
		}
	}

	/**
	 * Implementation of {@link #getBusinessObject(Object)} and
	 * {@link #getValueNonEmpty(String, CharSequence)};
	 */
	protected abstract SearchExpression compile(String source) throws ConfigurationException;

	/**
	 * Implementation of {@link #getStorageObject(Object)} and
	 * {@link #getSpecificationNonNull(SearchExpression)}.
	 */
	protected String serialize(Object aBusinessObject) {
		if (aBusinessObject instanceof CharSequence source) {
			SearchExpression expr = compileSource(source);
			return expr == null ? null : serialize(expr);
		}
		if (aBusinessObject instanceof AnnotatedSearchExpression expr) {
			return expr.getSource();
		} else {
			throw new IllegalArgumentException(
				"Attemted to store a function to a TL-Script attribute that is not a literal script ("
					+ aBusinessObject.getClass().getName()
					+ "). A function value returned from another function cannot be stored in an attribute."
					+ " Set the source code of the function as string instead.");
		}
	}

	/**
	 * Utility for translating the parse tree in an executable expression.
	 */
	protected final SearchExpression compile(String source, Expr parseTree) {
		TLModel model = ModelService.getApplicationModel();
		SearchExpression code = QueryExecutor.resolve(model, SearchBuilder.toSearchExpression(model, parseTree));
		return new AnnotatedSearchExpression(source, code);
	}

}
