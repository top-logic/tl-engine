/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.label.module;

import com.top_logic.basic.config.ConfigurationItem;

import test.label.library.PlainNamed;

/**
 * Configuration that is the first to declare the method of a plain interface as property.
 */
public interface DeclaringConfig extends ConfigurationItem, PlainNamed {

	@Override
	String getName();

}
