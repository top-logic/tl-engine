/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Wrapped;

/**
 * {@link ConfigurationValueProvider} that allows configuring {@link Expr TL-Script} expressions.
 * 
 * @see ScriptParser
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ExprFormat extends AbstractConfigurationValueProvider<Expr> {

	/**
	 * Singleton {@link ExprFormat} instance.
	 */
	public static final ExprFormat INSTANCE = new ExprFormat();

	private ExprFormat() {
		super(Expr.class);
	}

	@Override
	protected Expr getValueNonEmpty(String propertyName, CharSequence propertyValue)
			throws ConfigurationException {
		String value = propertyValue.toString();

		Expr result;
		try {
			result = ScriptParser.parseExpression(value);
		} catch (ScriptSyntaxException ex) {
			throw new ConfigurationException(ex.getErrorKey(), propertyName, propertyValue, ex);
		}

		Wrapped wrapped = TypedConfiguration.newConfigItem(Wrapped.class);
		wrapped.setSrc(value);
		wrapped.setExpr(result);

		return wrapped;
	}

	@Override
	protected String getSpecificationNonNull(Expr configValue) {
		return ExprPrinter.toString(configValue);
	}
}