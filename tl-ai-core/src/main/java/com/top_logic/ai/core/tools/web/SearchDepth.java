/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import com.top_logic.basic.config.annotation.Label;

/**
 * How thoroughly a search engine searches.
 *
 * @see WebSearchEngine
 */
public enum SearchDepth {

	/** The search is faster and finds less. */
	BASIC("basic"),

	/** The search takes longer and finds more. */
	@Label("Thorough")
	ADVANCED("advanced");

	private final String _apiValue;

	SearchDepth(String apiValue) {
		_apiValue = apiValue;
	}

	/**
	 * The token expected by the provider API for this depth (e.g. {@code "basic"}).
	 */
	public String apiValue() {
		return _apiValue;
	}
}
