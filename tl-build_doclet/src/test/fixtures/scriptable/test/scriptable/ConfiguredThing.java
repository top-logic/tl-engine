/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.scriptable;

import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.PolymorphicConfiguration;

/**
 * Interface of an instance created from a specific configuration type.
 */
public interface ConfiguredThing extends ConfiguredInstance<PolymorphicConfiguration<?>> {

	/**
	 * Operation of ConfiguredThing.
	 *
	 * @param input
	 *        The input of ConfiguredThing.
	 * @return The result of ConfiguredThing.
	 */
	Object runConfiguredThing(Object input);

}
