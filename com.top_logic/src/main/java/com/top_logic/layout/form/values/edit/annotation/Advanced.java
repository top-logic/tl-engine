/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.TagName;

/**
 * States that a configuration property is rarely needed.
 *
 * <p>
 * The configuration form of the React UI displays the annotated properties of a configuration
 * together in one group "Advanced" after all other properties. The group is closed when the form
 * is opened, also if one of its properties holds a value: the form shows only the properties most
 * users need, and it looks the same in every application.
 * </p>
 *
 * <p>
 * A {@link Mandatory} property is displayed at its normal place, also if it is annotated: a value
 * the user must enter would not be seen in a closed group. The classic UI displays an annotated
 * property at its normal place.
 * </p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("advanced")
public @interface Advanced {

	// Pure marker.

}
