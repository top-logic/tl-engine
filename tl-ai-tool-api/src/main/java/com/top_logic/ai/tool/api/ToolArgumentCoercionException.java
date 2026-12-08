/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api;

import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Thrown when an LLM-supplied argument cannot be coerced to a tool method's parameter type.
 *
 * <p>Always thrown before the tool's method is invoked, so a caller catching this type
 * specifically (as opposed to the broader {@link IllegalArgumentException}, which a tool's own
 * body may also throw after already producing side effects) knows the tool never ran and the
 * failure is synthetic.</p>
 *
 * @see AnnotatedTools#coerceArg(Object, Class, java.lang.reflect.Type, String, ToolExecutionContext)
 */
public class ToolArgumentCoercionException extends IllegalArgumentException implements I18NFailure {

	private final ResKey _errorKey;

	/**
	 * Creates a {@link ToolArgumentCoercionException}.
	 *
	 * @param errorKey
	 *        Description of the coercion failure, see {@link #getErrorKey()}.
	 */
	public ToolArgumentCoercionException(ResKey errorKey) {
		this(errorKey, null);
	}

	/**
	 * Creates a {@link ToolArgumentCoercionException}.
	 *
	 * @param errorKey
	 *        Description of the coercion failure, see {@link #getErrorKey()}.
	 * @param cause
	 *        The underlying coercion error.
	 */
	public ToolArgumentCoercionException(ResKey errorKey, Throwable cause) {
		super(cause);
		_errorKey = errorKey;
	}

	@Override
	public ResKey getErrorKey() {
		return _errorKey;
	}

	/**
	 * The {@link #getErrorKey() description} in the {@link ResourcesModule#getLogLocale() log
	 * locale}.
	 */
	@Override
	public String getMessage() {
		return ResKeyUtil.getTranslation(_errorKey, ResourcesModule.getLogLocale());
	}
}
