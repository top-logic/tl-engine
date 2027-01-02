/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Objects;
import java.util.function.UnaryOperator;

import com.top_logic.model.search.expr.query.Args;

/**
 * {@link SearchExpression} annotated with source code.
 *
 * <p>
 * Two {@link AnnotatedSearchExpression}s are equal, if they have the same {@link #getSource()
 * source code}. The value of an attribute storing a script is compiled whenever it is read, so that
 * reading an unchanged value twice results in different but equal expressions.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class AnnotatedSearchExpression implements SearchExpression {

	private final String _source;

	private final SearchExpression _code;

	/**
	 * Creates a {@link AnnotatedSearchExpression}.
	 *
	 * @param source
	 *        See {@link #getSource()}.
	 * @param code
	 *        See {@link #getExecutable()}.
	 */
	public AnnotatedSearchExpression(String source, SearchExpression code) {
		_source = source;
		_code = code;
	}

	/**
	 * The source code of {@link #getExecutable()}.
	 */
	public String getSource() {
		return _source;
	}

	/**
	 * The compiled {@link #getSource()}.
	 */
	public SearchExpression getExecutable() {
		return _code;
	}

	@Override
	public SearchExpression evalFunction(EvalContext definitions) {
		return _code.evalFunction(definitions);
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return _code.evalWith(definitions, args);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(_source);
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		return obj instanceof AnnotatedSearchExpression other && Objects.equals(_source, other._source);
	}

	@Override
	public String toString() {
		return getSource();
	}

	@Override
	public AnnotatedSearchExpression mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression code = mapping.apply(_code);
		return code == _code ? this : new AnnotatedSearchExpression(_source, code);
	}

}
