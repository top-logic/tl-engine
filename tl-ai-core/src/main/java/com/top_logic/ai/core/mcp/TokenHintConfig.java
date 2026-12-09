/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.util.ResKey;

/**
 * Configuration of a {@link SignIn} with which a person may enter a token.
 *
 * @see SignIn#hint()
 */
public interface TokenHintConfig extends ConfigurationItem {

	/** Configuration property name for {@link #getHint()}. */
	String HINT = "hint";

	/**
	 * Where a person gets the token to sign in with, e.g. the page of the service on which the
	 * person creates a token.
	 *
	 * <p>
	 * Shown beside the field for the token only.
	 * </p>
	 */
	@Name(HINT)
	@Nullable
	ResKey getHint();

}
