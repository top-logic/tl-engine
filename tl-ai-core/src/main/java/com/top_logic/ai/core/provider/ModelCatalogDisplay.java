/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.form.values.edit.annotation.ControlAnnotation;

/**
 * States that a configuration property holds the settings of the model catalog, the
 * {@link LLMProviderService.ModelCatalogConfig}.
 *
 * <p>
 * A configuration form of the React UI displays such a property as one section that is always
 * open: the configured models with the data the running service uses for them, the own model
 * data, the state of the remote catalog and the settings of the catalog, see
 * {@link ModelCatalogDisplayProvider}.
 * </p>
 *
 * @implNote The classic UI does not map this annotation. There the property is displayed as any
 *           other item.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("model-catalog-display")
@ControlAnnotation
public @interface ModelCatalogDisplay {
	// Pure marker.
}
