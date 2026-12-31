/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;

/**
 * Configuration of a consumer of a secret that can declare that it works without the secret.
 *
 * <p>
 * The declaration applies to all {@link SecretSource}s and names of secrets (see {@link NeededFor})
 * configured in this item, also in nested configurations. The {@link SecretReferences} report such
 * a secret as {@link SecretReference.Status#OPTIONAL} instead of
 * {@link SecretReference.Status#MISSING}, if its source does not hold it. The consumer itself is
 * responsible for working without the secret.
 * </p>
 */
@Abstract
public interface OptionalSecretConfig extends ConfigurationItem {

	/**
	 * @see #isOptional()
	 */
	String OPTIONAL = "optional";

	/**
	 * Whether the installation may do without the secret.
	 *
	 * <p>
	 * A secret that is not set is then no problem to report: there is no warning in the log, and
	 * the overview of the secrets does not highlight it. A secret that is set but cannot be read is
	 * an error nevertheless.
	 * </p>
	 */
	@Name(OPTIONAL)
	boolean isOptional();

	/**
	 * @see #isOptional()
	 */
	void setOptional(boolean value);

}
