/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import java.util.Set;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;

/**
 * {@link StorageImplementation} for {@link TLReference}s.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface ReferenceStorage extends StorageImplementation {

	/**
	 * Find the set of all {@link TLObject objects} that reference the given object through the
	 * given reference.
	 * 
	 * @param self
	 *        The object that searched for in all attribute values of this attribute.
	 * @param reference
	 *        The reference that is navigated backwards.
	 * @return The set of {@link TLObject} objects that refer to the given object by having it set
	 *         as value in this attribute.
	 */
	Set<? extends TLObject> getReferers(TLObject self, TLReference reference);

	/**
	 * Whether {@link #getReferers(TLObject, TLReference)} can find the objects referencing an
	 * object through the given reference.
	 *
	 * <p>
	 * A storage whose backwards navigation depends on its configuration answers <code>false</code>,
	 * if the configuration does not allow it.
	 * </p>
	 *
	 * @param reference
	 *        The reference with this storage.
	 *
	 * @see TLReference#supportsReferers()
	 */
	default boolean supportsReferers(TLReference reference) {
		return true;
	}

}
