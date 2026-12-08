/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;

/**
 * Base class of a configured {@link DocumentKind}.
 */
public abstract class AbstractDocumentKind<C extends DocumentKind.Config<?>> extends AbstractConfiguredInstance<C>
		implements DocumentKind {

	/**
	 * Creates a {@link AbstractDocumentKind} from configuration.
	 */
	public AbstractDocumentKind(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	public String getName() {
		return getConfig().getName();
	}

}
