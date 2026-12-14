/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.constraint.impl;

import java.util.Collection;
import java.util.Map;

import com.top_logic.basic.config.constraint.algorithm.GenericPropertyConstraint;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;

/**
 * Base class for constraints relating the annotated property to the presence of values in the
 * referenced properties.
 *
 * <p>
 * A property is given, if it has been set explicitly to a value that is not
 * {@link #isEmpty(Object) empty}. An empty value therefore counts as missing, e.g. a value taken
 * from an unset environment variable or a list given without entries. Only the annotated property
 * is reported as faulty.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class ValueGivenConstraint extends GenericPropertyConstraint {

	/**
	 * Whether the given property has been set explicitly to a value that is not
	 * {@link #isEmpty(Object) empty}.
	 */
	public static boolean isGiven(PropertyModel<?> model) {
		return model.isValueSet() && !isEmpty(model.getValue());
	}

	/**
	 * Whether the given property value is <code>null</code>, an empty string, or an empty collection
	 * or map.
	 */
	public static boolean isEmpty(Object value) {
		if (value == null) {
			return true;
		}
		if (value instanceof CharSequence text) {
			return text.length() == 0;
		}
		if (value instanceof Collection<?> collection) {
			return collection.isEmpty();
		}
		if (value instanceof Map<?, ?> map) {
			return map.isEmpty();
		}
		return false;
	}

	@Override
	public boolean isChecked(int index) {
		return index == 0;
	}

	@Override
	public Class<?>[] signature() {
		return null;
	}

}
