/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Collection;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Computation of the object a configured agent run is about.
 *
 * <p>
 * The type of a {@code subject-expression} in the configuration. As TL-Script an expression without
 * arguments.
 * </p>
 *
 * @see RunPrincipal#subject()
 */
public interface SubjectComputation {

	/**
	 * Computes the object the run is about.
	 *
	 * <p>
	 * The place that starts the run decides with which rights the computation runs. Whether the run may
	 * read the object is decided separately, with the rights of the run.
	 * </p>
	 *
	 * @return One object, or nothing for a run without a subject, see {@link #objectOf(Object)}.
	 */
	Object subject();

	/**
	 * The one object that a computed subject names.
	 *
	 * @param computed
	 *        The result of {@link #subject()}.
	 * @return The object itself or the only element of a collection; <code>null</code> for nothing or an
	 *         empty collection.
	 * @throws TopLogicException
	 *         If the value is several objects or no object.
	 */
	static TLObject objectOf(Object computed) {
		Object single = computed instanceof Collection<?> values && values.size() <= 1
			? CollectionUtil.getFirst(values) : computed;
		if (single == null) {
			return null;
		}
		if (single instanceof TLObject object) {
			return object;
		}
		throw new TopLogicException(I18NConstants.ERROR_SUBJECT_NOT_ONE_OBJECT);
	}

}
