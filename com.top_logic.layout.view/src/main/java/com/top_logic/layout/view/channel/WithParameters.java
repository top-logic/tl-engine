/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;

import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;

/**
 * Configuration of what happens with a part of a display a script builds, which receives further
 * values the script attaches to that part.
 *
 * <p>
 * A script building a display - the data points of a chart, say - attaches a business object to a
 * part, and optionally a map of further values, its <em>arguments</em>. The
 * {@link #getParameters() parameters} name the arguments the configuration uses: the actions, rules
 * and scripts in it see each of them as a variable. The values stay on the server.
 * </p>
 */
public interface WithParameters extends ConfigurationItem {

	/** Configuration name for {@link #getParameters()}. */
	String PARAMETERS = "parameters";

	/**
	 * The names of the further values the script building the display attaches to its parts,
	 * comma-separated: <code>parameters="month, category"</code>.
	 *
	 * <p>
	 * Each name is a variable of the actions, rules and scripts, like the names of the inputs. The
	 * script attaches the values as a map from these names; a name missing there has no value. A
	 * name in the map that is no parameter is an error. A parameter named like an input or like
	 * another value supplied is a configuration error.
	 * </p>
	 */
	@Name(PARAMETERS)
	@Format(CommaSeparatedStrings.class)
	List<String> getParameters();

}
