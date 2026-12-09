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
 * States that a configuration property holds the model IDs of an LLM provider, which the provider
 * under edit can be asked for.
 *
 * <p>
 * A configuration form of the React UI displays such a property as a text field with a command that
 * loads the models from the server of the provider and lets the user choose from them, see
 * {@link ProviderModelsControlProvider}. The property is declared in the configuration of the
 * provider, since the provider is asked with the values of the form.
 * </p>
 *
 * @implNote The classic UI does not map this annotation: there the property names its editor
 *           {@link ModelsEditor} directly, because the control of the classic UI needs the
 *           configuration under edit, which the mapping of an annotation does not hand over.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("provider-models")
@ControlAnnotation
public @interface ProviderModels {
	// Pure marker.
}
