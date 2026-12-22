/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import com.top_logic.basic.config.ExternallyNamed;

/**
 * Which side of the index a search asks.
 */
public enum SearchMode implements ExternallyNamed {

	/** Words and meaning, fused. */
	HYBRID("hybrid"),

	/** Words only: exact terms, codes, names. */
	WORDS("words"),

	/** Meaning only: paraphrases, other languages. */
	MEANING("meaning");

	private final String _externalName;

	private SearchMode(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

}
