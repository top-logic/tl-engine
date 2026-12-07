/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.Set;

import com.top_logic.basic.func.GenericFunction;
import com.top_logic.layout.form.model.FieldMode;

/**
 * Base class for {@link GenericFunction}s that show/hide config fields based on the selected
 * model's provider.
 *
 * <p>
 * Receives the {@link ModelRef} (via {@code @Ref(MODEL)}), resolves the model's API family
 * ({@link LLMProviderConfig#getApiFamily(String)}) via {@link LLMProviderService}, and returns
 * {@link FieldMode#ACTIVE} if it matches,
 * {@link FieldMode#INVISIBLE} otherwise.
 * </p>
 */
public abstract class ProviderFieldMode extends GenericFunction<FieldMode> {

	/**
	 * The API families ({@link LLMProviderConfig#getApiFamily(String)}) for which the field should
	 * be visible.
	 */
	protected abstract Set<String> providers();

	@Override
	public FieldMode invoke(Object... args) {
		ModelRef model = arg(0, args);
		if (model == null) {
			return FieldMode.INVISIBLE;
		}
		LLMProviderService registry = LLMProviderService.getInstance();
		if (registry == null) {
			return FieldMode.INVISIBLE;
		}
		String providerId = registry.getApiFamily(model);
		if (providerId != null && providers().contains(providerId)) {
			return FieldMode.ACTIVE;
		}
		return FieldMode.INVISIBLE;
	}

	@Override
	public int getArgumentCount() {
		return 1;
	}

	@Override
	public boolean hasVarArgs() {
		return false;
	}

	/**
	 * Shows field when the model is from an Anthropic provider.
	 */
	public static class AnthropicFieldMode extends ProviderFieldMode {
		@Override
		protected Set<String> providers() {
			return Set.of("anthropic");
		}
	}

	/**
	 * Shows field when the model is from an <code>OpenAI</code> or <code>xAI</code> provider.
	 */
	public static class OpenAIFieldMode extends ProviderFieldMode {
		@Override
		protected Set<String> providers() {
			return Set.of("openai", "xai");
		}
	}

	/**
	 * Shows field when the model supports temperature (i.e. is not a reasoning-only model).
	 *
	 * <p>
	 * Asks the model catalog rather than the provider: which provider serves the model does not
	 * change whether it accepts a temperature. Hence not a {@link ProviderFieldMode}.
	 * </p>
	 */
	public static class TemperatureFieldMode extends GenericFunction<FieldMode> {
		@Override
		public FieldMode invoke(Object... args) {
			ModelRef model = arg(0, args);
			if (model == null) {
				return FieldMode.INVISIBLE;
			}
			LLMProviderService registry = LLMProviderService.getInstance();
			if (registry == null) {
				return FieldMode.INVISIBLE;
			}
			ModelRef target = registry.tryResolve(model);
			if (target == null) {
				return FieldMode.INVISIBLE;
			}
			var info = registry.getModel(target.model());
			if (info != null && info.capabilities().temperature()) {
				return FieldMode.ACTIVE;
			}
			return FieldMode.INVISIBLE;
		}

		@Override
		public int getArgumentCount() {
			return 1;
		}

		@Override
		public boolean hasVarArgs() {
			return false;
		}
	}
}
