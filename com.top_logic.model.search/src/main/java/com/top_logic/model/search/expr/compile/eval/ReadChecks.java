/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.eval;

import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.Access;

/**
 * Whether the compilation of filters into database queries must preserve the read checks of the
 * interpreted evaluation.
 *
 * <p>
 * The interpreted access to an attribute checks whether the current user may read it and throws
 * the {@link com.top_logic.model.search.expr.ReadDenied} signal otherwise. An access compiled into
 * the database query applies no such check. A filter whose database condition contains a
 * {@link #compiledSecuredAccess() secured access} therefore evaluates its whole function on the
 * database hits once more, see
 * {@link CompiledExpression#processAccess(Access, TLStructuredTypePart, ReadChecks)}. A
 * compilation {@link #withoutReadChecks() without read checks} produces an expression that is only
 * valid in a context in which every read is allowed, e.g. for an administrator.
 * </p>
 *
 * <p>
 * The instance records whether a read check actually {@link #prevented() prevented} the
 * compilation of an access, so that a variant without read checks is only built where it differs.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public final class ReadChecks {

	private final boolean _apply;

	private boolean _prevented;

	private boolean _compiledSecuredAccess;

	private ReadChecks(boolean apply) {
		_apply = apply;
	}

	/**
	 * A new {@link ReadChecks} for a compilation preserving the read checks of accesses that use
	 * security.
	 */
	public static ReadChecks withReadChecks() {
		return new ReadChecks(true);
	}

	/**
	 * A new {@link ReadChecks} for a compilation that ignores read checks.
	 */
	public static ReadChecks withoutReadChecks() {
		return new ReadChecks(false);
	}

	/**
	 * Whether the read check of the given access must be preserved.
	 */
	public boolean applies(Access access) {
		return _apply && access.usesSecurity();
	}

	/**
	 * Records that a read check prevented the compilation of an access.
	 */
	public void notifyPrevented() {
		_prevented = true;
	}

	/**
	 * Whether a read check prevented the compilation of an access, i.e. whether a compilation
	 * {@link #withoutReadChecks() without read checks} would produce a different result.
	 */
	public boolean prevented() {
		return _prevented;
	}

	/**
	 * Records that an access whose read check {@link #applies(Access) applies} was compiled into
	 * the database query.
	 */
	public void notifyCompiledSecuredAccess() {
		_compiledSecuredAccess = true;
	}

	/**
	 * Whether an access whose read check {@link #applies(Access) applies} was compiled into the
	 * database query.
	 *
	 * <p>
	 * The database condition then decides without read checks. The filter function must be
	 * evaluated in memory once more on each database hit, so that a denied read drops the hit as
	 * in the interpreted evaluation.
	 * </p>
	 *
	 * <p>
	 * The value may be <code>true</code> although the compiled access did not make it into the
	 * database condition (e.g. because an enclosing expression could not be compiled). This only
	 * costs a redundant evaluation in memory.
	 * </p>
	 */
	public boolean compiledSecuredAccess() {
		return _compiledSecuredAccess;
	}

}
