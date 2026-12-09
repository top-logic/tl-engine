/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import com.top_logic.basic.config.ExternallyNamed;

/**
 * What the own data of a model states about attachments (images and PDF documents).
 *
 * @see ModelCatalogEntry.OverrideConfig#getAttachment()
 */
public enum AttachmentStatement implements ExternallyNamed {

	/**
	 * The own data makes no statement. The catalog decides, and for a model the catalog does not
	 * know, nothing is known.
	 */
	NOT_STATED("not-stated"),

	/** The model takes images and PDF documents, whatever the catalog says. */
	YES("true"),

	/** The model takes neither images nor PDF documents, whatever the catalog says. */
	NO("false");

	private final String _externalName;

	private AttachmentStatement(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

}
