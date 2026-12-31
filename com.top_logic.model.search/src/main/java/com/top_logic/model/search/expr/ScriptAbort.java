/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.FailureWithValue;
import com.top_logic.util.error.TopLogicException;

/**
 * Special {@link TopLogicException} marker class that prevents reporting script execution stack
 * traces to the UI.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ScriptAbort extends TopLogicException implements FailureWithValue {

	private final Object _value;

	/**
	 * Creates a {@link ScriptAbort}.
	 */
	public ScriptAbort(ResKey errorKey) {
		this(errorKey, null);
	}

	/**
	 * Creates a {@link ScriptAbort} with an associated {@link #getValue() value}.
	 */
	public ScriptAbort(ResKey errorKey, Object value) {
		super(errorKey);
		_value = value;
	}

	/**
	 * The value passed to the {@code throw()} call that created this {@link ScriptAbort}, or
	 * <code>null</code> if none was given.
	 *
	 * <p>
	 * This value is handed to the catch function of a {@link Try} expression.
	 * </p>
	 */
	@Override
	public Object getValue() {
		return _value;
	}

}