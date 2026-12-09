/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.execution;

import java.util.Map;

import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.mig.html.layout.LayoutComponent;

/**
 * The rule calculates if a command is executable within the given
 * {@link com.top_logic.mig.html.layout.LayoutComponent}'s context.
 * 
 * @author    <a href=mailto:fsc@top-logic.com>Friedemann Schneider</a>
 */
@Options(fun = AllInAppImplementations.class)
public interface ExecutabilityRule extends ExecutabilityRuleSPI {

	/**
	 * {@inheritDoc}
	 *
	 * @implNote A script implementing this method receives the target model only. Its result is
	 *           converted by {@link ToExecutableState}: <code>true</code> or <code>null</code>
	 *           allows the execution, <code>false</code> hides the command, a {@link ResKey} or a
	 *           text displays the command disabled with that reason.
	 */
	@Override
	@ScriptConversion(ToExecutableState.class)
	ExecutableState isExecutable(@ScriptHidden LayoutComponent aComponent, Object model,
			@ScriptHidden Map<String, Object> someValues);

}
