/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.basic.thread.DryRun;

/**
 * What a call of a TL-Script function does besides computing its result.
 *
 * @see GenericMethod#getSideEffect()
 */
public enum SideEffect {

	/**
	 * Nothing that lasts.
	 */
	NONE,

	/**
	 * Only writes in the current transaction, all of which are taken back by rolling back that
	 * transaction: The function creates, changes, or deletes objects, or works directly on the
	 * database connection of the transaction. A transaction the function opens itself does not
	 * count as an effect of its own, since it is nested in the current one.
	 */
	DATABASE,

	/**
	 * Something that stays when the current transaction is rolled back, for example a sent mail, a
	 * call of another system, a written file, or a changed state of the session or a service.
	 *
	 * <p>
	 * A function with such an effect is not executed in a {@link DryRun}.
	 * </p>
	 */
	OUTSIDE;

	/**
	 * The stronger one of this and the given effect.
	 */
	public SideEffect max(SideEffect other) {
		return compareTo(other) >= 0 ? this : other;
	}

}
