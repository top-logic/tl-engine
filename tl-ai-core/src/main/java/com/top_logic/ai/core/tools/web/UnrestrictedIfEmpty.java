/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.form.values.edit.annotation.ControlAnnotation;

/**
 * States that a property that names a {@link BrowsingPolicyConfig.Policy rule set} allows every
 * website while it names none.
 *
 * <p>
 * The empty field of such a property displays this in a configuration form of the React UI,
 * instead of the invitation to choose a value. An empty field reads as "nothing is set", which is
 * the opposite of what an empty rule set means for the user it applies to.
 * </p>
 *
 * @see UnrestrictedIfEmptyControlProvider
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("unrestricted-if-empty")
@ControlAnnotation
public @interface UnrestrictedIfEmpty {
	// Pure marker.
}
