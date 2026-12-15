/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config;

/**
 * Stand-in for the interface of instances created from a configuration, resolved by the doclet by
 * its name.
 *
 * @param <C>
 *        The configuration type.
 */
public interface ConfiguredInstance<C extends PolymorphicConfiguration<?>> {

	/**
	 * The configuration this instance was created from.
	 */
	C getConfig();

}
