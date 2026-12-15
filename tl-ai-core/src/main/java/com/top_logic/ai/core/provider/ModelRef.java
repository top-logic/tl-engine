/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

/**
 * A reference to a model, written {@code provider/model}, or only {@code model}.
 *
 * <p>
 * The provider is the name of a configured provider entry of the {@link LLMProviderService}, not
 * the vendor: two entries of the same class with different names - e.g. different base URLs or
 * accounts - are two providers. A reference without a provider is an abbreviation that is valid
 * only as long as exactly one provider exposes the model.
 * </p>
 *
 * <p>
 * A reference is {@link #parse(String) read} by splitting it at its first {@link #SEPARATOR}, which
 * is syntactic. Model names may contain the separator themselves (e.g. {@code meta-llama/llama-4}
 * at an <code>OpenAI</code>-compatible gateway), so whether the part before it is a provider is decided when
 * the reference is {@link LLMProviderService#resolve(ModelRef) resolved} against the configured
 * providers: only a configured provider name is a provider, otherwise the {@link #toString() whole
 * reference} is the model name. A resolved reference names the configured provider and the model
 * name that provider knows the model by.
 * </p>
 *
 * @param provider
 *        The provider, or <code>null</code> for an abbreviated reference. Never contains the
 *        separator.
 * @param model
 *        The model; never <code>null</code> or empty.
 *
 * @see ModelRefFormat
 */
public record ModelRef(String provider, String model) {

	/**
	 * The character separating the provider from the model in a reference.
	 */
	public static final char SEPARATOR = '/';

	/**
	 * Creates a {@link ModelRef}.
	 *
	 * @throws IllegalArgumentException
	 *         if the model is empty, or the provider is empty or contains the separator.
	 */
	public ModelRef {
		if (model == null || model.isEmpty()) {
			throw new IllegalArgumentException("A model reference needs a model.");
		}
		if (provider != null && (provider.isEmpty() || provider.indexOf(SEPARATOR) >= 0)) {
			throw new IllegalArgumentException("Not a provider name: '" + provider + "'");
		}
	}

	/**
	 * The reference to the given model at the given provider.
	 *
	 * @param provider
	 *        The name of the configured provider entry, or <code>null</code> or blank for an
	 *        abbreviated reference.
	 * @param model
	 *        The model name.
	 * @return The reference; <code>null</code> if the model is <code>null</code> or blank.
	 */
	public static ModelRef of(String provider, String model) {
		if (model == null || model.isBlank()) {
			return null;
		}
		return new ModelRef(provider == null || provider.isBlank() ? null : provider, model);
	}

	/**
	 * Reads a reference from its {@link #toString() written form}.
	 *
	 * @param value
	 *        The reference, {@code provider/model} or {@code model}; surrounding white space is
	 *        ignored.
	 * @return The reference; <code>null</code> if the value is <code>null</code> or blank.
	 */
	public static ModelRef parse(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		String reference = value.strip();
		int separator = reference.indexOf(SEPARATOR);
		if (separator > 0 && separator < reference.length() - 1) {
			return new ModelRef(reference.substring(0, separator), reference.substring(separator + 1));
		}
		return new ModelRef(null, reference);
	}

	/**
	 * Whether this reference names a provider before the model.
	 *
	 * <p>
	 * Whether that name is a provider is decided by the {@link LLMProviderService#resolve(ModelRef)
	 * resolution}.
	 * </p>
	 */
	public boolean isQualified() {
		return provider != null;
	}

	/**
	 * The written form, {@code provider/model} or only {@code model}.
	 */
	@Override
	public String toString() {
		return provider == null ? model : provider + SEPARATOR + model;
	}
}
