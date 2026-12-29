/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.layout.scripting.recorder.ref.AbstractGlobalModelNamingScheme;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertions;

/**
 * Names a {@link CatalogProvider} by its {@link CatalogProvider#id() ID} and resolves it through
 * {@link LLMProviderService#getCatalogProvider(String)}.
 *
 * <p>
 * The ID is the key of the provider in the models.dev catalog: it stays the same when the catalog
 * is updated and in every language, unlike the display name.
 * </p>
 */
public class CatalogProviderNaming
		extends AbstractGlobalModelNamingScheme<CatalogProvider, CatalogProviderNaming.Name> {

	/**
	 * {@link ModelName} of a {@link CatalogProvider}.
	 */
	public interface Name extends ModelName {

		/**
		 * The {@link CatalogProvider#id() ID} of the provider in the catalog.
		 */
		String getProviderId();

		/**
		 * @see #getProviderId()
		 */
		void setProviderId(String value);
	}

	/**
	 * Creates a {@link CatalogProviderNaming}.
	 */
	public CatalogProviderNaming() {
		super(CatalogProvider.class, Name.class);
	}

	@Override
	protected void initName(Name name, CatalogProvider model) {
		name.setProviderId(model.id());
	}

	@Override
	public CatalogProvider locateModel(ActionContext context, Name name) {
		String providerId = name.getProviderId();
		LLMProviderService service = LLMProviderService.getInstance();
		if (service == null) {
			throw ApplicationAssertions.fail(name,
				"No catalog provider '" + providerId + "': the LLM provider service is not running.");
		}
		CatalogProvider result = service.getCatalogProvider(providerId);
		if (result == null) {
			throw ApplicationAssertions.fail(name, "The model catalog lists no provider '" + providerId + "'.");
		}
		return result;
	}
}
