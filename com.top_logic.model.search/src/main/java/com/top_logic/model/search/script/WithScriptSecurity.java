/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Configuration of a script implementation that decides, whether its scripts are evaluated with
 * the access rights of the current user.
 *
 * @see TLScriptImplementationProvider
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface WithScriptSecurity extends ConfigurationItem {

	/** Configuration name of {@link #isWithoutSecurity()}. */
	String WITHOUT_SECURITY = "without-security";

	/**
	 * Whether the scripts are evaluated without access checks.
	 *
	 * <p>
	 * A script is normally evaluated on behalf of the current user: it only reaches objects the
	 * user is allowed to discover and attribute values the user is allowed to read, and objects
	 * the user must not discover are removed from its result. When this option is set, the script
	 * is evaluated on behalf of the system: nothing is checked and the result is not filtered.
	 * </p>
	 *
	 * <p>
	 * The option is meant for a script that checks access itself or computes a value that is not
	 * sensitive, e.g. a label. It applies to all scripts of the implementation. A script with this
	 * option is configured in element form, the short form consisting of the script source alone
	 * cannot carry it.
	 * </p>
	 *
	 * <p>
	 * Some methods require their script to see all objects regardless of the access rights of the
	 * current user, because a filtered result would change its meaning. The script of such a method
	 * is always evaluated without access checks, whether this option is set or not.
	 * </p>
	 *
	 * @implNote The option switches the security of the executed scripts off, see
	 *           {@link QueryExecutor#disableSecurity()}. A method requires it with the annotation
	 *           {@link ScriptWithoutSecurity}, see
	 *           {@link ScriptImplementation#isWithoutSecurity(java.lang.reflect.Type, com.top_logic.basic.config.script.MethodProperty, boolean)}.
	 */
	@Name(WITHOUT_SECURITY)
	@Label("Without access checks")
	boolean isWithoutSecurity();

	/**
	 * @see #isWithoutSecurity()
	 */
	void setWithoutSecurity(boolean value);

}
