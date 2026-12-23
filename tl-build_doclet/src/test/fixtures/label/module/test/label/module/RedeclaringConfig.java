/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.label.module;

import test.label.library.NamedConfig;

/**
 * Configuration redeclaring a property of a configuration in another module.
 */
public interface RedeclaringConfig extends NamedConfig {

	@Override
	String getName();

	/**
	 * A property of its own.
	 */
	String getOwnValue();

}
