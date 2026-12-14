/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.annotation.TagName;

/**
 * Declares the {@link SecretPhase} in which the secret configured in the annotated configuration
 * property is needed.
 *
 * <p>
 * The annotated property holds either:
 * </p>
 *
 * <ul>
 * <li>A configuration. The phase applies to its {@link SecretSource} and to all sources nested in
 * the value of the property. A nested property with its own annotation takes precedence for its
 * value.</li>
 * <li>A {@link String}, the name of a secret the {@link SecretStoreService} delivers. The annotation
 * marks the property as such a name.</li>
 * </ul>
 *
 * <p>
 * A {@link SecretSource} without annotation is needed for {@link SecretPhase#RUNTIME}. The phase
 * must be the one the consumer of the property asks for the secret with. The annotation is
 * inherited by a property overriding the annotated one.
 * </p>
 *
 * @see SecretReferences
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("needed-for")
public @interface NeededFor {

	/**
	 * The phase in which the secret is needed.
	 */
	SecretPhase value();

}
