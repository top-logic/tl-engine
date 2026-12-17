/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLType;

/**
 * TL-Script functions looking up the parts of a {@link TLModule}.
 */
@ScriptPrefix("module")
public class ModuleFunctions extends TLScriptFunctions {

	/**
	 * Looks up a type of a module by its name.
	 *
	 * <p>
	 * The counterpart of <code>$type.attribute(name)</code> one level up: the name is the local
	 * name of the type in the module, without the module name. The type is looked up when the
	 * script runs, so this also reaches the types of a module that exists only at runtime, e.g. of
	 * a module created with <code>modelInstantiateModule()</code>, which no type literal finds:
	 * <code>modelInstantiateModule($definition).moduleType("Month")</code>.
	 * </p>
	 *
	 * @param module
	 *        The module to look up the type in.
	 * @param name
	 *        The local name of the type in the module.
	 * @return The type with the given name, <code>null</code> if the module has no such type or if
	 *         the first argument is no module.
	 */
	@Label("Type of a module")
	@SideEffectFree
	public static TLType type(Object module, @Mandatory String name) {
		if (module instanceof TLModule tlModule) {
			return tlModule.getType(name);
		}
		return null;
	}

}
