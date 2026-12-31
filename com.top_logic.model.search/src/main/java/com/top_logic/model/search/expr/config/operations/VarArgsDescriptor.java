/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.col.Provider;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.Argument;

/**
 * {@link ArgumentDescriptor} of a function with some named arguments followed by any number of
 * additional positional arguments.
 *
 * <p>
 * A positional argument is taken for the next mandatory named argument that has no value yet, or else for
 * one of the additional arguments. An optional named argument can only be passed by name. Named
 * arguments may be given at any position.
 * </p>
 *
 * <p>
 * The {@link #unwrap(String, Argument[]) result} contains a value for each of the named arguments,
 * followed by the additional ones.
 * </p>
 */
class VarArgsDescriptor extends ArgumentDescriptorImpl {

	private final List<String> _names;

	private final List<Provider<SearchExpression>> _defaults;

	/**
	 * Creates a {@link VarArgsDescriptor}.
	 *
	 * @param names
	 *        See {@link #getArgumentNames()}.
	 * @param defaults
	 *        The default values of the named arguments, <code>null</code> for a mandatory one.
	 */
	VarArgsDescriptor(List<String> names, List<Provider<SearchExpression>> defaults) {
		super(ANY.getMaxArgCnt());
		_names = List.copyOf(names);
		_defaults = new ArrayList<>(defaults);
	}

	@Override
	public Collection<String> getArgumentNames() {
		return _names;
	}

	@Override
	public String getArgumentName(int n) {
		return n < _names.size() ? _names.get(n) : super.getArgumentName(n);
	}

	@Override
	public int getArgumentIndex(String name) {
		return _names.indexOf(name);
	}

	@Override
	public SearchExpression getDefaultValue(int n) {
		Provider<SearchExpression> provider = n < _defaults.size() ? _defaults.get(n) : null;
		return provider == null ? null : provider.get();
	}

	@Override
	public SearchExpression[] unwrap(String fun, Argument[] args) throws ConfigurationException {
		SearchExpression[] named = new SearchExpression[_names.size()];
		List<SearchExpression> additional = new ArrayList<>();
		for (Argument arg : args) {
			String name = arg.getName();
			int index = name == null ? nextMandatory(named) : getArgumentIndex(name);
			if (index < 0) {
				if (name != null) {
					throw AbstractMethodBuilder.error(_names.isEmpty()
						? I18NConstants.ERROR_NO_NAMED_ARGUMENTS__FUN_NAME.fill(fun, name)
						: I18NConstants.ERROR_NO_SUCH_NAMED_ARGUMENT__FUN_NAME_AVAIL.fill(fun, name, _names));
				}
				additional.add(arg.getValue());
				continue;
			}
			if (named[index] != null) {
				throw AbstractMethodBuilder.error(I18NConstants.ERROR_AMBIGUOUS_ARGUMENT__FUN_NAME.fill(fun, name));
			}
			named[index] = arg.getValue();
		}

		SearchExpression[] result = new SearchExpression[named.length + additional.size()];
		for (int n = 0; n < named.length; n++) {
			SearchExpression value = named[n] != null ? named[n] : getDefaultValue(n);
			if (value == null) {
				throw AbstractMethodBuilder
					.error(I18NConstants.ERROR_MANDATORY_ARGUMENT__ARG_EXPR.fill(getArgumentName(n), fun));
			}
			result[n] = value;
		}
		for (int n = 0; n < additional.size(); n++) {
			result[named.length + n] = additional.get(n);
		}
		return result;
	}

	/**
	 * The index of the first mandatory named argument without a value, <code>-1</code> if there is none.
	 */
	private int nextMandatory(SearchExpression[] named) {
		for (int n = 0; n < named.length; n++) {
			if (named[n] == null && _defaults.get(n) == null) {
				return n;
			}
		}
		return -1;
	}

}
