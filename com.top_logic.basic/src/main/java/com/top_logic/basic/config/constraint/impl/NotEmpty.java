/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.constraint.impl;

import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.algorithm.ValueConstraint;
import com.top_logic.basic.config.constraint.annotation.Constraint;

/**
 * {@link Constraint} that rejects a {@link String} value that is {@code null}, empty or consists of
 * whitespace only.
 *
 * <p>
 * {@link Mandatory} only requires a value to be given. A value given as an empty attribute, or
 * through a configuration variable that is not set and therefore resolves to the empty string,
 * satisfies {@link Mandatory} but is rejected by this constraint.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class NotEmpty extends ValueConstraint<String> {

	/**
	 * Creates a {@link NotEmpty}.
	 */
	public NotEmpty() {
		super(String.class);
	}

	@Override
	protected void checkValue(PropertyModel<String> propertyModel) {
		String value = propertyModel.getValue();
		if (value == null || value.isBlank()) {
			propertyModel.setProblemDescription(
				I18NConstants.MUST_NOT_BE_EMPTY__PROPERTY.fill(propertyModel.getLabel()));
		}
	}

}
