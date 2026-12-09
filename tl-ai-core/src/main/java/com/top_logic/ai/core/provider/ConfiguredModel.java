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
 * States that a configuration property names a model of the configured LLM providers.
 *
 * <p>
 * A configuration form of the React UI offers the models of the providers for such a property
 * instead of a plain text field, see {@link ConfiguredModelControlProvider}. A name that is not
 * offered can still be entered, and a stored name that is not offered is displayed and kept: the
 * model of a provider that is not configured yet can be named in advance.
 * </p>
 *
 * <p>
 * The annotation is also given at the list of the fallback models of a model, which the form then
 * displays as one field holding several models in order.
 * </p>
 *
 * <p>
 * A property of type {@link ModelRef} is offered the references to the models, written
 * {@code provider/model}, each model once for each provider that exposes it. A stored reference
 * that names only the model stays as it is. A text property is offered the model names without
 * provider: its value applies to the model of this name at every provider.
 * </p>
 *
 * @implNote The classic UI does not map this annotation. There a property offers a choice only if
 *           it also names an option function, like
 *           {@link LLMProviderService.ServiceModelOptions}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@TagName("configured-model")
@ControlAnnotation
public @interface ConfiguredModel {

	/**
	 * Whether a run uses the {@link LLMProviderService#defaultTarget() first model of the first
	 * available provider} while the property names no model.
	 *
	 * <p>
	 * The empty field of such a property displays this instead of an invitation to choose,
	 * together with the model a run would use at the moment, if a provider is available.
	 * </p>
	 */
	boolean firstAvailableIfEmpty() default false;

}
