/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.search.expr.config.operations.Effect;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions with different effects for {@link TestDryRunFunctions}.
 */
@ScriptPrefix(DryRunFunctions.PREFIX)
public class DryRunFunctions extends TLScriptFunctions {

	/**
	 * The {@link ScriptPrefix} of the functions in this class.
	 */
	public static final String PREFIX = "testDryRun";

	/**
	 * The executed calls of the functions in this class that are not free of side effects.
	 */
	static final List<String> EXECUTED = new ArrayList<>();

	/**
	 * Function that does not declare its effect.
	 *
	 * @param value
	 *        The value to send.
	 * @return The given value.
	 */
	public static String send(String value) {
		EXECUTED.add("send:" + value);
		return value;
	}

	/**
	 * Function that writes to the database only.
	 *
	 * @param value
	 *        The value to write.
	 * @return The given value.
	 */
	@Effect(SideEffect.DATABASE)
	public static String write(String value) {
		EXECUTED.add("write:" + value);
		return value;
	}

	/**
	 * Function without an effect, whose calls must not be re-ordered.
	 *
	 * @param value
	 *        The value to observe.
	 * @return The given value.
	 */
	@Effect(SideEffect.NONE)
	public static String observe(String value) {
		EXECUTED.add("observe:" + value);
		return value;
	}

	/**
	 * Function that fails with a {@link NullPointerException} for a missing value.
	 *
	 * @param value
	 *        The value to inspect.
	 * @return Whether the value is empty.
	 */
	@SideEffectFree
	public static boolean blank(@Mandatory String value) {
		return value.isBlank();
	}

}
