/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.changelog;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.changelog.model.Modification;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Marker for an attribute value of a change that cannot be read.
 *
 * <p>
 * A stored value may depend on the current model, although it was stored in an earlier revision. A
 * TL-Script for example is compiled whenever it is read, which fails if it references a type that
 * has been deleted since. The change log shows this marker as single element of
 * {@link Modification#getOldValue()} or {@link Modification#getNewValue()} in place of such a value.
 * </p>
 *
 * @see #read(TLObject, TLStructuredTypePart)
 * @see UnreadableValueResourceProvider
 */
public final class UnreadableValue {

	private final ResKey _reason;

	private UnreadableValue(ResKey reason) {
		_reason = reason;
	}

	/**
	 * Why the value cannot be read.
	 */
	public ResKey getReason() {
		return _reason;
	}

	@Override
	public String toString() {
		return getClass().getSimpleName() + "(" + _reason + ")";
	}

	/**
	 * Reads the value of an attribute.
	 *
	 * @param object
	 *        The object to read from, in the revision of interest.
	 * @param part
	 *        The attribute to read.
	 * @return The value of the attribute, or an {@link UnreadableValue} if reading it fails.
	 */
	public static Object read(TLObject object, TLStructuredTypePart part) {
		try {
			return object.tValue(part);
		} catch (RuntimeException ex) {
			if (Logger.isDebugEnabled(UnreadableValue.class)) {
				Logger.debug("Cannot read attribute '" + TLModelUtil.qualifiedName(part) + "' of '" + object.tId()
					+ "'.", ex, UnreadableValue.class);
			}
			return new UnreadableValue(ExceptionUtil.reasonsKey(ex));
		}
	}

	/**
	 * Reads the value of an attribute that a revert restores.
	 *
	 * @param object
	 *        The object in the revision whose state is restored.
	 * @param part
	 *        The attribute to restore.
	 * @return The value of the attribute.
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_REVERT_UNREADABLE_VALUE__OBJECT_ATTRIBUTE_REASON}, if
	 *         the value cannot be read.
	 */
	public static Object readForRestore(TLObject object, TLStructuredTypePart part) throws TopLogicException {
		Object value = read(object, part);
		if (value instanceof UnreadableValue unreadable) {
			throw new TopLogicException(I18NConstants.ERROR_REVERT_UNREADABLE_VALUE__OBJECT_ATTRIBUTE_REASON
				.fill(object, part, unreadable.getReason()));
		}
		return value;
	}

}
