/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.time.Instant;
import java.util.Objects;

import com.top_logic.ai.core.provider.LLMProviderService;

/**
 * Which model catalog {@link LLMProviderService} applies.
 *
 * @param source
 *        Where the applied catalog comes from.
 * @param updatedAt
 *        When the applied catalog was downloaded, in the source {@link Source#UPDATE};
 *        <code>null</code> for the {@link Source#BUNDLED bundled copy}.
 * @param catalogUrl
 *        In the source {@link Source#UPDATE} the URL the applied catalog was downloaded from,
 *        otherwise the configured URL an update downloads from; <code>null</code> when the service
 *        has no catalog configuration.
 * @param installedAt
 *        When the metadata the service currently answers with was installed in the running service.
 *
 * @see LLMProviderService#catalogStatus()
 */
public record CatalogStatus(Source source, Instant updatedAt, String catalogUrl, Instant installedAt) {

	/**
	 * Creates a {@link CatalogStatus}.
	 */
	public CatalogStatus {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(installedAt, "installedAt");
	}

	/**
	 * Where the model catalog of {@link LLMProviderService} comes from.
	 */
	public enum Source {

		/**
		 * The copy of the <a href="https://models.dev">models.dev</a> catalog bundled with the
		 * application. No updated catalog is stored.
		 */
		BUNDLED,

		/**
		 * The catalog an administrator updated from the catalog URL, stored in the database. It is
		 * completed by the bundled copy for the models it does not list.
		 */
		UPDATE;
	}
}
