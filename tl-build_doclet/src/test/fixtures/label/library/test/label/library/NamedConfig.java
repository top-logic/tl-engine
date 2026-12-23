/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.label.library;

import com.top_logic.basic.config.ConfigurationItem;

/**
 * Configuration in another module that declares the property.
 */
public interface NamedConfig extends ConfigurationItem, PlainNamed {

	@Override
	String getName();

}
